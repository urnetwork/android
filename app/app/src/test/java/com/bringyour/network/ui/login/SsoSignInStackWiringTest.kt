package com.bringyour.network.ui.login

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The single sign-on stack on every flavor's sign-in screen and in Add a
 * sign-in method (owner, 2026-12-06): Google, Apple, Microsoft and X, in that
 * order, as the sdk's stack holds them, on one button look (SsoSignInButton).
 * Microsoft was a tile apart from Google and Apple, and shown while the api
 * could not complete it. A provider the server switched off is greyed in its
 * place on the sign-in screen (rememberSsoSignInStack), and a tap on it starts
 * no sign-in; the sheet asks nothing (rememberSsoDefaultStack). X returns
 * through ur://oauth/x wherever ur://oauth/microsoft returns. Read from the sources: the screens and
 * activities need the sdk and a device, which these JVM tests do not have.
 */
class SsoSignInStackWiringTest {

    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        // play, github and solana_dapp
        private val FLAVORS = listOf("google", "ungoogle", "solana_dapp")

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }

        private fun count(source: String, text: String): Int =
            Regex(Regex.escape(text)).findAll(source).count()
    }

    @Test
    fun everyFlavorsSignInScreenShowsTheGatedStackInOrder() {
        for (flavor in FLAVORS) {
            val initial = moduleFile("src/$flavor/java/com/bringyour/network/ui/login/LoginInitial.kt").readText()
            val actions = between(initial, "fun LoginInitialActions(", "NetworkServerSelector(enabled = !isLoginInProgress)")
            assertTrue(flavor, actions.contains("val ssoStack = rememberSsoSignInStack()"))
            // the stack's order is the sdk's; each provider has its own action and spinner
            val sso = between(actions, "sso = ssoStack.map { provider ->", "full = listOf(")
            val lines = listOf(
                "SsoSignInMethod.GOOGLE -> SsoLoginMethod(provider = provider, onClick = onGoogleLogin, processing = googleAuthInProgress)",
                "SsoSignInMethod.APPLE -> SsoLoginMethod(provider = provider, onClick = onAppleLogin, processing = appleAuthInProgress)",
                "SsoSignInMethod.MICROSOFT -> SsoLoginMethod(provider = provider, onClick = onMicrosoftLogin, processing = microsoftAuthInProgress)",
                "SsoSignInMethod.X -> SsoLoginMethod(provider = provider, onClick = onXLogin, processing = xAuthInProgress)",
            )
            for (line in lines) {
                assertTrue("$flavor: $line", sso.contains(line))
            }
            // no provider is a pill or a tile of its own any more
            val rest = actions.substring(actions.indexOf("full = listOf("))
            for (provider in listOf("onGoogleLogin", "onAppleLogin", "onMicrosoftLogin", "onXLogin")) {
                assertFalse("$flavor: $provider", rest.contains(provider))
            }
            // X's round trip holds the other sign-ins as Microsoft's does, and
            // ends when the screen comes back
            assertTrue(flavor, actions.contains("|| microsoftAuthInProgress || xAuthInProgress ||"))
            assertTrue(flavor, initial.contains("xLogin = {"))
            assertTrue(flavor, initial.contains("connectBrowserSignIn(BrowserSignInProvider.X)"))
            assertTrue(flavor, initial.contains("BrowserSignInProvider.X -> loginViewModel.setXAuthInProgress(true)"))
            assertTrue(flavor, initial.contains("loginViewModel.setXAuthInProgress(false)"))
        }
    }

    @Test
    fun theStackDrawsEveryProviderWithTheOneButton() {
        val stack = moduleFile("src/main/java/com/bringyour/network/ui/login/LoginStack.kt").readText()
        assertEquals(1, count(stack, "SsoSignInButton("))
        for (helper in listOf("fun googleLoginMethod(", "fun appleLoginMethod(", "fun microsoftLoginMethod(")) {
            assertFalse(helper, stack.contains(helper))
        }
        val sheet = moduleFile("src/main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt").readText()
        // the sheet's options are the shared one, the button included: the
        // option itself, and Apple's, Microsoft's and X's
        assertEquals(1, count(sheet, "SsoSignInButton("))
        assertEquals(4, count(sheet, "SsoAddSignInOption("))
        for (flavor in FLAVORS) {
            val google = moduleFile("src/$flavor/java/com/bringyour/network/ui/settings/GoogleAddAuthButton.kt").readText()
            assertTrue(flavor, google.contains("SsoAddSignInOption("))
            assertTrue(flavor, google.contains("provider = SsoSignInMethod.GOOGLE,"))
            assertFalse(flavor, google.contains("URButton("))
        }
    }

    @Test
    fun aTapOnAProviderThatIsOffStartsNoSignIn() {
        for (flavor in FLAVORS) {
            val initial = moduleFile("src/$flavor/java/com/bringyour/network/ui/login/LoginInitial.kt").readText()
            assertTrue(flavor, initial.contains("ssoOff = ssoStack.off,"))
            assertTrue(flavor, initial.contains("onSsoOff = onSsoOff"))
            // where the screen shows its other sign-in errors
            val off = between(initial, "onSsoOff = { provider ->", "}")
            assertTrue(flavor, off.contains("setLoginError(context.getString(R.string.sign_in_method_off, context.getString(provider.nameRes)))"))
        }
        val stack = moduleFile("src/main/java/com/bringyour/network/ui/login/LoginStack.kt").readText()
        assertTrue(stack.contains("val off = method.provider in ssoOff"))
        assertTrue(stack.contains("onClick = if (off) ({ onSsoOff(method.provider) }) else method.onClick,"))

        // greyed and still pressed: only `enabled` takes the press away
        val button = moduleFile("src/main/java/com/bringyour/network/ui/login/SsoSignInButton.kt").readText()
        assertTrue(button.contains(".alpha(if (processing || enabled && !off) 1f else SsoButtonMetrics.DISABLED_ALPHA)"))
        assertEquals(1, count(button, "!off"))
    }

    @Test
    fun theAddSheetOffersTheGatedStackAndAddsX() {
        val sheet = moduleFile("src/main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt").readText()
        assertTrue(sheet.contains("val ssoStack = rememberSsoDefaultStack(showSsoOptions)"))
        assertTrue(sheet.contains("val methods = remember(ssoStack) { addAuthMethods(ssoStack) }"))
        assertTrue(sheet.contains("onClick = { launchBrowserAdd(BrowserSignInProvider.X) },"))
        assertTrue(sheet.contains("hintRes = R.string.sign_in_with_x_to_add_it,"))
        assertTrue(sheet.contains("AddAuthMethod.X -> stringResource(id = R.string.x)"))
        // an X add return is finished by the sdk for the add attempt only, and added as X
        val returns = between(sheet, "val browserReturn by BrowserAddSignInReturns.pending.collectAsState()", "// a full code verifies")
        assertTrue(returns.contains("finishBrowserSignIn(r.provider, browserSignInStore(context, r.provider), r.returnUrl, SSO_OAUTH_PURPOSE_ADD)"))
        assertTrue(returns.contains("BrowserSignInProvider.X -> AddedSignInMethod.X"))
        assertTrue(returns.contains("args.authJwtType = r.provider.authJwtType"))
    }

    // ur://oauth/x returns wherever ur://oauth/microsoft does: an add attempt's
    // to the add sheet, any other to the login, before the links to the app's
    // sections and the catch-all ur:// links
    @Test
    fun everyFlavorRoutesTheXReturnAsMicrosofts() {
        for (flavor in FLAVORS) {
            val activity = moduleFile("src/$flavor/java/com/bringyour/network/LoginActivity.kt").readText()
            val links = between(activity, "intent?.data?.takeIf { firstCreation }?.let { u ->", "\n        } else if (app.device != null) {")
            assertTrue(flavor, links.contains("val browserSignIn = browserSignInReturnProvider(u)"))
            val browser = links.indexOf("} else if (browserSignIn != null) {")
            val forward = links.indexOf("forwardBrowserAddSignInReturn(this, browserSignIn, u, MainActivity::class.java)")
            val login = links.indexOf("browserOAuthLogin(browserSignIn, u)")
            val section = links.indexOf("} else if (SectionLinks.deliver(u.toString())) {")
            val catchAll = links.indexOf("createWithUri(u)")
            assertTrue(flavor, 0 <= browser && browser < forward && forward < login && login < section && section < catchAll)
            assertTrue(flavor, links.contains("browserSignInReturnRoute("))
            assertTrue(flavor, links.contains("browserSignInStore(this, browserSignIn),"))

            // the login signs in with the provider's type, and a new X account's
            // network name starts with the api's suggestion
            val signIn = between(activity, "private fun browserOAuthLogin(provider: BrowserSignInProvider, uri: Uri) {", "// handles the redirect back from the ur.io wallet-connect")
            assertTrue(flavor, signIn.contains("finishBrowserSignIn(provider, browserSignInStore(this, provider), uri.toString(), SSO_OAUTH_PURPOSE_LOGIN)"))
            assertTrue(flavor, signIn.contains("args.authJwtType = authJwtType"))
            assertTrue(flavor, signIn.contains("networkName = browserSignInNetworkName(provider, result.networkName),"))
        }
        // the manifest's ur:// filter takes ur://oauth/x as it takes ur://oauth/microsoft
        val manifest = moduleFile("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("<data android:scheme=\"ur\" />"))
    }

    // a sign-out ends an X attempt as it ends Microsoft's
    @Test
    fun aSignOutEndsEveryBrowserAttempt() {
        val application = moduleFile("src/main/java/com/bringyour/network/MainApplication.kt").readText()
        assertTrue(application.contains("browserSignIns = BrowserSignInProvider.entries.map { browserSignInStore(this, it) },"))
        val clear = between(
            moduleFile("src/main/java/com/bringyour/network/SignedOutNetworkState.kt").readText(),
            "internal fun clearSignedOutNetworkState(",
            "\n}\n",
        )
        assertTrue(clear.contains("browserSignIns.forEach { it.clear() }"))
        assertTrue(clear.contains("BrowserAddSignInReturns.take()"))
    }

    // the route to the create network screen carries the suggested name, and
    // the screen starts its field with it
    @Test
    fun theSuggestedNameReachesTheCreateNetworkField() {
        val navHost = moduleFile("src/main/java/com/bringyour/network/ui/LoginNavHost.kt").readText()
        assertTrue(navHost.contains("\"create-network-jwt/{authJwtType}/{userAuth}/{authJwt}/{userName}?networkName={networkName}\""))
        assertTrue(navHost.contains("?networkName="))
        assertTrue(navHost.contains("Uri.encode(params.networkName)"))
        assertTrue(navHost.contains("networkName = networkName,"))
        val screen = moduleFile("src/main/java/com/bringyour/network/ui/login/LoginCreateNetwork.kt").readText()
        assertTrue(screen.contains("loginCreateNetworkViewModel.prefillNetworkName(networkName)"))
    }
}
