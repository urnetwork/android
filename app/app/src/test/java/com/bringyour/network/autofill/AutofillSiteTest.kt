package com.bringyour.network.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Who asked for a fill, and for which site: only a verified https page in a
 * trusted browser names one, and a login matches it only by its exact host.
 */
class AutofillSiteTest {
    private val browserCert = "a1".repeat(32)
    private val otherCert = "b2".repeat(32)
    private val browser = AutofillRequester("org.example.browser", listOf(browserCert))
    private val settings = AutofillSettings.default().copy(
        trustedBrowsers = listOf(AutofillTrustedBrowser("org.example.browser", setOf(browserCert.uppercase()))),
    )

    private fun page(vararg origins: Pair<String?, String>, fields: List<AutofillNode<String>> = login()) =
        parseAutofillForm(
            AutofillNode(
                children = origins.mapIndexed { i, (scheme, domain) ->
                    AutofillNode(webDomain = domain, webScheme = scheme, children = if (i == 0) fields else emptyList())
                },
            ),
            settings,
        )

    private fun login() = listOf(
        AutofillNode(id = "user", text = true, hints = listOf("username")),
        AutofillNode(id = "pass", text = true, hints = listOf("password")),
    )

    private fun refusal(check: AutofillSiteCheck): AutofillRefusal {
        assertTrue("$check", check is AutofillSiteCheck.Refused)
        return (check as AutofillSiteCheck.Refused).refusal
    }

    @Test
    fun aTrustedBrowsersHttpsPageNamesItsHost() {
        assertEquals(
            AutofillSiteCheck.Verified(AutofillSite("shop.example")),
            checkAutofillSite(page("https" to "Shop.Example."), browser, "com.bringyour.network", settings),
        )
    }

    @Test
    fun noBrowserIsTrustedByDefault() {
        assertEquals(
            AutofillRefusal.BROWSER_NOT_TRUSTED,
            refusal(checkAutofillSite(page("https" to "shop.example"), browser, "com.bringyour.network", AutofillSettings.default())),
        )
    }

    @Test
    fun anotherBrowserOrAnotherSignerIsNotTrusted() {
        val check = { requester: AutofillRequester -> checkAutofillSite(page("https" to "shop.example"), requester, "com.bringyour.network", settings) }
        assertEquals(AutofillRefusal.BROWSER_NOT_TRUSTED, refusal(check(AutofillRequester("org.example.other", listOf(browserCert)))))
        assertEquals(AutofillRefusal.BROWSER_NOT_TRUSTED, refusal(check(browser.copy(signingCertSha256 = listOf(otherCert)))))
        // every signer it has now must be listed
        assertEquals(AutofillRefusal.BROWSER_NOT_TRUSTED, refusal(check(browser.copy(signingCertSha256 = listOf(browserCert, otherCert)))))
        // a package the platform would not describe
        assertEquals(AutofillRefusal.BROWSER_NOT_TRUSTED, refusal(check(browser.copy(signingCertSha256 = emptyList()))))
    }

    @Test
    fun aNativeAppNamesNoSiteButItsPackageAndSignersForTheFillToTie() {
        val app = parseAutofillForm(AutofillNode(children = login()), settings)
        // QD-1828: no site is verified here; the fill asks the picked login's site
        assertEquals(
            AutofillSiteCheck.App(AutofillRequester("org.example.shop", listOf(otherCert))),
            checkAutofillSite(app, AutofillRequester("org.example.shop", listOf(otherCert.uppercase())), "com.bringyour.network", settings),
        )
        // even a trusted browser's own native form is only an app
        assertEquals(
            AutofillSiteCheck.App(browser),
            checkAutofillSite(app, browser, "com.bringyour.network", settings),
        )
    }

    @Test
    fun aNativeAppThePlatformWouldNotDescribeIsRefused() {
        val app = parseAutofillForm(AutofillNode(children = login()), settings)
        for (signers in listOf(emptyList(), listOf("a1"), listOf(otherCert, "not hex".padEnd(64, 'x')))) {
            assertEquals(
                "$signers",
                AutofillRefusal.APP_NOT_VERIFIED,
                refusal(checkAutofillSite(app, AutofillRequester("org.example.shop", signers), "com.bringyour.network", settings)),
            )
        }
        assertEquals(
            AutofillRefusal.OWN_APP,
            refusal(checkAutofillSite(app, AutofillRequester("com.bringyour.network", listOf(otherCert)), "com.bringyour.network", settings)),
        )
        // a sign-up in an app is still refused
        val signUp = parseAutofillForm(AutofillNode(children = login() + AutofillNode(id = "new", text = true, hints = listOf("newPassword"))), settings)
        assertEquals(
            AutofillRefusal.ASKS_NEW_PASSWORD,
            refusal(checkAutofillSite(signUp, AutofillRequester("org.example.shop", listOf(otherCert)), "com.bringyour.network", settings)),
        )
    }

    @Test
    fun theAppsOwnFormsAreNotFilled() {
        assertEquals(
            AutofillRefusal.OWN_APP,
            refusal(checkAutofillSite(page("https" to "ur.io"), AutofillRequester("com.bringyour.network", listOf(browserCert)), "com.bringyour.network", settings)),
        )
    }

    @Test
    fun mixedSitesPlainHttpAndUnreadableDomainsAreRefused() {
        val check = { parse: AutofillParse<String> -> checkAutofillSite(parse, browser, "com.bringyour.network", settings) }
        assertEquals(AutofillRefusal.MIXED_SITES, refusal(check(page("https" to "shop.example", "https" to "login.other.example"))))
        assertEquals(AutofillRefusal.NOT_HTTPS, refusal(check(page("http" to "shop.example"))))
        assertEquals(AutofillRefusal.NOT_HTTPS, refusal(check(page(null to "shop.example"))))
        assertEquals(AutofillRefusal.SITE_UNREADABLE, refusal(check(page("https" to "192.168.1.10"))))
        assertEquals(AutofillRefusal.SITE_UNREADABLE, refusal(check(page("https" to "localhost"))))
        assertEquals(AutofillRefusal.SITE_UNREADABLE, refusal(check(page("https" to "bad_host.example"))))
    }

    @Test
    fun aFormWithNothingToFillOrASignUpIsRefused() {
        val check = { parse: AutofillParse<String> -> checkAutofillSite(parse, browser, "com.bringyour.network", settings) }
        assertEquals(
            AutofillRefusal.NOTHING_TO_FILL,
            refusal(check(page("https" to "shop.example", fields = listOf(AutofillNode(id = "search", text = true))))),
        )
        assertEquals(
            AutofillRefusal.ASKS_NEW_PASSWORD,
            refusal(check(page("https" to "shop.example", fields = login() + AutofillNode(id = "new", text = true, hints = listOf("newPassword"))))),
        )
        assertEquals(
            AutofillRefusal.TOO_LARGE,
            refusal(checkAutofillSite(AutofillParse.Refused<String>(AutofillParseRefusal.TOO_LARGE), browser, "com.bringyour.network", settings)),
        )
    }

    @Test
    fun hostsAreComparedInTheirAsciiForm() {
        assertEquals("shop.example", autofillHostOf(" Shop.EXAMPLE. "))
        assertEquals("xn--bcher-kva.example", autofillHostOf("bücher.example"))
        assertNull(autofillHostOf(""))
        assertNull(autofillHostOf("example"))
        assertNull(autofillHostOf("10.0.0.1"))
        assertNull(autofillHostOf("-shop.example"))
        assertNull(autofillHostOf("a".repeat(64) + ".example"))
    }

    @Test
    fun aStoredSiteNamesAHostOnlyAsABareNameOrAnHttpsUrl() {
        assertEquals("shop.example", autofillStoredHostOf("shop.example"))
        assertEquals("shop.example", autofillStoredHostOf("https://shop.example/login?next=/"))
        assertEquals("shop.example", autofillStoredHostOf("HTTPS://Shop.Example:443/"))
        assertEquals("shop.example", autofillStoredHostOf("shop.example/login"))
        assertNull(autofillStoredHostOf("http://shop.example/login"))
        assertNull(autofillStoredHostOf("https://shop.example:8443/"))
        assertNull(autofillStoredHostOf("https://user@shop.example/"))
        assertNull(autofillStoredHostOf("ftp://shop.example/"))
    }

    @Test
    fun aLoginsSitesAreItsReadableHostsInOrderEachOnce() {
        assertEquals(
            listOf("shop.example", "login.shop.example"),
            autofillStoredHostsOf(listOf("http://plain.example/", "https://shop.example/a", "shop.example", "https://login.shop.example/", "not a host")),
        )
        assertEquals(emptyList<String>(), autofillStoredHostsOf(emptyList()))
    }

    @Test
    fun aLoginMatchesOnlyItsExactHost() {
        val site = AutofillSite("shop.example")
        assertTrue(autofillMatches(listOf("https://shop.example/login"), site))
        assertTrue(autofillMatches(listOf("other.example", "shop.example"), site))
        assertFalse(autofillMatches(listOf("https://www.shop.example/"), site))
        assertFalse(autofillMatches(listOf("https://example/"), site))
        assertFalse(autofillMatches(listOf("https://shop.example.evil.example/"), site))
        assertFalse(autofillMatches(emptyList(), site))
    }
}
