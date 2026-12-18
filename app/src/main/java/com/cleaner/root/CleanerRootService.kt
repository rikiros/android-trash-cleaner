package com.cleaner.root

import android.content.Intent
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import com.topjohnwu.superuser.ipc.RootService
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CleanerRootService : RootService() {

    private val walkExecutor: ExecutorService = Executors.newFixedThreadPool(WALK_WORKER_THREADS)
    private val activeScans = ConcurrentHashMap<Int, AtomicBoolean>()
    private val fsWalker = DirectFsWalker()

    private val binder = object : IRootCleanerService.Stub() {
        override fun ping(): Boolean = true

        override fun getEnvironmentInfo(): RootEnvInfo {
            val uid = Process.myUid()
            val pid = Process.myPid()
            val selfMountNs = readLinkSafe(SELF_MNT_NS_PATH)
            val initMountNs = readLinkSafe(INIT_MNT_NS_PATH)
            val canReadDataMedia = isReadableDirectory(DATA_MEDIA_ROOT)
            val canReadDataData = isReadableDirectory(DATA_DATA_ROOT)

            val ksuEnv = System.getenv("KSU")
            val ksuVerEnv = System.getenv("KSU_VER")
            val apatchEnv = System.getenv("APATCH")

            val isKsu = ksuEnv.equals("true", ignoreCase = true) ||
                !ksuVerEnv.isNullOrBlank() ||
                pathExists(KSU_ADB_DIR)
            val isMagisk = pathExists(MAGISK_ADB_DIR)
            val isApatch = apatchEnv.equals("true", ignoreCase = true) ||
                pathExists(APATCH_ADB_DIR)

            val suVersion = probeSuVersion().ifBlank {
                ksuVerEnv?.takeIf { it.isNotBlank() }?.let { "KernelSU $it" }.orEmpty()
            }

            return RootEnvInfo(
                uid = uid,
                pid = pid,
                mountNsId = selfMountNs,
                initMountNsId = initMountNs,
                canReadDataMedia = canReadDataMedia,
                canReadDataData = canReadDataData,
                suVersion = suVersion,
                isKsu = isKsu,
                isMagisk = isMagisk,
                isApatch = isApatch
            )
        }

        override fun streamWalk(
            scanId: Int,
            roots: Array<out String>?,
            excludePrefixes: Array<out String>?,
            writePipe: ParcelFileDescriptor?
        ) {
            if (writePipe == null) {
                Log.w(TAG, "streamWalk called with null writePipe for scanId=$scanId")
                return
            }
            val rootList = roots?.filter { it.isNotBlank() }.orEmpty()
            val excludeList = excludePrefixes?.filter { it.isNotBlank() }.orEmpty()
            val cancelFlag = AtomicBoolean(false)
            activeScans[scanId] = cancelFlag

            try {
                walkExecutor.execute {
                    runWalkWorker(scanId, rootList, excludeList, writePipe, cancelFlag)
                }
            } catch (e: RejectedExecutionException) {
                activeScans.remove(scanId, cancelFlag)
                Log.w(TAG, "Walk executor rejected scanId=$scanId", e)
                closeQuietly(writePipe, scanId)
            }
        }

        override fun cancelScan(scanId: Int) {
            val flag = activeScans[scanId]
            if (flag != null) {
                flag.set(true)
                Log.d(TAG, "Cancellation flagged for scanId=$scanId")
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = binder

    override fun onDestroy() {
        activeScans.values.forEach { it.set(true) }
        activeScans.clear()
        walkExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun runWalkWorker(
        scanId: Int,
        roots: List<String>,
        excludePrefixes: List<String>,
        writePipe: ParcelFileDescriptor,
        cancelFlag: AtomicBoolean
    ) {
        try {
            val outputStream = ParcelFileDescriptor.AutoCloseOutputStream(writePipe)
            val dataOut = DataOutputStream(BufferedOutputStream(outputStream, PIPE_BUFFER_BYTES))
            dataOut.use { out ->
                fsWalker.walk(
                    roots = roots,
                    excludePrefixes = excludePrefixes,
                    isCancelled = { cancelFlag.get() || Thread.currentThread().isInterrupted },
                    onRecord = { record ->
                        BinaryWireCodec.writeRecord(out, record)
                    }
                )
                if (!cancelFlag.get() && !Thread.currentThread().isInterrupted) {
                    BinaryWireCodec.writeEof(out)
                    out.flush()
                }
            }
        } catch (e: IOException) {
            if (cancelFlag.get()) {
                Log.d(TAG, "streamWalk scanId=$scanId stopped after cancellation: ${e.message}")
            } else {
                Log.w(TAG, "streamWalk scanId=$scanId pipe I/O terminated: ${e.message}", e)
            }
        } finally {
            activeScans.remove(scanId, cancelFlag)
            closeQuietly(writePipe, scanId)
        }
    }

    private fun closeQuietly(pfd: ParcelFileDescriptor, scanId: Int) {
        try {
            pfd.close()
        } catch (e: IOException) {
            Log.d(TAG, "Closing writePipe for scanId=$scanId returned: ${e.message}")
        }
    }

    private fun readLinkSafe(path: String): String {
        return try {
            Os.readlink(path)
        } catch (e: ErrnoException) {
            Log.w(TAG, "Os.readlink failed for $path (errno=${e.errno})", e)
            ""
        }
    }

    private fun isReadableDirectory(path: String): Boolean {
        return try {
            val stat = Os.lstat(path)
            OsConstants.S_ISDIR(stat.st_mode) &&
                Os.access(path, OsConstants.R_OK or OsConstants.X_OK)
        } catch (e: ErrnoException) {
            Log.w(TAG, "Directory accessibility check failed for $path (errno=${e.errno})", e)
            false
        }
    }

    private fun pathExists(path: String): Boolean {
        return try {
            Os.lstat(path)
            true
        } catch (e: ErrnoException) {
            if (e.errno != OsConstants.ENOENT) {
                Log.w(TAG, "Os.lstat failed for $path (errno=${e.errno})", e)
            }
            false
        }
    }

    private fun probeSuVersion(): String {
        return try {
            val process = ProcessBuilder("su", "-v")
                .redirectErrorStream(false)
                .start()
            val finished = process.waitFor(SU_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                Log.w(TAG, "Fixed-arg su -v probe timed out after ${SU_PROBE_TIMEOUT_MS}ms")
                return ""
            }
            process.inputStream.bufferedReader().use { reader ->
                reader.readText().trim()
            }
        } catch (e: IOException) {
            Log.w(TAG, "Fixed-arg su -v probe failed", e)
            ""
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w(TAG, "Fixed-arg su -v probe interrupted", e)
            ""
        }
    }

    companion object {
        private const val TAG = "CleanerRootService"
        private const val WALK_WORKER_THREADS = 2
        private const val PIPE_BUFFER_BYTES = 65_536
        private const val SELF_MNT_NS_PATH = "/proc/self/ns/mnt"
        private const val INIT_MNT_NS_PATH = "/proc/1/ns/mnt"
        private const val DATA_MEDIA_ROOT = "/data/media/0"
        private const val DATA_DATA_ROOT = "/data/data"
        private const val KSU_ADB_DIR = "/data/adb/ksu"
        private const val MAGISK_ADB_DIR = "/data/adb/magisk"
        private const val APATCH_ADB_DIR = "/data/adb/apatch"
        private const val SU_PROBE_TIMEOUT_MS = 2_000L
    }
}
