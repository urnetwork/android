package com.bringyour.network.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * Going to another of the person's networks (Team, DESIGN-UI.md A3 and TM2),
 * on the sign-in screens, which show while MainApplication.switchNetwork signs
 * the new one in. True until it is there. One that failed says why on the
 * sign-in screen, as a switch of accounts does, and is not tried again.
 */
@Composable
internal fun switchesNetwork(setLoginError: (String?) -> Unit): Boolean {
    val activity = LocalContext.current as? LoginActivity ?: return false
    val application = activity.application as? MainApplication ?: return false
    val waiting by application.networkSwitch.collectAsState()
    // the app forgets one that is done, and this screen still has to leave for it
    var seen by remember { mutableStateOf(waiting) }
    LaunchedEffect(waiting) { waiting?.let { seen = it } }
    val switch = seen ?: return false
    LaunchedEffect(switch) {
        val completion = switch.completion.filterNotNull().first()
        if (completion is LoginClientCompletion.Ready) {
            activity.finishAuthenticatedLoginNow(switch.request)
            return@LaunchedEffect
        }
        application.networkSwitch.compareAndSet(switch, null)
        // said here, so it isn't tried again by itself
        application.pendingAccounts.notOpened(switch.byJwt)
        seen = null
        if (completion is LoginClientCompletion.Failed && application.ownsLoginRequest(switch.request)) {
            application.offerSignInClientLimit(switch.request, switch.byJwt, newNetwork = false, completion.failure)
            signInClientFailureMessage(activity, completion)?.let(setLoginError)
        }
    }
    return true
}

/** What stands in the sign-in screen's place for that moment. */
@Composable
internal fun NetworkSwitchScreen() {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier.padding(innerPadding).fillMaxSize().padding(KitSpace.edge),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KitSpinner(label = stringResource(R.string.team_network_switch))
        }
    }
}
