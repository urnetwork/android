package com.bringyour.network.ui.login

import android.content.Context
import com.bringyour.network.ui.components.tabletForm
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.components.TermsCheckbox
import com.bringyour.network.ui.components.ProductUpdatesOptOutRow
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.referral.ReferralAppliedChip
import com.bringyour.network.ui.components.referral.ReferralCodeInput
import com.bringyour.network.ui.theme.PageBackground

internal const val ACCEPTANCE_INSTANT_TERMS_TAG = "acceptance.instant.terms"
internal const val ACCEPTANCE_INSTANT_CREATE_TAG = "acceptance.instant.create"
internal const val ACCEPTANCE_INSTANT_ERROR_TAG = "acceptance.instant.error"
internal const val ACCEPTANCE_INSTANT_REFERRAL_TAG = "acceptance.instant.referral"

/**
 * Connects the instant-account screen to its view model.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateNetworkInstant(
    beginLoginRequest: () -> com.bringyour.network.LoginRequest?,
    appLogin: (
        request: com.bringyour.network.LoginRequest,
        byJwt: String,
        newNetwork: Boolean,
        completion: (Boolean) -> Unit,
    ) -> Unit,
    onBack: () -> Unit,
    createNetworkInstantViewModel: CreateNetworkInstantViewModel = hiltViewModel(),
) {
    var termsAgreed by rememberSaveable { mutableStateOf(false) }
    var productUpdates by rememberSaveable { mutableStateOf(true) }
    val context = LocalContext.current
    val inProgress by createNetworkInstantViewModel.inProgress.collectAsState()
    val line by createNetworkInstantViewModel.line.collectAsState()
    val error = line?.let { instantSignUpLineText(context, it) }
    val referralInput = createNetworkInstantViewModel.referralInput

    CreateNetworkInstantContent(
        termsAgreed = termsAgreed,
        onTermsAgreedChanged = { termsAgreed = it },
        productUpdates = productUpdates,
        onProductUpdatesChanged = { productUpdates = it },
        inProgress = inProgress,
        error = error,
        onCreate = {
            beginLoginRequest()?.let { request ->
                createNetworkInstantViewModel.createNetwork(request, termsAgreed, productUpdates, appLogin)
            }
        },
        onBack = onBack,
        referralCode = referralInput.code,
        setReferralCode = referralInput.setCode,
        isValidatingReferralCode = referralInput.isValidating,
        isValidReferralCode = referralInput.isValid,
        isReferralCodeRejected = referralInput.isRejected,
        referralCodeInputSupportingTextRes = referralInput.supportingTextRes,
        checkReferralCode = {
            createNetworkInstantViewModel.validateReferralCode()
        },
    )
}

/**
 * Renders the instant-account controls with the acceptance tag on the exact
 * checkbox action rather than the linked terms row that contains it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateNetworkInstantContent(
    termsAgreed: Boolean,
    onTermsAgreedChanged: (Boolean) -> Unit,
    productUpdates: Boolean = true,
    onProductUpdatesChanged: (Boolean) -> Unit = {},
    inProgress: Boolean,
    error: String?,
    onCreate: () -> Unit,
    onBack: () -> Unit,
    referralCode: TextFieldValue = TextFieldValue(""),
    setReferralCode: (TextFieldValue) -> Unit = {},
    isValidatingReferralCode: Boolean = false,
    isValidReferralCode: Boolean = false,
    isReferralCodeRejected: Boolean = false,
    referralCodeInputSupportingTextRes: Int? = null,
    checkReferralCode: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
                actions = {}
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(16.dp)
                .imePadding(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.tabletForm()
            ) {
                Text(
                    stringResource(id = R.string.create_instant_account),
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    stringResource(id = R.string.instant_account_no_email_password),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(32.dp))

                TermsCheckbox(
                    checked = termsAgreed,
                    onCheckChanged = onTermsAgreedChanged,
                    enabled = !inProgress,
                    checkboxModifier = Modifier.testTag(ACCEPTANCE_INSTANT_TERMS_TAG),
                )

                Spacer(modifier = Modifier.height(12.dp))

                ProductUpdatesOptOutRow(
                    checked = productUpdates,
                    onCheckedChanged = onProductUpdatesChanged,
                    enabled = !inProgress,
                )

                // the switch's 48 dp touch target fills the rest
                Spacer(modifier = Modifier.height(10.dp))

                ReferralCodeInput(
                    referralCode = referralCode,
                    setReferralCode = setReferralCode,
                    isValidating = isValidatingReferralCode,
                    isRejected = isReferralCodeRejected,
                    supportingTextRes = referralCodeInputSupportingTextRes,
                    onDone = checkReferralCode,
                    enabled = !inProgress,
                    modifier = Modifier.testTag(ACCEPTANCE_INSTANT_REFERRAL_TAG),
                )

                if (isValidReferralCode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        ReferralAppliedChip()
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }

                URButton(
                    onClick = onCreate,
                    enabled = termsAgreed && !inProgress,
                    isProcessing = inProgress,
                    modifier = Modifier.testTag(ACCEPTANCE_INSTANT_CREATE_TAG),
                ) { buttonTextStyle ->
                    Text(stringResource(id = R.string.create_account_2), style = buttonTextStyle)
                }

                error?.let { refusal ->
                    Spacer(modifier = Modifier.height(8.dp))
                    CreateNetworkInstantError(refusal)
                }
            }
        }
    }
}

/** Exposes a server refusal at a stable acceptance-test boundary. */
@Composable
internal fun CreateNetworkInstantError(error: String) {
    URInlineErrorText(
        error,
        Modifier.testTag(ACCEPTANCE_INSTANT_ERROR_TAG),
    )
}

/** The instant sign-up's error line in this app's words. */
internal fun instantSignUpLineText(context: Context, line: InstantSignUpLine): String = when (line) {
    InstantSignUpLine.Generic -> "Failed to create account"
    is InstantSignUpLine.CallFailed -> signInFailureMessage(context, line.error, null, null, "Unable to connect. Please try again.")
    is InstantSignUpLine.Refused -> signInFailureMessage(context, null, line.code, line.message, "Failed to create account")
    InstantSignUpLine.SignInChanged -> "Sign-in changed. Keep this recovery phrase to access the created account."
    InstantSignUpLine.OutcomeUnknown,
    InstantSignUpLine.Busy -> "Unable to connect. Please try again."
}
