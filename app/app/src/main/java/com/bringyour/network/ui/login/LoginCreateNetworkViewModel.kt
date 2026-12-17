package com.bringyour.network.ui.login

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.ui.components.referral.ReferralCodeInputController
import com.bringyour.sdk.NetworkCreateArgs
import com.bringyour.sdk.NetworkNameCheckListener
import com.bringyour.sdk.NetworkNameValidationViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import com.bringyour.sdk.WalletAuthArgs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginCreateNetworkViewModel @Inject constructor(
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider,
): ViewModel() {

    private var networkNameValidationVc: NetworkNameValidationViewController? = null
    private var networkNameCheckSub: Sub? = null

    var emailOrPhone by mutableStateOf(TextFieldValue(""))
        private set

    val setEmailOrPhone: (TextFieldValue) -> Unit = { tfv ->
        emailOrPhone = tfv
    }

    /**
     * The state of the sdk's network name check (Sdk.NetworkNameCheckState*):
     * NetworkNameValidationViewController debounces, checks, times out and
     * re-runs a failed check, and decides whether the name allows create. The
     * form draws it.
     */
    var networkNameCheckState by mutableStateOf(Sdk.NetworkNameCheckStateEmpty)
        private set

    /** the name may be submitted: available, or the check failed and network create re-checks it */
    var networkNameIsValid by mutableStateOf(false)
        private set

    /** the check answered that the name is taken */
    val networkNameErrorExists: Boolean
        get() = networkNameCheckState == Sdk.NetworkNameCheckStateUnavailable

    /** the check errored or never answered; the name was not judged */
    val networkNameCheckFailed: Boolean
        get() = networkNameCheckState == Sdk.NetworkNameCheckStateFailed

    /** shorter than the sdk's minimum, so not checked */
    val networkNameTooShort: Boolean
        get() = networkNameCheckState == Sdk.NetworkNameCheckStateTooShort

    val isValidatingNetworkName: Boolean
        get() = networkNameCheckState == Sdk.NetworkNameCheckStateChecking

    // draws the sdk's name check as it is now; on the main thread
    private fun applyNetworkNameCheck() {
        val snapshot = networkNameValidationVc?.networkNameCheck ?: return
        networkNameCheckState = snapshot.state
        networkNameIsValid = snapshot.allowsCreate
    }

    var networkName by mutableStateOf(TextFieldValue(""))
        private set

    val setNetworkName: (TextFieldValue) -> Unit = { tfv ->
        networkName = tfv
    }

    var password by mutableStateOf(TextFieldValue(""))
        private set

    val setPassword: (TextFieldValue) -> Unit = { tfv ->
        password = tfv
    }

    var termsAgreed by mutableStateOf(false)
        private set

    /** The sign-up page's "Periodic product updates" line, on until the user turns it off. */
    var productUpdates by mutableStateOf(true)
        private set

    val setProductUpdates: (Boolean) -> Unit = { on ->
        productUpdates = on
    }

    val setTermsAgreed:(Boolean) -> Unit = { ta ->
        termsAgreed = ta
    }

    /**
     * The optional referral code, always visible above Continue: the sdk
     * checks it as it is typed, and the create call carries
     * [ReferralCodeInputController.createCode].
     */
    val referralInput = ReferralCodeInputController(
        viewModelScope,
        networkSpaceManagerProvider.getNetworkSpace()?.api,
    )

    var networkNameSupportingText by mutableStateOf("")
        private set

    val setNetworkNameSupportingText: (String) -> Unit = { msg ->
        networkNameSupportingText = msg
    }

    // every edit of the field: the sdk debounces the check itself
    val validateNetworkName: (String) -> Unit = { nn ->
        networkNameValidationVc?.setNetworkName(nn)
        applyNetworkNameCheck()
    }

    // the field was started with a suggested name (prefillNetworkName)
    private var networkNamePrefilled = false

    /**
     * Starts the empty name field with `name` (a new X account's suggestion,
     * AuthLoginResult.network_name) and checks it, once for this screen: a
     * later call, or a name the user typed, is left alone. The name is the
     * api's, which follows its network name rules, so it is not filtered.
     */
    fun prefillNetworkName(name: String) {
        if (networkNamePrefilled) {
            return
        }
        networkNamePrefilled = true
        if (networkName.text.isNotEmpty() || name.isEmpty()) {
            return
        }
        networkName = TextFieldValue(name, selection = TextRange(name.length))
        validateNetworkName(name)
    }

    /** how long the sdk resends a sign-up whose outcome is unknown (its SignUpResumeSettings) */
    val signUpResumeWindowMillis: Long by lazy { Sdk.defaultSignUpResumeSettings().resumeTimeoutMillis }

    /**
     * The sign-up the sdk keeps to resume (Api.pendingSignUp(false)), when it
     * is this email's or phone's: the form takes its details, which it then
     * holds (the contract's item 6). The password is never kept, so the person
     * types the same one. Answers how much longer it waits, null for none.
     * A provider's or a wallet's sign-up carries a fresh token or signature,
     * so it never resumes from another visit.
     */
    fun holdToWaitingSignUp(params: LoginCreateNetworkParams): Long? {
        val userAuth = (params as? LoginCreateNetworkParams.LoginCreateUserAuthParams)?.userAuth?.trim() ?: return null
        val waiting = networkSpaceManagerProvider.getNetworkSpace()?.api?.pendingSignUp(false) ?: return null
        if (waiting.remainingMillis <= 0 || !waiting.userAuth.orEmpty().equals(userAuth, ignoreCase = true)) {
            return null
        }
        val name = waiting.networkName.orEmpty()
        // not checked again: the name is the waiting sign-up's own, and if its
        // first request made the network the check would call it taken
        networkName = TextFieldValue(name, selection = TextRange(name.length))
        termsAgreed = true
        productUpdates = !waiting.productUpdatesOptOut
        waiting.referralCode.orEmpty().takeIf { it.isNotEmpty() }?.let { code ->
            referralInput.setCode(TextFieldValue(code))
            referralInput.check()
        }
        return waiting.remainingMillis
    }

    val createNetworkArgs: (LoginCreateNetworkParams) -> NetworkCreateArgs = { params ->
        val args = NetworkCreateArgs()

        args.userName = ""
        args.networkName = networkName.text.trim()
        args.terms = termsAgreed
        args.productUpdatesOptOut = !productUpdates
        args.verifyOtpNumeric = true

        // the sdk's code, as is: "" for none
        args.referralCode = referralInput.createCode

        when(params) {
            is LoginCreateNetworkParams.LoginCreateUserAuthParams -> {
                args.userAuth = emailOrPhone.text.trim()
                args.password = password.text
            }
            is LoginCreateNetworkParams.LoginCreateAuthJwtParams -> {
                args.authJwt = params.authJwt
                args.authJwtType = params.authJwtType
            }
            is LoginCreateNetworkParams.LoginCreateWalletParams -> {
                val walletAuth = WalletAuthArgs()
                val blockchain = Uri.decode(params.blockchain)
                val publicKey = Uri.decode(params.publicKey)
                // a signed request this wallet's sign-up already sent, while the sdk
                // resends it with its key: sent again unchanged, never signed again
                // (owner decision 6)
                val kept = WalletSignUpRequests.shared.kept(
                    blockchain,
                    publicKey,
                    System.currentTimeMillis(),
                    signUpResumeWindowMillis,
                )
                walletAuth.publicKey = publicKey
                walletAuth.signature = kept?.signature ?: Uri.decode(params.signature)
                walletAuth.message = kept?.message ?: Uri.decode(params.signedMessage)
                // walletAuth.blockchain = "solana"
                walletAuth.blockchain = blockchain
                args.walletAuth = walletAuth
                // a signature from another account than the address comes back
                // as result.error.code (a 401 error otherwise)
                args.resultErrors = true
            }

        }

        args
    }

    init {
        val vc = Sdk.newNetworkNameValidationViewController(
            networkSpaceManagerProvider.getNetworkSpace()?.api
        )
        networkNameValidationVc = vc
        // each change, heard on an sdk thread, is drawn on the main thread
        // from the state the check is in by then
        networkNameCheckSub = vc.addNetworkNameCheckListener(NetworkNameCheckListener {
            viewModelScope.launch { applyNetworkNameCheck() }
        })
        applyNetworkNameCheck()
    }

    override fun onCleared() {
        super.onCleared()
        networkNameCheckSub?.close()
        networkNameValidationVc?.close()
        referralInput.close()
    }
}