package com.cleaner.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import com.cleaner.domain.RootBindOutcome
import com.cleaner.domain.RootEnvSnapshot
import com.cleaner.domain.RootHealthClassifier
import com.cleaner.domain.model.RootHealthState
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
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
    private var activeService: IRootCleanerService? = null
    private var activeConnection: ServiceConnection? = null

    suspend fun checkRootHealth(): RootHealthState = withContext(Dispatchers.IO) {
        bindMutex.withLock {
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
            RootHealthClassifier.classify(
                shellIsRoot = true,
                mountMasterUsed = true,
                mountMasterFallbackUsed = false,
                shellSuVersion = shellSuVersion,
                bindOutcome = bindOutcome
            )
        }
    }

    suspend fun unbind() {
        bindMutex.withLock {
            unbindInternal()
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
        return try {
            val service = withTimeout(BIND_TIMEOUT_MS) {
                suspendCancellableCoroutine<IRootCleanerService?> { cont ->
                    val conn = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                            val stub = IRootCleanerService.Stub.asInterface(binder)
                            activeService = stub
                            activeConnection = this
                            if (cont.isActive) {
                                cont.resume(stub)
                            }
                        }

                        override fun onServiceDisconnected(name: ComponentName) {
                            Log.w(TAG, "CleanerRootService disconnected: $name")
                            if (activeConnection === this) {
                                activeService = null
                                activeConnection = null
                            }
                            if (cont.isActive) {
                                cont.resume(null)
                            }
                        }

                        override fun onBindingDied(name: ComponentName) {
                            Log.w(TAG, "CleanerRootService binding died: $name")
                            if (activeConnection === this) {
                                activeService = null
                                activeConnection = null
                            }
                            if (cont.isActive) {
                                cont.resume(null)
                            }
                        }
                    }
                    pendingConnection = conn

                    cont.invokeOnCancellation {
                        unbindConnectionNonSuspend(conn)
                    }

                    val intent = Intent(appContext, CleanerRootService::class.java)
                    appContext.mainExecutor.execute {
                        if (!cont.isActive) {
                            return@execute
                        }
                        try {
                            RootService.bind(intent, conn)
                        } catch (e: RuntimeException) {
                            Log.e(TAG, "RootService.bind threw exception", e)
                            if (cont.isActive) {
                                cont.resume(null)
                            }
                        }
                    }
                }
            }
            if (service != null) {
                BindAttempt.Success(service)
            } else {
                pendingConnection?.let { unbindConnection(it) }
                activeService = null
                activeConnection = null
                BindAttempt.Failed("CleanerRootService disconnected before completing bind.")
            }
        } catch (_: TimeoutCancellationException) {
            Log.w(TAG, "CleanerRootService bind timed out after ${BIND_TIMEOUT_MS}ms; unbinding")
            pendingConnection?.let { unbindConnection(it) }
            activeService = null
            activeConnection = null
            BindAttempt.Timeout(BIND_TIMEOUT_MS)
        }
    }

    private suspend fun unbindInternal() {
        val conn = activeConnection
        activeService = null
        activeConnection = null
        if (conn != null) {
            unbindConnection(conn)
        }
    }

    private suspend fun unbindConnection(conn: ServiceConnection) {
        withContext(Dispatchers.Main.immediate) {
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

    private sealed interface BindAttempt {
        data class Success(val service: IRootCleanerService) : BindAttempt
        data class Timeout(val timeoutMs: Long) : BindAttempt
        data class Failed(val detail: String) : BindAttempt
    }

    companion object {
        private const val TAG = "RootBridgeClient"
        const val BIND_TIMEOUT_MS = 6_000L
        private const val FALLBACK_SHELL_TIMEOUT_SEC = 10L
    }
}
