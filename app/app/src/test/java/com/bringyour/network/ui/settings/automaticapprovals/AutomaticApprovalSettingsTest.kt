package com.bringyour.network.ui.settings.automaticapprovals

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticApprovalSettingsTest {
    @Test fun writesUseTheReviewedNativeTokenAndRefreshAfterLeavingForDisclosures() {
        val root = File("src/main/java/com/bringyour/network/ui/settings/automaticapprovals")
        val controller = root.resolve("AutomaticApprovalsViewModel.kt").readText()
        val screen = root.resolve("AutomaticApprovalsScreen.kt").readText()
        assertFalse(controller.contains("sidecar.autoApprovals().settings()"))
        assertTrue(controller.contains("sidecar.reviewAutoApprovalSettings(api, network, enrollment.expectedMemberId, mode.wire, locale)"))
        assertTrue(controller.contains("val wire = token.getSettingsJson()"))
        assertTrue(controller.contains("sidecar.setAutoApprovalSettingsIfCurrent(token)"))
        assertFalse(controller.contains("setSettings("))
        assertFalse(screen.contains("ackDisclosure"))
        assertTrue(screen.contains("LifecycleResumeEffect(viewModel, tag)"))
        assertTrue(screen.contains("viewModel.show(tag)"))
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
