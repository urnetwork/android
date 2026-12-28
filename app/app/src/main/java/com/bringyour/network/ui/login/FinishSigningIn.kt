package com.bringyour.network.ui.login

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.MainApplication
import com.bringyour.network.PendingAccountOffer
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.StillWorkingText
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Finish signing in, on the sign-in screens (owner decision 10): the app
 * holds a new account's saved token, but this device's client step never
 * finished (it failed, or the app restarted before it). The dialog's button
 * repeats only the client step with the saved token; the account is never
 * created again. Its failure is worded as every client step's is, never by
 * the call's own text. Closing the dialog leaves the token saved, so the
 * sign-in screens offer it again next time.
 *
 * Another network of the person's (MainApplication.switchNetwork), whose
 * sign-in the app stopped in, signs in at once: they asked for it before. The
 * button is there to try again.
 */
@Composable
fun FinishSigningInOffer() {
    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication ?: return
    val loginActivity = context as? LoginActivity
    val scope = rememberCoroutineScope()

    // read off the main thread: the store opens a Keystore-sealed file
    var offer by remember { mutableStateOf<PendingAccountOffer.FinishSigningIn?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    var inProgress by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        offer = withContext(Dispatchers.IO) {
            application.pendingAccounts.offer(sessionNetworkId = null) as? PendingAccountOffer.FinishSigningIn
        }
    }

    val finish = offer ?: return
    if (dismissed) {
        return
    }
    val clientError = stringResource(id = R.string.login_client_error)
    val signIn: () -> Unit = {
        inProgress = true
        error = null
        application.finishSigningIn(finish.byJwt, finish.newNetwork) { request, completion ->
            if (completion is LoginClientCompletion.Ready && request != null) {
                loginActivity?.finishAuthenticatedLoginNow(request)
            }
            scope.launch {
                inProgress = false
                if (completion is LoginClientCompletion.Failed) {
                    // the client step's words by the sdk's kind, or a refusal's
                    error = signInClientFailureMessage(context, completion)
                        ?: completion.message
                        ?: clientError
                } else {
                    dismissed = true
                }
            }
        }
    }
    LaunchedEffect(finish) { if (!finish.newNetwork && !inProgress) signIn() }
    FoldSafeAlertDialog(
        onDismissRequest = { if (!inProgress) dismissed = true },
        text = {
            Column {
                Text(stringResource(id = R.string.finish_signing_in_notice))
                StillWorkingText(active = inProgress)
                error?.let { URInlineErrorText(it) }
            }
        },
        confirmButton = {
            URTextButton(
                enabled = !inProgress,
                onClick = signIn,
            ) {
                Text(stringResource(id = R.string.finish_signing_in))
            }
        },
        dismissButton = {
            URTextButton(enabled = !inProgress, onClick = { dismissed = true }) {
                Text(stringResource(id = R.string.cancel))
            }
        },
    )
}
