package com.cleaner.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.util.Log
import com.cleaner.domain.RootBindOutcome
import com.cleaner.domain.RootEnvSnapshot
import com.cleaner.domain.RootHealthClassifier
import com.cleaner.domain.model.FileRecord
import com.cleaner.domain.model.RootHealthState
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume

class RootBridgeClient(
    private val appContext: Context
) {
    private val bindMutex = Mutex()
    private val scanIdGenerator = AtomicInteger(1)
    @Volatile
    private var activeService: IRootCleanerService? = null
    @Volatile
    private var activeConnection: ServiceConnection? = null
    @Volatile
    private var verifiedHealthy: Boolean = false

    suspend fun checkRootHealth(): RootHealthState = withContext(Dispatchers.IO) {
        bindMutex.withLock {
            if (Shell.getCachedShell()?.isRoot == false) {
                evictCachedShell()
            }
            val defaultShell = Shell.getShell()
            if (!defaultShell.isRoot) {
                unbindInternal()
                return@withLock probeMountMasterFallback()
            }

            val shellSuVersion = Shell.cmd("su -v")
                .exec()
                .out
                .joinToString(" ")
                .trim()

            val bindOutcome = bindAndQueryEnvironment()
            val state = RootHealthClassifier.classify(
                shellIsRoot = true,
                mountMasterUsed = true,
                mountMasterFallbackUsed = false,
                shellSuVersion = shellSuVersion,
                bindOutcome = bindOutcome
            )
            if (state is RootHealthState.Healthy) {
                verifiedHealthy = true
            } else {
                verifiedHealthy = false
                if (state is RootHealthState.RootDenied || state is RootHealthState.MountNamespaceMismatch) {
                    unbindInternal()
                }
            }
            state
        }
    }

    fun streamWalk(
        roots: List<String>,
        excludePrefixes: List<String> = emptyList()
    ): Flow<FileRecord> = flow {
        val service = ensureBoundService()
        val scanId = scanIdGenerator.getAndIncrement()
        val pipe = ParcelFileDescriptor.createPipe()
        val readFd = pipe[0]
        val writeFd = pipe[1]

        val cancelSent = AtomicBoolean(false)
        val scanFinished = AtomicBoolean(false)

        try {
            try {
                service.streamWalk(
                    scanId,
                    roots.toTypedArray(),
                    excludePrefixes.toTypedArray(),
                    writeFd
                )
            } catch (e: DeadObjectException) {
                Log.w(TAG, "CleanerRootService died starting streamWalk scanId=$scanId", e)
                unbind()
                throw IOException("RootService terminated before streaming started", e)
            } catch (e: RemoteException) {
                Log.w(TAG, "RemoteException starting streamWalk scanId=$scanId", e)
                unbind()
                throw IOException("Binder call streamWalk failed", e)
            } finally {
                // Close app's local writeFd copy immediately so EOF propagates when uid=0 finishes.
                closeQuietly(writeFd, "writeFd", scanId)
            }

            coroutineScope {
                val cancelWatcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        if (!scanFinished.get()) {
                            // Close readFd first to immediately unblock DataInputStream.read().
                            closeQuietly(readFd, "readFd", scanId)
                            if (cancelSent.compareAndSet(false, true)) {
                                try {
                                    service.cancelScan(scanId)
                                } catch (re: RemoteException) {
                                    Log.w(TAG, "cancelScan($scanId) failed during cancellation", re)
                                }
                            }
                        }
                    }
                }
                try {
                    DataInputStream(
                        BufferedInputStream(
                            ParcelFileDescriptor.AutoCloseInputStream(readFd),
                            PIPE_BUFFER_BYTES
                        )
                    ).use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val record = BinaryWireCodec.readRecord(input) ?: break
                            emit(record)
                        }
                    }
                    scanFinished.set(true)
                } catch (e: IOException) {
                    // If cancellation closed readFd to unblock read(), propagate CancellationException.
                    currentCoroutineContext().ensureActive()
                    scanFinished.set(true)
                    throw e
                } finally {
                    cancelWatcher.cancel()
                }
            }
        } catch (e: CancellationException) {
            if (cancelSent.compareAndSet(false, true)) {
                try {
                    service.cancelScan(scanId)
                } catch (re: RemoteException) {
                    Log.w(TAG, "cancelScan($scanId) failed during cancellation", re)
                }
            }
            throw e
        } finally {
            closeQuietly(readFd, "readFd", scanId)
        }
    }.flowOn(Dispatchers.IO)

    suspend fun unbind() {
        bindMutex.withLock {
            unbindInternal()
        }
    }

    private suspend fun ensureBoundService(): IRootCleanerService = bindMutex.withLock {
        val existing = activeService
        if (existing != null && verifiedHealthy) {
            try {
                if (existing.ping()) {
                    return@withLock existing
                }
            } catch (e: DeadObjectException) {
                Log.w(TAG, "Cached RootService binder died; rebinding for streamWalk", e)
            } catch (e: RemoteException) {
                Log.w(TAG, "Cached RootService ping failed; rebinding for streamWalk", e)
            }
            unbindInternal()
        } else if (existing != null) {
            unbindInternal()
        }

        if (Shell.getCachedShell()?.isRoot == false) {
            evictCachedShell()
        }
        val defaultShell = Shell.getShell()
        if (!defaultShell.isRoot) {
            unbindInternal()
            throw IOException("Root shell unavailable for streamWalk")
        }

        val shellSuVersion = Shell.cmd("su -v")
            .exec()
            .out
            .joinToString(" ")
            .trim()

        val bindOutcome = bindAndQueryEnvironment()
        val healthState = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = shellSuVersion,
            bindOutcome = bindOutcome
        )
        if (healthState !is RootHealthState.Healthy) {
            unbindInternal()
            throw IOException("CleanerRootService failed health verification for streamWalk: $healthState")
        }

        val service = activeService
        if (service == null) {
            verifiedHealthy = false
            throw IOException("CleanerRootService disconnected immediately after health verification")
        }
        verifiedHealthy = true
        service
    }

    private fun closeQuietly(pfd: ParcelFileDescriptor, label: String, scanId: Int) {
        try {
            pfd.close()
        } catch (e: IOException) {
            Log.d(TAG, "Closing $label for scanId=$scanId returned: ${e.message}")
        }
    }

    private fun probeMountMasterFallback(): RootHealthState {
        var fallbackShell: Shell? = null
        return try {
            fallbackShell = Shell.Builder.create()
                .setTimeout(FALLBACK_SHELL_TIMEOUT_SEC)
                .build()
            if (!fallbackShell.isRoot) {
                RootHealthClassifier.classify(
                    shellIsRoot = false,
                    mountMasterUsed = false,
                    mountMasterFallbackUsed = false,
                    shellSuVersion = "",
                    bindOutcome = RootBindOutcome.NotAttempted
                )
            } else {
                val fallbackSuVersion = fallbackShell.newJob()
                    .add("su -v")
                    .exec()
                    .out
                    .joinToString(" ")
                    .trim()
                RootHealthClassifier.classify(
                    shellIsRoot = true,
                    mountMasterUsed = false,
                    mountMasterFallbackUsed = true,
                    shellSuVersion = fallbackSuVersion,
                    bindOutcome = RootBindOutcome.NotAttempted
                )
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Fallback non-mount-master shell probe failed", e)
            RootHealthClassifier.classify(
                shellIsRoot = false,
                mountMasterUsed = false,
                mountMasterFallbackUsed = false,
                shellSuVersion = "",
                bindOutcome = RootBindOutcome.NotAttempted
            )
        } finally {
            try {
                fallbackShell?.close()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to close fallback root shell", e)
            }
        }
    }

    private suspend fun bindAndQueryEnvironment(): RootBindOutcome {
        val existing = activeService
        if (existing != null) {
            try {
                if (existing.ping()) {
                    return queryEnvironment(existing)
                }
            } catch (e: DeadObjectException) {
                Log.w(TAG, "Cached RootService binder died; clearing and rebinding", e)
            } catch (e: RemoteException) {
                Log.w(TAG, "Cached RootService ping failed; clearing and rebinding", e)
            }
            unbindInternal()
        }

        val boundService = when (val result = bindServiceWithTimeout()) {
            is BindAttempt.Success -> result.service
            is BindAttempt.Timeout -> return RootBindOutcome.Timeout(result.timeoutMs)
            is BindAttempt.Failed -> return RootBindOutcome.Crashed(result.detail)
        }

        return queryEnvironment(boundService)
    }

    private suspend fun queryEnvironment(service: IRootCleanerService): RootBindOutcome {
        return try {
            if (!service.ping()) {
                unbindInternal()
                return RootBindOutcome.Crashed("RootService ping() returned false.")
            }
            val env = service.environmentInfo
            if (env == null) {
                unbindInternal()
                return RootBindOutcome.Crashed("RootService getEnvironmentInfo() returned null.")
            }
            RootBindOutcome.Bound(env.toSnapshot())
        } catch (e: DeadObjectException) {
            Log.w(TAG, "CleanerRootService died during IPC", e)
            unbindInternal()
            RootBindOutcome.Crashed("DeadObjectException: ${e.message ?: "RootService process terminated"}")
        } catch (e: RemoteException) {
            Log.w(TAG, "CleanerRootService RemoteException during IPC", e)
            unbindInternal()
            RootBindOutcome.Crashed("RemoteException: ${e.message ?: "Binder transaction failed"}")
        }
    }

    private suspend fun bindServiceWithTimeout(): BindAttempt {
        var pendingConnection: ServiceConnection? = null
        val settled = AtomicBoolean(false)
        val disconnected = AtomicBoolean(false)
        return try {
            val bound = withTimeout(BIND_TIMEOUT_MS) {
                suspendCancellableCoroutine<BoundConnection?> { cont ->
                    val conn = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                            if (!cont.isActive || !settled.compareAndSet(false, true)) {
                                Log.w(TAG, "Ignoring late onServiceConnected after timeout/cancellation: $name")
                                unbindConnectionNonSuspend(this)
                                return
                            }
                            val stub = IRootCleanerService.Stub.asInterface(binder)
                            if (stub == null) {
                                unbindConnectionNonSuspend(this)
                                cont.resume(null)
                                return
                            }
                            val connection = this
                            cont.resume(BoundConnection(stub, connection)) { _, _, _ ->
                                unbindConnectionNonSuspend(connection)
                            }
                        }

                        override fun onServiceDisconnected(name: ComponentName) {
                            Log.w(TAG, "CleanerRootService disconnected: $name")
                            disconnected.set(true)
                            if (activeConnection === this) {
                                activeService = null
                                activeConnection = null
                                verifiedHealthy = false
                            }
                            if (cont.isActive && settled.compareAndSet(false, true)) {
                                cont.resume(null)
                            }
                        }

                        override fun onBindingDied(name: ComponentName) {
                            Log.w(TAG, "CleanerRootService binding died: $name")
                            disconnected.set(true)
                            if (activeConnection === this) {
                                activeService = null
                                activeConnection = null
                                verifiedHealthy = false
                            }
                            if (cont.isActive && settled.compareAndSet(false, true)) {
                                cont.resume(null)
                            }
                        }
                    }
                    pendingConnection = conn

                    cont.invokeOnCancellation {
                        if (settled.compareAndSet(false, true)) {
                            unbindConnectionNonSuspend(conn)
                        }
                    }

                    val intent = Intent(appContext, CleanerRootService::class.java)
                    appContext.mainExecutor.execute {
                        if (!cont.isActive || settled.get()) {
                            return@execute
                        }
                        try {
                            RootService.bind(intent, conn)
                        } catch (e: RuntimeException) {
                            Log.e(TAG, "RootService.bind threw exception", e)
                            if (cont.isActive && settled.compareAndSet(false, true)) {
                                cont.resume(null)
                            }
                        }
                    }
                }
            }
            if (bound != null) {
                if (disconnected.get()) {
                    unbindConnection(bound.connection)
                    return BindAttempt.Failed("CleanerRootService disconnected before completing bind.")
                }
                activeService = bound.service
                activeConnection = bound.connection
                verifiedHealthy = false
                if (disconnected.get()) {
                    unbindInternal()
                    return BindAttempt.Failed("CleanerRootService disconnected immediately after bind.")
                }
                BindAttempt.Success(bound.service)
            } else {
                pendingConnection?.let { unbindConnection(it) }
                BindAttempt.Failed("CleanerRootService disconnected before completing bind.")
            }
        } catch (_: TimeoutCancellationException) {
            Log.w(TAG, "CleanerRootService bind timed out after ${BIND_TIMEOUT_MS}ms; unbinding")
            settled.set(true)
            pendingConnection?.let { unbindConnection(it) }
            BindAttempt.Timeout(BIND_TIMEOUT_MS)
        }
    }

    private suspend fun unbindInternal() {
        val conn = activeConnection
        activeService = null
        activeConnection = null
        verifiedHealthy = false
        try {
            if (conn != null) {
                unbindConnection(conn)
            }
        } finally {
            evictCachedShell()
        }
    }

    private fun evictCachedShell() {
        val cached = Shell.getCachedShell() ?: return
        try {
            cached.close()
        } catch (e: IOException) {
            Log.w(TAG, "Failed to close cached libsu shell", e)
        }
    }

    private suspend fun unbindConnection(conn: ServiceConnection) {
        withContext(NonCancellable + Dispatchers.Main.immediate) {
            try {
                RootService.unbind(conn)
            } catch (e: IllegalArgumentException) {
                Log.d(TAG, "RootService.unbind ignored already-unbound connection", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "RootService.unbind failed", e)
            }
        }
    }

    private fun unbindConnectionNonSuspend(conn: ServiceConnection) {
        appContext.mainExecutor.execute {
            try {
                RootService.unbind(conn)
            } catch (e: IllegalArgumentException) {
                Log.d(TAG, "RootService.unbind ignored already-unbound connection", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "RootService.unbind failed", e)
            }
        }
    }

    private fun RootEnvInfo.toSnapshot(): RootEnvSnapshot = RootEnvSnapshot(
        uid = uid,
        pid = pid,
        mountNsId = mountNsId,
        initMountNsId = initMountNsId,
        canReadDataMedia = canReadDataMedia,
        canReadDataData = canReadDataData,
        suVersion = suVersion,
        isKsu = isKsu,
        isMagisk = isMagisk,
        isApatch = isApatch
    )

    private data class BoundConnection(
        val service: IRootCleanerService,
        val connection: ServiceConnection
    )

    private sealed interface BindAttempt {
        data class Success(val service: IRootCleanerService) : BindAttempt
        data class Timeout(val timeoutMs: Long) : BindAttempt
        data class Failed(val detail: String) : BindAttempt
    }

    companion object {
        private const val TAG = "RootBridgeClient"
        const val BIND_TIMEOUT_MS = 6_000L
        private const val FALLBACK_SHELL_TIMEOUT_SEC = 10L
        private const val PIPE_BUFFER_BYTES = 65_536
    }
}
