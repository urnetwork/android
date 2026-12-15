package com.bringyour.network.ui.login

import com.bringyour.network.ui.connection_region.CantReachPrompt
import android.content.Context
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.LoginRequest
import com.bringyour.network.MainApplication
import com.bringyour.network.SignupAcquisition
import com.bringyour.network.ui.components.referral.ReferralCodeInputController
import com.bringyour.sdk.NetworkCreateArgs
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * Owns the instant (seedphrase-backed) account creation flow: the screen's
 * state lives in [InstantSignUpFlow], so a rotation or a back press can't lose
 * the only copy of the phrase, and the create's answer is handled even after
 * this view model is cleared.
 */
@HiltViewModel
class CreateNetworkInstantViewModel @Inject constructor(
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider,
    // where the install came from, and the refusal's message at the network's cap of active sessions
    @ApplicationContext private val context: Context,
): ViewModel() {

    private val flow = InstantSignUpFlow()

    val inProgress: StateFlow<Boolean> = flow.inProgress

    val line: StateFlow<InstantSignUpLine?> = flow.line

    val seedphrase: StateFlow<String?> = flow.seedphrase

    /** a sign-up whose outcome is unknown waits, with its details as they were */
    val pending: StateFlow<Boolean> = flow.pending

    /** the waiting sign-up's details, which the form shows and holds; null for none */
    val pendingDetails: StateFlow<InstantSignUpArgs?> = flow.pendingDetails

    var loginRequest: LoginRequest? = null
        private set

    /**
     * Referral code entry. Instant accounts can be referred too -- the server
     * links the referral on any create path. The sdk checks the code, and the
     * create call carries [ReferralCodeInputController.createCode].
     */
    val referralInput = ReferralCodeInputController(
        viewModelScope,
        networkSpaceManagerProvider.getNetworkSpace()?.api,
    )

    fun validateReferralCode() {
        referralInput.check()
    }

    /**
     * Pre-fills the code a referral link or the Play install referrer named,
     * and checks it, as the create-network screens do. A code the user has
     * already entered is kept.
     */
    fun seedReferralCode(code: String?) {
        val seed = referralCodeSeed(code, referralInput.code.text) ?: return
        referralInput.setCode(TextFieldValue(seed))
        validateReferralCode()
    }

    /** Milliseconds until Create may run again, null when it may now. */
    fun holdWaitMillis(): Long? = flow.holdWaitMillis()

    /** Milliseconds until the waiting sign-up no longer resumes and the form unlocks, null for none. */
    fun pendingWaitMillis(): Long? = flow.pendingWaitMillis()

    // the network space's api, the one whose sign-ups the sdk keeps across a restart
    private val signUpApi get() = networkSpaceManagerProvider.getNetworkSpace()?.api

    /**
     * The recovery-phrase sign-up the sdk keeps to resume (Api.pendingSignUp),
     * across a restart too, as the screen opens: the form holds its details
     * (the contract's item 6), and the referral field shows its code.
     */
    private fun resumeWaiting() {
        val waiting = signUpApi?.pendingSignUp(true) ?: return
        val details = InstantSignUpArgs(
            // a sign-up was only ever sent with the terms agreed
            terms = true,
            productUpdatesOptOut = waiting.productUpdatesOptOut,
            referralCode = waiting.referralCode.orEmpty(),
        )
        flow.resumeWaiting(InstantSignUpWaiting(details, waiting.remainingMillis))
        if (flow.pendingDetails.value == details && details.referralCode.isNotEmpty()) {
            referralInput.setCode(TextFieldValue(details.referralCode))
            validateReferralCode()
        }
    }

    init {
        resumeWaiting()
    }

    fun createNetwork(
        request: LoginRequest,
        termsAgreed: Boolean,
        productUpdates: Boolean = true,
        appLogin: (
            request: LoginRequest,
            byJwt: String,
            newNetwork: Boolean,
            completion: (Boolean) -> Unit,
        ) -> Unit,
    ) {
        if (inProgress.value || seedphrase.value != null) {
            return
        }
        loginRequest = request
        val details = InstantSignUpArgs(
            terms = termsAgreed,
            // the sign-up page's "Periodic product updates" line; false here keeps the preference on
            productUpdatesOptOut = !productUpdates,
            // the sdk's code, as is: "" for none
            referralCode = referralInput.createCode,
        )
        flow.create(
            details,
            requester = { sent, done -> networkCreate(request, sent, done) },
            // persisted before the one-time phrase is handed to UI-owned state;
            // this must stay effective after onCleared
            persist = { byJwt, done -> appLogin(request, byJwt, true, done) },
            // how much longer the sdk keeps a sign-up whose outcome is unknown
            waitingAfter = { request.api.pendingSignUp(true)?.remainingMillis },
        )
    }

    // the instant sign-up's networkCreate, on the request's api
    private fun networkCreate(request: LoginRequest, details: InstantSignUpArgs, done: (InstantSignUpAnswer) -> Unit) {
        val api = request.api
        val args = NetworkCreateArgs()
        // Main still validates this field. Newer servers generate their own
        // instant-account name and safely ignore this compatibility fallback.
        args.networkName = "guest-${UUID.randomUUID()}"
        // no guestMode: the server dropped guest_mode from network create with
        // the seedphrase path and ignores it; this is a seedphrase account
        args.terms = details.terms
        args.productUpdatesOptOut = details.productUpdatesOptOut
        // no userAuth, userName, password or walletAuth -- the server reads that
        // as the seedphrase path and returns a generated phrase with the network
        args.referralCode = details.referralCode
        // where this install came from, if Play told us (SignupAcquisition)
        SignupAcquisition.pending(context)?.let { acquisition ->
            args.acquisition = acquisition
        }

        val completed = AtomicBoolean(false)
        api.networkCreate(args) { result, err ->
            if (!completed.compareAndSet(false, true)) return@networkCreate
            if (err != null) {
                CantReachPrompt.shared.report(err)
            }
            // read off the sdk's objects here, on its thread
            val seedphrase = result?.seedphrase?.takeIf(String::isNotEmpty)
            val byJwt = result?.network?.byJwt?.takeIf(String::isNotEmpty)
            // the new account's token is saved at once, marked "phrase not yet
            // confirmed", before the phrase is shown and whatever the screen does
            // meanwhile; the phrase itself is never written (owner decision 10)
            if (err == null && result?.error == null && seedphrase != null && byJwt != null) {
                (context.applicationContext as? MainApplication)?.pendingAccounts?.created(byJwt, recoveryPhrase = true)
            }
            done(
                when {
                    err != null -> InstantSignUpAnswer.CallFailed(err)
                    result?.error != null -> InstantSignUpAnswer.Refused(result.error.code, result.error.message)
                    seedphrase != null && byJwt != null -> InstantSignUpAnswer.Created(byJwt, seedphrase)
                    else -> InstantSignUpAnswer.NoAnswer
                }
            )
        }
    }

    override fun onCleared() {
        referralInput.close()
        super.onCleared()
    }
}

/**
 * The code to pre-fill the referral field with: an incoming non-blank code,
 * unless the field already holds one.
 */
internal fun referralCodeSeed(incoming: String?, current: String): String? {
    val code = incoming?.trim().orEmpty()
    return code.takeIf { it.isNotEmpty() && current.isEmpty() }
}
