package com.bringyour.network.ui.login

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.connection_region.CantReachPrompt
import com.bringyour.network.ui.components.tabletForm
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.bringyour.sdk.AuthPasswordResetArgs
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.PageBackground
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginPasswordResetAfterSend(
    userAuth: String,
    navController: NavController
) {
    val context = LocalContext.current
    val app = context.applicationContext as? MainApplication
    var markAsSent by remember { mutableStateOf(false) }
    var inProgress by remember { mutableStateOf(false) }
    var passwordResetError by remember { mutableStateOf<String?>(null) }
    // why the server did not send the link, and after a rate limit, when it will
    var resetNotice by remember { mutableStateOf<VerifySendNotice>(VerifySendNotice.Sent) }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var resendCooldown by remember { mutableStateOf<ResendCooldown?>(null) }
    val isBtnEnabled by remember {
        derivedStateOf {
            !inProgress && !markAsSent && resendCooldown?.canResend(nowMillis) != false
        }
    }
    val titleSize: TextUnit = dimensionResource(id = R.dimen.login_title_size).value.sp
    val passwordResetErrorMsg = stringResource(id = R.string.login_error)

    val scope = rememberCoroutineScope()

    val sendResetLink: () -> Unit = sendResetLink@{
        if (!isBtnEnabled) {
            return@sendResetLink
        }

        passwordResetError = null
        resetNotice = VerifySendNotice.Sent

        val args = AuthPasswordResetArgs()
        args.userAuth = userAuth.trim()
        // a rate limit or failed send comes back in `result.error`, with the retry time
        args.resultErrors = true

        inProgress = true

        app?.api?.authPasswordReset(args) { result, err ->
            scope.launch {
                inProgress = false

                val error = result?.error?.toVerifySendError()
                if (err != null && ApiErrorClassifier.sdk.classify(err)?.outcomeUnknown == true) {
                    // the link may have been sent: check the inbox before asking again (AND-12)
                    resetNotice = passwordResetNotice(true, null, outcomeUnknown = true)
                } else if (err != null) {
                    CantReachPrompt.shared.report(err)
                    // never the call's own error: its kind's line, such as too
                    // many tries for the edge's 429 (signInFailureMessage)
                    passwordResetError = signInFailureMessage(context, err, null, null, passwordResetErrorMsg)
                } else if (passwordResetNotice(result == null, error) != VerifySendNotice.Sent) {
                    resetNotice = passwordResetNotice(result == null, error)
                    nowMillis = System.currentTimeMillis()
                    resendCooldown = ResendCooldown.after(error, nowMillis)
                } else {
                    passwordResetError = null

                    markAsSent = true
                }
            }
        } ?: run {
            passwordResetError = passwordResetErrorMsg
            inProgress = false
        }
    }

    val resetNoticeText = passwordResetNoticeText(resetNotice.at(resendCooldown, nowMillis))

    // tick the rate-limit countdown until a new link can be requested
    LaunchedEffect(resendCooldown) {
        while (resendCooldown?.canResend(nowMillis) == false) {
            delay(1000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    LaunchedEffect(markAsSent) {
        if (markAsSent) {
            delay(5000L)
            markAsSent = false
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {},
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
                .fillMaxSize()
                .padding(innerPadding)
                .padding(top = 16.dp, start = 16.dp, bottom = 124.dp, end = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column (
                modifier = Modifier
                    .fillMaxWidth().tabletForm()
            ) {
                Text(
                    stringResource(id = R.string.reset_link_sent),
                    style = MaterialTheme.typography.headlineLarge,
                    fontSize = titleSize
                )

                Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.login_margin_lg)))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    Text(
                        "${stringResource(id = R.string.reset_link_sent_to)} $userAuth",
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(id = R.string.check_junk_mail),
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                )
                Spacer(modifier = Modifier.height(32.dp))

                URButton(
                    onClick = {
                        sendResetLink()
                    },
                    enabled = isBtnEnabled,
                    isProcessing = inProgress
                ) { buttonTextStyle ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (markAsSent) stringResource(id = R.string.sent) else stringResource(id = R.string.resend_reset_link),
                            style = buttonTextStyle
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                URInlineErrorText(passwordResetError ?: resetNoticeText)
            }
        }
    }
}

@Preview
@Composable
private fun LoginPasswordResetAfterSendPreview() {

    val navController = rememberNavController()

    URNetworkTheme {
        Scaffold(
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LoginPasswordResetAfterSend(
                    userAuth = "hello@bringyour.com",
                    navController
                )
            }
        }
    }
}
