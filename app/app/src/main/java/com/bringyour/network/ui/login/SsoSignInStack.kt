package com.bringyour.network.ui.login

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SignInMethodsSnapshot

// The single sign-on stack of the sign-in screen and of Add a sign-in method,
// on every flavor: Google, Apple, Microsoft and X, in that order, each a
// button of one look (SsoSignInButton).
//
// The sign-in screen's stack follows the server (owner, 2026-12-25: "Yes, all
// apps follow the server"), so a provider with a security problem can be switched off for
// everyone at once. The rules are the sdk's (SignInMethodsViewController, sdk
// sign_in_methods_view_controller.go): the buttons are there at once, from the
// last answer or else every provider this build runs; the server is asked in
// the background, only while the sign-in screen shows; and no button moves,
// comes or goes while it shows. A provider the server switched off stays in its
// place, greyed, and a tap on it says what to do instead of starting a sign-in
// that is refused. Add a sign-in method asks nothing (owner, 2026-12-07): it
// offers every provider the build runs, and shows the server's refusal.

/** A provider of the stack, in the stack's order. */
enum class SsoSignInMethod(
    // the sdk's SignInMethod* name, as the api lists it
    val method: String,
    // "Sign in with <provider>"
    @StringRes val labelRes: Int,
    // the provider's logo, drawn on the button's white
    @DrawableRes val logoRes: Int,
    // the provider's name
    @StringRes val nameRes: Int,
) {
    GOOGLE(Sdk.SignInMethodGoogle, R.string.sign_in_with_google, R.drawable.google_login_icon, R.string.google),
    APPLE(Sdk.SignInMethodApple, R.string.sign_in_with_apple, R.drawable.apple_logo, R.string.apple),
    MICROSOFT(Sdk.SignInMethodMicrosoft, R.string.sign_in_with_microsoft, R.drawable.microsoft_logo, R.string.microsoft),
    X(Sdk.SignInMethodX, R.string.sign_in_with_x, R.drawable.x_logo, R.string.x),
}

/**
 * The stack's providers in its order, and those of them the server switched
 * off for now ([off]).
 */
class SsoSignInStack(
    private val providers: List<SsoSignInMethod>,
    val off: Set<SsoSignInMethod> = setOf(),
) : List<SsoSignInMethod> by providers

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
 * The stack of the sdk's rows, each a provider's name and whether the server
 * switched it off, in the sdk's order.
 */
fun ssoSignInStack(rows: List<Pair<String, Boolean>>): SsoSignInStack = SsoSignInStack(
    providers = ssoSignInMethods(rows.map { (method, _) -> method }),
    off = ssoSignInMethods(rows.filter { (_, off) -> off }.map { (method, _) -> method }).toSet(),
)

/** The stack of the sdk's snapshot, or an empty one without it. */
private fun ssoSignInStack(snapshot: SignInMethodsSnapshot?): SsoSignInStack {
    val rows = snapshot?.rows
    return ssoSignInStack(
        (0 until (rows?.len() ?: 0L)).mapNotNull { rows?.get(it) }.map { row -> row.method to row.off }
    )
}

/**
 * The stack without the server, for the build's providers: the sdk's
 * SignInStack with no api list (its default), in its order.
 */
fun ssoDefaultStack(buildMethods: List<String>): List<SsoSignInMethod> =
    ssoSignInMethods(sdkStringListToList(Sdk.signInStack(null, listToSdkStringList(buildMethods))))

/**
 * The add sheet's stack, without an api call. `ssoOffered`: the build offers
 * single sign-on (see [ssoBuildSignInMethods]).
 */
@Composable
fun rememberSsoDefaultStack(ssoOffered: Boolean = BuildConfig.BRINGYOUR_BUNDLE_SSO_GOOGLE): List<SsoSignInMethod> {
    // a preview has no sdk: every provider the build offers
    if (LocalInspectionMode.current) {
        return if (ssoOffered) SsoSignInMethod.entries.toList() else listOf()
    }
    return remember(ssoOffered) {
        ssoDefaultStack(ssoBuildSignInMethods(ssoOffered))
    }
}

/**
 * A remember key that is the same only for the same object: a gomobile proxy's
 * equals is not identity.
 */
internal class SameObject(private val value: Any?) {
    override fun equals(other: Any?): Boolean = other is SameObject && other.value === value
    override fun hashCode(): Int = System.identityHashCode(value)
}

/**
 * The sign-in screen's stack, which follows the server. It is whole at the
 * first draw; the screen's first effect then asks the server
 * once, and its answer greys a provider that is off, or lights one that is on
 * again. Another network space has a stack of its own. `ssoOffered`: the build
 * offers single sign-on (see [ssoBuildSignInMethods]).
 */
@Composable
fun rememberSsoSignInStack(ssoOffered: Boolean = BuildConfig.BRINGYOUR_BUNDLE_SSO_GOOGLE): SsoSignInStack {
    // a preview has no sdk: every provider the build offers
    if (LocalInspectionMode.current) {
        return SsoSignInStack(if (ssoOffered) SsoSignInMethod.entries.toList() else listOf())
    }
    val networkSpace = (LocalContext.current.applicationContext as? MainApplication)
        ?.networkSpaceManagerProvider?.getNetworkSpace()
    val controller = remember(SameObject(networkSpace), ssoOffered) {
        networkSpace?.openSignInMethodsViewController(listToSdkStringList(ssoBuildSignInMethods(ssoOffered)))
    }
    var stack by remember(SameObject(controller), ssoOffered) {
        mutableStateOf(
            if (controller != null) {
                ssoSignInStack(controller.snapshot)
            } else {
                // no network space yet: every provider the build offers
                SsoSignInStack(ssoSignInMethods(ssoBuildSignInMethods(ssoOffered)))
            }
        )
    }
    DisposableEffect(SameObject(controller)) {
        val sub = controller?.addSignInMethodsListener { snapshot ->
            // on a goroutine of the sdk's; the state is safe to set from any thread
            stack = ssoSignInStack(snapshot)
        }
        controller?.start()
        onDispose {
            sub?.close()
            controller?.close()
        }
    }
    return stack
}
