package com.bringyour.network.autofill

import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerCode
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One fill over a fake of the sdk's book and of the sites a native app's
 * fill asks: which login it reads, what it fills, and that nothing late,
 * foreign, another site's or an app's that no site named reaches the form.
 * Posted work and timers run only when the test says.
 */
class AutofillFillModelTest {
    private val site = AutofillSite("shop.example")

    private val otter = AutofillLogin("otter", "shop.example", "shop@otter.example", listOf("https://shop.example/login"), hasPassword = true, hasCode = true)
    private val heron = AutofillLogin("heron", "shop.example", "orders@heron.example", listOf("shop.example"), hasPassword = true, hasCode = false)
    private val news = AutofillLogin("news", "news.example", "news@heron.example", listOf("https://news.example/"), hasPassword = true, hasCode = false)

    private class Later(val delay: Long, val run: () -> Unit) {
        var cancelled = false
    }

    private class FakeController(override val owner: String) : AutofillFillController {
        val asks = mutableListOf<AutofillAsk>()
        val logins = ArrayDeque<(BurnerRead<AutofillPage<AutofillLogin>>) -> Unit>()
        val secrets = ArrayDeque<Pair<String, (BurnerRead<AutofillSecret>) -> Unit>>()
        val codes = ArrayDeque<(BurnerRead<List<BurnerCode>>) -> Unit>()
        var changed: (() -> Unit)? = null
        var closed = false

        override fun watchComponents(changed: () -> Unit) {
            this.changed = changed
        }

        override fun logins(ask: AutofillAsk, answer: (BurnerRead<AutofillPage<AutofillLogin>>) -> Unit) {
            asks.add(ask)
            logins.addLast(answer)
        }

        override fun secret(entryId: String, site: AutofillSite, answer: (BurnerRead<AutofillSecret>) -> Unit) {
            secrets.addLast(entryId to answer)
        }

        override fun codes(entryId: String, site: AutofillSite, answer: (BurnerRead<List<BurnerCode>>) -> Unit) {
            codes.addLast(answer)
        }

        override fun close() {
            closed = true
        }
    }

    private class Fixture(
        target: AutofillTarget,
        roles: Set<AutofillRole>,
        host: SidecarHostState = SidecarHostState.Online,
        sidecar: String? = "alice",
    ) {
        constructor(
            site: AutofillSite,
            roles: Set<AutofillRole>,
            host: SidecarHostState = SidecarHostState.Online,
            sidecar: String? = "alice",
        ) : this(AutofillSiteCheck.Verified(site), roles, host, sidecar)

        private val queue = ArrayDeque<() -> Unit>()
        val controllers = mutableMapOf<String, FakeController>()
        val timers = ArrayDeque<Later>()

        // each site asked, with whom for, and its answer still to give
        val asked = ArrayDeque<Triple<String, AutofillRequester, (AutofillAppLink) -> Unit>>()
        var now = 1_000_000L
        val settings = AutofillSettings.default()
        val model = AutofillFillModel<String>(
            target = target,
            roles = roles,
            openController = { id -> FakeController(id).also { controllers[id] = it } },
            appLinks = { host, requester, answer -> asked.addLast(Triple(host, requester, answer)) },
            post = { queue.addLast(it) },
            schedule = { delay, run ->
                val timer = Later(delay, run)
                timers.addLast(timer)
                BurnerTimer { timer.cancelled = true }
            },
            nowMillis = { now },
            settings = settings,
        )
        val controller: FakeController get() = controllers.values.last()

        init {
            model.setHost(host)
            model.setSidecar(sidecar)
            model.start()
        }

        fun posted() {
            while (queue.isNotEmpty()) queue.removeFirst()()
        }

        fun list(vararg logins: AutofillLogin, cursor: String = "") {
            controller.logins.removeFirst()(BurnerRead.Ok(AutofillPage(logins.toList(), cursor)))
            posted()
        }

        fun type(words: String) {
            model.search(words)
            fire(settings.searchWaitMillis)
        }

        fun fire(delay: Long) {
            val timer = timers.last { !it.cancelled }
            assertEquals(delay, timer.delay)
            timer.run()
        }

        // the site asked first answers
        fun link(answer: AutofillAppLink): String {
            val (host, _, reply) = asked.removeFirst()
            reply(answer)
            posted()
            return host
        }
    }

    private fun secret(login: AutofillLogin, password: String, urls: List<String> = login.urls) =
        BurnerRead.Ok(AutofillSecret(login.entryId, login.username, password, urls))

    private fun filled(ui: AutofillFillUi): Map<AutofillRole, String> {
        assertTrue("$ui", ui is AutofillFillUi.Filled)
        return (ui as AutofillFillUi.Filled).fill.values
    }

    @Test
    fun oneLoginForTheSiteIsReadAndFilledWithoutAChooser() {
        val fixture = Fixture(site, setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD))
        fixture.list(heron, news)
        val (entryId, answer) = fixture.controller.secrets.single()
        assertEquals("heron", entryId)
        assertEquals(AutofillFillUi.Reading, fixture.model.ui)
        answer(secret(heron, "heron password"))
        fixture.posted()
        assertEquals(
            mapOf(AutofillRole.USERNAME to "orders@heron.example", AutofillRole.PASSWORD to "heron password"),
            filled(fixture.model.ui),
        )
        assertFalse(fixture.model.ui.toString().contains("heron password"))
        assertTrue(fixture.controller.closed)
        fixture.model.delivered()
        assertEquals(AutofillFillUi.Ended, fixture.model.ui)
    }

    @Test
    fun severalLoginsWaitForThePersonAndOnlyTheChosenOneIsRead() {
        val fixture = Fixture(site, setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD))
        fixture.list(otter, news, heron)
        assertEquals(
            AutofillFillUi.Choosing(
                AutofillList(
                    listOf(
                        AutofillChoice("otter", "shop.example", "shop@otter.example"),
                        AutofillChoice("heron", "shop.example", "orders@heron.example"),
                    ),
                ),
            ),
            fixture.model.ui,
        )
        assertTrue(fixture.controller.secrets.isEmpty())
        // a login of the list's that is not the site's, or none at all, is no choice
        fixture.model.choose("news")
        fixture.model.choose("nobody")
        assertTrue(fixture.controller.secrets.isEmpty())
        fixture.model.choose("heron")
        assertEquals("heron", fixture.controller.secrets.single().first)
        // a second tap reads nothing more
        fixture.model.choose("otter")
        assertEquals(1, fixture.controller.secrets.size)
        fixture.controller.secrets.removeFirst().second(secret(heron, "heron password"))
        fixture.posted()
        assertEquals("heron password", filled(fixture.model.ui)[AutofillRole.PASSWORD])
    }

    @Test
    fun theLoginsOwnCodeFillsNeverAMessagesOrOneAboutToEnd() {
        val fixture = Fixture(site, setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD, AutofillRole.CODE))
        fixture.list(otter)
        fixture.controller.secrets.removeFirst().second(secret(otter, "otter password"))
        fixture.posted()
        val now = fixture.now
        fixture.controller.codes.removeFirst()(
            BurnerRead.Ok(
                listOf(
                    // a message's code to the login's address: an address alone never fills a site's code
                    BurnerCode("111111", fromLogin = false, entryId = "", address = "shop@otter.example", timeMillis = now, expiresMillis = now + 60_000),
                    // another login's
                    BurnerCode("222222", fromLogin = true, entryId = "heron", address = "", timeMillis = now, expiresMillis = now + 60_000),
                    // its own, ending before the person could send it
                    BurnerCode("333333", fromLogin = true, entryId = "otter", address = "", timeMillis = now, expiresMillis = now + 4_000),
                    BurnerCode("444444", fromLogin = true, entryId = "otter", address = "", timeMillis = now, expiresMillis = now + 25_000),
                ),
            ),
        )
        fixture.posted()
        assertEquals(
            mapOf(
                AutofillRole.USERNAME to "shop@otter.example",
                AutofillRole.PASSWORD to "otter password",
                AutofillRole.CODE to "444444",
            ),
            filled(fixture.model.ui),
        )
    }

    @Test
    fun aCodeOnlyFormListsOnlyLoginsWithACodeAndReadsNoPassword() {
        val fixture = Fixture(site, setOf(AutofillRole.CODE))
        fixture.list(heron, otter)
        assertTrue(fixture.controller.secrets.isEmpty())
        val now = fixture.now
        fixture.controller.codes.removeFirst()(
            BurnerRead.Ok(listOf(BurnerCode("444444", true, "otter", "", now, now + 25_000))),
        )
        fixture.posted()
        assertEquals(mapOf(AutofillRole.CODE to "444444"), filled(fixture.model.ui))
    }

    @Test
    fun aCodeOnlyFormWithNoCurrentCodeFillsNothing() {
        val fixture = Fixture(site, setOf(AutofillRole.CODE))
        fixture.list(otter)
        fixture.controller.codes.removeFirst()(BurnerRead.Ok(emptyList()))
        fixture.posted()
        assertEquals(
            AutofillFillUi.Refused(BurnerFailure(AutofillFillModel.CODE_NOTHING_TO_FILL, "")),
            fixture.model.ui,
        )
    }

    @Test
    fun aLoginThatMovedToAnotherSiteFillsNothing() {
        val fixture = Fixture(site, setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD))
        fixture.list(heron)
        fixture.controller.secrets.removeFirst().second(secret(heron, "heron password", urls = listOf("https://other.example/")))
        fixture.posted()
        assertEquals(
            AutofillFillUi.Refused(BurnerFailure(AutofillFillModel.CODE_SITE_CHANGED, "")),
            fixture.model.ui,
        )
    }

    @Test
    fun noLoginForTheSiteSaysSo() {
        val fixture = Fixture(site, setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD))
        fixture.list(news)
        assertEquals(AutofillFillUi.NoLogin, fixture.model.ui)
        assertTrue(fixture.controller.secrets.isEmpty())
    }

    @Test
    fun theSdksRefusalIsShownAsItWroteItButAnExceptionsWordsAreNot() {
        val refused = Fixture(site, setOf(AutofillRole.PASSWORD))
        refused.controller.logins.removeFirst()(BurnerRead.Failed(BurnerFailure("MAIL_NOT_CONSENTED", "not a consented device")))
        refused.posted()
        assertEquals(AutofillFillUi.Refused(BurnerFailure("MAIL_NOT_CONSENTED", "not a consented device")), refused.model.ui)

        val thrown = Fixture(site, setOf(AutofillRole.PASSWORD))
        thrown.list(heron)
        thrown.controller.secrets.removeFirst().second(BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_ERROR, "quoting heron password")))
        thrown.posted()
        assertEquals(AutofillFillUi.Refused(BurnerFailure(SidecarAnswers.CODE_ERROR, "")), thrown.model.ui)
    }

    @Test
    fun itWaitsForTheSidecarAndItsMailThenLists() {
        val fixture = Fixture(site, setOf(AutofillRole.PASSWORD), host = SidecarHostState.Starting, sidecar = null)
        assertTrue(fixture.controllers.isEmpty())
        fixture.model.setSidecar("alice")
        // the host has no state from the core yet: nothing is read
        assertTrue(fixture.controller.logins.isEmpty())
        fixture.model.setHost(SidecarHostState.Offline(""))
        fixture.controller.logins.removeFirst()(BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")))
        fixture.posted()
        assertEquals(AutofillFillUi.Waiting, fixture.model.ui)
        assertTrue(fixture.controller.logins.isEmpty())
        // the sdk attached its mail
        fixture.controller.changed!!()
        fixture.posted()
        fixture.list(heron)
        assertEquals("heron", fixture.controller.secrets.single().first)
    }

    @Test
    fun theWaitRunsOutUnavailableAndNothingLateIsTaken() {
        val fixture = Fixture(site, setOf(AutofillRole.PASSWORD))
        val late = fixture.controller.logins.removeFirst()
        fixture.fire(fixture.settings.sidecarWaitMillis)
        assertEquals(AutofillFillUi.Unavailable(""), fixture.model.ui)
        assertTrue(fixture.controller.closed)
        late(BurnerRead.Ok(AutofillPage(listOf(heron), "")))
        fixture.posted()
        assertEquals(AutofillFillUi.Unavailable(""), fixture.model.ui)
        assertTrue(fixture.controller.secrets.isEmpty())
    }

    @Test
    fun aReadThatDoesNotAnswerInTimeFillsNothingEvenLater() {
        val fixture = Fixture(site, setOf(AutofillRole.PASSWORD))
        fixture.list(heron)
        val late = fixture.controller.secrets.removeFirst().second
        fixture.fire(fixture.settings.readWaitMillis)
        assertEquals(AutofillFillUi.Unavailable(""), fixture.model.ui)
        late(secret(heron, "heron password"))
        fixture.posted()
        assertEquals(AutofillFillUi.Unavailable(""), fixture.model.ui)
    }

    @Test
    fun cancelingDropsWhatIsStillOut() {
        val fixture = Fixture(site, setOf(AutofillRole.PASSWORD))
        fixture.list(heron)
        val late = fixture.controller.secrets.removeFirst().second
        fixture.model.cancel()
        assertEquals(AutofillFillUi.Ended, fixture.model.ui)
        late(secret(heron, "heron password"))
        fixture.posted()
        assertEquals(AutofillFillUi.Ended, fixture.model.ui)
        assertTrue(fixture.timers.all { it.cancelled })
    }

    @Test
    fun anotherSidecarWhileChoosingOrReadingEndsTheFillAndItsAnswersAreDropped() {
        val choosing = Fixture(site, setOf(AutofillRole.PASSWORD))
        choosing.list(otter, heron)
        val alice = choosing.controller
        choosing.model.setSidecar("bob")
        assertEquals(AutofillFillUi.Unavailable(""), choosing.model.ui)
        assertTrue(alice.closed)
        choosing.model.choose("heron")
        assertTrue(alice.secrets.isEmpty())
        assertFalse(choosing.controllers.containsKey("bob"))

        val reading = Fixture(site, setOf(AutofillRole.PASSWORD))
        reading.list(heron)
        val late = reading.controller.secrets.removeFirst().second
        reading.model.setSidecar(null)
        late(secret(heron, "heron password"))
        reading.posted()
        assertEquals(AutofillFillUi.Unavailable(""), reading.model.ui)
    }

    @Test
    fun aRevokedOrUnavailableHostEndsTheWaitAtOnce() {
        val revoked = Fixture(site, setOf(AutofillRole.PASSWORD), host = SidecarHostState.Starting)
        revoked.model.setHost(SidecarHostState.Revoked)
        assertEquals(AutofillFillUi.Unavailable(""), revoked.model.ui)

        val unavailable = Fixture(site, setOf(AutofillRole.PASSWORD), host = SidecarHostState.Starting)
        unavailable.model.setHost(SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_KEYSTORE_FAILED, "the key store failed"))
        assertEquals(AutofillFillUi.Unavailable("the key store failed"), unavailable.model.ui)
    }

    private fun choosing(ui: AutofillFillUi): AutofillList<AutofillChoice> {
        assertTrue("$ui", ui is AutofillFillUi.Choosing)
        return (ui as AutofillFillUi.Choosing).list
    }

    @Test
    fun aSiteWithMoreLoginsThanAPageOffersThemAllAndASearch() {
        val fixture = Fixture(site, setOf(AutofillRole.PASSWORD))
        val size = fixture.settings.maxLoginCount
        val many = (0 until size + 1).map { heron.copy(entryId = "h$it") }
        fixture.list(*many.take(size).toTypedArray(), cursor = "h63")
        val first = choosing(fixture.model.ui)
        assertEquals(size, first.rows.size)
        assertTrue(first.search && first.more && !first.busy)
        // the list's end came into view: the page after it, once
        fixture.model.more()
        fixture.model.more()
        assertEquals("h63", fixture.controller.asks.last().cursor)
        assertEquals(1, fixture.controller.logins.size)
        fixture.list(many.last())
        val whole = choosing(fixture.model.ui)
        assertEquals(many.map { it.entryId }, whole.rows.map { it.entryId })
        assertFalse(whole.more)
        fixture.type("otter")
        assertEquals("otter" to "", fixture.controller.asks.last().run { query to cursor })
        fixture.list(otter)
        fixture.model.choose("otter")
        assertEquals("otter", fixture.controller.secrets.single().first)
    }

    @Test
    fun aSitesOnlyLoginIsReadOnceNoOtherCanFollow() {
        val fixture = Fixture(site, setOf(AutofillRole.PASSWORD))
        // the sdk stopped before the vault's end, with nothing found, then with one
        fixture.list(cursor = "a")
        fixture.list(heron, cursor = "b")
        assertTrue(fixture.controller.secrets.isEmpty())
        assertEquals(listOf("", "a", "b"), fixture.controller.asks.map { it.cursor })
        fixture.list()
        assertEquals("heron", fixture.controller.secrets.single().first)

        val none = Fixture(site, setOf(AutofillRole.PASSWORD))
        none.list(cursor = "a")
        assertEquals(AutofillFillUi.Waiting, none.model.ui)
        none.list()
        assertEquals(AutofillFillUi.NoLogin, none.model.ui)
    }

    @Test
    fun aPageThatCannotBeReadKeepsTheChooserAndIsAskedForAgain() {
        val fixture = Fixture(site, setOf(AutofillRole.PASSWORD))
        fixture.list(otter, heron, cursor = "a")
        fixture.model.more()
        fixture.controller.logins.removeFirst()(BurnerRead.Failed(BurnerFailure("MAIL_UNAVAILABLE", "")))
        fixture.posted()
        val failed = choosing(fixture.model.ui)
        assertTrue(failed.failed)
        assertEquals(2, failed.rows.size)
        fixture.model.retry()
        assertEquals("a", fixture.controller.asks.last().cursor)
        fixture.list(news, heron.copy(entryId = "last"))
        // another site's login, had one come, is still no choice
        assertEquals(listOf("otter", "heron", "last"), choosing(fixture.model.ui).rows.map { it.entryId })
    }

    @Test
    fun aFormWithOnlyAUsernameFillsTheListedUsernameWithoutReadingASecret() {
        val fixture = Fixture(site, setOf(AutofillRole.USERNAME))
        fixture.list(heron)
        assertTrue(fixture.controller.secrets.isEmpty())
        assertEquals(mapOf(AutofillRole.USERNAME to "orders@heron.example"), filled(fixture.model.ui))
    }

    private val requester = AutofillRequester("org.example.shop", listOf("a1".repeat(32)))
    private val app = AutofillSiteCheck.App(requester)

    // a login of two sites, and one whose site is no host a fill can ask
    private val wren = AutofillLogin("wren", "Wren", "wren@wren.example", listOf("https://a.example/", "b.example"), hasPassword = true, hasCode = false)
    private val plain = AutofillLogin("plain", "plain.example", "me@plain.example", listOf("http://plain.example/"), hasPassword = true, hasCode = false)

    @Test
    fun aNativeAppsFormSearchesTheVaultAndFillsOnlyOnceThePickedLoginsSiteNamesTheApp() {
        val fixture = Fixture(app, setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD))
        fixture.list(otter, news, plain, heron)
        // every login a site could be asked about, with its site; nothing read, no site asked
        assertEquals(
            AutofillFillUi.Choosing(
                AutofillList(
                    rows = listOf(
                        AutofillChoice("otter", "shop.example", "shop@otter.example", "shop.example"),
                        AutofillChoice("news", "news.example", "news@heron.example", "news.example"),
                        AutofillChoice("heron", "shop.example", "orders@heron.example", "shop.example"),
                    ),
                    search = true,
                ),
            ),
            fixture.model.ui,
        )
        assertTrue(fixture.controller.secrets.isEmpty())
        assertTrue(fixture.asked.isEmpty())
        // the sdk narrows the list; only the last words' answer is taken
        fixture.type("NEWS")
        val late = fixture.controller.logins.removeFirst()
        fixture.type("orders@")
        fixture.list(heron)
        late(BurnerRead.Ok(AutofillPage(listOf(news), "")))
        fixture.posted()
        assertEquals(listOf("heron"), choosing(fixture.model.ui).rows.map { it.entryId })
        assertEquals("orders@", choosing(fixture.model.ui).query)
        // a login with no site a fill could ask about is no choice
        fixture.model.choose("plain")
        assertTrue(fixture.asked.isEmpty())

        fixture.model.choose("heron")
        assertEquals(AutofillFillUi.Checking("shop.example"), fixture.model.ui)
        assertEquals(requester, fixture.asked.single().second)
        assertTrue(fixture.controller.secrets.isEmpty())
        // a second pick asks nothing more
        fixture.model.choose("otter")
        assertEquals(1, fixture.asked.size)

        assertEquals("shop.example", fixture.link(AutofillAppLink.LINKED))
        assertEquals(AutofillFillUi.Reading, fixture.model.ui)
        val (entryId, answer) = fixture.controller.secrets.single()
        assertEquals("heron", entryId)
        answer(secret(heron, "heron password"))
        fixture.posted()
        assertEquals(
            mapOf(AutofillRole.USERNAME to "orders@heron.example", AutofillRole.PASSWORD to "heron password"),
            filled(fixture.model.ui),
        )
    }

    @Test
    fun noSiteOfThePickedLoginNamingTheAppFillsNothingAndReadsNothing() {
        val fixture = Fixture(app, setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD))
        fixture.list(wren)
        fixture.model.choose("wren")
        assertEquals(AutofillFillUi.Checking("a.example"), fixture.model.ui)
        assertEquals("a.example", fixture.link(AutofillAppLink.NOT_LINKED))
        assertEquals(AutofillFillUi.Checking("b.example"), fixture.model.ui)
        assertEquals("b.example", fixture.link(AutofillAppLink.UNREADABLE))
        assertEquals(AutofillFillUi.AppNotLinked("a.example"), fixture.model.ui)
        assertTrue(fixture.controller.secrets.isEmpty())
        assertTrue(fixture.controller.closed)
        assertTrue(fixture.asked.isEmpty())
    }

    @Test
    fun theFirstSiteThatNamesTheAppIsTheFillsAndTheEntryMustStillNameIt() {
        val linked = Fixture(app, setOf(AutofillRole.PASSWORD))
        linked.list(wren)
        linked.model.choose("wren")
        linked.link(AutofillAppLink.NOT_LINKED)
        linked.link(AutofillAppLink.LINKED)
        linked.controller.secrets.removeFirst().second(secret(wren, "wren password"))
        linked.posted()
        assertEquals(mapOf(AutofillRole.PASSWORD to "wren password"), filled(linked.model.ui))

        // the entry no longer names b.example, the site that named the app
        val moved = Fixture(app, setOf(AutofillRole.PASSWORD))
        moved.list(wren)
        moved.model.choose("wren")
        moved.link(AutofillAppLink.NOT_LINKED)
        moved.link(AutofillAppLink.LINKED)
        moved.controller.secrets.removeFirst().second(secret(wren, "wren password", urls = listOf("https://a.example/")))
        moved.posted()
        assertEquals(AutofillFillUi.Refused(BurnerFailure(AutofillFillModel.CODE_SITE_CHANGED, "")), moved.model.ui)
    }

    @Test
    fun onlyTheSettingsCountOfALoginsSitesIsAsked() {
        val fixture = Fixture(app, setOf(AutofillRole.PASSWORD))
        val hosts = (1..fixture.settings.maxAppSiteCount + 2).map { "s$it.example" }
        fixture.list(wren.copy(urls = hosts))
        fixture.model.choose("wren")
        val asked = (1..fixture.settings.maxAppSiteCount).map { fixture.link(AutofillAppLink.NOT_LINKED) }
        assertEquals(hosts.take(fixture.settings.maxAppSiteCount), asked)
        assertEquals(AutofillFillUi.AppNotLinked("s1.example"), fixture.model.ui)
        assertTrue(fixture.asked.isEmpty())
    }

    @Test
    fun aCheckThatRunsOutOfTimeFillsNothingEvenLater() {
        val fixture = Fixture(app, setOf(AutofillRole.PASSWORD))
        fixture.list(heron)
        fixture.model.choose("heron")
        val late = fixture.asked.removeFirst().third
        fixture.fire(fixture.settings.appCheckWaitMillis)
        assertEquals(AutofillFillUi.AppNotLinked("shop.example"), fixture.model.ui)
        late(AutofillAppLink.LINKED)
        fixture.posted()
        assertEquals(AutofillFillUi.AppNotLinked("shop.example"), fixture.model.ui)
        assertTrue(fixture.controller.secrets.isEmpty())
    }

    @Test
    fun anotherSidecarOrACancelWhileSearchingOrCheckingEndsTheFill() {
        val searching = Fixture(app, setOf(AutofillRole.PASSWORD))
        searching.list(heron)
        searching.model.setSidecar("bob")
        assertEquals(AutofillFillUi.Unavailable(""), searching.model.ui)
        searching.model.choose("heron")
        assertTrue(searching.asked.isEmpty())

        val checking = Fixture(app, setOf(AutofillRole.PASSWORD))
        checking.list(heron)
        checking.model.choose("heron")
        val alice = checking.controller
        checking.model.setSidecar(null)
        checking.link(AutofillAppLink.LINKED)
        assertEquals(AutofillFillUi.Unavailable(""), checking.model.ui)
        assertTrue(alice.secrets.isEmpty())

        val canceled = Fixture(app, setOf(AutofillRole.PASSWORD))
        canceled.list(heron)
        canceled.model.choose("heron")
        canceled.model.cancel()
        canceled.link(AutofillAppLink.LINKED)
        assertEquals(AutofillFillUi.Ended, canceled.model.ui)
        assertTrue(canceled.controller.secrets.isEmpty())
    }

    @Test
    fun aNativeAppsFormPagesTheWholeVaultAndSaysWhenNothingMatches() {
        val fixture = Fixture(app, setOf(AutofillRole.PASSWORD))
        fixture.list(heron, cursor = "heron")
        val first = choosing(fixture.model.ui)
        assertEquals(listOf("heron"), first.rows.map { it.entryId })
        assertTrue(first.search && first.more)
        fixture.type("nothing like it")
        fixture.list()
        assertEquals(AutofillList<AutofillChoice>(emptyList(), query = "nothing like it", search = true), choosing(fixture.model.ui))
    }

    @Test
    fun aNativeAppsCodeOnlyFormListsOnlyLoginsWithACode() {
        val fixture = Fixture(app, setOf(AutofillRole.CODE))
        fixture.list(heron, otter)
        assertEquals(listOf("otter"), choosing(fixture.model.ui).rows.map { it.entryId })
    }

    @Test
    fun aSitesFillNeverAsksAboutAnApp() {
        val fixture = Fixture(site, setOf(AutofillRole.USERNAME, AutofillRole.PASSWORD))
        fixture.list(otter, heron)
        fixture.model.search("otter")
        assertTrue(fixture.model.ui is AutofillFillUi.Choosing)
        fixture.model.choose("otter")
        fixture.controller.secrets.removeFirst().second(secret(otter, "otter password"))
        fixture.posted()
        assertEquals("otter password", filled(fixture.model.ui)[AutofillRole.PASSWORD])
        assertTrue(fixture.asked.isEmpty())
    }

    @Test
    fun theValuesGoToTheFormsFieldsByWhatEachTakes() {
        val form = AutofillForm(
            fields = listOf(
                AutofillField("user", AutofillRole.USERNAME),
                AutofillField("pass", AutofillRole.PASSWORD),
                AutofillField("code", AutofillRole.CODE),
            ),
            webOrigins = setOf(AutofillWebOrigin("https", "shop.example")),
            asksNewPassword = false,
        )
        val fill = AutofillFill(mapOf(AutofillRole.USERNAME to "u", AutofillRole.PASSWORD to "p"))
        assertEquals(mapOf("user" to "u", "pass" to "p"), autofillValues(form, fill))
        // what a fill holds is named, never shown
        assertEquals("AutofillFill[USERNAME, PASSWORD]", fill.toString())
    }
}
