package com.cleaner.domain.model

enum class RootManagerType(val displayName: String) {
    KERNEL_SU("KernelSU"),
    MAGISK("Magisk"),
    APATCH("APatch"),
    UNKNOWN("Generic Root")
}

sealed interface RootHealthState {
    data object Checking : RootHealthState

    data class Healthy(
        val manager: RootManagerType,
        val suVersion: String,
        val uid: Int,
        val pid: Int,
        val mountNsMatched: Boolean,
        val mountMasterActive: Boolean,
        val serviceBound: Boolean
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
