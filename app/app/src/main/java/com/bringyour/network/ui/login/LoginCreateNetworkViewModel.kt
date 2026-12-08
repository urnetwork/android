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
import com.bringyour.network.ui.components.referral.apiReferralCodeChecker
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
     * The optional referral code, always visible above Continue: typing
     * checks it, and the create call carries [ReferralCodeInputController.createCode].
     */
    val referralInput = ReferralCodeInputController(
        viewModelScope,
        apiReferralCodeChecker { networkSpaceManagerProvider.getNetworkSpace()?.api },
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

    val createNetworkArgs: (LoginCreateNetworkParams) -> NetworkCreateArgs = { params ->
        val args = NetworkCreateArgs()

        args.userName = ""
        args.networkName = networkName.text.trim()
        args.terms = termsAgreed
        args.productUpdatesOptOut = !productUpdates
        args.verifyOtpNumeric = true

        referralInput.createCode?.let { code ->
            args.referralCode = code
        }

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
                walletAuth.publicKey = Uri.decode(params.publicKey)
                walletAuth.signature = Uri.decode(params.signature)
                walletAuth.message = Uri.decode(params.signedMessage)
                // walletAuth.blockchain = "solana"
                walletAuth.blockchain = Uri.decode(params.blockchain)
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
    }
}