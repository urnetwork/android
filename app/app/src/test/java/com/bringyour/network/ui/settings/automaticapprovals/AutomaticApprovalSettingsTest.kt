package com.bringyour.network.ui.settings.automaticapprovals

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticApprovalSettingsTest {
    private fun wire(mode: String = "\"auto\"", version: String = "1", acknowledged: String = "false") =
        """{"mode":$mode,"disclosure_version":$version,"acknowledged":$acknowledged}"""

    @Test fun autoCanBeThePreferenceWithoutTheCurrentAcknowledgment() {
        val settings = automaticApprovalSettings(wire())
        assertEquals(AutomaticApprovalMode.Auto, settings.mode)
        assertEquals(1L, settings.disclosureVersion)
        assertFalse(settings.acknowledged)
    }

    @Test fun askRetainsTheIndependentAcknowledgmentAndFullUnsignedVersion() {
        val settings = automaticApprovalSettings(wire("\"ask\"", "4294967295", "true"))
        assertEquals(AutomaticApprovalMode.Ask, settings.mode)
        assertEquals(4294967295L, settings.disclosureVersion)
        assertTrue(settings.acknowledged)
    }

    @Test fun unsupportedOrUntypedFieldsNeverProduceADefaultModeOrAcknowledgment() {
        listOf(
            "{}", "[]", "null", """{"mode":"ask","disclosure_version":1}""", """{"mode":"auto","acknowledged":true}""",
            """{"disclosure_version":1,"acknowledged":false}""", wire(mode = "\"enabled\""), wire(mode = "true"),
            wire(version = "0"), wire(version = "-1"), wire(version = "1.5"), wire(version = "\"1\""),
            wire(version = "4294967296"), wire(acknowledged = "\"true\""), wire(acknowledged = "1"),
            wire(acknowledged = "null"),
        ).forEach { malformed -> assertThrows(malformed, Exception::class.java) { automaticApprovalSettings(malformed) } }
    }

    @Test fun unknownFieldsDoNotConvertThePreferenceIntoAnEffectiveDecision() {
        val current = wire()
        assertEquals(automaticApprovalSettings(current),
            automaticApprovalSettings(current.dropLast(1) + ""","ready":true,"today":44}"""))
    }

    @Test fun aClosedScopeDoesNotTouchTheReceiver() {
        var reads = 0
        assertNull(readAutomaticApprovalSettings({ false }) { reads++; wire() })
        assertEquals(0, reads)
    }

    @Test fun enrollmentSupersededDuringTheReadDiscardsBothModeAndAcknowledgment() {
        var current = true
        val result = readAutomaticApprovalSettings({ current }) {
            current = false
            wire(acknowledged = "true")
        }
        assertNull(result)
    }

    @Test fun currentScopeDeliversOneReadAndNativeRefusalsAreNotSynthesized() {
        var checks = 0
        var reads = 0
        val value = readAutomaticApprovalSettings({ checks++; true }) { reads++; wire() }
        assertEquals(AutomaticApprovalMode.Auto, value?.mode)
        assertEquals(2, checks)
        assertEquals(1, reads)
        assertThrows(IllegalStateException::class.java) {
            readAutomaticApprovalSettings({ true }) { error("local verified policy unavailable") }
        }
    }

    @Test fun nativePreferenceSurfaceRemainsReadOnlyAndRefreshesAfterLeavingForDisclosures() {
        // A future conditional setter needs its own actor/version tests before this boundary changes.
        val root = File("src/main/java/com/bringyour/network/ui/settings/automaticapprovals")
        val controller = root.resolve("AutomaticApprovalsViewModel.kt").readText()
        val screen = root.resolve("AutomaticApprovalsScreen.kt").readText()
        assertTrue(controller.contains("sidecar.autoApprovals().settings()"))
        assertFalse(controller.contains("setSettings("))
        assertFalse(screen.contains("ackDisclosure"))
        assertTrue(screen.contains("LifecycleResumeEffect(viewModel)"))
        assertTrue(screen.contains("viewModel.show()"))
        assertTrue(screen.contains("onPauseOrDispose { viewModel.hide() }"))
        assertTrue(screen.contains("TextButton(onClick = openDisclosures)"))
    }

    @Test fun settingsOpensTheScopedPreferenceAndDisclosureReviewReturnsToIt() {
        val dir = listOf("", "app/", "app/app/").map { File(it + "src/main/java/com/bringyour/network/ui") }
            .first { it.resolve("MainNavHost.kt").isFile }
        val nav = dir.resolve("MainNavHost.kt").readText()
        assertTrue(nav.contains("openAutomaticApprovals = if (sidecarShell)"))
        val route = nav.substringAfter("composable<Route.AutomaticApprovals>(").substringBefore("composable<Route.")
        assertTrue(route.contains("if (sidecarShell)"))
        assertTrue(route.contains("AutomaticApprovalsScreen("))
        assertTrue(route.contains("viewModel = hiltViewModel()"))
        assertTrue(route.contains("onBack = { navController.popBackStack() }"))
        assertTrue(route.contains("openDisclosures = { navController.navigate(Route.PersonalDisclosures) }"))
        val settings = dir.resolve("settings/SettingsScreen.kt").readText()
        assertTrue(settings.contains("openAutomaticApprovals = openAutomaticApprovals,"))
        assertTrue(settings.contains("SidecarSettingsRow(R.string.settings_auto_approval_title, onClick = openAutomaticApprovals)"))
    }
}
