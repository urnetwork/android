package com.bringyour.network.ui.login

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalInspectionMode
import com.bringyour.network.BuildConfig
import com.bringyour.network.R
import com.bringyour.network.utils.listToSdkStringList
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.Sdk

// The single sign-on stack of the sign-in screen and of Add a sign-in method,
// on every flavor: Google, Apple, Microsoft and X, in that order, each a
// button of one look (SsoSignInButton). The stack is the sdk's SignInStack of
// its default list and the providers this build runs, in the sdk's order.
//
// No screen asks the api for its providers: the sign-in screen and the add
// sheet open without an api call (owner, 2026-12-07), and the api completes
// Microsoft and X from the release that shows them. Until then a provider was
// shown only when the api listed it (GET /auth/sign-in-methods), because on
// 2026-12-06 the apps showed Sign in with Microsoft while the api had no
// Microsoft client, and every attempt ended in not_configured. Which providers
// the default list holds is the sdk's to say.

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
 * The stack to show for the build's providers: the sdk's SignInStack with no
 * api list (its default), in its order.
 */
fun ssoSignInStack(buildMethods: List<String>): List<SsoSignInMethod> {
    val stack = Sdk.signInStack(null, listToSdkStringList(buildMethods))
    return ssoSignInMethods(sdkStringListToList(stack))
}

/**
 * The stack this screen shows: the sign-in screen's and the add sheet's,
 * without an api call. `ssoOffered`: the build offers single sign-on (see
 * [ssoBuildSignInMethods]).
 */
@Composable
fun rememberSsoSignInStack(ssoOffered: Boolean = BuildConfig.BRINGYOUR_BUNDLE_SSO_GOOGLE): List<SsoSignInMethod> {
    // a preview has no sdk: every provider the build offers
    if (LocalInspectionMode.current) {
        return if (ssoOffered) SsoSignInMethod.entries.toList() else listOf()
    }
    return remember(ssoOffered) {
        ssoSignInStack(ssoBuildSignInMethods(ssoOffered))
    }
}
