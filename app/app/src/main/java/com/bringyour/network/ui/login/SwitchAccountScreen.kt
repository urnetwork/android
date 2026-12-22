package com.bringyour.network.ui.login

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.LoginRequest
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.account.GuestPaidSignOutAlert
import com.bringyour.network.ui.account.GuestPaidSignOutGate
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.SubscriptionBalanceCallback

@Composable
fun SwitchAccountScreen(
    currentNetworkName: String,
    targetJwt: String?,
    request: LoginRequest? = null,
    setSwitchAccount: (Boolean) -> Unit,
    // the sign-in screen's error line, which this screen closes to
    setLoginError: (String?) -> Unit = {},
) {

    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication ?: return
    val loginActivity = context as? LoginActivity ?: return

    val onAccept: () -> Unit = accept@{
        if (request == null || !application.isCurrentLoginRequest(request)) return@accept
        if (targetJwt.isNullOrEmpty()) return@accept
        application.logout()
        val acceptedRequest = application.beginLoginRequest() ?: return@accept

        if (!targetJwt.isNullOrEmpty()) {
            // switch to different account

            application.authenticateNetworkSession(acceptedRequest, targetJwt, newNetwork = false) { completion ->
                if (!application.ownsLoginRequest(acceptedRequest)) return@authenticateNetworkSession
                if (completion is LoginClientCompletion.Ready) {
                    loginActivity.finishAuthenticatedLoginNow(acceptedRequest)
                } else {
                    setSwitchAccount(false)
                    // the other account's client limit refused the client:
                    // what to do, and its device list (LoginNavHost); its cap
                    // of active sessions says what to do on the error line
                    if (completion is LoginClientCompletion.Failed) {
                        application.offerSignInClientLimit(acceptedRequest, targetJwt, newNetwork = false, completion.failure)
                        signInClientFailureMessage(context, completion)?.let(setLoginError)
                    }
                }
            }

        } else {
            Log.i("SwitchAccountScreen", "No target jwt found")
        }
    }

    // the switch signs this network out: a guest that has paid is asked first.
    // This screen has no balance of its own, so it reads one as it opens
    var paidWithoutSignIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        application.device?.api?.subscriptionBalance(SubscriptionBalanceCallback { result, err ->
            if (err == null && result != null) {
                paidWithoutSignIn = result.paidWithoutSignIn
            }
        })
    }
    val guestPaidGate = remember { GuestPaidSignOutGate(asks = { paidWithoutSignIn }) }

    val onDecline: () -> Unit = {
        if (request != null && application.isCurrentLoginRequest(request)) loginActivity.navigateToMain()
    }

    // the app itself asks for the sign-in as it opens again
    GuestPaidSignOutAlert(guestPaidGate, addSignIn = onDecline)

    Scaffold() { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                stringResource(id = R.string.switch_account),
                style = MaterialTheme.typography.headlineMedium
            )

            Text(
                stringResource(id = R.string.switch_account_details, currentNetworkName),
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(
                modifier = Modifier.height(16.dp)
            )

            URButton(
                onClick = { guestPaidGate.signOut(onAccept) }
            ) { textStyle ->
                Text(
                    stringResource(id = R.string.switch_account),
                    style = textStyle
                )
            }

            Spacer(
                modifier = Modifier.height(16.dp)
            )

            URButton(
                onClick = onDecline,
                style = ButtonStyle.OUTLINE
            ) { textStyle ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        stringResource(id = R.string.cancel),
                        style = textStyle
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun SwitchAccountScreenPreview() {
    URNetworkTheme {
        SwitchAccountScreen(
            currentNetworkName = "URnetwork123",
            targetJwt = "abc",
            setSwitchAccount = {}
        )
    }
}
