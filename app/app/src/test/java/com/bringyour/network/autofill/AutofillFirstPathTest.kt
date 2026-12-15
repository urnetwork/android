package com.bringyour.network.autofill

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fill's first path end to end, as far as a JVM reaches: a trusted
 * browser's sign-in form on https://shop.example, as AssistStructure reports
 * it, through the request's check, the app's Sidecar opening, the sdk's
 * Book answers as JSON text (State, Entry, Codes in the sdk's shapes) read
 * through the app's own controller and decoders, the person's pick of one
 * of two logins for the site, to the values for exactly that form's fields.
 * The platform's binding (BurnerAutofillService, BurnerAutofillActivity) and
 * the sdk itself are the parts a JVM cannot run: a device run is the review
 * phase's.
 */
class AutofillFirstPathTest {
    private val browserCert = "c3".repeat(32)
    private val settings = AutofillSettings.default().copy(
        trustedBrowsers = listOf(AutofillTrustedBrowser("org.example.browser", setOf(browserCert))),
    )

    // the page as a browser reports it: one https origin, a declared username and password, and a code field
    private val page = AutofillNode<String>(
        webDomain = "shop.example",
        webScheme = "https",
        children = listOf(
            AutofillNode(
                children = listOf(
                    AutofillNode(id = "email", text = true, htmlTag = "input", htmlAttributes = mapOf("type" to "email", "autocomplete" to "username")),
                    AutofillNode(id = "password", text = true, htmlTag = "input", htmlAttributes = mapOf("type" to "password", "autocomplete" to "current-password")),
                    AutofillNode(id = "remember", text = false, htmlTag = "input", htmlAttributes = mapOf("type" to "checkbox")),
                ),
            ),
        ),
    )

    /** The sdk's book over the fixtures, recording each call. */
    private class FixtureBook(private val now: () -> Long) : AutofillBook {
        val calls = mutableListOf<String>()

        override fun state(): String {
            calls.add("state")
            return AutofillFixtures.state
        }

        override fun entry(entryId: String): String {
            calls.add("entry $entryId")
            return AutofillFixtures.entry(entryId)
        }

        override fun codes(sinceMillis: Long): String {
            calls.add("codes $sinceMillis")
            return AutofillFixtures.codes(now())
        }
    }

    private class Run(settings: AutofillSettings, form: AutofillForm<String>, site: AutofillSite) {
        private val posted = ArrayDeque<() -> Unit>()
        private val reads = ArrayDeque<() -> Unit>()
        var now = 1_796_083_200_000L
        var mail: AutofillBook? = null
        var componentsChanged: (() -> Unit)? = null
        var closed = false
        val book = FixtureBook { now }
        val model = AutofillFillModel<String>(
            site = site,
            roles = form.roles,
            openController = { owner ->
                AutofillBookController(
                    owner = owner,
                    book = { mail },
                    runRead = { reads.addLast(it) },
                    watch = { componentsChanged = it },
                    onClose = { closed = true },
                )
            },
            post = { posted.addLast(it) },
            schedule = { _, _ -> BurnerTimer {} },
            nowMillis = { now },
            settings = settings,
        )

        // the reads' thread and the main thread, until neither has work
        fun settle() {
            while (reads.isNotEmpty() || posted.isNotEmpty()) {
                while (reads.isNotEmpty()) reads.removeFirst()()
                while (posted.isNotEmpty()) posted.removeFirst()()
            }
        }
    }

    @Test
    fun aTrustedBrowsersSignInFormIsFilledFromThePickedLoginAlone() {
        // the request: the form, and who asked
        val parse = parseAutofillForm(page, settings)
        val check = checkAutofillSite(parse, AutofillRequester("org.example.browser", listOf(browserCert)), "com.bringyour.network", settings)
        assertEquals(AutofillSiteCheck.Verified(AutofillSite("shop.example")), check)
        val form = (parse as AutofillParse.Form).form
        assertEquals(setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD), form.roles)

        // the person picked Fill with Burner: the app opens, then its Sidecar, then the sdk attaches mail
        val run = Run(settings, form, (check as AutofillSiteCheck.Verified).site)
        run.model.start()
        run.model.setHost(SidecarHostState.Starting)
        run.model.setSidecar("alice")
        run.settle()
        assertTrue(run.book.calls.isEmpty())
        run.model.setHost(SidecarHostState.Online)
        run.settle()
        assertEquals(AutofillFillUi.Waiting, run.model.ui)
        run.mail = run.book
        run.componentsChanged!!()
        run.settle()

        // shop.example's two live logins, never the burned category's, another site's or the main address's
        assertEquals(
            AutofillFillUi.Choosing(
                listOf(
                    AutofillChoice(AutofillFixtures.shopOtter, "shop.example", "shop@otter-4821.net.example"),
                    AutofillChoice(AutofillFixtures.shopHeron, "shop.example", "orders@heron-0937.net.example"),
                ),
            ),
            run.model.ui,
        )
        assertEquals(listOf("state"), run.book.calls)

        run.model.choose(AutofillFixtures.shopHeron)
        run.settle()
        // only the picked login's entry was read; no code, since the form has no code field
        assertEquals(listOf("state", "entry ${AutofillFixtures.shopHeron}"), run.book.calls)
        val ui = run.model.ui
        assertTrue("$ui", ui is AutofillFillUi.Filled)
        val values = autofillValues(form, (ui as AutofillFillUi.Filled).fill)
        assertEquals(
            mapOf("email" to "orders@heron-0937.net.example", "password" to "a synthetic heron password"),
            values,
        )
        assertFalse(values.containsValue("a synthetic otter password"))
        assertTrue(run.closed)

        // handed to the platform: nothing of it stays
        run.model.delivered()
        assertEquals(AutofillFillUi.Ended, run.model.ui)
    }

    @Test
    fun aCodeFieldTakesThePickedLoginsCurrentCodeAlone() {
        val withCode = page.copy(
            children = page.children + AutofillNode(id = "otp", text = true, htmlTag = "input", htmlAttributes = mapOf("autocomplete" to "one-time-code")),
        )
        val parse = parseAutofillForm(withCode, settings)
        val site = (checkAutofillSite(parse, AutofillRequester("org.example.browser", listOf(browserCert)), "com.bringyour.network", settings) as AutofillSiteCheck.Verified).site
        val form = (parse as AutofillParse.Form).form
        val run = Run(settings, form, site)
        run.mail = run.book
        run.model.setHost(SidecarHostState.Online)
        run.model.setSidecar("alice")
        run.model.start()
        run.settle()
        run.model.choose(AutofillFixtures.shopOtter)
        run.settle()
        assertEquals(listOf("state", "entry ${AutofillFixtures.shopOtter}", "codes 0"), run.book.calls)
        val values = autofillValues(form, (run.model.ui as AutofillFillUi.Filled).fill)
        // the login's live code, not the message's code to its address nor the one that ended
        assertEquals(
            mapOf("email" to "shop@otter-4821.net.example", "password" to "a synthetic otter password", "otp" to "418207"),
            values,
        )
    }

    @Test
    fun anUntrustedBrowserOrANativeAppGetsNoFillAndNoReadHappens() {
        val parse = parseAutofillForm(page, settings)
        assertEquals(
            AutofillSiteCheck.Refused(AutofillRefusal.BROWSER_NOT_TRUSTED),
            checkAutofillSite(parse, AutofillRequester("org.example.lookalike", listOf(browserCert)), "com.bringyour.network", settings),
        )
        val app = parseAutofillForm(page.copy(webDomain = null, webScheme = null), settings)
        assertEquals(
            AutofillSiteCheck.Refused(AutofillRefusal.APP_NOT_VERIFIED),
            checkAutofillSite(app, AutofillRequester("org.example.browser", listOf(browserCert)), "com.bringyour.network", settings),
        )
    }

    @Test
    fun aDeviceThatIsNotConsentedFillsNothing() {
        val parse = parseAutofillForm(page, settings)
        val form = (parse as AutofillParse.Form).form
        val run = Run(settings, form, AutofillSite("shop.example"))
        run.mail = object : AutofillBook {
            override fun state() =
                """{"coverage":"none","addresses":[],"groups":[],"categories":[],"people":[],"unavailable":[{"part":"vault","code":"MAIL_NOT_CONSENTED","message":"not one of the owner's consented devices"}]}"""

            override fun entry(entryId: String): String = error("no entry is read")

            override fun codes(sinceMillis: Long): String = error("no code is read")
        }
        run.model.setHost(SidecarHostState.Online)
        run.model.setSidecar("alice")
        run.model.start()
        run.settle()
        assertEquals(
            AutofillFillUi.Refused(BurnerFailure("MAIL_NOT_CONSENTED", "not one of the owner's consented devices")),
            run.model.ui,
        )
    }
}
