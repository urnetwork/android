package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** The sign-ins the sidecar asks this app to open, as the sdk's sidecar_connections_acts.go and sidecar_cloud_setup.go ask. */
class AndroidConnectHostTest {
    private val opened = mutableListOf<String>()

    private fun host(link: String? = null, accounts: AccountAuthorizer? = null) = AndroidConnectHost(
        openAndWait = { page, timeout -> opened += "${page.url} ${page.redirect} $timeout"; link },
        openOnly = { opened += it },
        accounts = accounts,
        now = { 1_000L },
    )

    private fun request(url: String, redirect: String = "", expiresAt: Long = 0) =
        """{"url":"$url","redirect_uri":"$redirect","expires_at_ms":$expiresAt,"id":"an-id-of-a-plan"}"""

    @Test
    fun aPageAnswersTheLinkItCameBackBy() {
        val link = "com.example.app:/cb/service?code=c&state=s"
        assertEquals(link, host(link).open(request("https://service.example/authorize", "com.example.app:/cb/service", 61_000)))
        assertEquals(listOf("https://service.example/authorize com.example.app:/cb/service 60000"), opened)
    }

    @Test
    fun aPageThatWasLeftEndsTheSignInAndNamesNothingOfIt() {
        val left = assertThrows(ConnectLeft::class.java) {
            host(link = null).open(request("https://service.example/authorize?state=private", "com.example.app:/cb/service"))
        }
        assertEquals("the sign-in was left", left.message)
    }

    @Test
    fun aPageThatComesBackToTheCoreIsOnlyOpened() {
        assertEquals("", host().open(request("https://cloud.example/authorize", "http://127.0.0.1:4321/cb/gcp")))
        assertEquals("", host().open(request("https://cloud.example/device")))
        assertEquals(listOf("https://cloud.example/authorize", "https://cloud.example/device"), opened)
    }

    @Test
    fun whatIsNoSecurePageOrIsOverOpensNothing() {
        for (json in listOf("", "{}", request("http://service.example"), request("intent://service"), request("https://service.example", "a:/b", 1_000))) {
            assertThrows(json, ConnectLeft::class.java) { host().open(json) }
        }
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun theAccountPickersAnswersAreTheSdks() {
        val asked = mutableListOf<AccountRequest>()
        fun authorize(answer: AccountAnswer) = host(accounts = { asked += it; answer })
            .authorize("""{"service":"google","client_id":"c","account":"sam","scopes":["a","b"],"interactive":true}""")
        assertEquals("""{"access_token":"synthetic","scopes":["a"]}""", authorize(AccountAnswer.Token("synthetic", listOf("a"))))
        assertEquals("""{"error":"consent_required"}""", authorize(AccountAnswer.ConsentRequired))
        assertEquals("""{"error":"account_missing"}""", authorize(AccountAnswer.AccountMissing))
        assertEquals(AccountRequest("sam", listOf("a", "b"), interactive = true), asked.first())
    }

    @Test
    fun aBuildWithNoAccountPickerRefuses() {
        assertThrows(ConnectLeft::class.java) { host().authorize("""{"scopes":["a"]}""") }
        assertNull(accountRequestOf("""{"scopes":[]}"""))
        assertNull(accountRequestOf("not json"))
    }
}
