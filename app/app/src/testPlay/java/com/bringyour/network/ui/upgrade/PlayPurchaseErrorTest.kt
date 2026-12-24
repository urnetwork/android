package com.bringyour.network.ui.upgrade

import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.bringyour.network.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A failed Play purchase said "Billing error: 6 An internal error occurred.",
 * in English, with Play's words for developers. It reads a translated line,
 * which says whether money was taken (owner 2026-12-22).
 */
class PlayPurchaseErrorTest {

    @Test
    fun aFailureBeforePlaysSheetChargedNothing() {
        for (code in listOf(
            null,
            BillingResponseCode.SERVICE_DISCONNECTED,
            BillingResponseCode.SERVICE_UNAVAILABLE,
            BillingResponseCode.NETWORK_ERROR,
            BillingResponseCode.ERROR,
            BillingResponseCode.DEVELOPER_ERROR,
            BillingResponseCode.FEATURE_NOT_SUPPORTED,
            BillingResponseCode.ITEM_ALREADY_OWNED,
            BillingResponseCode.ITEM_NOT_OWNED,
            99,
        )) {
            assertEquals("$code", R.string.payment_failed_not_charged, playPurchaseErrorLine(code, sheetOpened = false))
        }
        assertEquals(R.string.site_payment_error_plan_unavailable, playPurchaseErrorLine(BillingResponseCode.ITEM_UNAVAILABLE, sheetOpened = false))
        assertEquals(R.string.store_paywall_unavailable, playPurchaseErrorLine(BillingResponseCode.BILLING_UNAVAILABLE, sheetOpened = false))
    }

    /** Play's sheet was open, so money may have moved unless the code says the purchase was refused. */
    @Test
    fun aFailureAfterPlaysSheetIsUnknownUnlessPlayRefused() {
        for (code in listOf(
            null,
            BillingResponseCode.SERVICE_DISCONNECTED,
            BillingResponseCode.SERVICE_UNAVAILABLE,
            BillingResponseCode.NETWORK_ERROR,
            BillingResponseCode.ERROR,
            99,
        )) {
            assertEquals("$code", R.string.payment_outcome_unknown, playPurchaseErrorLine(code, sheetOpened = true))
        }
        for (code in listOf(
            BillingResponseCode.BILLING_UNAVAILABLE,
            BillingResponseCode.DEVELOPER_ERROR,
            BillingResponseCode.FEATURE_NOT_SUPPORTED,
            BillingResponseCode.ITEM_ALREADY_OWNED,
            BillingResponseCode.ITEM_NOT_OWNED,
        )) {
            assertEquals("$code", R.string.payment_failed_not_charged, playPurchaseErrorLine(code, sheetOpened = true))
        }
        assertEquals(R.string.site_payment_error_plan_unavailable, playPurchaseErrorLine(BillingResponseCode.ITEM_UNAVAILABLE, sheetOpened = true))
    }

    /** The launch says that Play's sheet opened, and a new purchase starts without one. */
    @Test
    fun theSheetIsOpenOnlyFromPlaysLaunchOn() {
        val activity = File("src/google/java/com/bringyour/network/MainActivity.kt").readText()
        val launch = activity.substringAfter("billingClient?.launchBillingFlow(")
        assertTrue(launch.contains(Regex("""\} else \{\s*planViewModel\.playSheetOpened\(\)""")))
        assertEquals(1, Regex("""playSheetOpened\(\)""").findAll(activity).count())
        val model = File("src/google/java/com/bringyour/network/ui/shared/viewmodels/PlanViewModel.kt").readText()
        val upgrade = model.substringAfter("val upgrade: () -> Unit = {").substringBefore("createBillingClientConnection(")
        assertTrue(upgrade.contains("playSheetOpen = false"))
    }

    @Test
    fun noPurchaseErrorIsWrittenInTheCode() {
        val google = "src/google/java/com/bringyour/network"
        for (path in listOf("$google/MainActivity.kt", "$google/ui/shared/viewmodels/PlanViewModel.kt")) {
            assertFalse(path, Regex("""setChangePlanError\(\s*"""").containsMatchIn(File(path).readText()))
        }
    }

    /** Play took the money and only the billing client is gone: paid, not failed. */
    @Test
    fun aPaidPurchaseWithoutABillingClientIsNotAnError() {
        val model = File("src/google/java/com/bringyour/network/ui/shared/viewmodels/PlanViewModel.kt").readText()
        val branch = model.substringAfter("if (billingClient == null) {\n            // the proof is persisted").substringBefore("\n            return\n")
        assertTrue(branch.contains("_purchaseReportDeferredSequence.update { it + 1L }"))
        assertFalse(branch.contains("setChangePlanError("))
    }
}
