package com.bringyour.network.ui.upgrade

import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The crypto invoice's refund code (owner, 2026-12-16: every app shows the
 * buyer a refund code, as ur.io does, so every crypto payment is unlinked from
 * its account once it is credited and final). The app tells the server it
 * shows the code (the controller's SetShowsRefundCode, shows_refund_code) only
 * because the invoice sheet shows it: while the invoice is open, and on the
 * paid confirmation, which only Done closes. These are the rules
 * (CryptoPayment.view, keepsPaidConfirmation, RefundCodeFile) and the wiring
 * that sets the flag, read from the module's sources. The code is a fixture.
 */
class RefundCodeTest {

    private val code = "REFUND-K7Q4-M2XD-3PLF-Z6WN-5RTB-2HJV-YC4A-QE5G"

    private val done = Sdk.CryptoPaymentStepDone
    private val current = Sdk.CryptoPaymentStepCurrent
    private val upcoming = Sdk.CryptoPaymentStepUpcoming

    private fun steps(vararg progress: String): List<CryptoInvoiceStep> = listOf(
        Sdk.CryptoPaymentStatusPending,
        Sdk.CryptoPaymentStatusSeen,
        Sdk.CryptoPaymentStatusConfirming,
        Sdk.CryptoPaymentStatusPaid,
    ).zip(progress.toList()) { status, p -> CryptoInvoiceStep(status, p) }

    // an open Monero invoice started with SetShowsRefundCode(true): it has its code
    private val pending = CryptoInvoiceSnapshot(
        phase = Sdk.CryptoInvoicePhaseOpen,
        intentId = "intent-1",
        asset = Sdk.CryptoAssetXmr,
        plan = Sdk.PlanYearly,
        address = "8FixtureMoneroSubaddressForTheAppTestsOnlyNotAWallet",
        amount = "0.072387",
        ticker = "XMR",
        priceUsd = 40.0,
        secondsLeft = 1799,
        status = Sdk.CryptoPaymentStatusPending,
        confirmationsRequired = 1,
        steps = steps(current, upcoming, upcoming, upcoming),
        refundCode = code,
    )

    private val paid = pending.copy(
        phase = Sdk.CryptoInvoicePhasePaid,
        status = Sdk.CryptoPaymentStatusPaid,
        confirmations = 1,
        steps = steps(done, done, done, done),
    )

    private fun view(snapshot: CryptoInvoiceSnapshot) = CryptoPayment.view(snapshot, uriPasses = true)

    @Test
    fun anOpenInvoiceShowsItsRefundCodeInEveryState() {
        val open = listOf(
            pending,
            // a resumed invoice before its first status
            pending.copy(status = ""),
            pending.copy(status = Sdk.CryptoPaymentStatusSeen, remaining = "0.01"),
            pending.copy(status = Sdk.CryptoPaymentStatusConfirming),
            pending.copy(status = Sdk.CryptoPaymentStatusReview, reviewReason = "underpaid"),
            pending.copy(status = Sdk.CryptoPaymentStatusExpired, secondsLeft = 0),
            pending.copy(secondsLeft = 0, awaitingConfirmation = true),
            pending.copy(refreshing = true),
        )
        for (snapshot in open) {
            val shown = view(snapshot)
            assertEquals("status '${snapshot.status}'", code, shown.refundCode)
            // an open invoice keeps its ways out: Close, never Done
            assertFalse(shown.done)
            assertFalse(shown.paidLine)
        }
    }

    @Test
    fun noCodeNoBlock() {
        assertNull(view(pending.copy(refundCode = "")).refundCode)
        assertNull(view(pending.copy(refundCode = "   ")).refundCode)
        assertNull(view(paid.copy(refundCode = "")).refundCode)
        assertFalse(view(paid.copy(refundCode = "")).done)
    }

    @Test
    fun noRefundCodeWhileStartingFailedOrUnknown() {
        assertNull(view(CryptoInvoiceSnapshot(phase = Sdk.CryptoInvoicePhaseStarting, asset = Sdk.CryptoAssetXmr, refundCode = code)).refundCode)
        assertNull(view(pending.copy(phase = Sdk.CryptoInvoicePhaseFailed, errorCode = "rate_limited")).refundCode)
        // the server no longer knows the invoice
        assertNull(view(pending.copy(status = Sdk.CryptoPaymentStatusUnknown)).refundCode)
        assertNull(view(CryptoInvoiceSnapshot(refundCode = code)).refundCode)
    }

    @Test
    fun aPaidInvoiceWithItsCodeIsAConfirmationThatOnlyDoneCloses() {
        val shown = view(paid)
        assertEquals(code, shown.refundCode)
        assertTrue(shown.done)
        // its steps say it is paid; no line of its own beside them
        assertEquals(Sdk.CryptoPaymentStatusPaid, shown.steps.last().status)
        assertFalse(shown.paidLine)
        assertFalse(shown.payAnotherWay)
        assertFalse(shown.paymentRequest)
        assertFalse(shown.wallets)
        // with no steps to say it, "Paid. Thank you!" says it
        assertTrue(view(paid.copy(steps = emptyList())).paidLine)
    }

    @Test
    fun onlyAPaidInvoiceWithACodeStaysOnScreen() {
        assertTrue(CryptoPayment.keepsPaidConfirmation(paid))
        // started before refund codes, or an open invoice the server handed out again
        assertFalse(CryptoPayment.keepsPaidConfirmation(paid.copy(refundCode = "")))
        assertFalse(CryptoPayment.keepsPaidConfirmation(pending))
        assertFalse(CryptoPayment.keepsPaidConfirmation(CryptoInvoiceSnapshot()))
    }

    @Test
    fun theSavedFileIsUrIosFile() {
        assertEquals("URnetwork-refund-code.txt", RefundCodeFile.NAME)
        assertEquals("text/plain", RefundCodeFile.MIME_TYPE)
        assertEquals(
            "Your refund code: $code\n\n" +
                "Keep it. It's the only way to get a refund: once your payment is final, it isn't linked to your account.\n",
            RefundCodeFile.text(
                label = "Your refund code",
                code = code,
                why = "Keep it. It's the only way to get a refund: once your payment is final, it isn't linked to your account.",
            ),
        )
        // in the app's language: the label and the line are the caller's
        assertEquals("Ваш код возврата: $code\n\nСохраните его.\n", RefundCodeFile.text("Ваш код возврата", code, "Сохраните его."))
    }

    // ---- the wiring, read from the sources ----

    // a source without its comments (which may name what they explain)
    private fun code(text: String): String =
        text.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .joinToString("\n") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }

    private fun kotlinFiles(dir: String): List<File> =
        File(dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val upgrade = "src/cryptoPay/java/com/bringyour/network/ui/upgrade"

    @Test
    fun theFlagIsSetOnceWhereTheControllerOpensBeforeAnyStart() {
        // every source set the app compiles: all of src but the tests'
        val appSources = File("src").listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith("test") && !it.name.startsWith("androidTest") }
        assertTrue(appSources.any { it.name == "google" } && appSources.any { it.name == "main" } && appSources.any { it.name == "cryptoPay" })
        val calls = appSources.flatMap { kotlinFiles(it.path) }.flatMap { file ->
            Regex("""\bsetShowsRefundCode\s*\(([^)]*)\)""").findAll(code(file.readText()))
                .map { "${file.path}: ${it.groupValues[1].trim()}" }
                .toList()
        }
        // once, with true, in the crypto source set's view model: nowhere else
        // (not main, not google, which Play compiles)
        assertEquals(listOf("$upgrade/CryptoPayViewModel.kt: true"), calls)

        val viewModel = code(File("$upgrade/CryptoPayViewModel.kt").readText())
        val open = viewModel.indexOf("openCryptoInvoiceViewController()")
        val flag = viewModel.indexOf("setShowsRefundCode(true)")
        val listener = viewModel.indexOf("addCryptoInvoiceListener(")
        val firstStart = viewModel.indexOf(".startInvoice(")
        val firstResume = viewModel.indexOf(".resume()")
        assertTrue("the controller is opened", open >= 0)
        assertTrue("set right after the controller opens", open < flag && flag < listener)
        assertTrue("set before any start", flag < firstStart)
        assertTrue("set before the saved invoice is resumed", flag < firstResume)
    }

    @Test
    fun theSheetShowsTheCodeTheSdkHandsOut() {
        val viewModel = code(File("$upgrade/CryptoPayViewModel.kt").readText())
        assertTrue(viewModel.contains("refundCode = state.refundCode"))
        val sheet = code(File("$upgrade/CryptoInvoiceSheet.kt").readText())
        assertTrue(Regex("""view\.refundCode\?\.let\s*\{\s*code\s*->[^}]*RefundCodeBlock\(code\s*=\s*code\)""").containsMatchIn(sheet))
        assertTrue(sheet.contains("R.string.crypto_refund_code_label"))
        assertTrue(sheet.contains("R.string.crypto_refund_code_why"))
        assertTrue(sheet.contains("R.string.crypto_refund_code_save"))
        assertTrue(sheet.contains("ActivityResultContracts.CreateDocument(RefundCodeFile.MIME_TYPE)"))
        assertTrue(sheet.contains("save.launch(RefundCodeFile.NAME)"))
    }

    /** The body of the top-level-indented `fun [name](` in [source], to its closing brace. */
    private fun body(source: String, name: String): String {
        val from = source.substring(source.indexOf("fun $name("))
        return from.substring(0, from.indexOf("\n    }\n"))
    }

    /** The body of the `LaunchedEffect([key])` block in [source]. */
    private fun effect(source: String, key: String): String {
        val from = source.substring(source.indexOf("LaunchedEffect($key)"))
        return from.substring(0, from.indexOf("\n    }\n"))
    }

    @Test
    fun aPaidInvoiceWithACodeIsKeptAndCreditedAtOnce() {
        val viewModel = code(File("$upgrade/CryptoPayViewModel.kt").readText())
        val changed = body(viewModel, "onChanged")
        // kept on screen with its code before the controller lets it go
        assertTrue(Regex("""val holdsConfirmation = CryptoPayment\.keepsPaidConfirmation\(next\)\s*if\s*\(holdsConfirmation\)\s*\{\s*_paidConfirmation\.value\s*=\s*next""").containsMatchIn(changed))
        // credited at once, with whether it holds the confirmation; paid at once only without one
        val credited = changed.indexOf("_credited.value = Credited(sequence = creditedSequence, holdsConfirmation = holdsConfirmation)")
        assertTrue(credited >= 0)
        assertTrue(Regex("""if\s*\(!holdsConfirmation\)\s*\{\s*_paidSequence\.update""").containsMatchIn(changed.substring(credited)))
        assertEquals(1, Regex("""_paidSequence\.update""").findAll(changed).count())
        // Done: the confirmation goes and paid follows; nothing is credited again
        val done = body(viewModel, "done")
        assertTrue(Regex("""_paidConfirmation\.value\s*=\s*null[^}]*_paidSequence\.update""").containsMatchIn(done))
        assertFalse(done.contains("_credited"))
        // a sign-out drops a confirmation on show, and the celebration it held
        assertTrue(Regex("""if\s*\(_paidConfirmation\.value != null\)\s*\{\s*_paidConfirmation\.value\s*=\s*null\s*_droppedConfirmationSequence\.update""").containsMatchIn(body(viewModel, "closeController")))
    }

    @Test
    fun theBalanceRefreshesOnPaidAndTheCelebrationAndNavigationWaitForDone() {
        val hooks = code(File("$upgrade/PaymentMethodHooks.kt").readText())
        assertTrue(hooks.contains("paidConfirmation ?: live"))
        assertTrue(hooks.contains("done = cryptoPay::done"))
        // paid (credited): hold the celebration when a code is on show, then confirm at once
        val onCredited = effect(hooks, "credited")
        val hold = onCredited.indexOf("if (next.holdsConfirmation) {")
        val holdCall = onCredited.indexOf("subscriptionBalanceViewModel.holdPurchaseCelebration()")
        val confirm = onCredited.indexOf("subscriptionBalanceViewModel.confirmPurchase()")
        assertTrue(onCredited, 0 <= hold && hold < holdCall && holdCall < confirm)
        assertFalse(onCredited.contains("onPaid("))
        // Done (paidSequence): the celebration, then the selling surface closes
        val onPaid = effect(hooks, "paidSequence")
        val release = onPaid.indexOf("subscriptionBalanceViewModel.releasePurchaseCelebration(celebrate = true)")
        val navigate = onPaid.indexOf("onPaid()")
        assertTrue(onPaid, 0 <= release && release < navigate)
        assertFalse(onPaid.contains("confirmPurchase"))
        // a dropped confirmation drops its celebration
        assertTrue(effect(hooks, "droppedConfirmation").contains("releasePurchaseCelebration(celebrate = false)"))
        // the host's onPaid is the navigation alone: the confirmation started at paid
        val nav = code(File("src/main/java/com/bringyour/network/ui/MainNavHost.kt").readText())
        val onPaidLambda = nav.substring(nav.indexOf("CryptoInvoiceHost(")).let { it.substring(it.indexOf("onPaid = {"), it.indexOf("\n    )\n")) }
        assertFalse(onPaidLambda, onPaidLambda.contains("confirmPurchase"))
        assertTrue(onPaidLambda, onPaidLambda.contains("setDisplayIntroFunnel(false)") && onPaidLambda.contains("popBackStack()"))
        // the confirmed purchase celebrates only through the hold
        val balance = code(File("src/main/java/com/bringyour/network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt").readText())
        assertTrue(Regex("""if\s*\(celebrationHold\.confirmed\(\)\)\s*\{\s*_purchaseConfirmedSequence\.update""").containsMatchIn(balance))
    }

    @Test
    fun aHeldCelebrationWaitsForDone() {
        // confirmed before Done: it celebrates at Done
        val beforeDone = com.bringyour.network.ui.shared.viewmodels.PurchaseCelebrationHold()
        beforeDone.hold()
        assertFalse(beforeDone.confirmed())
        assertTrue(beforeDone.release(celebrate = true))
        // confirmed after Done: it celebrates as it lands
        val afterDone = com.bringyour.network.ui.shared.viewmodels.PurchaseCelebrationHold()
        afterDone.hold()
        assertFalse(afterDone.release(celebrate = true))
        assertTrue(afterDone.confirmed())
        // dropped (a sign-out): no celebration, and the next purchase celebrates as always
        val dropped = com.bringyour.network.ui.shared.viewmodels.PurchaseCelebrationHold()
        dropped.hold()
        assertFalse(dropped.confirmed())
        assertFalse(dropped.release(celebrate = false))
        assertTrue(dropped.confirmed())
        // nothing held (a paid invoice without a code, a card): at once, and a release changes nothing
        val none = com.bringyour.network.ui.shared.viewmodels.PurchaseCelebrationHold()
        assertFalse(none.release(celebrate = true))
        assertTrue(none.confirmed())
    }

    @Test
    fun theCodeIsNeverLoggedOrPutInAnEvent() {
        val leaks = kotlinFiles("src/cryptoPay").flatMap { file ->
            code(file.readText()).lines()
                .filter { line -> Regex("""(?i)refund""").containsMatchIn(line) }
                .filter { line -> Regex("""\b(Log\.|Timber\.|println|ClientEvents\.|logEvent|purchaseCompleted|startPurchase)""").containsMatchIn(line) }
                .map { "${file.path}: ${it.trim()}" }
        }
        assertEquals(emptyList<String>(), leaks)
    }
}
