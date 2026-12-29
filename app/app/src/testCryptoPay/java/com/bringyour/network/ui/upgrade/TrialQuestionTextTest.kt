package com.bringyour.network.ui.upgrade

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words of the question after a free trial that didn't start: why, what a yes charges, and whether money moved. */
class TrialQuestionTextTest {

    private val year = PlanChangeAmount(40_000_000L, "USD")

    private val asking = TrialQuestionSnapshot(
        phase = Sdk.TrialQuestionPhaseAsking,
        titleKey = "trial_used_title",
        textKey = "trial_used_card_body",
        termsKey = "plan_terms_yearly_billed_today",
        amountDue = year,
        renewPrice = year,
    )

    @Test
    fun theQuestionSaysWhyTheTrialDidNotStart() {
        assertEquals(R.string.trial_used_title, TrialQuestionText.title(asking))
        assertEquals(R.string.trial_used_card_body, TrialQuestionText.text(asking))
        assertEquals(R.string.trial_used_account_body, TrialQuestionText.text(asking.copy(textKey = "trial_used_account_body")))
        val noCard = asking.copy(titleKey = "trial_needs_card_title", textKey = "trial_needs_card_body")
        assertEquals(R.string.trial_needs_card_title, TrialQuestionText.title(noCard))
        assertEquals(R.string.trial_needs_card_body, TrialQuestionText.text(noCard))
    }

    @Test
    fun theButtonAndTheTermsNameTheServersAmounts() {
        assertEquals(ResourceText(R.string.plan_change_pay, listOf("$40.00")), TrialQuestionText.pay(asking, Locale.US))
        assertEquals(
            ResourceText(R.string.plan_terms_yearly_billed_today, listOf("$40.00")),
            TrialQuestionText.terms(asking, Locale.US),
        )
        // the welcome offer: today's amount, then the year's
        val offer = asking.copy(termsKey = "plan_terms_first_year_billed_today", amountDue = PlanChangeAmount(30_000_000L, "USD"))
        assertEquals(ResourceText(R.string.plan_change_pay, listOf("$30.00")), TrialQuestionText.pay(offer, Locale.US))
        assertEquals(
            ResourceText(R.string.plan_terms_first_year_billed_today, listOf("$30.00", "$40.00")),
            TrialQuestionText.terms(offer, Locale.US),
        )
    }

    @Test
    fun aFailureSaysWhetherMoneyMoved() {
        assertEquals(R.string.payment_failed_not_charged, TrialQuestionText.text(asking.copy(textKey = Sdk.PaymentFailedMessageNotCharged)))
        assertEquals(R.string.payment_outcome_unknown, TrialQuestionText.text(asking.copy(textKey = Sdk.PaymentFailedMessageOutcomeUnknown)))
        // the bank's confirmation, whatever happened before
        assertEquals(
            R.string.plan_change_bank_confirm,
            TrialQuestionText.text(asking.copy(phase = Sdk.TrialQuestionPhaseConfirm)),
        )
    }

    @Test
    fun aNoEndsWithoutAmounts() {
        val closed = TrialQuestionSnapshot(phase = Sdk.TrialQuestionPhaseClosed, textKey = "trial_question_not_now_notice")
        assertEquals(R.string.trial_question_not_now_notice, TrialQuestionText.text(closed))
        assertNull(TrialQuestionText.title(closed))
        assertNull(TrialQuestionText.terms(closed, Locale.US))
        assertNull(TrialQuestionText.pay(closed, Locale.US))
    }

    @Test
    fun theOtherWayIsANewPurchaseByCard() {
        assertNull(TrialQuestionText.otherWay(asking))
        assertEquals(R.string.trial_start_with_card, TrialQuestionText.otherWay(asking.copy(otherWayKey = "trial_start_with_card")))
        assertEquals(
            R.string.crypto_invoice_pay_another_way,
            TrialQuestionText.otherWay(asking.copy(otherWayKey = "crypto_invoice_pay_another_way")),
        )
    }

    @Test
    fun theButtonsRestWhileAnAnswerIsOnItsWay() {
        assertTrue(asking.copy(phase = Sdk.TrialQuestionPhaseAnswering).answering)
        assertFalse(asking.answering)
        assertFalse(asking.copy(phase = Sdk.TrialQuestionPhaseConfirm).answering)
    }
}
