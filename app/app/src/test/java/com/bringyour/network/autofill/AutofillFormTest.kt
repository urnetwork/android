package com.bringyour.network.autofill

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sign-in form in a window's views, as a browser and a native app
 * report them (AssistStructure's fields, built here as plain values).
 */
class AutofillFormTest {
    private val settings = AutofillSettings.default()

    private fun form(root: AutofillNode<String>, with: AutofillSettings = settings): AutofillForm<String> {
        val parse = parseAutofillForm(root, with)
        assertTrue("$parse", parse is AutofillParse.Form)
        return (parse as AutofillParse.Form).form
    }

    private fun input(id: String, vararg attributes: Pair<String, String>) =
        AutofillNode(id = id, text = true, htmlTag = "input", htmlAttributes = attributes.toMap())

    @Test
    fun aWebPagesDeclaredFieldsAndItsOriginAreRead() {
        val page = AutofillNode<String>(
            webDomain = "Shop.Example",
            webScheme = "HTTPS",
            children = listOf(
                input("email", "type" to "email", "autocomplete" to "username"),
                input("password", "type" to "password", "autocomplete" to "current-password"),
                input("code", "autocomplete" to "one-time-code"),
                AutofillNode(id = "submit", text = false, htmlTag = "button"),
            ),
        )
        val parsed = form(page)
        assertEquals(
            listOf(
                AutofillField("email", AutofillRole.USERNAME),
                AutofillField("password", AutofillRole.PASSWORD),
                AutofillField("code", AutofillRole.CODE),
            ),
            parsed.fields,
        )
        assertEquals(setOf(AutofillWebOrigin("https", "shop.example")), parsed.webOrigins)
        assertFalse(parsed.asksNewPassword)
    }

    @Test
    fun aNativeAppsHintsAndInputTypesAreRead() {
        val screen = AutofillNode<String>(
            children = listOf(
                AutofillNode(id = "user", text = true, hints = listOf("emailAddress")),
                AutofillNode(
                    id = "pass",
                    text = true,
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                ),
                AutofillNode(id = "otp", text = true, hints = listOf("smsOTPCode")),
            ),
        )
        val parsed = form(screen)
        assertEquals(
            listOf(AutofillRole.USERNAME, AutofillRole.PASSWORD, AutofillRole.CODE),
            parsed.fields.map { it.role },
        )
        assertTrue(parsed.webOrigins.isEmpty())
    }

    @Test
    fun theTextFieldBeforeThePasswordIsTheUsernameOnlyWhereNoneIsDeclared() {
        val undeclared = AutofillNode<String>(
            children = listOf(
                AutofillNode(id = "search", text = true),
                AutofillNode(id = "login", text = true),
                AutofillNode(id = "pass", text = true, hints = listOf("password")),
                AutofillNode(id = "after", text = true),
            ),
        )
        assertEquals(
            listOf(AutofillField("login", AutofillRole.USERNAME), AutofillField("pass", AutofillRole.PASSWORD)),
            form(undeclared).fields,
        )
        val declared = undeclared.copy(
            children = listOf(AutofillNode(id = "email", text = true, hints = listOf("username"))) + undeclared.children,
        )
        assertEquals(
            listOf(AutofillField("email", AutofillRole.USERNAME), AutofillField("pass", AutofillRole.PASSWORD)),
            form(declared).fields,
        )
    }

    @Test
    fun aSeparateNewPasswordAndAddressOfferSignUp() {
        val signUp = AutofillNode<String>(
            webDomain = "shop.example",
            webScheme = "https",
            children = listOf(
                input("email", "type" to "email"),
                input("new", "type" to "password", "autocomplete" to "new-password"),
            ),
        )
        val parsed = form(signUp)
        assertTrue(parsed.asksNewPassword)
        assertTrue(parsed.signUp)
        assertEquals(
            listOf(AutofillField("email", AutofillRole.USERNAME), AutofillField("new", AutofillRole.PASSWORD)),
            parsed.fields,
        )
    }

    @Test
    fun hiddenNonTextAndRepeatedViewsAreLeftOut() {
        val screen = AutofillNode<String>(
            children = listOf(
                AutofillNode(id = "hidden", text = true, visible = false, hints = listOf("password")),
                AutofillNode(id = "toggle", text = false, hints = listOf("password")),
                AutofillNode(id = "pass", text = true, hints = listOf("password")),
                AutofillNode(id = "pass", text = true, hints = listOf("username")),
                AutofillNode(id = null, text = true, hints = listOf("username")),
            ),
        )
        assertEquals(listOf(AutofillField("pass", AutofillRole.PASSWORD)), form(screen).fields)
    }

    @Test
    fun everyOriginIsCollectedSoAFrameOfAnotherSiteIsSeen() {
        val page = AutofillNode<String>(
            webDomain = "shop.example",
            webScheme = "https",
            children = listOf(
                AutofillNode(
                    webDomain = "login.other.example",
                    webScheme = "https",
                    children = listOf(input("pass", "type" to "password")),
                ),
            ),
        )
        assertEquals(
            setOf(AutofillWebOrigin("https", "shop.example"), AutofillWebOrigin("https", "login.other.example")),
            form(page).webOrigins,
        )
    }

    @Test
    fun aWindowPastTheBoundsIsRefusedWhole() {
        val many = AutofillNode<String>(children = (1..10).map { AutofillNode(id = "v$it", text = true) })
        assertEquals(
            AutofillParse.Refused<String>(AutofillParseRefusal.TOO_LARGE),
            parseAutofillForm(many, settings.copy(maxNodeCount = 10)),
        )
        assertTrue(parseAutofillForm(many, settings.copy(maxNodeCount = 11)) is AutofillParse.Form)
        val fields = AutofillNode<String>(
            children = (1..3).map { AutofillNode(id = "p$it", text = true, hints = listOf("password")) },
        )
        assertEquals(
            AutofillParse.Refused<String>(AutofillParseRefusal.TOO_MANY_FIELDS),
            parseAutofillForm(fields, settings.copy(maxFieldCount = 2)),
        )
    }
}
