package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Top 200 spot's approval in a wallet (Top200WalletFlow): the claim's own
 * message goes to the wallet and only a signature over it goes to the sdk; a
 * return is the spot's only for a session of the fleet purpose; and backing
 * out changes nothing. The addresses and signatures are made up.
 */
class Top200WalletFlowTest {

    private class FakeSession(
        override val walletId: String,
        override val message: String,
        val address: String,
        override val transport: String,
        override val purpose: String = BittensorWallets.PURPOSE_FLEET,
    ) : BittensorProofSession {
        var outcome: BittensorProofOutcome? = null
        var stillWaits = false
        private fun proof(signature: String) = BittensorProofOutcome.Proven(
            BittensorProof(walletId = walletId, purpose = purpose, address = address, message = message, signature = signature)
        )
        override fun handleSignature(address: String, signature: String, nowMillis: Long) = outcome ?: proof(signature)
        override fun bridgeUrl(): String = "https://ur.io/bittensor-connect"
        override fun handleBridgeReturn(uri: String, nowMillis: Long) = outcome ?: proof("signed by the page")
        override val waitingForReturn: Boolean get() = stillWaits
    }

    private val bridgeReturns = BittensorBridgeReturns()
    private val sessions = mutableListOf<FakeSession>()
    private val submitted = mutableListOf<String>()
    private var claim = Top200ClaimUi(walletMessage = "authorize hotkey", walletAddress = "5Coldkey")
    private var sessionRefused = false

    private val flow = Top200WalletFlow(
        claim = { claim },
        startSession = { walletId, message, address ->
            if (sessionRefused) {
                null
            } else {
                FakeSession(
                    walletId,
                    message,
                    address,
                    if (walletId == BittensorWallets.WALLET_CONNECT) BittensorWallets.TRANSPORT_BROWSER_BRIDGE else BittensorWallets.TRANSPORT_MANUAL,
                ).also { sessions.add(it) }
            }
        },
        submitSignature = { submitted.add(it) },
        proofFlow = BittensorProofFlow(bridgeReturns, nowMillis = { 1_000L }),
    )

    private fun returned(): SnConsentReturn? =
        top200WalletReturn(bittensorReturnAction("ur://bittensor-sign-message?purpose=fleet", 2_000L, bridgeReturns), bridgeReturns)

    @Test
    fun aPastedSignatureOverTheClaimsMessageGoesToTheSdk() {
        flow.start()
        flow.choose(BittensorWallets.TALISMAN) { error("no page for a pasted signature") }
        val signing = flow.proofFlow.stage.value as BittensorProofStage.Signing
        assertEquals("authorize hotkey", signing.session.message)
        // the key that has to sign is known, so its address is there already
        assertEquals("5Coldkey", signing.address)
        flow.proofFlow.updateSignature("0xsigned")
        flow.submit()
        assertEquals(listOf("0xsigned"), submitted)
        assertEquals(BittensorProofStage.Hidden, flow.proofFlow.stage.value)
        assertNull(flow.refusal.value)
    }

    @Test
    fun aWalletPagesReturnGoesToTheSdkOnce() {
        flow.start()
        val opened = mutableListOf<String>()
        flow.choose(BittensorWallets.WALLET_CONNECT) { opened.add(it) }
        assertEquals(1, opened.size)
        assertEquals(BittensorProofStage.AwaitingBrowser(BittensorWallets.WALLET_CONNECT), flow.proofFlow.stage.value)

        flow.handleReturn(returned()!!)
        assertEquals(listOf("signed by the page"), submitted)
        assertEquals(BittensorProofStage.Hidden, flow.proofFlow.stage.value)
        // the session is spent: a second return is no one's
        assertNull(returned())
    }

    @Test
    fun aForgedReturnLeavesTheWait() {
        flow.start()
        flow.choose(BittensorWallets.WALLET_CONNECT) { true }
        val session = sessions.single()
        session.stillWaits = true
        session.outcome = BittensorProofOutcome.Refused(BittensorWallets.ERROR_MESSAGE_MISMATCH, "text of the return")
        assertEquals(SnConsentReturn.Ignored, returned())
        flow.handleReturn(SnConsentReturn.Ignored)
        assertTrue(flow.proofFlow.stage.value is BittensorProofStage.AwaitingBrowser)
        assertNull(flow.refusal.value)

        session.stillWaits = false
        session.outcome = null
        flow.handleReturn(returned()!!)
        assertEquals(1, submitted.size)
    }

    @Test
    fun aRefusalIsSaidInTheAppsWordsUntilTheNextAttempt() {
        flow.start()
        flow.choose(BittensorWallets.WALLET_CONNECT) { true }
        sessions.single().outcome = BittensorProofOutcome.Refused(
            BittensorWallets.ERROR_WALLET, "text of the page", BittensorWallets.BRIDGE_ERROR_USER_REJECTED,
        )
        flow.handleReturn(returned()!!)
        assertEquals(BittensorProofStage.Hidden, flow.proofFlow.stage.value)
        val refusal = flow.refusal.value!!
        assertEquals(
            "${R.string.bittensor_error_user_rejected}:null",
            top200WalletRefusalText(refusal, "WalletConnect") { res, walletName -> "$res:$walletName" },
        )
        assertEquals(listOf<String>(), submitted)

        flow.start()
        assertNull(flow.refusal.value)
        assertTrue(flow.proofFlow.stage.value is BittensorProofStage.Choosing)
    }

    @Test
    fun anExpiredSessionClosesItsSheet() {
        flow.start()
        flow.choose(BittensorWallets.TAO_COM) { true }
        sessions.single().outcome = BittensorProofOutcome.Refused(BittensorWallets.ERROR_EXPIRED)
        flow.proofFlow.updateSignature("0xlate")
        flow.submit()
        assertEquals(BittensorProofStage.Hidden, flow.proofFlow.stage.value)
        assertEquals(Top200WalletRefusal(BittensorWallets.ERROR_EXPIRED), flow.refusal.value)

        // any other refusal stays on the sheet, to correct
        flow.start()
        flow.choose(BittensorWallets.TAO_COM) { true }
        sessions.last().outcome = BittensorProofOutcome.Refused(BittensorWallets.ERROR_INVALID_SIGNATURE)
        flow.submit()
        assertTrue(flow.proofFlow.stage.value is BittensorProofStage.Signing)
        assertNull(flow.refusal.value)
        assertEquals(listOf<String>(), submitted)
    }

    @Test
    fun aSignatureOverAnEarlierMessageIsNotSubmitted() {
        flow.start()
        flow.choose(BittensorWallets.TALISMAN) { true }
        claim = claim.copy(walletMessage = "authorize another hotkey")
        flow.submit()
        assertEquals(listOf<String>(), submitted)
        assertEquals(Top200WalletRefusal(BittensorWallets.ERROR_MESSAGE_MISMATCH), flow.refusal.value)

        // a claim that went on without the wallet has nothing to say about it
        flow.start()
        flow.choose(BittensorWallets.TALISMAN) { true }
        claim = Top200ClaimUi()
        flow.submit()
        assertEquals(listOf<String>(), submitted)
        assertNull(flow.refusal.value)
    }

    @Test
    fun aSessionOrAPageThatDoesNotStartReturnsToTheChooser() {
        sessionRefused = true
        flow.start()
        flow.choose(BittensorWallets.TALISMAN) { true }
        assertEquals(BittensorProofStage.Choosing(R.string.login_error), flow.proofFlow.stage.value)

        sessionRefused = false
        flow.choose(BittensorWallets.WALLET_CONNECT) { false }
        assertEquals(BittensorProofStage.Choosing(R.string.login_error), flow.proofFlow.stage.value)
        assertFalse(bridgeReturns.waiting)
    }

    @Test
    fun backingOutChangesNothing() {
        flow.start()
        flow.choose(BittensorWallets.WALLET_CONNECT) { true }
        flow.dismiss()
        assertFalse(bridgeReturns.waiting)
        assertNull(returned())
        assertNull(flow.refusal.value)
        assertEquals(listOf<String>(), submitted)
    }

    @Test
    fun everyFlowsReturnStaysItsOwn() {
        val proof = BittensorProof(BittensorWallets.WALLET_CONNECT, BittensorWallets.PURPOSE_FLEET, "5Coldkey", "authorize hotkey", "0xsigned")
        val idle = BittensorBridgeReturns()
        val fleet = BittensorReturnAction.Proven(bittensorProofRoute(proof)!!, proof)
        assertEquals(SnConsentReturn.Proven(proof), top200WalletReturn(fleet, idle))
        assertNull(snConsentReturn(fleet, idle))
        val consent = BittensorReturnAction.Failed(BittensorWallets.PURPOSE_CONSENT, BittensorWallets.ERROR_EXPIRED, null)
        assertNull(top200WalletReturn(consent, idle))
        assertEquals(
            SnConsentReturn.Expired,
            top200WalletReturn(BittensorReturnAction.Failed(BittensorWallets.PURPOSE_FLEET, BittensorWallets.ERROR_EXPIRED, null), idle),
        )
        // a return nothing waits for is the login's
        assertNull(top200WalletReturn(BittensorReturnAction.Legacy, idle))

        // held for the screen, taken once
        Top200WalletReturns.deliver(SnConsentReturn.Proven(proof))
        assertEquals(SnConsentReturn.Proven(proof), Top200WalletReturns.take())
        assertNull(Top200WalletReturns.take())
    }
}
