package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MobileMemoryPolicyTest {
    @Test
    fun ordinaryAndroidUsesItsFullSelectedAllowance() {
        assertEquals(64L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount("android"))
        assertEquals(64L, MainApplication.processMemoryLimitMib("android"))
    }

    @Test
    fun iosAuditMatchesTheExtensionAdmissionAndSoftLimit() {
        val profile = MainApplication.IOS_MEMORY_AUDIT_PROFILE
        assertEquals("ios-memory-audit-v2", profile)
        assertEquals(32L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(profile))
        assertEquals(32L, MainApplication.processMemoryLimitMib(profile))
    }

    @Test
    fun androidEffectiveLimitRetainsTheMemoryClassClamp() {
        // Cover the exact integer crossover, the unchanged fallback, and
        // larger classes without assuming any physical device's memoryClass.
        val cases = listOf(
            null to 24L,
            0 to 24L,
            -1 to 24L,
            32 to 24L,
            48 to 36L,
            64 to 48L,
            85 to 63L,
            86 to 64L,
            128 to 64L,
            256 to 64L,
            512 to 64L,
            Int.MAX_VALUE to 64L,
        )
        for ((memoryClass, expected) in cases) {
            assertEquals(
                "Android memoryClass=$memoryClass",
                expected,
                MainApplication.effectiveProcessMemoryLimitMib("android", memoryClass),
            )
            assertEquals(
                "DeviceLocal must use the same effective allowance for memoryClass=$memoryClass",
                expected * 1024 * 1024,
                DeviceManager.effectiveDeviceMemoryTargetByteCount("android", expected),
            )
        }
        assertEquals(64L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount("android"))
    }

    @Test
    fun iosAuditEffectiveLimitRemainsIndependentOfAndroidCap() {
        val profile = MainApplication.IOS_MEMORY_AUDIT_PROFILE
        for ((memoryClass, expected) in listOf(null to 24L, 32 to 24L, 42 to 31L, 43 to 32L, 64 to 32L, 256 to 32L)) {
            assertEquals(
                "iOS audit memoryClass=$memoryClass",
                expected,
                MainApplication.effectiveProcessMemoryLimitMib(profile, memoryClass),
            )
            assertEquals(expected * 1024 * 1024, DeviceManager.effectiveDeviceMemoryTargetByteCount(profile, expected))
        }
        assertEquals(32L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(profile))
    }

    @Test
    fun legacyAuditProfileRetainsItsOwnMeaning() {
        val profile = MainApplication.LEGACY_IOS_MEMORY_AUDIT_PROFILE
        assertEquals("ios-memory-audit-v1", profile)
        assertEquals(20L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(profile))
        assertEquals(32L, MainApplication.processMemoryLimitMib(profile))
        assertEquals(20L * 1024 * 1024, DeviceManager.effectiveDeviceMemoryTargetByteCount(profile, 32))
    }

    @Test
    fun ios24AuditLowersOnlyAdmissionBelowTheSoftLimit() {
        val profile = MainApplication.IOS24_MEMORY_AUDIT_PROFILE
        assertEquals("ios-memory-audit-v3", profile)
        assertEquals(24L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(profile))
        assertEquals(32L, MainApplication.processMemoryLimitMib(profile))
        // The memory class clamp still bounds both inputs; 24 binds from 32 MiB up.
        for ((memoryClass, limit, target) in listOf(
            Triple(null, 24L, 24L),
            Triple(31, 23L, 23L),
            Triple(32, 24L, 24L),
            Triple(38, 28L, 24L),
            Triple(43, 32L, 24L),
            Triple(256, 32L, 24L),
        )) {
            assertEquals("iOS28 memoryClass=$memoryClass", limit, MainApplication.effectiveProcessMemoryLimitMib(profile, memoryClass))
            assertEquals(target * 1024 * 1024, DeviceManager.effectiveDeviceMemoryTargetByteCount(profile, limit))
        }
        // The earlier versioned profiles keep their own values.
        assertEquals(32L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(MainApplication.IOS_MEMORY_AUDIT_PROFILE))
        assertEquals(20L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(MainApplication.LEGACY_IOS_MEMORY_AUDIT_PROFILE))
    }

    @Test
    fun iosPolicyAuditIs28Over32WithTheIosMemoryPolicy() {
        val profile = MainApplication.IOS_POLICY_MEMORY_AUDIT_PROFILE
        assertEquals("ios-memory-audit-v4", profile)
        // the iOS candidate's 28 MiB admission inside the 32 MiB soft limit
        assertEquals(28L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(profile))
        assertEquals(32L, MainApplication.processMemoryLimitMib(profile))
        // The memory class clamp still bounds both inputs; 28 binds from 38 MiB up.
        for ((memoryClass, limit, target) in listOf(
            Triple(null, 24L, 24L),
            Triple(31, 23L, 23L),
            Triple(32, 24L, 24L),
            Triple(38, 28L, 28L),
            Triple(43, 32L, 28L),
            Triple(256, 32L, 28L),
        )) {
            assertEquals("v4 memoryClass=$memoryClass", limit, MainApplication.effectiveProcessMemoryLimitMib(profile, memoryClass))
            assertEquals(target * 1024 * 1024, DeviceManager.effectiveDeviceMemoryTargetByteCount(profile, limit))
        }
        // only v4 and v5 run the iOS memory policy; the earlier versions keep their values
        assertTrue(MainApplication.iosMemoryPolicyProfile(profile))
        assertFalse(MainApplication.minimumStackStartProfile(profile))
        for (other in listOf(
            "android",
            MainApplication.IOS_MEMORY_AUDIT_PROFILE,
            MainApplication.LEGACY_IOS_MEMORY_AUDIT_PROFILE,
            MainApplication.IOS24_MEMORY_AUDIT_PROFILE,
        )) {
            assertFalse(other, MainApplication.iosMemoryPolicyProfile(other))
        }
        assertEquals(32L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(MainApplication.IOS_MEMORY_AUDIT_PROFILE))
        assertEquals(24L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(MainApplication.IOS24_MEMORY_AUDIT_PROFILE))
        assertEquals(20L * 1024 * 1024, DeviceManager.deviceMemoryTargetByteCount(MainApplication.LEGACY_IOS_MEMORY_AUDIT_PROFILE))
    }

    @Test
    fun iosPolicyMinstackAuditIsV4WithMinimumGoroutineStacks() {
        val profile = MainApplication.IOS_POLICY_MINSTACK_MEMORY_AUDIT_PROFILE
        assertEquals("ios-memory-audit-v5", profile)
        // v4's 28 MiB admission, 32 MiB soft limit and policy, under the same clamp
        val v4 = MainApplication.IOS_POLICY_MEMORY_AUDIT_PROFILE
        assertEquals(DeviceManager.deviceMemoryTargetByteCount(v4), DeviceManager.deviceMemoryTargetByteCount(profile))
        assertEquals(MainApplication.processMemoryLimitMib(v4), MainApplication.processMemoryLimitMib(profile))
        for (memoryClass in listOf(null, 31, 38, 43, 256)) {
            assertEquals(
                "memoryClass=$memoryClass",
                MainApplication.effectiveProcessMemoryLimitMib(v4, memoryClass),
                MainApplication.effectiveProcessMemoryLimitMib(profile, memoryClass),
            )
        }
        assertTrue(MainApplication.iosMemoryPolicyProfile(profile))
        // only v5 links the minimum goroutine stack start
        assertTrue(MainApplication.minimumStackStartProfile(profile))
        for (other in listOf(
            "android",
            MainApplication.IOS_MEMORY_AUDIT_PROFILE,
            MainApplication.LEGACY_IOS_MEMORY_AUDIT_PROFILE,
            MainApplication.IOS24_MEMORY_AUDIT_PROFILE,
            MainApplication.IOS_POLICY_MEMORY_AUDIT_PROFILE,
        )) {
            assertFalse(other, MainApplication.minimumStackStartProfile(other))
        }
    }

    @Test
    fun selectedBuildProfileRunsTheIosMemoryPolicyOnlyAsV4OrV5() {
        val profile = MainApplication.MEMORY_PROFILE_NAME
        assertEquals(
            BuildConfig.DEBUG && profile in setOf(
                MainApplication.IOS_POLICY_MEMORY_AUDIT_PROFILE,
                MainApplication.IOS_POLICY_MINSTACK_MEMORY_AUDIT_PROFILE,
            ),
            MainApplication.IOS_MEMORY_POLICY,
        )
        assertEquals(
            BuildConfig.DEBUG && profile == MainApplication.IOS_POLICY_MINSTACK_MEMORY_AUDIT_PROFILE,
            MainApplication.MINIMUM_STACK_START,
        )
    }

    @Test
    fun selectedBuildProfileControlsBothMemoryInputs() {
        val profile = MainApplication.MEMORY_PROFILE_NAME
        assertEquals(
            DeviceManager.effectiveDeviceMemoryTargetByteCount(profile, MainApplication.SDK_EFFECTIVE_PROCESS_MEMORY_LIMIT_MIB),
            DeviceManager.DEVICE_MEMORY_TARGET_BYTE_COUNT,
        )
        assertEquals(MainApplication.processMemoryLimitMib(profile), MainApplication.SDK_PROCESS_MEMORY_LIMIT_MIB)
    }

    @Test
    fun deviceTargetNeverExceedsTheAppliedProcessAllowance() {
        assertTrue(
            DeviceManager.DEVICE_MEMORY_TARGET_BYTE_COUNT <=
                MainApplication.SDK_EFFECTIVE_PROCESS_MEMORY_LIMIT_MIB * 1024 * 1024,
        )
    }
}
