package com.bringyour.network.ui.upgrade

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Account screen's button that sells Pro (BuyProOffer.kt), read from the
 * module's sources; no device. People with Pro had no way to buy more, and a
 * plan that was still read, or whose read failed, hid Get Pro (owner,
 * 2026-12-22: never keep a user from paying). The button is the sdk's decision
 * on every flavor, on the Account screen alone.
 */
class BuyProOfferWiringTest {

    private val network = "java/com/bringyour/network"
    private val flavors = listOf("google", "ungoogle", "solana_dapp", "ethos_dapp")

    // a source without its comments (which may name what they explain)
    private fun code(path: String): String =
        File("src/$path").readText()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .joinToString("\n") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }

    @Test
    fun theButtonIsTheSdksDecisionOnEveryFlavor() {
        val viewModel = code("main/$network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt")
        val buyPro = viewModel.substringAfter("val buyPro: StateFlow<BuyProSnapshot?> =").substringBefore("stateIn(")
        assertTrue(buyPro, buyPro.contains("tracker.getBuyProOffer(plan.sdkPlan)"))
        // before the sdk's tracker is there, Get Pro shows for a plan that is not Pro
        assertTrue(buyPro, buyPro.contains("plan == com.bringyour.network.ShownPlan.Pro -> null\n            else -> GET_PRO"))
        // it follows every change of the sdk's state, and a sign-out
        assertEquals(3, viewModel.split("_stateTrackerRevision.update { it + 1L }").size - 1)

        for (flavor in flavors) {
            val row = code("$flavor/$network/ui/account/AccountRootSubscription.kt")
            assertEquals(flavor, 1, row.split("BuyProAction(buyPro = buyPro, onClick = onBuyPro)").size - 1)
            assertEquals(flavor, 1, row.split("BuyProBelow(").size - 1)
            assertFalse(flavor, row.contains("shownPlan ==") || row.contains("sellsPro"))
        }
    }

    @Test
    fun onlyTheAccountScreenOffersMoreToSomeoneWithPro() {
        for (path in listOf(
            "main/$network/ui/connect/ConnectActions.kt",
            "main/$network/ui/connect/ConnectScreen.kt",
            "main/$network/ui/connect/LowDataWarningNotice.kt",
            "main/$network/ui/settings/SettingsScreen.kt",
        )) {
            val source = code(path)
            assertFalse(path, source.contains("buyPro") || source.contains("BuyPro"))
        }
        assertTrue(code("main/$network/ui/account/AccountScreen.kt").contains("rememberBuyProAction("))
    }

    @Test
    fun theTapOpensWhatTheSdkSays() {
        val action = code("main/$network/ui/upgrade/BuyProOffer.kt").substringAfter("fun rememberBuyProAction(")
        val change = action.indexOf("buyPro.kind == Sdk.BuyProKindChangeToYearly -> changeToYearly()")
        val coin = action.indexOf("buyPro.cryptoOnly -> (payWithCrypto ?: currentOpenUpgrade)()")
        val plans = action.indexOf("else -> currentOpenUpgrade()")
        assertTrue(action, change in 0 until coin && coin < plans)
    }

    @Test
    fun playNeverOpensTheCardPlansChange() {
        // Play Billing sells the change of its own plan; the screen that charges a
        // card is not compiled there (src/cryptoPay)
        val play = code("google/$network/ui/upgrade/PaymentMethodHooks.kt")
        assertTrue(play.contains("planViewModel.setSelectedPlan(PlanType.YEARLY)\n    openUpgrade()"))
        assertTrue(play.contains("fun ChangeToYearlyScreen(close: (changed: Boolean) -> Unit, openPlans: () -> Unit) {\n    LaunchedEffect(Unit) { openPlans() }"))
        assertFalse(File("src/google/$network/ui/upgrade/PlanChangeViewModel.kt").exists())
        assertFalse(File("src/main/$network/ui/upgrade/PlanChangeViewModel.kt").exists())
        val hooks = code("cryptoPay/$network/ui/upgrade/PaymentMethodHooks.kt")
        assertTrue(hooks.contains("openChangeToYearly: () -> Unit,\n): () -> Unit = openChangeToYearly"))
    }

    @Test
    fun theLineUnderAPlansButtonIsTheSdks() {
        val viewModel = code("main/$network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt")
        val notes = viewModel.substringAfter("val planNotes: StateFlow<PlanNotes> =").substringBefore("stateIn(")
        assertTrue(notes, notes.contains("stateTracker?.getPlanNote(true, true)"))
        assertTrue(notes, notes.contains("stateTracker?.getPlanNote(false, true)"))
        val picker = code("main/$network/ui/upgrade/PlanPicker.kt")
        assertTrue(picker.contains("(if (yearlySelected) planNotes.yearly else planNotes.monthly)?.let { note ->"))
        assertTrue(code("cryptoPay/$network/ui/upgrade/NonPlayPlanSurface.kt").contains("planNotes = planNotes,"))
        // Google Play starts a plan on the day of the purchase
        assertFalse(code("google/$network/ui/upgrade/SubscriptionOptions.kt").contains("planNotes"))
    }

    @Test
    fun theTrialIsTheServersAndReadAgainEachTimeThePlansShow() {
        for (flavor in flavors - "google") {
            val model = code("$flavor/$network/ui/shared/viewmodels/PlanViewModel.kt")
            val read = model.substringAfter("fun refreshFreeTrialDays() {").substringBefore("fun yearlyTrialDays(")
            // a payment changes the answer, so a known trial is read again
            assertTrue(flavor, read.contains("if (freeTrialDaysLoading) return"))
            assertFalse(flavor, read.contains("0 < freeTrialDays"))
            assertTrue(flavor, read.contains("if (err == null) freeTrialDays = days"))
            // never worked out from the balance
            assertFalse(flavor, model.contains("paidTimeEnd"))
            val options = code("$flavor/$network/ui/upgrade/SubscriptionOptions.kt")
            assertTrue(flavor, options.contains("LaunchedEffect(Unit) {\n        planViewModel.refreshFreeTrialDays()"))
        }
    }
}
