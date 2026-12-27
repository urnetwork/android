package com.bringyour.network.ui.login

import com.bringyour.network.R
import com.bringyour.network.ui.account.team.TeamRefusal
import com.bringyour.network.ui.account.team.teamClosedReason
import com.bringyour.network.ui.account.team.teamRepairError
import com.bringyour.network.ui.account.team.teamSignInRefusal
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sign-in through a Team's own provider, over a stand-in for the sdk's
 * controller: the browser opens once for each time it is asked for, the return
 * goes on after a new start of the app, and a person's own sign-in is linked only
 * where they were asked for it, and only one that they made on these screens.
 */
class TeamSignInTest {

    private class Calls : TeamLoginCalls {
        var now = TeamLoginUi(Sdk.TeamLoginNone)
        var encoded = ""
        val asked = mutableListOf<String>()
        private var changed: () -> Unit = {}

        fun become(next: TeamLoginUi, encoded: String = "") {
            now = next
            this.encoded = encoded
            changed()
        }

        override fun snapshot() = now
        override fun listen(changed: () -> Unit) {
            this.changed = changed
        }

        override fun look(email: String) { asked += "look $email" }
        override fun open() { asked += "open" }
        override fun giveReturn(url: String) { asked += "return $url" }
        override fun cancel() { asked += "cancel" }
        override fun link(byJwt: String) { asked += "link $byJwt" }
        override fun takeByJwt(): String {
            asked += "take"
            return if (now.stateId == Sdk.TeamLoginDone && asked.count { it == "take" } == 1) "team-jwt" else ""
        }

        override fun encode() = encoded
        override fun restore(encoded: String) { asked += "restore $encoded" }
        override fun close() { asked += "close" }
    }

    private class Store : TeamSignInStore {
        var kept: KeptTeamSignIn? = null
        override fun load() = kept
        override fun save(kept: KeptTeamSignIn) { this.kept = kept }
        override fun clear() { kept = null }
    }

    private class Phone(val store: Store = Store(), var millis: Long = 1_000_000) {
        var key = Any()
        var name = "https://api.example.com"
        val opened = mutableListOf<Calls>()
        val team = TeamSignIn(
            server = { TeamSignInServer(key, name) { Calls().also { opened += it } } },
            store = store,
            post = { it() },
            nowMillis = { millis },
        )
        val calls get() = opened.last()

        fun waitsForAnAccount() {
            team.look("person@example.com")
            calls.become(TeamLoginUi(Sdk.TeamLoginLink, networkName = "acme"), "link-word")
        }
    }

    @Test
    fun nothingIsOpenedWithoutAnAddress() {
        val phone = Phone()
        phone.team.look("+15555550100")
        phone.team.resume()
        assertTrue(phone.opened.isEmpty())
        assertNull(phone.team.shown.value)
        phone.team.look("person@example.com")
        assertEquals(listOf("look person@example.com"), phone.calls.asked)
    }

    @Test
    fun theBrowserOpensOnceForEachTimeItIsAskedFor() {
        val phone = Phone()
        phone.team.look("person@example.com")
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginOffered))
        assertNull(phone.team.takeUrl())
        val url = "https://login.example.com/authorize"
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginBrowser, url, openId = 1), "word")
        assertEquals(url, phone.team.takeUrl())
        // a recreated screen, or the person who came back without having signed in
        assertNull(phone.team.takeUrl())
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginOffered, openId = 1))
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginBrowser, url, openId = 2), "word")
        assertEquals(url, phone.team.takeUrl())
    }

    @Test
    fun theReturnGoesOnAfterANewStart() {
        val store = Store()
        val before = Phone(store)
        before.team.look("person@example.com")
        before.calls.become(TeamLoginUi(Sdk.TeamLoginBrowser, "https://login.example.com", openId = 1), "word")
        // the browser took the process with it
        val after = Phone(store, before.millis + 9 * 60_000)
        after.team.returned("ur://oauth/sso?code=1")
        assertEquals(listOf("restore word", "return ur://oauth/sso?code=1"), after.calls.asked)
        // it is as old as it was
        after.calls.become(TeamLoginUi(Sdk.TeamLoginBrowser), "word")
        assertEquals(before.millis, store.kept?.savedAtMillis)
        // the page is open already
        assertNull(after.team.takeUrl())
    }

    @Test
    fun whatIsTooOldOrOfAnotherServerIsLeftOut() {
        for ((name, later) in listOf("https://api.example.com" to 11 * 60_000L, "https://api.example.com" to -1L, "https://other.example.com" to 0L)) {
            val store = Store().apply { kept = KeptTeamSignIn("https://api.example.com", "word", 1_000_000) }
            val phone = Phone(store, 1_000_000 + later).apply { this.name = name }
            phone.team.returned("ur://oauth/sso?code=1")
            assertEquals("$name $later", listOf("return ur://oauth/sso?code=1"), phone.calls.asked)
            assertNull(store.kept)
        }
    }

    @Test
    fun whatRedeemsIsKeptWhileItIsNeededAlone() {
        val phone = Phone()
        phone.waitsForAnAccount()
        assertEquals("link-word", phone.store.kept?.encoded)
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginPending, networkName = "acme"))
        assertNull(phone.store.kept)
        phone.waitsForAnAccount()
        phone.team.close()
        assertNull(phone.store.kept)
        assertNull(phone.team.shown.value)
        assertEquals("close", phone.calls.asked.last())
    }

    @Test
    fun anOwnSignInIsLinkedWhereItWasAskedForAlone() {
        val phone = Phone()
        val got = mutableListOf<String?>()
        // nothing of a Team's
        phone.team.linkFirst(phone.key, "own-jwt") { got += it }
        phone.team.look("person@example.com")
        for (state in listOf(Sdk.TeamLoginLooking, Sdk.TeamLoginOffered, Sdk.TeamLoginBrowser, Sdk.TeamLoginFinishing, Sdk.TeamLoginPending, Sdk.TeamLoginFailed)) {
            phone.calls.become(TeamLoginUi(state))
            phone.team.linkFirst(phone.key, "own-jwt") { got += it }
        }
        phone.waitsForAnAccount()
        // a sign-in to another server, and one without a credential
        phone.team.linkFirst(Any(), "own-jwt") { got += it }
        phone.team.linkFirst(phone.key, "") { got += it }
        assertEquals(List(9) { null }, got)
        assertFalse(phone.calls.asked.any { it.startsWith("link") })
        phone.team.linkFirst(phone.key, "own-jwt") { got += it }
        assertEquals("link own-jwt", phone.calls.asked.last())
        assertEquals(9, got.size)
    }

    @Test
    fun theTeamsSignInIsUsedOnceItLetsThePersonIn() {
        val phone = Phone()
        phone.waitsForAnAccount()
        val got = mutableListOf<String?>()
        phone.team.linkFirst(phone.key, "own-jwt") { got += it }
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginLinking, networkName = "acme"))
        // the screen's own way in takes nothing of it
        assertNull(phone.team.takeByJwt())
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginDone, networkName = "acme"))
        assertEquals(listOf<String?>("team-jwt"), got)
        assertNull(phone.team.takeByJwt())
    }

    @Test
    fun aPersonWhoWaitsOrWasNotLinkedSignsInAsThemselvesOnceTheyReadIt() {
        for (state in listOf(Sdk.TeamLoginPending, Sdk.TeamLoginFailed)) {
            val phone = Phone()
            phone.waitsForAnAccount()
            val got = mutableListOf<String?>()
            phone.team.linkFirst(phone.key, "own-jwt") { got += it }
            phone.calls.become(TeamLoginUi(state, networkName = "acme", errorId = if (state == Sdk.TeamLoginFailed) Sdk.TeamLoginErrorOtherAccount else ""))
            assertTrue(state, phone.team.hasNotice(phone.team.shown.value))
            assertTrue(state, got.isEmpty())
            phone.team.closeNotice()
            assertEquals(state, listOf<String?>(null), got)
            assertFalse(state, phone.calls.asked.contains("take"))
        }
    }

    @Test
    fun leavingTheLinkLetsTheOwnSignInGoOn() {
        val phone = Phone()
        phone.waitsForAnAccount()
        val got = mutableListOf<String?>()
        phone.team.linkFirst(phone.key, "own-jwt") { got += it }
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginOffered))
        assertEquals(listOf<String?>(null), got)
        // and so does another server's place taking its
        phone.waitsForAnAccount()
        phone.team.linkFirst(phone.key, "own-jwt") { got += it }
        phone.key = Any()
        phone.team.open()
        assertEquals(listOf<String?>(null, null), got)
        assertEquals(listOf("open"), phone.calls.asked)
    }

    @Test
    fun aFailureThatIsNoLinksIsToldUnderTheButton() {
        val phone = Phone()
        phone.team.look("person@example.com")
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginFailed, errorId = Sdk.TeamLoginErrorExpired))
        assertFalse(phone.team.hasNotice(phone.team.shown.value))
        phone.calls.become(TeamLoginUi(Sdk.TeamLoginPending, networkName = "acme"))
        assertTrue(phone.team.hasNotice(phone.team.shown.value))
        phone.team.closeNotice()
        assertEquals("cancel", phone.calls.asked.last())
    }

    @Test
    fun eachRefusalHasItsWords() {
        assertNull(teamLoginErrorText(""))
        assertNull(teamLoginErrorText(Sdk.TeamLoginErrorCancelled))
        assertEquals(R.string.team_sso_unavailable, teamLoginErrorText(Sdk.TeamLoginErrorProviderUnavailable))
        assertEquals(R.string.team_sso_error_other_account, teamLoginErrorText(Sdk.TeamLoginErrorOtherAccount))
        assertEquals(R.string.team_sso_error_no_access, teamLoginErrorText(Sdk.TeamLoginErrorNoAccess))
        assertEquals(R.string.sessions_limit_reached_sign_in, teamLoginErrorText(Sdk.SessionErrorCodeLimitReached))
        assertEquals(R.string.login_error, teamLoginErrorText("a new one"))
        assertEquals(R.string.team_sso_open, teamSignInRefusal(TeamRefusal(Sdk.SidecarTeamErrorOwnProvider, "the server's words").id))
        assertNull(teamSignInRefusal(Sdk.SidecarTeamErrorFailed))
        assertEquals(R.string.team_repair_other_owner, teamRepairError(Sdk.TeamRepairErrorOtherOwner))
        assertNull(teamRepairError(""))
        assertEquals(R.string.team_sso_access_ended, teamClosedReason(Sdk.SidecarTeamClosedSignInDue))
        assertNull(teamClosedReason("a new one"))
    }

    // what each screen's code says, for the flavors that this test isn't built with
    private fun source(path: String): String {
        val file = listOf("", "app/", "app/app/").map { File(it + "src/" + path) }.firstOrNull { it.isFile }
        assertNotNull("$path not found", file)
        return file!!.readText()
    }

    private fun between(text: String, from: String, to: String): String {
        val start = text.indexOf(from)
        assertTrue("no $from", 0 <= start)
        val end = text.indexOf(to, start)
        assertTrue("no $to after $from", 0 <= end)
        return text.substring(start, end)
    }

    @Test
    fun aSignInFromOutsideIsNeverLinked() {
        val main = "main/java/com/bringyour/network/"
        // the one way to link is authenticateOwnSignIn
        val application = source(main + "MainApplication.kt")
        assertEquals(1, application.split("teamSignIn.linkFirst(").size - 1)
        // a switch of accounts and a link's sign-in don't use it
        for (screen in listOf("ui/login/SwitchAccountScreen.kt", "ui/login/SignInLinkScreen.kt", "ui/login/AuthCodeLoginSheet.kt")) {
            assertFalse(screen, source(main + screen).contains("authenticateOwnSignIn"))
        }
        for (flavor in listOf("google", "ungoogle", "ethos_dapp", "solana_dapp")) {
            val initial = source("$flavor/java/com/bringyour/network/ui/login/LoginInitial.kt")
            assertTrue(flavor, between(initial, "    AuthCodeLoginSheet(\n", "\n    )\n").contains("onLogin = onAuthCodeLogin"))
            assertTrue(flavor, initial.contains("val onAuthCodeLogin: (LoginRequest, String) -> Unit = { request, networkJwt -> signIn(request, networkJwt, false) }"))

            val activity = source("$flavor/java/com/bringyour/network/LoginActivity.kt")
            assertTrue(flavor, between(activity, "fun acceptLinkSignIn(", "\n    }\n").contains("ownSignIn = false,"))
            assertTrue(flavor, between(activity, "private fun signInFromLink(", "\n    }\n").contains("ownSignIn = startedByApp,"))
            // the return goes to the attempt that waits for it, and never signs in over an account
            val back = between(activity, "if (Sdk.isTeamSignInReturnUrl(u.toString())) {", "} else if (isAppleOAuthReturn(u)) {")
            assertTrue(flavor, back.indexOf("if (app.device != null) {") in 0 until back.indexOf("app.teamSignIn.returned(u.toString())"))
        }
    }

    @Test
    fun theProvidersPageOpensInTheBrowser() {
        val text = source("main/java/com/bringyour/network/ui/login/TeamSignIn.kt")
        assertTrue(text.contains("launchInBrowser(context, url.toUri())"))
        assertFalse(text.contains("WebView"))
        // nothing of it is logged
        assertFalse(text.contains("Log."))
    }
}
