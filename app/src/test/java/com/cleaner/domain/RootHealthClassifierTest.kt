package com.cleaner.domain

import com.cleaner.domain.model.RootHealthState
import com.cleaner.domain.model.RootManagerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootHealthClassifierTest {

    @Test
    fun classifiesHealthyKernelSu() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "KernelSU 1.0.2",
            bindOutcome = RootBindOutcome.Bound(
                RootEnvSnapshot(
                    uid = 0,
                    pid = 4242,
                    mountNsId = "mnt:[4026531840]",
                    initMountNsId = "mnt:[4026531840]",
                    canReadDataMedia = true,
                    canReadDataData = true,
                    suVersion = "KernelSU 1.0.2",
                    isKsu = true,
                    isMagisk = false,
                    isApatch = false
                )
            )
        )

        assertTrue(state is RootHealthState.Healthy)
        val healthy = state as RootHealthState.Healthy
        assertEquals(RootManagerType.KERNEL_SU, healthy.manager)
        assertEquals("KernelSU 1.0.2", healthy.suVersion)
        assertEquals(0, healthy.uid)
        assertEquals(4242, healthy.pid)
    }

    @Test
    fun classifiesHealthyMagisk() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "28.0:MAGISKSU",
            bindOutcome = RootBindOutcome.Bound(
                RootEnvSnapshot(
                    uid = 0,
                    pid = 5151,
                    mountNsId = "mnt:[4026531840]",
                    initMountNsId = "mnt:[4026531840]",
                    canReadDataMedia = true,
                    canReadDataData = true,
                    suVersion = "",
                    isKsu = false,
                    isMagisk = true,
                    isApatch = false
                )
            )
        )

        assertTrue(state is RootHealthState.Healthy)
        val healthy = state as RootHealthState.Healthy
        assertEquals(RootManagerType.MAGISK, healthy.manager)
        assertEquals("28.0:MAGISKSU", healthy.suVersion)
    }

    @Test
    fun classifiesHealthyApatch() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "APatch 10960",
            bindOutcome = RootBindOutcome.Bound(
                RootEnvSnapshot(
                    uid = 0,
                    pid = 6161,
                    mountNsId = "mnt:[4026531840]",
                    initMountNsId = "mnt:[4026531840]",
                    canReadDataMedia = true,
                    canReadDataData = true,
                    suVersion = "APatch 10960",
                    isKsu = false,
                    isMagisk = false,
                    isApatch = true
                )
            )
        )

        assertTrue(state is RootHealthState.Healthy)
        val healthy = state as RootHealthState.Healthy
        assertEquals(RootManagerType.APATCH, healthy.manager)
    }

    @Test
    fun classifiesRootDeniedWhenDefaultAndFallbackFail() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = false,
            mountMasterUsed = false,
            mountMasterFallbackUsed = false,
            shellSuVersion = "",
            bindOutcome = RootBindOutcome.NotAttempted
        )

        assertTrue(state is RootHealthState.RootDenied)
        val denied = state as RootHealthState.RootDenied
        assertTrue(denied.remediationSteps.any { it.contains("KernelSU") })
        assertTrue(denied.remediationSteps.any { it.contains("Magisk") })
    }

    @Test
    fun classifiesRootDeniedWhenShellIsNotRootEvenIfFallbackFlagSet() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = false,
            mountMasterUsed = false,
            mountMasterFallbackUsed = true,
            shellSuVersion = "KernelSU 1.0.2",
            bindOutcome = RootBindOutcome.NotAttempted
        )

        assertTrue(state is RootHealthState.RootDenied)
    }

    @Test
    fun classifiesMountMasterFallbackAsMountNamespaceMismatch() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = false,
            mountMasterFallbackUsed = true,
            shellSuVersion = "KernelSU 1.0.2",
            bindOutcome = RootBindOutcome.NotAttempted
        )

        assertTrue(state is RootHealthState.MountNamespaceMismatch)
        val mismatch = state as RootHealthState.MountNamespaceMismatch
        assertEquals(RootManagerType.KERNEL_SU, mismatch.manager)
        assertTrue(mismatch.mountMasterFallbackUsed)
        assertFalse(mismatch.canReadDataMedia)
        assertFalse(mismatch.canReadDataData)
        assertTrue(mismatch.remediationSteps.any { it.contains("FLAG_MOUNT_MASTER") })
    }

    @Test
    fun classifiesDivergentMountNamespaceAsMismatch() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "28.0:MAGISKSU",
            bindOutcome = RootBindOutcome.Bound(
                RootEnvSnapshot(
                    uid = 0,
                    pid = 7070,
                    mountNsId = "mnt:[4026539999]",
                    initMountNsId = "mnt:[4026531840]",
                    canReadDataMedia = true,
                    canReadDataData = true,
                    suVersion = "28.0:MAGISKSU",
                    isKsu = false,
                    isMagisk = true,
                    isApatch = false
                )
            )
        )

        assertTrue(state is RootHealthState.MountNamespaceMismatch)
        val mismatch = state as RootHealthState.MountNamespaceMismatch
        assertEquals(RootManagerType.MAGISK, mismatch.manager)
        assertEquals("mnt:[4026539999]", mismatch.selfNs)
        assertEquals("mnt:[4026531840]", mismatch.initNs)
        assertFalse(mismatch.mountMasterFallbackUsed)
    }

    @Test
    fun refusesHealthyWhenDataMediaOrDataDataUnreadable() {
        val unreadableMedia = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "KernelSU",
            bindOutcome = RootBindOutcome.Bound(
                RootEnvSnapshot(
                    uid = 0,
                    pid = 8080,
                    mountNsId = "mnt:[4026531840]",
                    initMountNsId = "mnt:[4026531840]",
                    canReadDataMedia = false,
                    canReadDataData = true,
                    suVersion = "KernelSU",
                    isKsu = true,
                    isMagisk = false,
                    isApatch = false
                )
            )
        )

        val unreadableData = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "KernelSU",
            bindOutcome = RootBindOutcome.Bound(
                RootEnvSnapshot(
                    uid = 0,
                    pid = 8081,
                    mountNsId = "mnt:[4026531840]",
                    initMountNsId = "mnt:[4026531840]",
                    canReadDataMedia = true,
                    canReadDataData = false,
                    suVersion = "KernelSU",
                    isKsu = true,
                    isMagisk = false,
                    isApatch = false
                )
            )
        )

        assertTrue(unreadableMedia is RootHealthState.MountNamespaceMismatch)
        assertTrue(unreadableData is RootHealthState.MountNamespaceMismatch)
    }

    @Test
    fun refusesHealthyWhenUidIsNotZero() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "KernelSU",
            bindOutcome = RootBindOutcome.Bound(
                RootEnvSnapshot(
                    uid = 10234,
                    pid = 9090,
                    mountNsId = "mnt:[4026531840]",
                    initMountNsId = "mnt:[4026531840]",
                    canReadDataMedia = true,
                    canReadDataData = true,
                    suVersion = "KernelSU",
                    isKsu = true,
                    isMagisk = false,
                    isApatch = false
                )
            )
        )

        assertTrue(state is RootHealthState.RootDenied)
    }

    @Test
    fun classifiesBindTimeout() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "KernelSU",
            bindOutcome = RootBindOutcome.Timeout(6_000L)
        )

        assertTrue(state is RootHealthState.BindTimeout)
        val timeout = state as RootHealthState.BindTimeout
        assertEquals(6_000L, timeout.timeoutMs)
        assertTrue(timeout.remediationSteps.isNotEmpty())
    }

    @Test
    fun classifiesDeadObjectExceptionAsServiceCrashed() {
        val state = RootHealthClassifier.classify(
            shellIsRoot = true,
            mountMasterUsed = true,
            mountMasterFallbackUsed = false,
            shellSuVersion = "28.0:MAGISKSU",
            bindOutcome = RootBindOutcome.Crashed("DeadObjectException: RootService process terminated")
        )

        assertTrue(state is RootHealthState.ServiceCrashed)
        val crashed = state as RootHealthState.ServiceCrashed
        assertTrue(crashed.detail.contains("DeadObjectException"))
        assertTrue(crashed.remediationSteps.isNotEmpty())
    }
}
