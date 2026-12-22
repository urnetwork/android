package com.bringyour.network.ui.wallet

import android.app.Activity
import android.content.Intent
import android.util.Log
import com.bringyour.network.ActivityStart
import com.bringyour.network.BuildConfig
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * A Top 200 spot whose payout key is in a wallet (apple/BTEASY.md, Claiming a
 * Top 200 spot): the wallet signs one message that approves this device's key
 * for the spot. The sheets are sign-in's and the payout consent's, on an sdk
 * session of the fleet purpose; the sdk supplies the message and the key that
 * has to sign it, and checks the signature it is handed.
 */

private const val TAG = "Top200Wallet"

/**
 * An sdk session for the spot's approval, or null when the sdk refuses it.
 * Nothing here goes to the network: the message is the claim's own.
 */
internal fun startBittensorFleetSession(
    walletId: String,
    message: String,
    coldkeySs58: String,
): BittensorProofSession? = try {
    val session = Sdk.newBittensorWalletSession(
        walletId,
        BittensorWallets.PLATFORM,
        Sdk.BittensorWalletPurposeFleet,
        BittensorWallets.REDIRECT_LINK,
    )
    session.setWalletConnectProjectId(BuildConfig.WALLETCONNECT_PROJECT_ID)
    session.setFleetAuthorization(message, coldkeySs58, System.currentTimeMillis())
    SdkBittensorProofSession(session)
} catch (e: Exception) {
    Log.i(TAG, "wallet session: ${walletLogText(e.message)}")
    null
}

/** Why the last attempt gave no signature: a session's code (BittensorWallets.ERROR_*), and the bridge page's for its own failure. */
internal data class Top200WalletRefusal(
    val code: String,
    val bridgeCode: String? = null,
    val walletId: String = "",
)

/** The refusal in the app's own words, as sign-in and the consent show it. Never text from the return. */
internal fun top200WalletRefusalText(
    refusal: Top200WalletRefusal,
    walletName: String,
    getString: (res: Int, walletName: String?) -> String,
): String = BittensorWallets.refusalText(refusal.code, null, refusal.bridgeCode, walletName, getString)

/**
 * The wallet's steps: the chooser, then the wallet's own page or the sheet for
 * a pasted signature, then the signature to the sdk. Backing out at any step
 * leaves the claim where it was. Main thread.
 */
internal class Top200WalletFlow(
    private val claim: () -> Top200ClaimUi,
    private val startSession: (walletId: String, message: String, coldkeySs58: String) -> BittensorProofSession?,
    private val submitSignature: (String) -> Unit,
    val proofFlow: BittensorProofFlow = BittensorProofFlow(nowMillis = System::currentTimeMillis),
) {
    private val _refusal = MutableStateFlow<Top200WalletRefusal?>(null)

    /** The last attempt's refusal, until the next attempt. */
    val refusal: StateFlow<Top200WalletRefusal?> = _refusal.asStateFlow()

    /** The claim's Choose wallet. */
    fun start() {
        _refusal.value = null
        proofFlow.open(BittensorWallets.PURPOSE_FLEET, claim().walletAddress)
    }

    /** The chooser's wallet. A wallet with a page of its own opens it with [openUrl]. */
    fun choose(walletId: String, openUrl: (String) -> Boolean) {
        val request = proofFlow.choose(walletId) ?: return
        val asked = claim()
        val session = startSession(walletId, asked.walletMessage, asked.walletAddress)
        if (session == null) {
            proofFlow.sessionFailed(request)
            return
        }
        proofFlow.sessionReady(request, session)?.let { url ->
            if (!openUrl(url)) {
                proofFlow.browserFailed()
            }
        }
    }

    /** The paste sheet's Continue: the session checks the answer. An expired session is spent, so its sheet closes. */
    fun submit() {
        val proof = proofFlow.submit()
        if (proof != null) {
            submitProof(proof)
            return
        }
        val code = (proofFlow.stage.value as? BittensorProofStage.Signing)?.errorCode
        if (code == BittensorWallets.ERROR_EXPIRED) {
            proofFlow.dismiss()
            _refusal.value = Top200WalletRefusal(code)
        }
    }

    /** The wallet page's return, already judged by its session. A forged one changes nothing. */
    fun handleReturn(walletReturn: SnConsentReturn) {
        when (walletReturn) {
            is SnConsentReturn.Proven -> {
                proofFlow.dismiss()
                submitProof(walletReturn.proof)
            }
            SnConsentReturn.Expired -> {
                proofFlow.dismiss()
                _refusal.value = Top200WalletRefusal(BittensorWallets.ERROR_EXPIRED)
            }
            is SnConsentReturn.WalletError -> {
                proofFlow.dismiss()
                _refusal.value = Top200WalletRefusal(BittensorWallets.ERROR_WALLET, walletReturn.bridgeCode, walletReturn.walletId)
            }
            SnConsentReturn.Ignored -> {}
        }
    }

    /** Back on screen (from the browser). */
    fun onResumed() = proofFlow.onResumed()

    fun dismiss() = proofFlow.dismiss()

    // only a signature over the message the claim asks for now: the session checked the
    // key that made it, and the sdk checks it again
    private fun submitProof(proof: BittensorProof) {
        val asked = claim()
        if (asked.walletMessage.isEmpty()) {
            // the claim went on without it
            return
        }
        if (proof.purpose != BittensorWallets.PURPOSE_FLEET || proof.message != asked.walletMessage) {
            _refusal.value = Top200WalletRefusal(BittensorWallets.ERROR_MESSAGE_MISMATCH)
            return
        }
        _refusal.value = null
        submitSignature(proof.signature)
    }
}

// ---- the WalletConnect bridge return

/** The spot's share of a `ur://bittensor-sign-message` return, as [snConsentReturn] is the consent's. */
internal fun top200WalletReturn(
    action: BittensorReturnAction,
    bridgeReturns: BittensorBridgeReturns = BittensorBridgeReturns.shared,
): SnConsentReturn? = coldkeyReturn(action, BittensorWallets.PURPOSE_FLEET, BittensorProofRoute.FLEET, bridgeReturns)

/**
 * Hands the return from the LoginActivity (where the bridge returns) to the
 * Top 200 screen, which takes it once. Held for the process, like [SnConsentReturns].
 */
internal object Top200WalletReturns {
    private val _pending = MutableStateFlow<SnConsentReturn?>(null)
    val pending: StateFlow<SnConsentReturn?> = _pending.asStateFlow()

    fun deliver(walletReturn: SnConsentReturn) {
        _pending.value = walletReturn
    }

    /** The waiting return, taken once. */
    fun take(): SnConsentReturn? {
        val walletReturn = _pending.value
        _pending.value = null
        return walletReturn
    }
}

/**
 * Hands the return over and brings the main activity back over the browser
 * tab, as [forwardSnConsentReturn] does: the Top 200 screen that opened the
 * wallet is still there to take it.
 */
internal fun forwardTop200WalletReturn(activity: Activity, walletReturn: SnConsentReturn, mainActivity: Class<*>) {
    Top200WalletReturns.deliver(walletReturn)
    val intent = Intent(activity, mainActivity)
    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    ActivityStart.handOff(activity, intent, ActivityStart.logRefusal("the Top 200 wallet return"))
}
