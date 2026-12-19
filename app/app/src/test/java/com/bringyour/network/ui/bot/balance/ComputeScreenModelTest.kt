package com.bringyour.network.ui.bot.balance

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * T7's state machine over a fake Compute(): every call is recorded and
 * answered by the test, and every answer reaches the model through the
 * posted queue, as the main thread would run it. Nothing here loads the sdk.
 */
class ComputeScreenModelTest {

    private class FakeCompute : ComputeRecurringController {
        val calls = mutableListOf<String>()
        private val pending = mutableMapOf<String, ArrayDeque<(ComputeRead<*>) -> Unit>>()

        @Suppress("UNCHECKED_CAST")
        private fun <T> hold(call: String, answer: (ComputeRead<T>) -> Unit) {
            calls += call
            pending.getOrPut(call) { ArrayDeque() }.addLast { answer(it as ComputeRead<T>) }
        }

        fun waiting(call: String): Int = pending[call]?.size ?: 0

        fun answer(call: String, read: ComputeRead<*>) = pending.getValue(call).removeFirst()(read)

        override fun balance(answer: (ComputeRead<ComputeAccount>) -> Unit) = hold("balance", answer)
        override fun spend(by: String, answer: (ComputeRead<ComputeSpend>) -> Unit) = hold("spend:$by", answer)
        override fun terms(answer: (ComputeRead<ComputeTerms>) -> Unit) = hold("terms", answer)
        override fun packs(answer: (ComputeRead<List<ComputePack>>) -> Unit) = hold("packs", answer)
        override fun checkout(request: ComputeCheckoutRequest, answer: (ComputeRead<String>) -> Unit) =
            hold("checkout:$request", answer)
        override fun redeem(code: String, answer: (ComputeRead<ComputeRedemption>) -> Unit) = hold("redeem:$code", answer)
        override fun setThreshold(on: Boolean, answer: (ComputeRead<Unit>) -> Unit) = hold("threshold:$on", answer)
        override fun setThresholdAmounts(amounts: ComputeThresholdAmounts, answer: (ComputeRead<Unit>) -> Unit) =
            hold("amounts:$amounts", answer)
        override fun stopMonthly(answer: (ComputeRead<Unit>) -> Unit) = hold("stopMonthly", answer)
        override fun acceptTerms(version: Long, answer: (ComputeRead<Unit>) -> Unit) = hold("accept:$version", answer)
        override fun close() {
            calls += "close"
        }
    }

    // posted blocks run in order when the test says, as the main thread would
    private val posted = ArrayDeque<() -> Unit>()
    private val model = ComputeScreenModel(post = { posted += it }, settings = ComputeScreenSettings.default().copy(redeemCodeMaxCharCount = 12))

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    // the network's amounts in force: under $5 add 20 credits, at most $100 a month
    private val inForce = ComputeThresholdAmounts(belowNanoUsd = 5_000_000_000, packCredits = 20, monthLimitNanoUsd = 100_000_000_000)

    private val days = listOf("2026-12-02", "2026-12-03", "2026-12-04", "2026-12-05", "2026-12-06", "2026-12-07", "2026-12-08")

    private fun account(
        mayBuy: Boolean = true,
        salesOpen: Boolean = true,
        threshold: ComputeThreshold? = ComputeThreshold(false, 5_000_000_000, 20, 100_000_000_000, ""),
        monthly: ComputeMonthly? = null,
    ) = ComputeAccount(
        balanceNanoUsd = 12_400_000_000,
        availableNanoUsd = 11_900_000_000,
        heldNanoUsd = 500_000_000,
        promoNanoUsd = 0,
        state = ComputeAccountState.ACTIVE,
        threshold = threshold,
        monthly = monthly,
        mayBuy = mayBuy,
        salesOpen = salesOpen,
        atRiskEnclaveCount = 0,
    )

    private val spend = ComputeSpend(days = days, firstChargeDay = "2026-11-20", heldNanoUsd = 0, lines = listOf())

    private fun terms(mayAccept: Boolean = true, accepted: Boolean = false, current: Boolean = false) = ComputeTerms(
        clauseVersion = 3,
        clauseText = "Searches go to the search provider with the query alone.",
        accepted = listOf(),
        mayAccept = mayAccept,
        searchAccepted = accepted,
        searchCurrent = current,
    )

    // shown over compute, with every read answered
    private fun ready(compute: FakeCompute, account: ComputeAccount = account(), terms: ComputeTerms = terms()) {
        model.setTarget(SidecarHostState.Online, compute)
        model.setVisible(true)
        compute.answer("balance", ComputeRead.Ok(account))
        compute.answer("spend:model", ComputeRead.Ok(spend))
        compute.answer("spend:agent", ComputeRead.Ok(spend))
        compute.answer("terms", ComputeRead.Ok(terms))
        drain()
        compute.calls.clear()
    }

    @Test
    fun countdownReadsOnlyTheVisibleBalanceAtDayBoundariesAndExpiry() {
        val compute = FakeCompute()
        val deadline = 1_800_000_000_000L
        val day = java.util.concurrent.TimeUnit.DAYS.toMillis(1)
        val warning = ComputeStorageWarning(deadline, 2, true)
        val suspended = account().copy(state = ComputeAccountState.SUSPENDED, storageWarning = warning)
        ready(compute, suspended)
        assertEquals(day, warning.refreshDelayMillis(deadline - 2 * day))
        assertEquals(1L, warning.refreshDelayMillis(deadline - day - 1))
        assertEquals(0L, warning.refreshDelayMillis(deadline - day))
        val last = warning.copy(daysLeft = 1)
        model.refreshStorageWarning(last)
        assertEquals(emptyList<String>(), compute.calls)
        model.refreshStorageWarning(warning)
        assertEquals(ComputePart.Ready(suspended.copy(storageWarning = null)), model.ui.account)
        compute.answer("balance", ComputeRead.Ok(suspended.copy(storageWarning = last)))
        drain()
        assertEquals(1L, last.refreshDelayMillis(deadline - 1))
        assertEquals(0L, last.refreshDelayMillis(deadline))
        model.refreshStorageWarning(last)
        assertEquals(ComputePart.Ready(suspended.copy(storageWarning = null)), model.ui.account)
        model.setVisible(false)
        model.refreshStorageWarning(last)
        assertEquals(listOf("balance", "balance"), compute.calls)
        assertNull(model.ui.openUrl)
        assertNull(model.ui.sheet)
    }

    @Test
    fun billingWarningsDisappearDuringRefreshAndNeverStartAnAct() {
        val compute = FakeCompute()
        val warning = ComputeStorageWarning(1_800_000_000_000L, 7, false)
        val suspended = account(salesOpen = false).copy(state = ComputeAccountState.SUSPENDED, storageWarning = warning)
        ready(compute, suspended)
        assertEquals(ComputePart.Ready(suspended), model.ui.account)
        assertNull(model.ui.sheet)
        assertNull(model.ui.openUrl)

        model.balanceChanged()
        assertEquals(ComputePart.Ready(suspended.copy(storageWarning = null)), model.ui.account)
        // A later event overtakes the pending reply, which cannot restore the old warning.
        model.balanceChanged()
        compute.answer("balance", ComputeRead.Ok(suspended))
        drain()
        assertEquals(ComputePart.Ready(suspended.copy(storageWarning = null)), model.ui.account)
        compute.answer("balance", ComputeRead.Ok(account()))
        drain()
        assertEquals(ComputePart.Ready(account()), model.ui.account)
        assertEquals(listOf("balance", "balance"), compute.calls)
        assertNull(model.ui.sheet)
        assertNull(model.ui.openUrl)
    }

    @Test
    fun anOldDevicesBillingWarningCannotFollowAnAccountChange() {
        val first = FakeCompute()
        val second = FakeCompute()
        val suspended = account().copy(
            state = ComputeAccountState.SUSPENDED,
            storageWarning = ComputeStorageWarning(1_800_000_000_000L, 1, true),
        )
        ready(first, suspended)
        model.balanceChanged()
        model.setTarget(SidecarHostState.Online, second)
        first.answer("balance", ComputeRead.Ok(suspended))
        drain()
        assertEquals(ComputePart.Loading, model.ui.account)
        second.answer("balance", ComputeRead.Ok(account(mayBuy = false)))
        drain()
        assertEquals(ComputePart.Ready(account(mayBuy = false)), model.ui.account)
        assertEquals(listOf("balance", "spend:model", "spend:agent", "terms"), second.calls)
        assertNull(model.ui.openUrl)
        assertNull(model.ui.sheet)
    }

    @Test
    fun readsEverythingOnlyWhileItShowsAndAgainAtEachAppearance() {
        val compute = FakeCompute()
        model.setTarget(SidecarHostState.Online, compute)
        // not shown: nothing is read
        assertEquals(listOf<String>(), compute.calls)
        model.setVisible(true)
        assertEquals(listOf("balance", "spend:model", "spend:agent", "terms"), compute.calls)
        assertEquals(ComputePart.Loading, model.ui.account)
        compute.answer("balance", ComputeRead.Ok(account()))
        compute.answer("spend:model", ComputeRead.Ok(spend))
        compute.answer("spend:agent", ComputeRead.Failed(""))
        compute.answer("terms", ComputeRead.Refused("forbidden"))
        drain()
        assertEquals(ComputePart.Ready(account()), model.ui.account)
        assertEquals(ComputePart.Ready(spend), model.ui.spendByModel)
        assertEquals(ComputePart.Failed(""), model.ui.spendByAgent)
        assertEquals(ComputePart.Failed("forbidden"), model.ui.terms)
        compute.calls.clear()
        // a purchase in the browser shows when the person comes back (AN-7: no change listener)
        model.setVisible(false)
        assertEquals(listOf<String>(), compute.calls)
        model.setVisible(true)
        assertEquals(listOf("balance", "spend:model", "spend:agent", "terms"), compute.calls)
        // what shows stays while it is read again; a failure shows loading on the way
        assertEquals(ComputePart.Ready(account()), model.ui.account)
        assertEquals(ComputePart.Loading, model.ui.spendByAgent)
    }

    @Test
    fun retryReadsAgainOnlyWhatFailed() {
        val compute = FakeCompute()
        model.setTarget(SidecarHostState.Online, compute)
        model.setVisible(true)
        compute.answer("balance", ComputeRead.Failed(""))
        compute.answer("spend:model", ComputeRead.Ok(spend))
        compute.answer("spend:agent", ComputeRead.Ok(spend))
        compute.answer("terms", ComputeRead.Ok(terms()))
        drain()
        compute.calls.clear()
        model.retry()
        assertEquals(listOf("balance"), compute.calls)
        assertEquals(ComputePart.Loading, model.ui.account)
        // a read on its way is not asked twice
        model.retry()
        assertEquals(listOf("balance"), compute.calls)
    }

    @Test
    fun anAnswerForAnEarlierSidecarIsDropped() {
        val first = FakeCompute()
        val second = FakeCompute()
        model.setTarget(SidecarHostState.Online, first)
        model.setVisible(true)
        model.setTarget(SidecarHostState.Online, second)
        assertEquals(listOf("balance", "spend:model", "spend:agent", "terms"), second.calls)
        first.answer("balance", ComputeRead.Ok(account()))
        drain()
        assertEquals(ComputePart.Loading, model.ui.account)
        second.answer("balance", ComputeRead.Ok(account(mayBuy = false)))
        drain()
        assertEquals(ComputePart.Ready(account(mayBuy = false)), model.ui.account)
    }

    @Test
    fun theHostsStateShowsAndASignOutForgetsWhatWasHeld() {
        val compute = FakeCompute()
        ready(compute)
        // paused: what the screen holds stays under the host's words
        model.setTarget(SidecarHostState.Paused, compute)
        assertEquals(SidecarHostState.Paused, model.ui.host)
        assertEquals(ComputePart.Ready(account()), model.ui.account)
        // back: read again
        model.setTarget(SidecarHostState.Online, compute)
        assertNull(model.ui.host)
        assertEquals(listOf("balance", "spend:model", "spend:agent", "terms"), compute.calls)
        // signed out: nothing of the network's is kept
        model.setTarget(SidecarHostState.NotSignedIn, null)
        assertEquals(ComputeUi(host = SidecarHostState.NotSignedIn), model.ui)
    }

    @Test
    fun addCreditOpensCheckoutsHttpsUrlOnce() {
        val compute = FakeCompute()
        ready(compute)
        model.openAddCredit()
        assertEquals(listOf("packs"), compute.calls)
        val packs = listOf(ComputePack(10, false), ComputePack(25, false), ComputePack(25, true))
        compute.answer("packs", ComputeRead.Ok(packs))
        drain()
        // auto-renew's amounts as the network holds them, for the card a purchase saves
        assertEquals(ComputeSheet.AddCredit(packs = ComputePart.Ready(packs), amounts = inForce), model.ui.sheet)
        // a pack not offered is not bought
        model.checkout(ComputePack(500, false))
        assertEquals(listOf("packs"), compute.calls)
        // auto-renew turned on in the same act
        model.setCheckoutThreshold(true)
        model.checkout(ComputePack(10, false))
        val request = ComputeCheckoutRequest.Pack(10, threshold = true, amounts = inForce)
        assertEquals("checkout:$request", compute.calls.last())
        assertEquals(true, (model.ui.sheet as ComputeSheet.AddCredit).opening)
        // the sheet waits for the url: it does not close mid-way
        model.dismissSheet()
        assertTrue(model.ui.sheet is ComputeSheet.AddCredit)
        compute.answer("checkout:$request", ComputeRead.Ok("https://checkout.test/pay/cs_test_1"))
        drain()
        assertNull(model.ui.sheet)
        assertEquals("https://checkout.test/pay/cs_test_1", model.ui.openUrl)
        model.urlOpened()
        assertNull(model.ui.openUrl)
        // the monthly plan is its own request
        model.openAddCredit()
        compute.answer("packs", ComputeRead.Ok(packs))
        drain()
        model.checkout(ComputePack(25, true))
        assertEquals("checkout:${ComputeCheckoutRequest.Monthly(25)}", compute.calls.last())
    }

    @Test
    fun aCheckoutUrlThatIsNotHttpsOrARefusalStaysOnTheSheet() {
        val compute = FakeCompute()
        ready(compute)
        model.openAddCredit()
        val packs = listOf(ComputePack(10, false))
        compute.answer("packs", ComputeRead.Ok(packs))
        drain()
        val request = ComputeCheckoutRequest.Pack(10, threshold = false)
        for (url in listOf("http://checkout.test/pay", "intent://checkout.test/pay", "https:///pay", "not a url")) {
            model.checkout(ComputePack(10, false))
            compute.answer("checkout:$request", ComputeRead.Ok(url))
            drain()
            assertEquals(url, ComputeSheet.AddCredit(packs = ComputePart.Ready(packs), error = "", amounts = inForce), model.ui.sheet)
            assertNull(model.ui.openUrl)
        }
        model.checkout(ComputePack(10, false))
        compute.answer("checkout:$request", ComputeRead.Refused("sales_closed"))
        drain()
        assertEquals(ComputeSheet.AddCredit(packs = ComputePart.Ready(packs), error = "sales_closed", amounts = inForce), model.ui.sheet)
    }

    @Test
    fun oneWhoMayNotBuyIsOfferedNothingToBuyOrChange() {
        for (account in listOf(account(mayBuy = false), account(salesOpen = false))) {
            val compute = FakeCompute()
            ready(compute, account = account)
            model.openAddCredit()
            model.openRedeem()
            model.setThreshold(true)
            model.openAutoRenew(Locale.US)
            model.saveAutoRenew()
            model.stopMonthly()
            assertNull(model.ui.sheet)
            assertEquals(listOf<String>(), compute.calls)
        }
    }

    @Test
    fun redeemSendsTheCodeTrimmedAndReadsTheBalanceAndSpendAgain() {
        val compute = FakeCompute()
        ready(compute)
        model.openRedeem()
        // the field holds settings' longest code
        model.editCode("SPRING-2026-EXTRA")
        assertEquals("SPRING-2026-", (model.ui.sheet as ComputeSheet.Redeem).code)
        model.editCode("  SPRING-26 ")
        model.redeem()
        assertEquals(listOf("redeem:SPRING-26"), compute.calls)
        compute.answer("redeem:SPRING-26", ComputeRead.Refused("code_unknown"))
        drain()
        assertEquals(ComputeSheet.Redeem(code = "  SPRING-26 ", error = "code_unknown"), model.ui.sheet)
        model.editCode("SPRING-27")
        assertNull((model.ui.sheet as ComputeSheet.Redeem).error)
        model.redeem()
        val redemption = ComputeRedemption(creditNanoUsd = 5_000_000_000, expireTime = "2027-01-08T00:00:00Z")
        compute.answer("redeem:SPRING-27", ComputeRead.Ok(redemption))
        drain()
        assertNull(model.ui.sheet)
        assertEquals(ComputeNotice.Redeemed(redemption), model.ui.notice)
        assertEquals(listOf("redeem:SPRING-26", "redeem:SPRING-27", "balance", "spend:model"), compute.calls)
        // an empty code is not sent
        model.openRedeem()
        model.editCode("   ")
        model.redeem()
        assertEquals(4, compute.calls.size)
    }

    @Test
    fun autoRenewWithoutASavedCardOpensAddCreditWithItOn() {
        val compute = FakeCompute()
        ready(compute)
        model.setThreshold(true)
        assertEquals(listOf("threshold:true"), compute.calls)
        assertTrue(model.ui.changingAutoRenew)
        // one change at a time
        model.setThreshold(true)
        assertEquals(1, compute.waiting("threshold:true"))
        compute.answer("threshold:true", ComputeRead.Refused(ComputeJson.REFUSAL_CARD_REQUIRED))
        drain()
        assertEquals(ComputeSheet.AddCredit(threshold = true, cardRequired = true, amounts = inForce), model.ui.sheet)
        assertEquals(listOf("threshold:true", "packs"), compute.calls)
    }

    @Test
    fun autoRenewsAmountsShowAsTheNetworkHoldsThemAndGoOnlyWithinTheirBounds() {
        val compute = FakeCompute()
        val on = ComputeThreshold(true, 5_500_000_000, 20, 100_000_000_000, "")
        ready(compute, account = account(threshold = on))
        // in the locale's decimal sign, whole dollars bare
        model.openAutoRenew(Locale.GERMANY)
        val opened = model.ui.sheet as ComputeSheet.AutoRenew
        assertEquals(listOf("5,50", "20", "100"), listOf(opened.below, opened.pack, opened.limit))
        assertEquals(false, opened.turningOn)
        assertEquals(on.amounts(), opened.check.amounts)
        model.dismissSheet()
        model.openAutoRenew(Locale.US)
        assertEquals("5.50", (model.ui.sheet as ComputeSheet.AutoRenew).below)
        // a T of nothing, a P of part of a credit and an L under a dollar are each outside: nothing is sent
        model.editAutoRenew(ComputeAmountField.BELOW, "0")
        model.editAutoRenew(ComputeAmountField.PACK, "20.5")
        model.editAutoRenew(ComputeAmountField.LIMIT, "0.99")
        val outside = model.ui.sheet as ComputeSheet.AutoRenew
        assertEquals(setOf(ComputeAmountField.BELOW, ComputeAmountField.PACK, ComputeAmountField.LIMIT), outside.check.outside)
        assertNull(outside.check.amounts)
        model.saveAutoRenew()
        assertEquals(listOf<String>(), compute.calls)
        // within them: sent, the sheet held while it goes
        model.editAutoRenew(ComputeAmountField.BELOW, "7.5")
        model.editAutoRenew(ComputeAmountField.PACK, "50")
        // the field holds settings' longest amount
        model.editAutoRenew(ComputeAmountField.LIMIT, "300.00000000000")
        assertEquals("300.00000000", (model.ui.sheet as ComputeSheet.AutoRenew).limit)
        model.editAutoRenew(ComputeAmountField.LIMIT, "300")
        model.saveAutoRenew()
        val typed = ComputeThresholdAmounts(belowNanoUsd = 7_500_000_000, packCredits = 50, monthLimitNanoUsd = 300_000_000_000)
        assertEquals(listOf("amounts:$typed"), compute.calls)
        assertEquals(true, (model.ui.sheet as ComputeSheet.AutoRenew).saving)
        model.saveAutoRenew()
        model.editAutoRenew(ComputeAmountField.PACK, "10")
        model.dismissSheet()
        assertEquals(1, compute.waiting("amounts:$typed"))
        assertEquals("50", (model.ui.sheet as ComputeSheet.AutoRenew).pack)
        // out of the ledger's own bounds: said on the sheet, the fields kept
        compute.answer("amounts:$typed", ComputeRead.Refused(ComputeJson.REFUSAL_BAD_REQUEST))
        drain()
        val refused = model.ui.sheet as ComputeSheet.AutoRenew
        assertEquals(ComputeJson.REFUSAL_BAD_REQUEST, refused.error)
        assertEquals(false, refused.saving)
        assertEquals(listOf("amounts:$typed", "balance"), compute.calls)
        compute.answer("balance", ComputeRead.Ok(account(threshold = on)))
        drain()
        // a failure is said too; an edit clears what was said
        model.saveAutoRenew()
        compute.answer("amounts:$typed", ComputeRead.Failed(""))
        drain()
        assertEquals("", (model.ui.sheet as ComputeSheet.AutoRenew).error)
        model.editAutoRenew(ComputeAmountField.PACK, "50")
        assertNull((model.ui.sheet as ComputeSheet.AutoRenew).error)
        compute.answer("balance", ComputeRead.Ok(account(threshold = on)))
        drain()
        // taken: the sheet closes and the balance shows them
        model.saveAutoRenew()
        compute.answer("amounts:$typed", ComputeRead.Ok(Unit))
        drain()
        assertNull(model.ui.sheet)
        assertEquals("balance", compute.calls.last())
    }

    @Test
    fun turningAutoRenewOnWithAnothersCardOpensAddCreditAtTheAmountsTyped() {
        val compute = FakeCompute()
        ready(compute)
        // off: its amounts show before it turns on
        model.openAutoRenew(Locale.US)
        val opened = model.ui.sheet as ComputeSheet.AutoRenew
        assertEquals(true, opened.turningOn)
        assertEquals(listOf("5", "20", "100"), listOf(opened.below, opened.pack, opened.limit))
        model.editAutoRenew(ComputeAmountField.LIMIT, "250")
        model.saveAutoRenew()
        val typed = inForce.copy(monthLimitNanoUsd = 250_000_000_000)
        // only the card's holder may: a purchase with it on saves the person's own, at what they typed
        compute.answer("amounts:$typed", ComputeRead.Refused(ComputeJson.REFUSAL_CARD_REQUIRED))
        drain()
        assertEquals(ComputeSheet.AddCredit(threshold = true, cardRequired = true, amounts = typed), model.ui.sheet)
        assertEquals(listOf("amounts:$typed", "packs", "balance"), compute.calls)
        val packs = listOf(ComputePack(10, false))
        compute.answer("packs", ComputeRead.Ok(packs))
        drain()
        model.checkout(packs[0])
        assertEquals("checkout:${ComputeCheckoutRequest.Pack(10, threshold = true, amounts = typed)}", compute.calls.last())
        // a network with no amounts yet opens empty, for the person to fill
        val bare = FakeCompute()
        ready(bare, account = account(threshold = null))
        model.openAutoRenew(Locale.US)
        val empty = model.ui.sheet as ComputeSheet.AutoRenew
        assertEquals(listOf("", "", ""), listOf(empty.below, empty.pack, empty.limit))
        assertNull(empty.check.amounts)
    }

    @Test
    fun aStoresMonthlyPlanIsNotEndedHere() {
        for (market in listOf(ComputeMarket.APP_STORE, ComputeMarket.GOOGLE_PLAY, ComputeMarket.OTHER)) {
            val compute = FakeCompute()
            ready(compute, account = account(monthly = ComputeMonthly(on = true, credits = 25, market = market)))
            model.stopMonthly()
            assertEquals(listOf<String>(), compute.calls)
            assertEquals(false, model.ui.changingAutoRenew)
        }
    }

    @Test
    fun anActDuringAReadReadsOnceMoreAfterIt() {
        val compute = FakeCompute()
        ready(compute)
        model.openRedeem()
        model.editCode("SPRING-27")
        model.redeem()
        val redemption = ComputeRedemption(creditNanoUsd = 5_000_000_000, expireTime = "2027-01-08T00:00:00Z")
        compute.answer("redeem:SPRING-27", ComputeRead.Ok(redemption))
        drain()
        assertEquals(1, compute.waiting("balance"))
        // auto-renew turned on while that read is on its way, whose answer may predate it
        model.setThreshold(true)
        compute.answer("threshold:true", ComputeRead.Ok(Unit))
        drain()
        // not asked twice at once
        assertEquals(1, compute.waiting("balance"))
        compute.answer("balance", ComputeRead.Ok(account()))
        drain()
        // but once more after it
        assertEquals(1, compute.waiting("balance"))
        val on = account(threshold = ComputeThreshold(true, 5_000_000_000, 20, 100_000_000_000, ""))
        compute.answer("balance", ComputeRead.Ok(on))
        drain()
        assertEquals(ComputePart.Ready(on), model.ui.account)
        assertEquals(0, compute.waiting("balance"))
        assertEquals(listOf("redeem:SPRING-27", "balance", "spend:model", "threshold:true", "balance"), compute.calls)
    }

    @Test
    fun anAutoRenewChangeRefusedOrTakenReadsTheBalanceAgain() {
        val compute = FakeCompute()
        ready(compute, account = account(threshold = ComputeThreshold(true, 5_000_000_000, 20, 100_000_000_000, "")))
        model.setThreshold(false)
        compute.answer("threshold:false", ComputeRead.Refused("forbidden"))
        drain()
        assertEquals(ComputeNotice.Refused(ComputeAct.AUTO_RENEW, "forbidden"), model.ui.notice)
        assertEquals(listOf("threshold:false", "balance"), compute.calls)
        compute.answer("balance", ComputeRead.Ok(account()))
        drain()
        model.setThreshold(true)
        compute.answer("threshold:true", ComputeRead.Ok(Unit))
        drain()
        assertNull(model.ui.notice)
        assertEquals("balance", compute.calls.last())
    }

    @Test
    fun endingTheMonthlyPlanReadsTheBalanceAgain() {
        val compute = FakeCompute()
        ready(compute, account = account(monthly = ComputeMonthly(on = true, credits = 25)))
        model.stopMonthly()
        compute.answer("stopMonthly", ComputeRead.Failed(""))
        drain()
        assertEquals(ComputeNotice.Refused(ComputeAct.MONTHLY, ""), model.ui.notice)
        assertEquals(listOf("stopMonthly", "balance"), compute.calls)
        model.dismissNotice()
        assertNull(model.ui.notice)
    }

    @Test
    fun theSearchClauseIsAcceptedAtTheVersionShownByOneWhoMay() {
        val compute = FakeCompute()
        ready(compute)
        model.acceptTerms()
        assertEquals(listOf("accept:3"), compute.calls)
        assertTrue(model.ui.accepting)
        compute.answer("accept:3", ComputeRead.Refused(ComputeJson.REFUSAL_TERMS_CHANGED))
        drain()
        // changed meanwhile: the new text is read for the person to read first
        assertEquals(ComputeNotice.Refused(ComputeAct.ACCEPT, ComputeJson.REFUSAL_TERMS_CHANGED), model.ui.notice)
        assertEquals(listOf("accept:3", "terms"), compute.calls)
        // a member who may not accept, and a clause accepted at this version, send nothing
        for (shown in listOf(terms(mayAccept = false), terms(accepted = true, current = true))) {
            val other = FakeCompute()
            ready(other, terms = shown)
            model.acceptTerms()
            assertEquals(listOf<String>(), other.calls)
        }
    }

    @Test
    fun theSpendWindowIsThePersonsChoiceAndOutlivesASidecarChange() {
        val compute = FakeCompute()
        ready(compute)
        model.setWindow(ComputeWindow.ALL)
        model.setTarget(SidecarHostState.Online, FakeCompute())
        assertEquals(ComputeWindow.ALL, model.ui.window)
        assertEquals(ComputePart.Loading, model.ui.account)
    }

    @Test
    fun aClosedModelAsksNothingAndDropsWhatArrives() {
        val compute = FakeCompute()
        model.setTarget(SidecarHostState.Online, compute)
        model.setVisible(true)
        model.close()
        compute.answer("balance", ComputeRead.Ok(account()))
        drain()
        assertEquals(ComputePart.Loading, model.ui.account)
        model.retry()
        model.openRedeem()
        assertEquals(4, compute.calls.size)
    }
}
