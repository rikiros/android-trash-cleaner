package com.cleaner.domain.model

enum class RootManagerType(val displayName: String) {
    KERNEL_SU("KernelSU"),
    MAGISK("Magisk"),
    APATCH("APatch"),
    UNKNOWN("Generic Root")
}

sealed interface RootHealthState {
    data object Checking : RootHealthState

    /**
     * Invariant: only constructed by [com.cleaner.domain.RootHealthClassifier] when
     * `uid == 0`, `FLAG_MOUNT_MASTER` is active, the service mount namespace matches
     * PID 1, `/data/media/0` and `/data/data` are readable, and `CleanerRootService`
     * is actively bound.
     */
    data class Healthy(
        val manager: RootManagerType,
        val suVersion: String,
        val uid: Int,
        val pid: Int
    ) : RootHealthState

    data class RootDenied(
        val reason: String,
        val remediationSteps: List<String>
    ) : RootHealthState

    data class MountNamespaceMismatch(
        val manager: RootManagerType,
        val selfNs: String,
        val initNs: String,
        val canReadDataMedia: Boolean,
        val canReadDataData: Boolean,
        val mountMasterFallbackUsed: Boolean,
        val remediationSteps: List<String>
    ) : RootHealthState

    data class BindTimeout(
        val timeoutMs: Long,
        val remediationSteps: List<String>
    ) : RootHealthState

    data class ServiceCrashed(
        val detail: String,
        val remediationSteps: List<String>
    ) : RootHealthState
}
