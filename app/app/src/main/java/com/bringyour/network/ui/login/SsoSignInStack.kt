package com.bringyour.network.ui.login

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import com.bringyour.network.BuildConfig
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.utils.listToSdkStringList
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// The single sign-on stack of the sign-in screen and of Add a sign-in method,
// on every flavor: Google, Apple, Microsoft and X, in that order, each a
// button of one look (SsoSignInButton). A provider is shown only when the api
// completes its sign-in (sdk Api.GetSignInMethods, GET /auth/sign-in-methods)
// and this build can run it: the stack is exactly the sdk's SignInStack of the
// two lists, in its order. On 2026-12-06 the apps showed Sign in with
// Microsoft while the api had no Microsoft client, and every attempt ended in
// not_configured; the api's list keeps a button hidden until it can work.
//
// Until the api answers, and when it cannot be read, the stack is the sdk's
// default (Google and Apple). An api's answer is kept for the process by its
// url, so a screen shown again starts with it while it asks again.

/** A provider of the stack, in the stack's order. */
enum class SsoSignInMethod(
    // the sdk's SignInMethod* name, as the api lists it
    val method: String,
    // "Sign in with <provider>"
    @StringRes val labelRes: Int,
    // the provider's logo, drawn on the button's white
    @DrawableRes val logoRes: Int,
) {
    GOOGLE(Sdk.SignInMethodGoogle, R.string.sign_in_with_google, R.drawable.google_login_icon),
    APPLE(Sdk.SignInMethodApple, R.string.sign_in_with_apple, R.drawable.apple_logo),
    MICROSOFT(Sdk.SignInMethodMicrosoft, R.string.sign_in_with_microsoft, R.drawable.microsoft_logo),
    X(Sdk.SignInMethodX, R.string.sign_in_with_x, R.drawable.x_logo),
}

/**
 * The providers of a stack the sdk returned (SignInStack), in its order; a
 * name this app has no button for is left out.
 */
fun ssoSignInMethods(stack: List<String>): List<SsoSignInMethod> =
    stack.mapNotNull { method -> SsoSignInMethod.entries.firstOrNull { it.method == method } }

/**
 * The providers this build runs, the build list of SignInStack: every one
 * where the build offers single sign-on (BRINGYOUR_BUNDLE_SSO_GOOGLE, every
 * flavor today), none otherwise. Google natively where Play services are
 * (Credential Manager) and in the browser on github, Apple in the browser,
 * and Microsoft and X through the sdk's browser flow with the api's client.
 */
fun ssoBuildSignInMethods(ssoOffered: Boolean): List<String> =
    if (ssoOffered) SsoSignInMethod.entries.map { it.method } else listOf()

/**
 * The stack to show for the api's list (null: the api has not answered, the
 * sdk's default) and the build's: the sdk's SignInStack, in its order.
 */
fun ssoSignInStack(apiMethods: List<String>?, buildMethods: List<String>): List<SsoSignInMethod> {
    val stack = Sdk.signInStack(
        apiMethods?.let { listToSdkStringList(it) },
        listToSdkStringList(buildMethods),
    )
    return ssoSignInMethods(sdkStringListToList(stack))
}

// the last answer of each api, by its url, for the process. Main thread.
private val apiSignInMethods = mutableMapOf<String, List<String>>()

/**
 * The providers the api completes (GetSignInMethods), in the stack's order;
 * null when the request failed, and the stack keeps what it shows. An api
 * that predates the route answers the default list (the sdk reads its 404).
 */
private suspend fun requestSignInMethods(api: Api): List<String>? =
    suspendCancellableCoroutine { continuation ->
        api.getSignInMethods { result, err ->
            if (!continuation.isActive) {
                return@getSignInMethods
            }
            if (err != null || result == null) {
                continuation.resume(null)
            } else {
                continuation.resume(sdkStringListToList(result.methods))
            }
        }
    }

/**
 * The stack this screen shows: the sign-in screen's and the add sheet's. The
 * api is asked each time the screen appears, and again for another api
 * (Change Network API), whose url keys the answer. `ssoOffered`: the build
 * offers single sign-on (see [ssoBuildSignInMethods]).
 */
@Composable
fun rememberSsoSignInStack(ssoOffered: Boolean = BuildConfig.BRINGYOUR_BUNDLE_SSO_GOOGLE): List<SsoSignInMethod> {
    // a preview has no sdk: every provider the build offers
    if (LocalInspectionMode.current) {
        return if (ssoOffered) SsoSignInMethod.entries.toList() else listOf()
    }
    val application = LocalContext.current.applicationContext as? MainApplication
    val networkSpace = application?.networkSpaceManagerProvider?.getNetworkSpace()
    val apiUrl = networkSpace?.apiUrl ?: ""
    var apiMethods by remember(apiUrl) { mutableStateOf(apiSignInMethods[apiUrl]) }
    LaunchedEffect(apiUrl) {
        val api = networkSpace?.api ?: return@LaunchedEffect
        val answer = requestSignInMethods(api) ?: return@LaunchedEffect
        apiSignInMethods[apiUrl] = answer
        apiMethods = answer
    }
    return remember(apiMethods, ssoOffered) {
        ssoSignInStack(apiMethods, ssoBuildSignInMethods(ssoOffered))
    }
}
