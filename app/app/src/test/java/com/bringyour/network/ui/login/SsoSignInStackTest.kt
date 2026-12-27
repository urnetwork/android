package com.bringyour.network.ui.login

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The single sign-on stack (owner, 2026-12-06): Google, Apple, Microsoft and X
 * in that order, each a button of one look, and each shown when the sdk's
 * stack holds it. On 2026-12-06 the sign-in screen showed Sign in with
 * Microsoft as a tile, and every attempt ended in not_configured because the
 * api had no Microsoft client. The stack is the sdk's
 * SignInMethodsViewController's, which follows the server and which these
 * tests cannot run (it needs the sdk's library): they hold the app to
 * rendering exactly the rows it returns, in its order, and to the build list
 * it passes. Reads the module's resources; no device.
 */
class SsoSignInStackTest {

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

        private fun strings(file: File): Map<String, String> {
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(file).getElementsByTagName("string")
            return (0 until nodes.length).map { nodes.item(it) as Element }
                .associate { it.getAttribute("name") to it.textContent }
        }
    }

    @Test
    fun theStackIsGoogleAppleMicrosoftXByTheSdksNames() {
        assertEquals(
            listOf(Sdk.SignInMethodGoogle, Sdk.SignInMethodApple, Sdk.SignInMethodMicrosoft, Sdk.SignInMethodX),
            SsoSignInMethod.entries.map { it.method },
        )
        assertEquals(listOf("google", "apple", "microsoft", "x"), SsoSignInMethod.entries.map { it.method })
    }

    @Test
    fun theScreenShowsExactlyTheSdksStackInItsOrder() {
        assertEquals(
            listOf(SsoSignInMethod.GOOGLE, SsoSignInMethod.APPLE, SsoSignInMethod.MICROSOFT, SsoSignInMethod.X),
            ssoSignInMethods(listOf("google", "apple", "microsoft", "x")),
        )
        // the sdk's order is kept as it is
        assertEquals(listOf(SsoSignInMethod.X, SsoSignInMethod.GOOGLE), ssoSignInMethods(listOf("x", "google")))
        // a provider this app has no button for is left out
        assertEquals(listOf(SsoSignInMethod.MICROSOFT), ssoSignInMethods(listOf("facebook", "microsoft")))
        assertEquals(listOf<SsoSignInMethod>(), ssoSignInMethods(listOf()))
    }

    // a stack without them (the sdk's default list before the release that
    // shows them): no Microsoft button and no X button
    @Test
    fun microsoftAndXAreHiddenWhenTheStackLeavesThemOut() {
        val stack = ssoSignInMethods(listOf(Sdk.SignInMethodGoogle, Sdk.SignInMethodApple))
        assertEquals(listOf(SsoSignInMethod.GOOGLE, SsoSignInMethod.APPLE), stack)
        // a stack with X and without Microsoft
        assertEquals(
            listOf(SsoSignInMethod.GOOGLE, SsoSignInMethod.APPLE, SsoSignInMethod.X),
            ssoSignInMethods(listOf(Sdk.SignInMethodGoogle, Sdk.SignInMethodApple, Sdk.SignInMethodX)),
        )
    }

    // a provider the server switched off keeps its place in the stack; the
    // screens ask the stack which are off
    @Test
    fun aProviderThatIsOffKeepsItsPlace() {
        val stack = ssoSignInStack(listOf("google" to false, "apple" to true, "facebook" to true, "x" to false))
        assertEquals(listOf(SsoSignInMethod.GOOGLE, SsoSignInMethod.APPLE, SsoSignInMethod.X), stack.toList())
        assertEquals(setOf(SsoSignInMethod.APPLE), stack.off)
        assertEquals(setOf<SsoSignInMethod>(), ssoSignInStack(listOf("google" to false)).off)
    }

    // two sdk objects can be equal and still be two: another network space
    // must get a stack of its own
    @Test
    fun aRememberKeyIsTheSameOnlyForTheSameObject() {
        val one = listOf("space")
        val other = listOf("space")
        assertEquals(one, other)
        assertEquals(SameObject(one), SameObject(one))
        assertEquals(SameObject(one).hashCode(), SameObject(one).hashCode())
        assertNotEquals(SameObject(one), SameObject(other))
        assertEquals(SameObject(null), SameObject(null))
        assertNotEquals(SameObject(null), SameObject(one))
    }

    // the line a tap on a greyed button shows names the provider
    @Test
    fun everyLanguageNamesTheProviderThatIsOff() {
        assertEquals(
            listOf(R.string.google, R.string.apple, R.string.microsoft, R.string.x),
            SsoSignInMethod.entries.map { it.nameRes },
        )
        val res = moduleFile("src/main/res/values/strings.xml").parentFile!!.parentFile!!
        val locales = res.listFiles { file -> file.name == "values" || file.name.startsWith("values-") }!!
            .filter { File(it, "strings.xml").isFile }
        assertTrue(locales.size > 1)
        for (locale in locales) {
            val line = strings(File(locale, "strings.xml"))["sign_in_method_off"]
            assertNotNull(locale.name, line)
            assertEquals(locale.name, 1, Regex("%(1\\$)?s").findAll(line!!).count())
        }
    }

    // the build list: every provider where the build offers single sign-on,
    // in the stack's order; none where it does not
    @Test
    fun theBuildRunsEveryProviderOrNone() {
        assertEquals(listOf("google", "apple", "microsoft", "x"), ssoBuildSignInMethods(true))
        assertEquals(listOf<String>(), ssoBuildSignInMethods(false))
    }

    // only the logo and the label differ between the buttons
    @Test
    fun eachButtonSaysSignInWithItsProviderBesideItsLogo() {
        assertEquals(R.string.sign_in_with_google, SsoSignInMethod.GOOGLE.labelRes)
        assertEquals(R.string.sign_in_with_apple, SsoSignInMethod.APPLE.labelRes)
        assertEquals(R.string.sign_in_with_microsoft, SsoSignInMethod.MICROSOFT.labelRes)
        assertEquals(R.string.sign_in_with_x, SsoSignInMethod.X.labelRes)
        assertEquals(R.drawable.google_login_icon, SsoSignInMethod.GOOGLE.logoRes)
        assertEquals(R.drawable.apple_logo, SsoSignInMethod.APPLE.logoRes)
        assertEquals(R.drawable.microsoft_logo, SsoSignInMethod.MICROSOFT.logoRes)
        assertEquals(R.drawable.x_logo, SsoSignInMethod.X.logoRes)
        val english = strings(moduleFile("src/main/res/values/strings.xml"))
        assertEquals("Sign in with Google", english["sign_in_with_google"])
        assertEquals("Sign in with Apple", english["sign_in_with_apple"])
        assertEquals("Sign in with Microsoft", english["sign_in_with_microsoft"])
        assertEquals("Sign in with X", english["sign_in_with_x"])
    }

    // the logos the brand guides give: Microsoft's four squares, 10 by 10 in a
    // 21 box with a 1 unit gap, and X's mark (simple-icons, CC0) in black
    @Test
    fun theMicrosoftAndXLogosAreTheBrandMarks() {
        val microsoft = moduleFile("src/main/res/drawable/microsoft_logo.xml").readText()
        assertTrue(microsoft.contains("android:viewportWidth=\"21\""))
        assertTrue(microsoft.contains("android:viewportHeight=\"21\""))
        val squares = listOf(
            "#F25022" to "M0,0h10v10h-10z",
            "#7FBA00" to "M11,0h10v10h-10z",
            "#00A4EF" to "M0,11h10v10h-10z",
            "#FFB900" to "M11,11h10v10h-10z",
        )
        var from = 0
        for ((color, path) in squares) {
            val at = microsoft.indexOf("android:fillColor=\"$color\"", from)
            assertTrue(color, 0 <= at)
            assertTrue(path, microsoft.indexOf("android:pathData=\"$path\"", at) in at until microsoft.length)
            from = at + 1
        }

        val x = moduleFile("src/main/res/drawable/x_logo.xml").readText()
        assertTrue(x.contains("android:viewportWidth=\"24\""))
        assertTrue(x.contains("android:fillColor=\"#000000\""))
        assertTrue(
            x.contains(
                "M18.901,1.153h3.68l-8.04,9.19L24,22.846h-7.406l-5.8,-7.584l-6.638,7.584H0.474l8.6,-9.83L0,1.154h7.594l5.243,6.932Z" +
                    "M17.61,20.644h2.039L6.486,3.24H4.298Z"
            )
        )
    }

    // X's lines in every language are Microsoft's with X for Microsoft
    @Test
    fun everyLocaleSaysXAsItSaysMicrosoft() {
        val res = moduleFile("src/main/res/values/strings.xml").parentFile!!.parentFile!!
        val locales = res.listFiles { file -> file.name == "values" || file.name.startsWith("values-") }!!
            .filter { File(it, "strings.xml").isFile }
        assertTrue(locales.size > 1)
        val pairs = listOf(
            "sign_in_with_microsoft" to "sign_in_with_x",
            "sign_in_with_microsoft_to_add_it" to "sign_in_with_x_to_add_it",
            "error_signing_in_with_microsoft" to "error_signing_in_with_x",
            "microsoft_sign_in_method_added" to "x_sign_in_method_added",
            "microsoft_sign_in_unavailable" to "x_sign_in_unavailable",
            "microsoft" to "x",
            "sessions_kind_microsoft" to "sessions_kind_x",
        )
        for (locale in locales) {
            val values = strings(File(locale, "strings.xml"))
            for ((microsoftKey, xKey) in pairs) {
                val microsoft = values[microsoftKey]
                assertNotNull("${locale.name}/$microsoftKey", microsoft)
                assertEquals("${locale.name}/$xKey", microsoft!!.replace("Microsoft", "X"), values[xKey])
            }
        }
    }
}
