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
import java.io.IOException
import java.util.concurrent.TimeUnit

class CleanerRootService : RootService() {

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
            // Placeholder until Plan 01-03 wires DirectFsWalker + BinaryWireCodec.
            try {
                Log.d(TAG, "streamWalk placeholder invoked for scanId=$scanId")
            } finally {
                try {
                    writePipe?.close()
                } catch (e: IOException) {
                    Log.w(TAG, "Failed to close writePipe for scanId=$scanId", e)
                }
            }
        }

        override fun cancelScan(scanId: Int) {
            Log.d(TAG, "cancelScan placeholder invoked for scanId=$scanId")
        }
    }

    override fun onBind(intent: Intent): IBinder = binder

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
