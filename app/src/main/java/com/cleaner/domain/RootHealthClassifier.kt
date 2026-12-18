package com.cleaner.domain

import com.cleaner.domain.model.RootHealthState
import com.cleaner.domain.model.RootManagerType

data class RootEnvSnapshot(
    val uid: Int,
    val pid: Int,
    val mountNsId: String,
    val initMountNsId: String,
    val canReadDataMedia: Boolean,
    val canReadDataData: Boolean,
    val suVersion: String,
    val isKsu: Boolean,
    val isMagisk: Boolean,
    val isApatch: Boolean
)

sealed interface RootBindOutcome {
    data class Bound(val env: RootEnvSnapshot) : RootBindOutcome
    data class Timeout(val timeoutMs: Long) : RootBindOutcome
    data class Crashed(val detail: String) : RootBindOutcome
    data object NotAttempted : RootBindOutcome
}

object RootHealthClassifier {

    fun detectManager(
        suVersion: String,
        isKsu: Boolean = false,
        isMagisk: Boolean = false,
        isApatch: Boolean = false
    ): RootManagerType {
        val normalized = suVersion.trim()
        return when {
            normalized.contains("kernelsu", ignoreCase = true) ||
                normalized.contains("ksu", ignoreCase = true) -> RootManagerType.KERNEL_SU
            normalized.contains("apatch", ignoreCase = true) -> RootManagerType.APATCH
            normalized.contains("magisksu", ignoreCase = true) ||
                normalized.contains("magisk", ignoreCase = true) -> RootManagerType.MAGISK
            isKsu -> RootManagerType.KERNEL_SU
            isApatch -> RootManagerType.APATCH
            isMagisk -> RootManagerType.MAGISK
            else -> RootManagerType.UNKNOWN
        }
    }

    fun classify(
        shellIsRoot: Boolean,
        mountMasterUsed: Boolean,
        mountMasterFallbackUsed: Boolean,
        shellSuVersion: String,
        bindOutcome: RootBindOutcome
    ): RootHealthState {
        if (!shellIsRoot && !mountMasterFallbackUsed) {
            return RootHealthState.RootDenied(
                reason = "Superuser access was denied or no root manager responded.",
                remediationSteps = rootDeniedSteps()
            )
        }

        if (mountMasterFallbackUsed) {
            val fallbackManager = detectManager(suVersion = shellSuVersion)
            return RootHealthState.MountNamespaceMismatch(
                manager = fallbackManager,
                selfNs = "",
                initNs = "",
                canReadDataMedia = false,
                canReadDataData = false,
                mountMasterFallbackUsed = true,
                remediationSteps = mountNamespaceSteps(fallbackManager, mountMasterRejected = true)
            )
        }

        return when (bindOutcome) {
            is RootBindOutcome.Timeout -> RootHealthState.BindTimeout(
                timeoutMs = bindOutcome.timeoutMs,
                remediationSteps = bindTimeoutSteps()
            )

            is RootBindOutcome.Crashed -> RootHealthState.ServiceCrashed(
                detail = bindOutcome.detail.ifBlank { "RootService disconnected unexpectedly." },
                remediationSteps = serviceCrashedSteps()
            )

            RootBindOutcome.NotAttempted -> RootHealthState.ServiceCrashed(
                detail = "RootService binding was not attempted after root shell check.",
                remediationSteps = serviceCrashedSteps()
            )

            is RootBindOutcome.Bound -> classifyBoundEnvironment(
                mountMasterUsed = mountMasterUsed,
                shellSuVersion = shellSuVersion,
                env = bindOutcome.env
            )
        }
    }

    private fun classifyBoundEnvironment(
        mountMasterUsed: Boolean,
        shellSuVersion: String,
        env: RootEnvSnapshot
    ): RootHealthState {
        val effectiveSuVersion = env.suVersion.ifBlank { shellSuVersion }.trim()
        val manager = detectManager(
            suVersion = effectiveSuVersion,
            isKsu = env.isKsu,
            isMagisk = env.isMagisk,
            isApatch = env.isApatch
        )

        if (env.uid != 0) {
            return RootHealthState.RootDenied(
                reason = "RootService bound with uid=${env.uid} instead of uid=0.",
                remediationSteps = rootDeniedSteps()
            )
        }

        val mountNsMatched = env.mountNsId.isNotBlank() &&
            env.initMountNsId.isNotBlank() &&
            env.mountNsId == env.initMountNsId

        if (!mountMasterUsed || !mountNsMatched || !env.canReadDataMedia || !env.canReadDataData) {
            return RootHealthState.MountNamespaceMismatch(
                manager = manager,
                selfNs = env.mountNsId,
                initNs = env.initMountNsId,
                canReadDataMedia = env.canReadDataMedia,
                canReadDataData = env.canReadDataData,
                mountMasterFallbackUsed = !mountMasterUsed,
                remediationSteps = mountNamespaceSteps(
                    manager = manager,
                    mountMasterRejected = !mountMasterUsed,
                    unreadableRoots = mountNsMatched && (!env.canReadDataMedia || !env.canReadDataData)
                )
            )
        }

        return RootHealthState.Healthy(
            manager = manager,
            suVersion = effectiveSuVersion.ifBlank { manager.displayName },
            uid = env.uid,
            pid = env.pid,
            mountNsMatched = true,
            mountMasterActive = true,
            serviceBound = true
        )
    }

    private fun rootDeniedSteps(): List<String> = listOf(
        "KernelSU: Open KernelSU Manager -> Superuser -> enable root access for Android Trash Cleaner.",
        "Magisk: Open Magisk -> Superuser -> grant root access to Android Trash Cleaner.",
        "APatch: Open APatch -> Superuser -> enable Superuser permission for Android Trash Cleaner.",
        "Return here and tap Retry Root Bind."
    )

    private fun mountNamespaceSteps(
        manager: RootManagerType,
        mountMasterRejected: Boolean,
        unreadableRoots: Boolean = false
    ): List<String> {
        val steps = mutableListOf<String>()
        if (mountMasterRejected) {
            steps += "Root was granted, but FLAG_MOUNT_MASTER (--mount-master) was rejected by ${manager.displayName}."
        } else if (unreadableRoots) {
            steps += "Mount namespace matched PID 1, but /data/media/0 or /data/data is still unreadable (possible SELinux or profile restriction)."
        } else {
            steps += "RootService mount namespace differs from PID 1 global mount namespace."
        }

        when (manager) {
            RootManagerType.KERNEL_SU -> {
                steps += "Open KernelSU Manager -> Superuser -> Android Trash Cleaner -> App Profile."
                steps += "Use the Default root profile (uid=0, gid=0) with global mount namespace and disable Umount modules."
            }
            RootManagerType.MAGISK -> {
                steps += "Open Magisk -> Settings -> Mount Namespace Mode -> set to Global Namespace."
                steps += "Ensure Android Trash Cleaner is NOT on the DenyList."
            }
            RootManagerType.APATCH -> {
                steps += "Open APatch -> Superuser -> Android Trash Cleaner -> ensure global mount namespace and default root profile."
            }
            RootManagerType.UNKNOWN -> {
                steps += "Enable Global Mount Namespace (--mount-master) for Android Trash Cleaner in your root manager."
                steps += "Verify the app is not restricted by DenyList or umount rules."
            }
        }
        steps += "Return here and tap Retry Root Bind."
        return steps
    }

    private fun bindTimeoutSteps(): List<String> = listOf(
        "Root shell responded, but the uid=0 RootService did not finish binding in time.",
        "Check whether your root manager is showing a pending superuser prompt or battery-restricting the root daemon.",
        "Tap Retry Root Bind to clear the pending bind and reconnect."
    )

    private fun serviceCrashedSteps(): List<String> = listOf(
        "The uid=0 RootService process disconnected or crashed during IPC.",
        "Verify SELinux/root profile rules allow app_process Binder IPC in your root manager.",
        "Tap Retry Root Bind to restart CleanerRootService."
    )
}
