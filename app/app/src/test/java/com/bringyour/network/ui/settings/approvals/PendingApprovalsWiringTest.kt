package com.bringyour.network.ui.settings.approvals

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingApprovalsWiringTest {
    private fun source(path: String) = listOf("", "app/", "app/app/")
        .map { File(it + "src/main/java/com/bringyour/network/ui/" + path) }.first { it.isFile }.readText()

    @Test fun settingsOwnsTheEnrollmentScopedRouteAndForegroundListener() {
        val nav = source("MainNavHost.kt")
        assertTrue(nav.contains("openPendingApprovals = if (sidecarShell)"))
        val route = nav.substringAfter("composable<Route.PendingApprovals>(").substringBefore("composable<Route.")
        assertTrue(route.contains("if (sidecarShell)"))
        assertTrue(route.contains("PendingApprovalsScreen(viewModel = hiltViewModel()"))
        val screen = source("settings/approvals/PendingApprovalsScreen.kt")
        assertTrue(screen.contains("onPauseOrDispose { viewModel.hide() }"))
        assertTrue(screen.contains("onClick = { model.confirm(confirm) }"))
        assertTrue(screen.contains("textDirection = TextDirection.Ltr"))
        val native = source("settings/approvals/SdkPendingApprovals.kt")
        assertTrue(native.contains("enrollment.verifiedForRead()"))
        assertTrue(native.contains("addPendingListener"))
        assertTrue(native.contains("rows.hasMemberWitness(member)"))
        assertTrue(native.contains("return { sub.close() }"))
    }

    @Test fun theOnlyNativeDecisionIsTheConfirmedSubjectBoundAdmission() {
        val native = source("settings/approvals/SdkPendingApprovals.kt")
        assertTrue(native.contains("read()?.matches(review.item) != true"))
        assertTrue(native.contains("!review.canAdmit(member)"))
        assertTrue(native.contains("approvals.decide(id, \"approve\")"))
        assertFalse(native.contains(".decideEvents("))
        assertFalse(native.contains(".book("))
        assertFalse(native.contains("ackNetworkDisclosure"))
    }
}
