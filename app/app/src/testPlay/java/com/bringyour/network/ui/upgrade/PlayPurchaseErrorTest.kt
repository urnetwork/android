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
 * in English, with Play's words for developers. It reads a translated line.
 */
class PlayPurchaseErrorTest {

    @Test
    fun everyCodeReadsALineOfTheApp() {
        for (code in listOf(
            null,
            BillingResponseCode.SERVICE_DISCONNECTED,
            BillingResponseCode.SERVICE_UNAVAILABLE,
            BillingResponseCode.NETWORK_ERROR,
        )) {
            assertEquals("$code", R.string.site_payment_error_network, playPurchaseErrorLine(code))
        }
        assertEquals(R.string.site_payment_error_plan_unavailable, playPurchaseErrorLine(BillingResponseCode.ITEM_UNAVAILABLE))
        assertEquals(R.string.store_paywall_unavailable, playPurchaseErrorLine(BillingResponseCode.BILLING_UNAVAILABLE))
        for (code in listOf(
            BillingResponseCode.ERROR,
            BillingResponseCode.DEVELOPER_ERROR,
            BillingResponseCode.FEATURE_NOT_SUPPORTED,
            BillingResponseCode.ITEM_ALREADY_OWNED,
            BillingResponseCode.ITEM_NOT_OWNED,
            99,
        )) {
            assertEquals("$code", R.string.payment_not_completed, playPurchaseErrorLine(code))
        }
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
