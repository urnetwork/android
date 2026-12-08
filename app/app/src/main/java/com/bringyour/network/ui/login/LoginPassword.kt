package com.bringyour.network.ui.login

import com.bringyour.network.ui.components.tabletForm
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import com.bringyour.network.ui.components.overlays.WelcomeAnimatedOverlayLogin
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginStartupFailure
import com.bringyour.network.MainApplication
import com.bringyour.network.PasswordLoginCompletion
import com.bringyour.network.R
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.theme.BlueMedium
import android.net.Uri
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.DisabledIcon
import com.bringyour.network.ui.theme.labelOnButtonBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginPassword(
    userAuth: String,
    navController: NavController
) {
    val context = LocalContext.current
    val app = context.applicationContext as? MainApplication
    val loginActivity = context as? LoginActivity
    val user = TextFieldValue(userAuth)
    var password by remember { mutableStateOf(TextFieldValue()) }
    var inProgress by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    var welcomeOverlayVisible by remember { mutableStateOf(false) }
    var isContentVisible by remember { mutableStateOf(true) }
    val titleSize: TextUnit = dimensionResource(id = R.dimen.login_title_size).value.sp
    val loginErrMsg = stringResource(id = R.string.login_error)

    LaunchedEffect(Unit) {
        inProgress = false
    }

    val scope = rememberCoroutineScope()

    val login: () -> Unit = login@{
        if (inProgress || password.text.isEmpty()) {
            return@login
        }

        loginError = null
        inProgress = true

        val application = app
        if (application == null) {
            loginError = loginErrMsg
            inProgress = false
            return@login
        }
        val attempt = application.authenticateWithPassword(user.text, password.text) { request, completion ->
            if (completion is PasswordLoginCompletion.Ready) {
                loginActivity?.finishAuthenticatedLoginAfterWelcome(request)
            }
            scope.launch {
                if (!application.ownsLoginRequest(request)) return@launch
                when (completion) {
                    is PasswordLoginCompletion.Failed -> {
                        inProgress = false
                        // a refused password in the server's words, else this
                        // screen's line; a request that failed never shows its
                        // own error (Sdk.signInErrorText)
                        loginError = if (completion.failure == LoginStartupFailure.PASSWORD_AUTH_REQUEST_FAILED) {
                            signInErrorLine(completion.message, null, loginErrMsg)
                        } else {
                            completion.message ?: loginErrMsg
                        }
                    }
                    is PasswordLoginCompletion.VerificationRequired -> {
                        inProgress = false
                        navController.navigate(verifyRoute(completion.userAuth, completion.sendError))
                    }
                    is PasswordLoginCompletion.Ready -> {
                        loginError = null
                        isContentVisible = false
                        delay(500)
                        if (application.isCurrentLoginRequest(request)) welcomeOverlayVisible = true
                    }
                }
            }
        }
        if (attempt == null) {
            loginError = loginErrMsg
            inProgress = false
        }
        Unit
    }

    AnimatedVisibility(
        visible = isContentVisible,
        enter = EnterTransition.None,
        exit = fadeOut()
    ) {

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(id = R.string.back)
                            )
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
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Text(
                    stringResource(id = R.string.login_password_header),
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center,
                    fontSize = titleSize
                )

                Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.login_margin_lg)))

                LoginPasswordForm(
                    user = user,
                    password = password,
                    setPassword = {
                        password = it
                        loginError = null
                    },
                    login = login,
                    inProgress = inProgress,
                    loginError = loginError,
                    onResetPassword = {
                        navController.navigate("reset-password/${Uri.encode(userAuth)}")
                    }
                )
            }
        }
    }

    if (welcomeOverlayVisible) {
        WelcomeAnimatedOverlayLogin()
    }
}

@Composable
fun LoginPasswordForm(
    user: TextFieldValue,
    password: TextFieldValue,
    setPassword: (TextFieldValue) -> Unit,
    login: () -> Unit,
    inProgress: Boolean,
    loginError: String?,
    onResetPassword: () -> Unit
) {
    Column(
        modifier = Modifier
            .tabletForm()
            .imePadding()
    ) {
        URTextInput(
            value = user,
            onValueChange = {},
            placeholder = stringResource(id = R.string.user_auth_placeholder),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            ),
            label = stringResource(id = R.string.user_auth_label),
            enabled = false
        )

        URTextInput(
            value = password,
            onValueChange = { newValue ->
                setPassword(newValue)
            },
            placeholder = "*****************",
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Go
            ),
            isPassword = true,
            modifier = Modifier.testTag("acceptance.password.input"),
            label = stringResource(id = R.string.password_label),
            enabled = !inProgress,
            onGo = {
                if (password.text.isNotEmpty() && !inProgress) { login() }
            }
        )
        // }

        Spacer(modifier = Modifier.height(16.dp))

        URButton(
            onClick = {
                login()
            },
            enabled = !inProgress && password.text.isNotEmpty(),
            isProcessing = inProgress,
            modifier = Modifier.testTag("acceptance.password.submit")
        ) { buttonTextStyle ->
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(id = R.string.continue_txt), style = buttonTextStyle)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (!inProgress) labelOnButtonBlue(buttonTextStyle) else DisabledIcon
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        URInlineErrorText(loginError)

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(id = R.string.forgot_password))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                stringResource(id = R.string.reset_it),
                style = TextStyle(
                    color = if (inProgress) TextMuted else BlueMedium,
                    fontSize = 16.sp
                ),
                modifier = Modifier.clickable {
                    if (!inProgress) {
                        onResetPassword()
                    }
                }
            )
        }
    }
}

@Preview()
@Composable
private fun LoginPasswordPreview() {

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
                LoginPassword(
                    userAuth = "hello@urnetwork.com",
                    navController
                )
            }
        }
    }
}

//@Preview(
//    name = "Landscape Preview",
//    device = "spec:width=1920dp,height=1080dp,dpi=480"
//)
//@Composable
//private fun LoginPasswordLandscapePreview() {
//    val navController = rememberNavController()
//
//    URNetworkTheme {
//        Scaffold(
//            modifier = Modifier.fillMaxSize()
//        ) { innerPadding ->
//            Box(
//                modifier = Modifier
//                    .fillMaxSize()
//                    .padding(innerPadding)
//            ) {
//                LoginPassword(
//                    userAuth = "hello@urnetwork.com",
//                    navController
//                )
//            }
//        }
//    }
//}
