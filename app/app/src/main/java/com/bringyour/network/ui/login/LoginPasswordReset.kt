package com.bringyour.network.ui.login

import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.connection_region.CantReachPrompt
import com.bringyour.network.ui.components.tabletForm
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.bringyour.sdk.AuthPasswordResetArgs
import com.bringyour.sdk.Sdk
import android.net.Uri
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.labelOnButtonBlue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.bringyour.network.ui.kit.kitIconColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginPasswordReset(
    userAuth: String,
    navController: NavController
) {
    val context = LocalContext.current
    val app = context.applicationContext as? MainApplication
    var user by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(userAuth)) }
    // the address the link goes to, and the after-send screen gets, is the field as edited
    val address = remember { PasswordResetAddress(userAuth) }
    var inProgress by remember { mutableStateOf(false) }
    var passwordResetError by remember { mutableStateOf<String?>(null) }
    // why the server did not send the link, and after a rate limit, when it will
    var resetNotice by remember { mutableStateOf<VerifySendNotice>(VerifySendNotice.Sent) }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var resendCooldown by remember { mutableStateOf<ResendCooldown?>(null) }
    val isBtnEnabled by remember {
        derivedStateOf {
            // an email address or a phone number the login sends
            // (Sdk.classifyUserAuth, one rule on every app)
            !inProgress && resendCooldown?.canResend(nowMillis) != false &&
                    Sdk.classifyUserAuth(user.text).valid
        }
    }
    val passwordResetErrorMsg = stringResource(id = R.string.login_error)

    val scope = rememberCoroutineScope()

    val sendResetLink: () -> Unit = sendResetLink@{
        if (!isBtnEnabled) {
            return@sendResetLink
        }

        passwordResetError = null
        resetNotice = VerifySendNotice.Sent

        address.typed = user.text
        val args = AuthPasswordResetArgs()
        args.userAuth = address.userAuth
        val afterSendRoute = address.afterSendRoute(Uri::encode)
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

                    navController.navigate(afterSendRoute) {
                        popUpTo("login-initial") { inclusive = false }
                    }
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

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }, colors = kitIconColors()) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
                actions = {},
            )
        },
    ) { innerPadding ->

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    // outside of the scroll: the page then ends above the keyboard and moves the field in use there
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .tabletForm()
                    .padding(top = KitSpace.l, start = KitSpace.l, bottom = 124.dp, end = KitSpace.l),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Column {
                    Text(
                        stringResource(id = R.string.forgot_password),
                        style = MaterialTheme.typography.headlineSmall
                    )

                    Spacer(modifier = Modifier.height(KitSpace.xxl))

                    URTextInput(
                        value = user,
                        onValueChange = { newValue ->
                            user = newValue
                            passwordResetError = null
                        },
                        placeholder = stringResource(id = R.string.user_auth_placeholder),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Go
                        ),
                        onGo = {
                            sendResetLink()
                        },
                        label = stringResource(id = R.string.user_auth_label),
                        enabled = !inProgress
                    )


                    Text(
                        stringResource(id = R.string.check_junk_mail),
                        style = KitType.caption.copy(color = TextMuted)
                    )

                    Spacer(modifier = Modifier.height(KitSpace.xxl))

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
                            Text(stringResource(id = R.string.send_reset_link), style = buttonTextStyle)
                            Spacer(modifier = Modifier.width(KitSpace.xs))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = labelOnButtonBlue(buttonTextStyle)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(KitSpace.s))
                    URInlineErrorText(passwordResetError ?: resetNoticeText)
                }
            }
        }
    }
}

@Preview
@Composable
private fun LoginPasswordResetPreview() {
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
                LoginPasswordReset(
                    userAuth = "hello@urnetwork.com",
                    navController
                )
            }
        }
    }
}
