package com.bringyour.network.ui.wallet

import com.bringyour.network.ui.shared.models.API_RETRY_SHORTLY_HOLD_MILLIS
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The payout wallet's disconnect dialog (android audit AND-6, AND-8, AND-13;
 * owner 2026-12-14). A disconnect whose answer was lost said "Something went
 * wrong."; if it had disconnected, the next tap was told "That code expired
 * or was already used. Ask for a new one", on a payout-security action. A
 * code request whose answer was lost said the same, and "Email me a code"
 * then voided a code that may still have been on its way.
 *
 * The source answers as SdkProtocolSource does over the sdk's re-check
 * (snWalletDisconnectAndRecheck) and the sdk's kind of a failed code request;
 * its rules are the sdk's, pinned by its Go tests. The scope runs each step
 * at once, and the clock is injected.
 */
class WalletDisconnectFlowTest {

    private class Clock(var nowMillis: Long = 1_000_000L)

    private class FakeSource : EarningsProtocolSource by NoProtocolSource {
        val calls = mutableListOf<String>()
        var credential = true
        val codeAnswers = ArrayDeque<SnWalletDisconnectAnswer>()
        val disconnectAnswers = ArrayDeque<SnWalletDisconnectAnswer>()
        var read: SnWalletDisconnectRead? = SnWalletDisconnectRead(disconnectable = true, hasWallet = true)

        override fun hasNetworkCredential(): Boolean = credential

        override suspend fun walletDisconnectCode(): Result<SnWalletDisconnectAnswer> {
            calls += "code"
            return Result.success(codeAnswers.removeFirstOrNull() ?: SnWalletDisconnectAnswer.Failed(Sdk.ApiErrorKindFailed))
        }

        override suspend fun walletDisconnect(code: String): Result<SnWalletDisconnectAnswer> {
            calls += "disconnect:$code"
            return Result.success(disconnectAnswers.removeFirstOrNull() ?: SnWalletDisconnectAnswer.Failed(Sdk.ApiErrorKindFailed))
        }

        override suspend fun fetchWallet(): Result<SnWalletState?> {
            calls += "fetchWallet"
            return Result.success(null)
        }

        override fun walletDisconnectRead(): SnWalletDisconnectRead? = read
    }

    private val sentTo = listOf("o***@example.com")
    private val codeExpired = SnWalletDisconnectAnswer.Refused(
        Sdk.SnWalletDisconnectErrorCodeCodeExpired,
        "That code expired or was already used.",
    )

    private class Events {
        var disconnected = 0
        var walletGone = 0
    }

    private fun flow(source: FakeSource, clock: Clock = Clock(), events: Events = Events()) =
        WalletDisconnectFlow(CoroutineScope(Dispatchers.Unconfined), { source }, { clock.nowMillis }, {}).apply {
            onDisconnected = { events.disconnected += 1 }
            onWalletGone = { events.walletGone += 1 }
        }

    // the dialog on its code step
    private fun onCode(source: FakeSource, clock: Clock = Clock(), events: Events = Events()): WalletDisconnectFlow {
        val flow = flow(source, clock, events)
        source.codeAnswers += SnWalletDisconnectAnswer.CodeSent(sentTo)
        flow.open()
        flow.sendCode()
        assertEquals(WalletDisconnectDialogState.EnterCode(sentTo = sentTo), flow.dialog.value)
        source.calls.clear()
        return flow
    }

    @Test
    fun aDisconnectThatCannotBeConfirmedKeepsTheCodeStep() {
        val source = FakeSource()
        val flow = onCode(source)
        source.disconnectAnswers += SnWalletDisconnectAnswer.OutcomeUnknown(Sdk.ApiErrorKindOutcomeUnknown)

        flow.disconnect("123456")

        assertEquals(
            WalletDisconnectDialogState.EnterCode(sentTo = sentTo, error = WalletDisconnectError.outcomeUnknown),
            flow.dialog.value,
        )
    }

    @Test
    fun codeExpiredAfterAnUnknownDisconnectReadsTheWalletAndIsADisconnect() {
        val source = FakeSource()
        val events = Events()
        val flow = onCode(source, events = events)
        source.disconnectAnswers += SnWalletDisconnectAnswer.OutcomeUnknown(Sdk.ApiErrorKindOutcomeUnknown)
        // the first copy disconnected, using the code up: the retry is told it expired
        source.disconnectAnswers += codeExpired

        flow.disconnect("123456")
        source.read = SnWalletDisconnectRead(disconnectable = false, hasWallet = false)
        flow.disconnect("123456")

        assertEquals(listOf("disconnect:123456", "disconnect:123456", "fetchWallet"), source.calls)
        assertNull("a disconnect that happened is never \"code expired\"", flow.dialog.value)
        assertEquals(1, events.disconnected)
    }

    @Test
    fun codeExpiredWithTheWalletStillThereAsksForANewCode() {
        val source = FakeSource()
        val flow = onCode(source)
        source.disconnectAnswers += SnWalletDisconnectAnswer.OutcomeUnknown(Sdk.ApiErrorKindOutcomeUnknown)
        source.disconnectAnswers += codeExpired

        flow.disconnect("123456")
        flow.disconnect("123456")

        assertEquals(
            WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.of(codeExpired)),
            flow.dialog.value,
        )
    }

    @Test
    fun aCodeRequestWithNoAnswerWaitsForTheCodeBeforeSendingAnother() {
        val source = FakeSource()
        val clock = Clock()
        val flow = flow(source, clock)
        source.codeAnswers += SnWalletDisconnectAnswer.OutcomeUnknown(Sdk.ApiErrorKindInProgress)
        source.codeAnswers += SnWalletDisconnectAnswer.CodeSent(sentTo)

        flow.open()
        flow.sendCode()

        val unconfirmed = WalletDisconnectDialogState.EnterCode(
            sentTo = emptyList(),
            codeUnconfirmed = true,
            resendAtMillis = clock.nowMillis + WalletDisconnectFlow.CODE_RESEND_AFTER_UNKNOWN_MILLIS,
        )
        assertEquals(unconfirmed, flow.dialog.value)

        flow.sendCode()
        assertEquals("a second code would void one still on its way", listOf("code"), source.calls)

        clock.nowMillis += WalletDisconnectFlow.CODE_RESEND_AFTER_UNKNOWN_MILLIS
        flow.sendCode()
        assertEquals(listOf("code", "code"), source.calls)
        assertEquals(WalletDisconnectDialogState.EnterCode(sentTo = sentTo), flow.dialog.value)
    }

    @Test
    fun aCodeArrivingAfterAnUnconfirmedRequestDisconnects() {
        val source = FakeSource()
        val events = Events()
        val flow = flow(source, events = events)
        source.codeAnswers += SnWalletDisconnectAnswer.OutcomeUnknown(Sdk.ApiErrorKindOutcomeUnknown)
        source.disconnectAnswers += SnWalletDisconnectAnswer.Disconnected

        flow.open()
        flow.sendCode()
        flow.disconnect("123456")

        assertNull(flow.dialog.value)
        assertEquals(1, events.disconnected)
    }

    @Test
    fun aBusyServerSaysSoAndHoldsTheRequest() {
        val source = FakeSource()
        val clock = Clock()
        val flow = flow(source, clock)
        source.codeAnswers += SnWalletDisconnectAnswer.Failed(Sdk.ApiErrorKindRetryShortly, 1_000)

        flow.open()
        flow.sendCode()
        assertEquals(WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.busy), flow.dialog.value)
        assertEquals(API_RETRY_SHORTLY_HOLD_MILLIS, flow.holdWaitMillis())

        flow.sendCode()
        assertEquals(listOf("code"), source.calls)
    }

    @Test
    fun withoutTheNetworkCredentialNothingIsSent() {
        val source = FakeSource().apply { credential = false }
        val flow = flow(source)

        flow.open()
        flow.sendCode()

        assertEquals(emptyList<String>(), source.calls)
        assertEquals(WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.signInAgain), flow.dialog.value)
    }
}
