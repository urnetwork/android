package com.bringyour.network.autofill

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerTimer
import com.bringyour.network.ui.burner.BurnerRead
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fill's first path end to end, as far as a JVM reaches: a trusted
 * browser's sign-in form on https://shop.example, as AssistStructure reports
 * it, through the request's check, the app's Sidecar opening, the sdk's
 * Book answers as JSON text (FillLogins and FillCredential) read
 * through the app's own controller and decoders, the person's pick of one
 * of two logins for the site, to the values for exactly that form's fields;
 * and a native app's form (QD-1828) through the vault's search, the picked
 * login's site's assetlinks.json read by the app's own fetcher over a fake
 * https connection, to the values or to nothing. The platform's binding
 * (BurnerAutofillService, BurnerAutofillActivity), the network and the sdk
 * itself are the parts a JVM cannot run: a device run is the review phase's.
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

        override fun fillLogins(requestJson: String): String {
            val request = Json.parseToJsonElement(requestJson).jsonObject
            val origin = request["origin"]?.jsonPrimitive?.content
            require((origin == null) == (request["app"]?.jsonPrimitive?.boolean == true))
            require(request.getValue("max").jsonPrimitive.content.toInt() > 0)
            val words = request["query"]?.jsonPrimitive?.content.orEmpty()
            calls.add(if (words.isEmpty()) "summaries" else "summaries $words")
            // the core's rule, for one word: the title, the username or the site holds it
            val all = (AutofillLegacyFixtureDecoder.logins(AutofillFixtures.state) as BurnerRead.Ok).value.filter { login ->
                (login.hasCode || request["with_code"] == null) &&
                    (listOf(login.title, login.username) + autofillStoredHostsOf(login.urls)).any { words in it }
            }
            return buildJsonObject {
                put("ok", true)
                putJsonObject("accounts") {
                    put("more", false)
                    putJsonArray("logins") {
                        for (login in all) {
                            val site = "https://${autofillStoredHostsOf(login.urls).first()}"
                            if (origin != null && site != origin) continue
                            add(buildJsonObject {
                                put("entry_id", login.entryId)
                                put("title", login.title)
                                put("username", login.username)
                                putJsonArray("urls") { add(kotlinx.serialization.json.JsonPrimitive(site)) }
                                put("has_password", login.hasPassword)
                                put("has_totp", login.hasCode)
                            })
                        }
                    }
                }
            }.toString()
        }

        override fun fillCredential(requestJson: String): String {
            val request = Json.parseToJsonElement(requestJson).jsonObject
            val entryId = request.getValue("entry_id").jsonPrimitive.content
            val origin = request.getValue("origin").jsonPrimitive.content
            val code = request.getValue("code").jsonPrimitive.boolean
            val entry = (AutofillLegacyFixtureDecoder.secret(AutofillFixtures.entry(entryId), entryId) as BurnerRead.Ok).value
            require(origin == "https://${autofillStoredHostsOf(entry.urls).first()}")
            calls.add(if (code) "code $entryId" else "entry $entryId")
            return buildJsonObject {
                put("ok", true)
                putJsonObject("credential") {
                    put("entry_id", entryId)
                    put("origin", origin)
                    if (code) {
                        require(entryId == AutofillFixtures.shopOtter)
                        put("one_time_code", "418207")
                        put("until_ms", now() + 20_000)
                    } else {
                        put("username", entry.username)
                        put("password", entry.password)
                    }
                }
            }.toString()
        }
    }

    private class Run(
        settings: AutofillSettings,
        form: AutofillForm<String>,
        target: AutofillTarget,
        // the site's answer to a fetch of its assetlinks.json
        assetLinks: (url: String) -> FakeHttpsConnection = { error("a site's fill fetches nothing") },
    ) {
        private val posted = ArrayDeque<() -> Unit>()
        private val reads = ArrayDeque<() -> Unit>()
        private val fetches = ArrayDeque<() -> Unit>()
        var now = 1_796_083_200_000L
        var mail: AutofillBook? = null
        var componentsChanged: (() -> Unit)? = null
        var closed = false
        val book = FixtureBook { now }
        val fetched = mutableListOf<String>()
        val model = AutofillFillModel<String>(
            target = target,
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
            appLinks = AutofillAppLinksFetcher(
                settings,
                runFetch = { fetches.addLast(it) },
                open = { url -> fetched.add(url); assetLinks(url) },
                nanoTime = { 0L },
            ),
            post = { posted.addLast(it) },
            // the pause after typing is over at once; no wait runs out
            schedule = { delay, run ->
                if (delay == settings.searchWaitMillis) posted.addLast(run)
                BurnerTimer {}
            },
            nowMillis = { now },
            settings = settings,
        )

        // the reads' and the fetches' threads and the main thread, until none has work
        fun settle() {
            while (reads.isNotEmpty() || fetches.isNotEmpty() || posted.isNotEmpty()) {
                while (reads.isNotEmpty()) reads.removeFirst()()
                while (fetches.isNotEmpty()) fetches.removeFirst()()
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
        val run = Run(settings, form, check as AutofillSiteCheck.Verified)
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
                AutofillList(
                    listOf(
                        AutofillChoice(AutofillFixtures.shopOtter, "shop.example", "shop@otter-4821.net.example"),
                        AutofillChoice(AutofillFixtures.shopHeron, "shop.example", "orders@heron-0937.net.example"),
                    ),
                ),
            ),
            run.model.ui,
        )
        assertEquals(listOf("summaries"), run.book.calls)

        run.model.choose(AutofillFixtures.shopHeron)
        run.settle()
        // only the picked login's entry was read; no code, since the form has no code field
        assertEquals(listOf("summaries", "entry ${AutofillFixtures.shopHeron}"), run.book.calls)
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
        val site = checkAutofillSite(parse, AutofillRequester("org.example.browser", listOf(browserCert)), "com.bringyour.network", settings) as AutofillSiteCheck.Verified
        val form = (parse as AutofillParse.Form).form
        val run = Run(settings, form, site)
        run.mail = run.book
        run.model.setHost(SidecarHostState.Online)
        run.model.setSidecar("alice")
        run.model.start()
        run.settle()
        run.model.choose(AutofillFixtures.shopOtter)
        run.settle()
        assertEquals(listOf("summaries", "entry ${AutofillFixtures.shopOtter}", "code ${AutofillFixtures.shopOtter}"), run.book.calls)
        val values = autofillValues(form, (run.model.ui as AutofillFillUi.Filled).fill)
        // the login's live code, not the message's code to its address nor the one that ended
        assertEquals(
            mapOf("email" to "shop@otter-4821.net.example", "password" to "a synthetic otter password", "otp" to "418207"),
            values,
        )
    }

    @Test
    fun anUntrustedBrowserGetsNoFillAndAnAppThePlatformWillNotDescribeNone() {
        val parse = parseAutofillForm(page, settings)
        assertEquals(
            AutofillSiteCheck.Refused(AutofillRefusal.BROWSER_NOT_TRUSTED),
            checkAutofillSite(parse, AutofillRequester("org.example.lookalike", listOf(browserCert)), "com.bringyour.network", settings),
        )
        val app = parseAutofillForm(page.copy(webDomain = null, webScheme = null), settings)
        assertEquals(
            AutofillSiteCheck.Refused(AutofillRefusal.APP_NOT_VERIFIED),
            checkAutofillSite(app, AutofillRequester("org.example.bank", emptyList()), "com.bringyour.network", settings),
        )
    }

    // a native app's sign-in screen, as AssistStructure reports its views: no web domain, declared hints
    private val appScreen = AutofillNode<String>(
        children = listOf(
            AutofillNode(id = "user", text = true, hints = listOf("emailAddress")),
            AutofillNode(id = "pass", text = true, hints = listOf("password")),
            AutofillNode(id = "go", text = false),
        ),
    )
    private val bankCert = "d4".repeat(32)
    private val bankApp = AutofillRequester("org.example.bank", listOf(bankCert))

    private fun assetLinks(packageName: String, cert: String) =
        """[{"relation":["delegate_permission/common.get_login_creds"],"target":{"namespace":"android_app",""" +
            """"package_name":"$packageName","sha256_cert_fingerprints":["${cert.chunked(2).joinToString(":") { it.uppercase() }}"]}}]"""

    private fun appRun(links: String): Pair<Run, AutofillForm<String>> {
        val parse = parseAutofillForm(appScreen, settings)
        val check = checkAutofillSite(parse, bankApp, "com.bringyour.network", settings)
        assertEquals(AutofillSiteCheck.App(bankApp), check)
        val form = (parse as AutofillParse.Form).form
        val run = Run(settings, form, check as AutofillSiteCheck.App) { url ->
            FakeHttpsConnection(url, body = links.toByteArray())
        }
        run.mail = run.book
        run.model.setHost(SidecarHostState.Online)
        run.model.setSidecar("alice")
        run.model.start()
        run.settle()
        return run to form
    }

    @Test
    fun aNativeAppsFormFillsThePickedLoginOnceItsSiteNamesTheAppAndItsSigner() {
        val (run, form) = appRun(assetLinks("org.example.bank", bankCert))
        // the vault's logins, searchable, before anything is fetched or any entry read
        val all = run.model.ui as AutofillFillUi.Choosing
        assertEquals(4, all.list.rows.size)
        assertTrue(all.list.search)
        assertTrue(run.fetched.isEmpty())
        run.model.search("bank")
        run.settle()
        assertEquals(
            AutofillFillUi.Choosing(
                AutofillList(
                    rows = listOf(AutofillChoice(AutofillFixtures.mainLogin, "a login for the main address", "sam@net.example", "bank.example")),
                    query = "bank",
                    search = true,
                ),
            ),
            run.model.ui,
        )
        run.model.choose(AutofillFixtures.mainLogin)
        assertEquals(AutofillFillUi.Checking("bank.example"), run.model.ui)
        assertEquals(listOf("summaries", "summaries bank"), run.book.calls)
        run.settle()
        // one fetch, of the picked login's site alone, then its entry alone
        assertEquals(listOf("https://bank.example/.well-known/assetlinks.json"), run.fetched)
        assertEquals(listOf("summaries", "summaries bank", "entry ${AutofillFixtures.mainLogin}"), run.book.calls)
        val values = autofillValues(form, (run.model.ui as AutofillFillUi.Filled).fill)
        assertEquals(mapOf("user" to "sam@net.example", "pass" to "a synthetic bank password"), values)
    }

    @Test
    fun aNativeAppTheSiteDoesNotNameGetsNothingAndNoEntryIsRead() {
        // the site delegates to the app's package under another signer: a lookalike build
        val (run, _) = appRun(assetLinks("org.example.bank", "e5".repeat(32)))
        run.model.choose(AutofillFixtures.mainLogin)
        run.settle()
        assertEquals(listOf("https://bank.example/.well-known/assetlinks.json"), run.fetched)
        assertEquals(AutofillFillUi.AppNotLinked("bank.example"), run.model.ui)
        assertEquals(listOf("summaries"), run.book.calls)
        assertTrue(run.closed)
    }

    @Test
    fun aDeviceThatIsNotConsentedFillsNothing() {
        val parse = parseAutofillForm(page, settings)
        val form = (parse as AutofillParse.Form).form
        val run = Run(settings, form, AutofillSiteCheck.Verified(AutofillSite("shop.example")))
        run.mail = object : AutofillBook {
            override fun fillLogins(requestJson: String) =
                """{"ok":false,"code":"MAIL_NOT_CONSENTED","message":"not one of the owner's consented devices"}"""

            override fun fillCredential(requestJson: String): String = error("no credential is read")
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
