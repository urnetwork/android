package com.bringyour.network.ui.upgrade

import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Skip the trial and pay now" (owner 2026-12-23): the year charged at once, on every
 * screen that starts its free trial by card. Whether the button stands there is the
 * sdk's rule, and Play, which sells its own offers, has none. The purchasers and the
 * screens need the native sdk and Compose, so their sources are read; no device.
 */
class SkipTrialWiringTest {

    private val network = "java/com/bringyour/network"
    private val stripeFlavors = listOf("ungoogle", "solana_dapp")

    // a source without its comments (which may name what they explain)
    private fun code(path: String): String =
        File("src/$path").readText()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .joinToString("\n") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }

    @Test
    fun onlyPayNowLeavesTheTrialOut() {
        val presentation = PlanPresentations.build(
            TierInput("standard", 40.0, 5.0, "USD"),
            null,
            equivalent = { _, _, _ -> EquivalentResult(3.34, true, 33) },
        )
        val bought = mutableListOf<Pair<PlanType, Boolean>>()
        val purchaser = stripePlanPurchaser { plan, _, skipTrial -> bought.add(plan to skipTrial) }
        purchaser.purchase(PlanType.YEARLY, presentation)
        purchaser.purchase(PlanType.MONTHLY, presentation)
        purchaser.payNow(presentation)
        assertEquals(listOf(PlanType.YEARLY to false, PlanType.MONTHLY to false, PlanType.YEARLY to true), bought)
        assertEquals(Sdk.EventStoreStripe, purchaser.store)
    }

    @Test
    fun theServerIsAskedToLeaveTheTrialOut() {
        assertTrue(code("main/$network/ui/upgrade/StripeSheetRequest.kt").contains("args.skipTrial = skipTrial\n"))
        for (sourceSet in listOf("stripeSheet", "webPay")) {
            val purchaser = code("$sourceSet/$network/ui/upgrade/PlanPurchasers.kt")
            assertTrue(sourceSet, purchaser.contains("stripePlanPurchaser { plan, presentation, skipTrial ->"))
            assertTrue(sourceSet, purchaser.contains("StripeSheetRequest.request(api, plan, skipTrial,"))
            // the purchase's event names no trial either
            assertTrue(sourceSet, purchaser.contains("planName, yearly && !skipTrial,"))
        }
    }

    @Test
    fun theButtonIsTheSdksRuleAndPlayHasNone() {
        for (flavor in stripeFlavors) {
            val model = code("$flavor/$network/ui/shared/viewmodels/PlanViewModel.kt")
            val rule = model.substringAfter("fun skipTrialButton(").substringBefore("\n        )\n")
            assertTrue(flavor, rule.contains("Sdk.stripeSkipTrialButton(\n            stripePrices,"))
            // a read that fails keeps the last answer
            assertTrue(flavor, model.contains("if (err == null) stripePrices = result"))
            val options = code("$flavor/$network/ui/upgrade/SubscriptionOptions.kt")
            assertTrue(flavor, options.contains("skipTrialButton = planViewModel::skipTrialButton,"))
        }
        assertTrue(code("cryptoPay/$network/ui/upgrade/NonPlayPlanSurface.kt").contains("skipTrialButton = skipTrialButton,"))
        val play = code("google/$network/ui/shared/viewmodels/PlanViewModel.kt")
        assertTrue(play.contains("fun skipTrialButton(plan: PlanType, byCard: Boolean): String = com.bringyour.sdk.Sdk.StripeSkipTrialButtonNone\n"))
        assertFalse(code("google/$network/ui/upgrade/PlanPurchasers.kt").contains("payNow"))
    }

    @Test
    fun bothPlanScreensHaveItUnderTheTrialsTerms() {
        for ((path, chosen) in listOf(
            "main/$network/ui/upgrade/PlanPicker.kt" to "skipTrialButton(selectedPlan, alternative == null)",
            "main/$network/ui/introduction/IntroductionOffer.kt" to "skipTrialButton(PlanType.YEARLY, alternative == null)",
        )) {
            val screen = code(path)
            assertTrue(path, screen.contains("presence = $chosen,"))
            val button = screen.lastIndexOf("SkipTrialButton(")
            assertTrue(path, screen.indexOf("PlanTermsLine(\n") in 0 until button)
            assertTrue(path, button < screen.lastIndexOf("PlanLegalLine()"))
        }
        // the screen keeps its one filled button, and the room alone does nothing
        val button = code("main/$network/ui/upgrade/SkipTrialButton.kt")
        assertTrue(button.contains("style = ButtonStyle.SECONDARY,"))
        assertTrue(button.contains("enabled = enabled && shown,"))
        assertTrue(button.contains("Modifier.alpha(0f).clearAndSetSemantics {}"))
        assertTrue(button.contains("if (presence == Sdk.StripeSkipTrialButtonNone) return"))
    }

    /**
     * After a free trial that the server refused, "Skip the trial and pay now" asks first
     * (owner 2026-12-29).
     */
    @Test
    fun afterARefusedTrialPayingWithoutItAsksFirst() {
        for (sourceSet in listOf("stripeSheet", "webPay")) {
            val purchasers = code("$sourceSet/$network/ui/upgrade/PlanPurchasers.kt")
            assertTrue(sourceSet, purchasers.contains("    return rememberPurchaserThatAsks(planViewModel, subscriptionBalanceViewModel, purchaser)\n"))
        }
        val asks = code("cryptoPay/$network/ui/upgrade/PayNowQuestion.kt")
        // the sdk's rule, for the prices the screen shows
        val rule = asks.substringAfter("private fun payNowQuestion(").substringBefore("?.let {")
        assertTrue(rule, rule.contains("api?.stripePayNowQuestion(\n"))
        assertTrue(rule, rule.contains("presentation.firstChargeAmount(PlanType.YEARLY),\n"))
        assertTrue(rule, rule.contains("presentation.yearlyAmount,\n"))
        // it pays at once only without a question, and else only on the button that names the price
        val payNow = asks.substringAfter("payNow = { presentation ->").substringBefore("purchase = purchaser.purchase,")
        assertTrue(payNow, payNow.contains("val question = payNowQuestion(planViewModel, presentation)\n"))
        assertTrue(payNow, payNow.contains("if (question == null) purchaser.payNow(presentation)\n"))
        assertEquals(2, Regex("purchaser\\.payNow\\(").findAll(asks).count())
        assertTrue(asks.contains("onWait = { asked = null },"))
        assertTrue(asks.contains("onDismissRequest = onWait,"))
        // the title, the text and the button name one price
        assertTrue(asks.contains("val price = question.presentation.offer?.firstYearPrice ?: question.presentation.yearlyPrice"))
        for (key in listOf("trial_refused_pay_title", "trial_refused_pay_charge", "trial_refused_pay_now")) {
            assertTrue(key, asks.contains("R.string.$key, price)"))
        }
        // with the welcome offer the text names today's price and every later year's
        assertTrue(asks.contains("if (question.firstYear) stringResource(id = R.string.trial_refused_pay_charge_offer, price, laterPrice)"))
        assertTrue(asks.contains("val laterPrice = question.presentation.offer?.regularYearPrice ?: question.presentation.yearlyPrice"))
    }

    /** The question's other way never does nothing: its purchase starts once the refusal is gone, and outlasts it. */
    @Test
    fun theQuestionsOtherWayStartsANewPurchase() {
        val host = code("cryptoPay/$network/ui/upgrade/TrialQuestionHost.kt")
        assertTrue(host.indexOf("rememberPlanPurchaser(") in 0 until host.indexOf("if (refusal == null) return"))
        assertTrue(host.contains("if (skipTrial) purchaser.payNow(presentation) else purchaser.purchase(PlanType.YEARLY, presentation)"))
        val checkout = host.substringAfter("Sdk.TrialQuestionPhaseCheckout -> {").substringBefore("\n            }\n")
        assertTrue(checkout, checkout.indexOf("end()") in 0 until checkout.indexOf("buyYear(skipTrial)"))
        val navHost = code("main/$network/ui/MainNavHost.kt")
        assertTrue(navHost.contains("    TrialQuestionHost(\n        refusal = purchaseRefusal,"))
        assertFalse(navHost.contains("purchaseRefusal?.let"))
    }
}
