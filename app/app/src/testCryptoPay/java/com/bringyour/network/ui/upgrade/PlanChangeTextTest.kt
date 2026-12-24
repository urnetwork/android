package com.bringyour.network.ui.upgrade

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.io.File
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The change to yearly screen's words: the server's amounts, and whether money moved. */
class PlanChangeTextTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private val ready = PlanChangeSnapshot(
        phase = Sdk.PlanChangePhaseReady,
        amountDue = PlanChangeAmount(36_670_000L, "USD"),
        credit = PlanChangeAmount(3_330_000L, "USD"),
        // 2027-12-22T12:00:00Z
        endTimeMillis = 1_829_476_800_000L,
        renewPrice = PlanChangeAmount(40_000_000L, "USD"),
    )

    @Test
    fun theAmountsAreTheServersInTheirOrder() {
        assertEquals(
            listOf(
                ResourceText(R.string.plan_change_to_pay_today, listOf("$36.67")),
                ResourceText(R.string.plan_change_credit, listOf("$3.33")),
                ResourceText(R.string.plan_change_year_ends, listOf("Dec 22, 2027", "$40.00")),
            ),
            PlanChangeText.lines(ready, Locale.US, utc),
        )
        // the button names what it charges
        assertEquals(ResourceText(R.string.plan_change_pay, listOf("$36.67")), PlanChangeText.pay(ready, Locale.US))
    }

    @Test
    fun nothingTakenOffHasNoLine() {
        assertEquals(
            listOf(R.string.plan_change_to_pay_today, R.string.plan_change_year_ends),
            PlanChangeText.lines(ready.copy(credit = null), Locale.US, utc).map { it.resId },
        )
    }

    @Test
    fun noAmountIsPromisedBeforeTheServerSentOne() {
        val loading = PlanChangeSnapshot(phase = Sdk.PlanChangePhaseLoading)
        assertEquals(emptyList<ResourceText>(), PlanChangeText.lines(loading, Locale.US, utc))
        assertNull(PlanChangeText.pay(loading, Locale.US))
    }

    @Test
    fun aFailureSaysWhetherMoneyMoved() {
        for ((key, resId) in mapOf(
            Sdk.PaymentFailedMessageNotCharged to R.string.payment_failed_not_charged,
            Sdk.PaymentFailedMessageOutcomeUnknown to R.string.payment_outcome_unknown,
            Sdk.PaymentFailedMessageNotStarted to R.string.site_payment_error_outcome_unknown,
        )) {
            assertEquals(key, resId, PlanChangeText.message(ready.copy(messageKey = key)))
        }
        assertNull(PlanChangeText.message(ready))
        // the bank's confirmation, whatever happened before
        assertEquals(
            R.string.plan_change_bank_confirm,
            PlanChangeText.message(ready.copy(phase = Sdk.PlanChangePhaseConfirm, messageKey = Sdk.PaymentFailedMessageNotCharged)),
        )
    }

    /** The button pays only the amount shown, and while the bank waits it opens the bank's page again. */
    @Test
    fun theButtonPaysOnceAndReopensTheBanksPage() {
        val screen = File("src/cryptoPay/java/com/bringyour/network/ui/upgrade/ChangeToYearlyScreen.kt").readText()
        assertTrue(screen.contains("if (state.phase == Sdk.PlanChangePhaseConfirm) {\n                        openConfirmation()\n                    } else {\n                        viewModel.pay()"))
        assertTrue(screen.contains("enabled = state.phase == Sdk.PlanChangePhaseReady || state.phase == Sdk.PlanChangePhaseConfirm,"))
        for (end in listOf("PlanChangePhaseChanged -> currentClose(true)", "PlanChangePhasePastDue -> currentClose(false)", "PlanChangePhaseUnavailable -> currentOpenPlans()")) {
            assertTrue(end, screen.contains(end))
        }
    }
}
