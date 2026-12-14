package com.bringyour.network.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationPermissionReadTest {

    @Test
    fun legacyAndroidReadsTheAppWideSetting() {
        for (enabled in listOf(false, true)) {
            assertEquals(
                NotificationPermissionRead(notificationsAllowed = enabled, requiresSystemSettings = !enabled),
                readNotificationPermission(
                    runtimePermissionGranted = null,
                    appNotificationsEnabled = enabled,
                    permissionRequested = false,
                    shouldShowRationale = { error("Legacy Android has no notification permission rationale") },
                ),
            )
        }
    }

    @Test
    fun grantedRuntimePermissionReadsTheAppWideSetting() {
        for (enabled in listOf(false, true)) {
            assertEquals(
                NotificationPermissionRead(notificationsAllowed = enabled, requiresSystemSettings = !enabled),
                readNotificationPermission(
                    runtimePermissionGranted = true,
                    appNotificationsEnabled = enabled,
                    permissionRequested = true,
                    shouldShowRationale = { error("A granted permission has no rationale") },
                ),
            )
        }
    }

    @Test
    fun aFirstRuntimeRequestRemainsAvailableWhenPostingIsOff() {
        assertEquals(
            NotificationPermissionRead(notificationsAllowed = false, requiresSystemSettings = false),
            readNotificationPermission(
                runtimePermissionGranted = false,
                appNotificationsEnabled = false,
                permissionRequested = false,
                shouldShowRationale = { false },
            ),
        )
    }

    @Test
    fun aDeniedPermissionWithRationaleCanBeRequestedAgain() {
        assertEquals(
            NotificationPermissionRead(notificationsAllowed = false, requiresSystemSettings = false),
            readNotificationPermission(
                runtimePermissionGranted = false,
                appNotificationsEnabled = false,
                permissionRequested = true,
                shouldShowRationale = { true },
            ),
        )
    }

    @Test
    fun aDeniedPermissionWithoutRationaleRequiresSystemSettings() {
        assertEquals(
            NotificationPermissionRead(notificationsAllowed = false, requiresSystemSettings = true),
            readNotificationPermission(
                runtimePermissionGranted = false,
                appNotificationsEnabled = false,
                permissionRequested = true,
                shouldShowRationale = { false },
            ),
        )
    }

    @Test
    fun appWidePostingCannotOverrideADeniedRuntimePermission() {
        assertEquals(
            NotificationPermissionRead(notificationsAllowed = false, requiresSystemSettings = false),
            readNotificationPermission(
                runtimePermissionGranted = false,
                appNotificationsEnabled = true,
                permissionRequested = false,
                shouldShowRationale = { false },
            ),
        )
    }
}
