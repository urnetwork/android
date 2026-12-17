package com.bringyour.network.ui.wallet

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The disconnect dialog closed while its request runs (owner decision 8):
 * leaving doesn't cancel a keyed call, and its late answer still applies.
 * The dialog used to drop any answer that came after it closed, so a
 * disconnect that happened never read the card again, and a code that was
 * sent was forgotten, so the next open asked for another, which voids it.
 *
 * The source holds each answer until the test gives it; the scope runs each
 * step at once.
 */
class WalletDisconnectLateAnswerTest {

    private class HeldSource : EarningsProtocolSource by NoProtocolSource {
        val codeAnswer = CompletableDeferred<SnWalletDisconnectAnswer>()
        val disconnectAnswer = CompletableDeferred<SnWalletDisconnectAnswer>()

        override fun hasNetworkCredential(): Boolean = true

        override suspend fun walletDisconnectCode(): Result<SnWalletDisconnectAnswer> =
            Result.success(codeAnswer.await())

        override suspend fun walletDisconnect(code: String): Result<SnWalletDisconnectAnswer> =
            Result.success(disconnectAnswer.await())
    }

    private val sentTo = listOf("o***@example.com")

    private fun flow(source: HeldSource) =
        WalletDisconnectFlow(CoroutineScope(Dispatchers.Unconfined), { source }, { 1_000_000L }, {})

    @Test
    fun aCodeSentAfterTheDialogClosedIsWhereItReopens() {
        val source = HeldSource()
        val flow = flow(source)

        flow.open()
        flow.sendCode()
        flow.close()
        assertNull(flow.dialog.value)

        source.codeAnswer.complete(SnWalletDisconnectAnswer.CodeSent(sentTo))
        assertNull("the dialog stays closed", flow.dialog.value)

        flow.open()
        assertEquals(
            "the next open is the code's step, not a second code that voids it",
            WalletDisconnectDialogState.EnterCode(sentTo = sentTo),
            flow.dialog.value,
        )
    }

    @Test
    fun aDisconnectAnsweredAfterTheDialogClosedReadsTheCardAgain() {
        val source = HeldSource()
        val flow = flow(source)
        var disconnected = 0
        flow.onDisconnected = { disconnected += 1 }
        source.codeAnswer.complete(SnWalletDisconnectAnswer.CodeSent(sentTo))

        flow.open()
        flow.sendCode()
        flow.disconnect("123456")
        flow.close()
        source.disconnectAnswer.complete(SnWalletDisconnectAnswer.Disconnected)

        assertEquals(1, disconnected)
        assertNull(flow.dialog.value)
        flow.open()
        assertEquals("a finished dialog opens anew", WalletDisconnectDialogState.Confirm(), flow.dialog.value)
    }
}
