package com.bringyour.network.ui.settings

import com.bringyour.network.ui.components.StillWorkingText
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.URTextInputLabel
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.AuthEmailChangeArgs
import com.bringyour.sdk.AuthEmailChangeConfirmArgs
import com.bringyour.sdk.AuthEmailChangeConfirmResult
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The account's verified email change (Settings › Sign-in methods › Change
 * email), offered while the account has an email sign-in
 * (NetworkUser.EmailSignIn). The server sends a code to the current email and
 * another to the new one, and the email sign-in changes only once both are
 * confirmed; the password stays the same. The sdk checks the new address
 * (ValidateEmailChangeAddress), sends the routes with the network credential
 * and normalizes the codes; the sheet only words the server's refusals
 * (emailChangeRefusalRes). Closing the sheet while its codes wait, or after a
 * request whose outcome is unknown, cancels the change (fire and forget), so
 * those codes stop working. Unknown outcomes are re-checked by the sdk and
 * worded by EmailChangeFlow.
 */

/** The email change sheet's steps. */
enum class EmailChangeStep {
    // the new address
    ENTER_EMAIL,
    // the code sent to each address
    ENTER_CODES,
    // the email sign-in is the new address
    DONE,
}

/**
 * The store key for an email change refusal (AuthEmailChangeError.Code), null
 * for a code this build does not know, which shows the server's message.
 */
@StringRes
fun emailChangeRefusalRes(code: String): Int? = when (code) {
    Sdk.AuthEmailChangeErrorCodeOwnerOnly -> R.string.email_change_sign_in_required
    Sdk.AuthEmailChangeErrorCodeNoEmail -> R.string.email_change_no_email
    Sdk.AuthEmailChangeErrorCodeEmailUnverified -> R.string.email_change_email_unverified
    Sdk.AuthEmailChangeErrorCodeInvalidEmail -> R.string.email_change_invalid_email
    Sdk.AuthEmailChangeErrorCodeSameEmail -> R.string.email_change_same_email
    Sdk.AuthEmailChangeErrorCodeEmailInUse -> R.string.email_change_email_in_use
    Sdk.AuthEmailChangeErrorCodeRateLimited -> R.string.account_too_many_tries
    Sdk.AuthEmailChangeErrorCodeSendFailed -> R.string.account_code_send_failed
    Sdk.AuthEmailChangeErrorCodeNoChange -> R.string.email_change_expired
    Sdk.AuthEmailChangeErrorCodeCodeInvalid -> R.string.account_code_invalid
    Sdk.AuthEmailChangeErrorCodeTooManyTries -> R.string.email_change_too_many_tries
    else -> null
}

// a refusal's words: the store's for a known code, else the server's message
private fun emailChangeRefusalText(context: Context, code: String, message: String): String =
    emailChangeRefusalRes(code)?.let { context.getString(it) }
        ?: message.ifBlank { context.getString(R.string.something_went_wrong) }

/**
 * The email change: the new address, then the two codes, then done.
 * `onChanged` runs once the change completed, to read the network user again
 * so the new email shows; the sheet stays open on its done step.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmailChangeSheet(
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberFoldSafeSheetState()

    // the flow's state, read through this counter, which every change bumps
    var flowVersion by remember { mutableIntStateOf(0) }
    // the app's flow: one whose request ran on after the sheet closed opens
    // where its answer left it (owner decision 8)
    val flows = (context.applicationContext as? MainApplication)?.emailChangeFlows
    val flow = remember {
        flows?.open() ?: EmailChangeFlow(EmailChangeAppSession(context) { action -> scope.launch { action() } })
    }
    flow.onChanged = { flowVersion += 1 }
    flow.onEmailChanged = onChanged
    @Suppress("UNUSED_VARIABLE") val observedFlowVersion = flowVersion

    val step = flow.step
    val busy = flow.busy
    val error = flow.line?.let { emailChangeLineText(context, it) }
    val currentEmailSent = flow.currentEmailSent
    val newEmailSent = flow.newEmailSent
    val needsCurrentCode = flow.needsCurrentCode
    val needsNewCode = flow.needsNewCode
    val changedEmail = flow.changedEmail
    val othersSignedOut = flow.othersSignedOut

    var newEmail by remember { mutableStateOf(TextFieldValue("")) }
    // a new code step starts its fields empty
    var currentCode by remember(flow.codesGeneration) { mutableStateOf(TextFieldValue("")) }
    var newCode by remember(flow.codesGeneration) { mutableStateOf(TextFieldValue("")) }

    val codesEntered = flow.codesEntered(currentCode.text, newCode.text)

    // a first copy that may still run, or a busy server: the next request waits a few seconds
    val held = flow.holdWaitMillis() != null
    LaunchedEffect(flowVersion) {
        flow.holdWaitMillis()?.let { wait ->
            delay(wait)
            flowVersion += 1
        }
    }

    val sendCodes: () -> Unit = sendCodes@{
        if (busy) {
            return@sendCodes
        }
        val address = newEmail.text.trim()
        // the sdk's local check first; the server checks again, and whether the address is in use
        if (Sdk.validateEmailChangeAddress(address).isNotEmpty()) {
            flow.showLine(EmailChangeLine.Refused(Sdk.AuthEmailChangeErrorCodeInvalidEmail, ""))
            return@sendCodes
        }
        val api = (context.applicationContext as? MainApplication)?.api
        if (api == null) {
            flow.showLine(EmailChangeLine.SomethingWentWrong)
            return@sendCodes
        }
        // the route needs the network credential, which the sdk sends; without
        // one it refuses before sending (ErrNetworkCredentialRequired)
        if (!api.hasNetworkCredential()) {
            flow.showLine(EmailChangeLine.SignInRequired)
            return@sendCodes
        }
        flow.send(address)
    }

    val confirmCodes: () -> Unit = confirmCodes@{
        if (busy || !codesEntered) {
            return@confirmCodes
        }
        val api = (context.applicationContext as? MainApplication)?.api
        if (api == null) {
            flow.showLine(EmailChangeLine.SomethingWentWrong)
            return@confirmCodes
        }
        if (!api.hasNetworkCredential()) {
            flow.showLine(EmailChangeLine.SignInRequired)
            return@confirmCodes
        }
        flow.confirm(currentCode.text, newCode.text)
    }

    // closing the sheet while its codes wait ends the change, so they stop working
    val close: () -> Unit = {
        flow.close()
        // a request still out keeps the flow for its answer and the next open
        flows?.closed()
        onDismiss()
    }

    FoldSafeModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KitSpace.l)
        ) {
            Text(
                stringResource(id = R.string.email_change_title),
                style = MaterialTheme.typography.headlineSmall
            )

            Spacer(modifier = Modifier.height(KitSpace.xs))

            when (step) {
                EmailChangeStep.ENTER_EMAIL -> {
                    Text(
                        stringResource(id = R.string.email_change_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(KitSpace.l))
                    URTextInput(
                        value = newEmail,
                        onValueChange = {
                            newEmail = it
                            flow.showLine(null)
                        },
                        label = stringResource(id = R.string.email_change_new_email),
                        placeholder = stringResource(id = R.string.your_email_com),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Send
                        ),
                        onSend = sendCodes,
                        enabled = !busy,
                    )
                    URInlineErrorText(error)
                    Spacer(modifier = Modifier.height(KitSpace.l))
                    URButton(
                        onClick = sendCodes,
                        enabled = !busy && !held && newEmail.text.isNotBlank(),
                        isProcessing = busy
                    ) { buttonTextStyle ->
                        Text(stringResource(id = R.string.email_change_send_codes), style = buttonTextStyle)
                    }
                    // a keyed call past about 10 s says so; nothing ends it but the sdk's deadline (decision 8)
                    StillWorkingText(active = busy)
                }
                EmailChangeStep.ENTER_CODES -> {
                    Text(
                        stringResource(id = R.string.email_change_codes_sent, currentEmailSent, newEmailSent),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(KitSpace.l))
                    EmailChangeCodeField(
                        address = currentEmailSent,
                        code = currentCode,
                        onCodeChange = {
                            currentCode = it
                            flow.showLine(null)
                        },
                        confirmed = !needsCurrentCode,
                        enabled = !busy,
                        imeAction = ImeAction.Next,
                    )
                    EmailChangeCodeField(
                        address = newEmailSent,
                        code = newCode,
                        onCodeChange = {
                            newCode = it
                            flow.showLine(null)
                        },
                        confirmed = !needsNewCode,
                        enabled = !busy,
                        imeAction = ImeAction.Send,
                        onSend = confirmCodes,
                    )
                    URInlineErrorText(error)
                    Spacer(modifier = Modifier.height(KitSpace.l))
                    URButton(
                        onClick = confirmCodes,
                        enabled = !busy && !held && codesEntered,
                        isProcessing = busy
                    ) { buttonTextStyle ->
                        Text(stringResource(id = R.string.email_change), style = buttonTextStyle)
                    }
                    StillWorkingText(active = busy)
                    Spacer(modifier = Modifier.height(KitSpace.s))
                    URButton(
                        onClick = close,
                        style = ButtonStyle.SECONDARY,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { buttonTextStyle ->
                        Text(stringResource(id = R.string.cancel), style = buttonTextStyle)
                    }
                }
                EmailChangeStep.DONE -> {
                    Text(
                        stringResource(id = R.string.email_change_done, changedEmail),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(KitSpace.xs))
                    Text(
                        stringResource(
                            id = if (othersSignedOut) R.string.email_change_others_signed_out else R.string.email_change_others_hint
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(KitSpace.l))
                    URButton(onClick = onDismiss) { buttonTextStyle ->
                        Text(stringResource(id = R.string.done), style = buttonTextStyle)
                    }
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.l))
        }
    }
}

/**
 * One address's code: its field, numeric, or once the server confirmed it,
 * the code checked as done.
 */
@Composable
private fun EmailChangeCodeField(
    address: String,
    code: TextFieldValue,
    onCodeChange: (TextFieldValue) -> Unit,
    confirmed: Boolean,
    enabled: Boolean,
    imeAction: ImeAction,
    onSend: () -> Unit = {},
) {
    val label = stringResource(id = R.string.email_change_code_sent_to, address)
    if (confirmed) {
        URTextInputLabel(text = label)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = Green,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(KitSpace.s))
            Text(
                code.text,
                style = MaterialTheme.typography.bodyLarge,
                color = TextMuted
            )
        }
        Spacer(modifier = Modifier.height(KitSpace.xl))
    } else {
        URTextInput(
            value = code,
            onValueChange = onCodeChange,
            label = label,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = imeAction
            ),
            onSend = onSend,
            enabled = enabled,
        )
    }
}

/**
 * The email change sheet's session (EmailChangeFlow) on the app's api, with
 * the network credential the sdk sends. Answers are read off the sdk's
 * objects where they arrive and reach the flow on the main thread, whether
 * or not the sheet still shows (MainApplication.emailChangeFlows).
 */
internal class EmailChangeAppSession(
    private val context: Context,
    // runs an answer on the main thread
    private val post: (() -> Unit) -> Unit,
) : EmailChangeSession {
    private val api get() = (context.applicationContext as? MainApplication)?.api

    // the request, which reads the change's status when its outcome is unknown
    override fun send(newEmail: String, done: (EmailChangeSendAnswer) -> Unit) {
        val api = api ?: return done(EmailChangeSendAnswer(Sdk.RecheckOutcomeNotDone, errorKind = Sdk.ApiErrorKindFailed))
        val args = AuthEmailChangeArgs()
        args.newEmail = newEmail
        api.authEmailChangeAndRecheck(args) { recheck, _ ->
            val result = recheck?.result
            val refusal = result?.error
            val answer = EmailChangeSendAnswer(
                outcome = recheck?.outcome ?: Sdk.RecheckOutcomeNotDone,
                currentEmail = result?.currentEmail.orEmpty(),
                newEmail = result?.newEmail.orEmpty(),
                refusalCode = refusal?.code,
                refusalMessage = refusal?.message.orEmpty(),
                errorKind = if (recheck == null) Sdk.ApiErrorKindFailed else recheck.errorKind.orEmpty(),
                retryAfterMillis = recheck?.retryAfterMillis ?: 0,
            )
            post { done(answer) }
        }
    }

    override fun confirm(currentCode: String, newCode: String, newEmail: String, done: (EmailChangeConfirmAnswer) -> Unit) {
        val api = api ?: return done(EmailChangeConfirmAnswer(Sdk.RecheckOutcomeNotDone, errorKind = Sdk.ApiErrorKindFailed))
        val args = AuthEmailChangeConfirmArgs()
        args.currentCode = currentCode
        args.newCode = newCode
        // the confirmation, which reads the change's status, then the email
        // sign-in, when its outcome is unknown
        api.authEmailChangeConfirmAndRecheck(args, newEmail) { recheck, _ ->
            val answer = if (recheck == null) {
                EmailChangeConfirmAnswer(Sdk.RecheckOutcomeNotDone, errorKind = Sdk.ApiErrorKindFailed)
            } else {
                emailChangeConfirmAnswerOf(recheck.outcome, recheck.result, recheck.errorKind.orEmpty(), recheck.retryAfterMillis)
            }
            post { done(answer) }
        }
    }

    override fun cancel() {
        api?.authEmailChangeCancel { _, _ -> }
    }

    override fun signInEmail(done: (String?) -> Unit) {
        val api = api ?: return done(null)
        api.getNetworkUser { result, err ->
            val email = if (err == null && result?.error == null) result?.networkUser?.emailSignIn() else null
            post { done(email) }
        }
    }
}

/** A confirmation's answer, read off the sdk's result: `result` null for none. */
private fun emailChangeConfirmAnswerOf(
    outcome: String,
    result: AuthEmailChangeConfirmResult?,
    errorKind: String,
    retryAfterMillis: Long,
): EmailChangeConfirmAnswer {
    val refusal = result?.error
    return EmailChangeConfirmAnswer(
        outcome = outcome,
        complete = result?.complete == true,
        email = result?.email.orEmpty(),
        otherSessionsSignedOut = result?.otherSessionsSignedOut == true,
        needsCurrentCode = result?.needsCurrentCode() ?: true,
        needsNewCode = result?.needsNewCode() ?: true,
        answered = result != null,
        refusalCode = refusal?.code,
        refusalMessage = refusal?.message.orEmpty(),
        endsRequest = refusal?.endsRequest() == true,
        errorKind = errorKind,
        retryAfterMillis = retryAfterMillis,
    )
}

/** The email change sheet's line in this app's words, never a call's own text. */
private fun emailChangeLineText(context: Context, line: EmailChangeLine): String = when (line) {
    EmailChangeLine.SomethingWentWrong -> context.getString(R.string.something_went_wrong)
    is EmailChangeLine.Refused -> emailChangeRefusalText(context, line.code, line.message)
    EmailChangeLine.SignInRequired -> context.getString(R.string.email_change_sign_in_required)
    EmailChangeLine.Busy -> context.getString(R.string.api_error_busy)
    EmailChangeLine.SendOutcomeUnknown -> context.getString(R.string.email_change_send_outcome_unknown)
    EmailChangeLine.ConfirmOutcomeUnknown -> context.getString(R.string.email_change_confirm_outcome_unknown)
    EmailChangeLine.ConfirmAgain -> context.getString(R.string.email_change_confirm_again)
}
