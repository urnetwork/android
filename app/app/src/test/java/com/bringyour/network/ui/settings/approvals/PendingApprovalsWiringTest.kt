package com.bringyour.network.ui.settings.approvals

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingApprovalsWiringTest {
    private fun source(path: String) = listOf("", "app/", "app/app/")
        .map { File(it + "src/main/java/com/bringyour/network/ui/" + path) }.first { it.isFile }.readText()

    @Test fun settingsOwnsTheEnrollmentScopedRouteAndSignInObserver() {
        val nav = source("MainNavHost.kt")
        assertTrue(nav.contains("openPendingApprovals = if (sidecarShell)"))
        val route = nav.substringAfter("composable<Route.PendingApprovals>(").substringBefore("composable<Route.")
        assertTrue(route.contains("if (sidecarShell)"))
        assertTrue(route.contains("PendingApprovalsScreen(viewModel = hiltViewModel()"))
        val screen = source("settings/approvals/PendingApprovalsScreen.kt")
        assertTrue(screen.contains("onPauseOrDispose { viewModel.hide() }"))
        assertTrue(screen.contains("R.string.settings_approvals_read_only"))
        assertTrue(screen.contains("textDirection = TextDirection.Ltr"))
        val native = source("settings/approvals/SdkPendingApprovals.kt")
        assertTrue(native.contains("enrollment.verifiedForRead()"))
        assertTrue(native.contains("sidecar.getPendingForMemberWithApi(api, networkId, member)"))
        assertTrue(native.contains("!verify() || review.json() != wire || !current()"))
        assertTrue(native.contains("api.addAccountSignInRequiredListener"))
        assertFalse(native.contains("sidecar.approvals.pending"))
        assertFalse(native.contains("addPendingListener"))
        val binding = source("settings/approvals/PendingApprovalsViewModel.kt")
        assertTrue(binding.contains("signIn.api()"))
        assertTrue(binding.contains("access.teamNetworkId(sidecar)"))
        assertTrue(binding.contains("access.memberEnrollment(sidecar)"))
        assertTrue(binding.indexOf("source.observeSignOut") < binding.indexOf("model.attach(source)"))
        assertTrue(binding.contains("subscription.close()"))
        assertTrue(screen.contains("if (page.inventory.authority == null)"))
        assertTrue(screen.contains("R.string.settings_approvals_record_unavailable"))
        assertTrue(screen.contains("DirectoryCoverage.NotApplicable -> R.string.settings_approvals_no_directory"))
    }

    @Test fun pendingDetailsNeverDispatchThroughTheLegacyCrossSourceExecutor() {
        val native = source("settings/approvals/SdkPendingApprovals.kt")
        assertFalse(native.contains("sidecar.approvals"))
        assertFalse(native.contains(".decide("))
        assertFalse(native.contains(".decideEvents("))
        val viewModel = source("settings/approvals/PendingApprovalsViewModel.kt")
        assertTrue(viewModel.contains("if (pendingApprovalEvent(event.kind)) model.reload()"))
        assertFalse(viewModel.contains("event.fields"))
    }
}
