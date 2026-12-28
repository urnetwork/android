package com.bringyour.network.ui.login

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginRequest
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.kit.KitSpace

/**
 * "Sign in to <network>?" for a sign-in a link brought from outside the app
 * (an auth code link, or a wallet return no sign-in of the app's waited for)
 * while signed out: the sdk's SignInLinkPromptFor said confirm_sign_in (owner
 * 2026-12-18: "Yes, add the confirm"). Nothing is signed in until Sign in;
 * Cancel, or back, leaves the app signed out on the sign-in screen.
 */
@Composable
fun SignInLinkScreen(
    linkNetworkName: String,
    targetJwt: String?,
    request: LoginRequest?,
) {
    val loginActivity = LocalContext.current as? LoginActivity ?: return

    val onAccept: () -> Unit = {
        loginActivity.acceptLinkSignIn(request, targetJwt)
    }
    val onDecline: () -> Unit = {
        loginActivity.declineLinkSignIn()
    }

    BackHandler(onBack = onDecline)

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(KitSpace.l),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                stringResource(id = R.string.sign_in_link_title, linkNetworkName),
                style = MaterialTheme.typography.headlineMedium
            )

            Text(
                stringResource(id = R.string.sign_in_link_details),
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(
                modifier = Modifier.height(KitSpace.l)
            )

            URButton(
                onClick = onAccept
            ) { textStyle ->
                Text(
                    stringResource(id = R.string.sign_in),
                    style = textStyle
                )
            }

            Spacer(
                modifier = Modifier.height(KitSpace.l)
            )

            URButton(
                onClick = onDecline,
                style = ButtonStyle.SECONDARY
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
