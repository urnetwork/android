package com.bringyour.network.ui.profile

import com.bringyour.network.ui.components.tabletReadableColumn
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.R
import com.bringyour.network.ui.account.AccountViewModel
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.AccountSwitcher
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.overlays.OverlayMode
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.shared.viewmodels.OverlayViewModel
import com.bringyour.network.ui.login.ResendCooldown
import com.bringyour.network.ui.login.VerifySendNotice
import com.bringyour.network.ui.login.passwordResetNoticeText
import com.bringyour.network.ui.login.passwordResetNotice
import com.bringyour.network.ui.settings.passwordResetUserAuth
import com.bringyour.network.ui.shared.viewmodels.ResetPasswordFunction
import com.bringyour.network.ui.shared.viewmodels.ResetPasswordViewModel
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import androidx.compose.ui.unit.sp
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.PageBackground
import kotlinx.coroutines.delay


@Composable
fun ProfileScreen(
    navController: NavController,
    accountViewModel: AccountViewModel,
    overlayViewModel: OverlayViewModel,
    resetPasswordViewModel: ResetPasswordViewModel = hiltViewModel()
) {

    val networkUser by accountViewModel.networkUser.collectAsState()

    ProfileScreen(
        navController = navController,
        loginMode = accountViewModel.loginMode,
        isSendingResetPassLink = resetPasswordViewModel.isSendingResetPassLink,
        sendResetLink = resetPasswordViewModel.sendResetLink,
        networkName = networkUser?.networkName ?: "",
        userAuth = networkUser?.let {
            passwordResetUserAuth(
                it.authTypes,
                it.authType,
                it.userAuth,
                it.passwordSignIns,
            )
        },
        launchOverlay = overlayViewModel.launch
    )

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    navController: NavController,
    loginMode: LoginMode,
    isSendingResetPassLink: Boolean,
    sendResetLink: ResetPasswordFunction,
    networkName: String,
    userAuth: String?,
    launchOverlay: (OverlayMode) -> Unit
) {

    val context = LocalContext.current
    var lastResetTime by remember { mutableStateOf(0L) }
    var cooldownTrigger by remember { mutableStateOf(0) }
    val cooldownPeriod = 15_000L // 15 seconds

    // disable send reset email for 15 seconds after successfully sending
    LaunchedEffect(lastResetTime) {
        if (lastResetTime > 0L) {
            delay(cooldownPeriod)
            cooldownTrigger++ // trigger recomposition
        }
    }

    // after the server refused a reset link for too many attempts, wait until it will send one
    var resetNowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var resetCooldown by remember { mutableStateOf<ResendCooldown?>(null) }
    LaunchedEffect(resetCooldown) {
        while (resetCooldown?.canResend(resetNowMillis) == false) {
            delay(1000L)
            resetNowMillis = System.currentTimeMillis()
        }
    }

    val resendBtnEnabled by remember {
        derivedStateOf {
            cooldownTrigger
            resetCooldown?.canResend(resetNowMillis) != false &&
            userAuth != null &&
                    !isSendingResetPassLink &&
                    (System.currentTimeMillis() - lastResetTime > cooldownPeriod)
        }
    }

    val resetPasswordErr = stringResource(id = R.string.something_went_wrong)
    val resetCooldownText = resetCooldown?.notice(resetNowMillis)?.let { passwordResetNoticeText(it) }
    val resetSendFailedMsg = stringResource(id = R.string.error_sending_password_reset_link)
    val resetPasswordEmailSentMsg = stringResource(id = R.string.reset_password_email_sent, userAuth ?: stringResource(id = R.string.unknown))

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.profile),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
                actions = {},
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .tabletReadableColumn()
                .padding(16.dp)
                .imePadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.profile),
                    style = MaterialTheme.typography.headlineSmall
                )
                AccountSwitcher(
                    loginMode = loginMode,
                    networkName = networkName,
                    openReferrals = { navController.navigate(Route.Referrals) },
                    createAccount = { navController.navigate(Route.GuestConversion) }
                )
            }
            Spacer(modifier = Modifier.height(64.dp))

            // the name, how it is held and who claims it have a page of their own
            KitGroup {
                KitRow(
                    stringResource(id = R.string.name_title),
                    end = KitEnd.Go(networkName),
                    onClick = { navController.navigate(Route.NetworkName) { launchSingleTop = true } },
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            URTextInput(
                value = TextFieldValue(""),
                onValueChange = {},
                enabled = false,
                label = stringResource(id = R.string.password_label),
                isPassword = true,
            )

            if (userAuth != null) {

                Text(
                    stringResource(id = R.string.change_password),
                    modifier = Modifier
                        .clickable(enabled = resendBtnEnabled) {
                            sendResetLink(
                                userAuth,
                                {
                                    lastResetTime = System.currentTimeMillis()
                                    Toast.makeText(
                                        context,
                                        resetPasswordEmailSentMsg,
                                        Toast.LENGTH_LONG
                                    ).show()
                                },
                                { sendError, outcomeUnknown ->
                                    resetNowMillis = System.currentTimeMillis()
                                    resetCooldown = ResendCooldown.after(sendError, resetNowMillis)
                                    val message = when (val notice = passwordResetNotice(sendError == null, sendError, outcomeUnknown)) {
                                        // the link may have been sent: check the inbox first (AND-12)
                                        VerifySendNotice.Unconfirmed -> context.getString(R.string.password_reset_outcome_unknown)
                                        is VerifySendNotice.RateLimited -> context.resources.getQuantityString(
                                            R.plurals.reset_link_rate_limited,
                                            notice.minutes,
                                            notice.minutes,
                                        )
                                        is VerifySendNotice.ServerMessage -> notice.message
                                        else -> if (sendError == null) resetPasswordErr else resetSendFailedMsg
                                    }
                                    Toast.makeText(
                                        context,
                                        message,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        }
                    ,
                    style = TextStyle(
                        color = if (resendBtnEnabled) BlueMedium else TextMuted
                    )
                )

                if (resetCooldownText != null) {
                    Text(
                        resetCooldownText,
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    )
                }

            }
        }
    }
}

@Preview
@Composable
fun ProfileScreenPreview() {
    val navController = rememberNavController()
    URNetworkTheme {
        ProfileScreen(
            navController,
            loginMode = LoginMode.Authenticated,
            isSendingResetPassLink = false,
            sendResetLink = {_, _, _ ->},
            userAuth = "hello@bringyour.com",
            networkName = "my_network",
            launchOverlay = {}
        )
    }
}
