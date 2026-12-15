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
 * One fill over a fake of the sdk's book: which login it reads, what it
 * fills, and that nothing late, foreign or another site's reaches the form.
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
        val logins = ArrayDeque<(BurnerRead<List<AutofillLogin>>) -> Unit>()
        val secrets = ArrayDeque<Pair<String, (BurnerRead<AutofillSecret>) -> Unit>>()
        val codes = ArrayDeque<(BurnerRead<List<BurnerCode>>) -> Unit>()
        var changed: (() -> Unit)? = null
        var closed = false

        override fun watchComponents(changed: () -> Unit) {
            this.changed = changed
        }

        override fun logins(answer: (BurnerRead<List<AutofillLogin>>) -> Unit) {
            logins.addLast(answer)
        }

        override fun secret(entryId: String, answer: (BurnerRead<AutofillSecret>) -> Unit) {
            secrets.addLast(entryId to answer)
        }

        override fun codes(answer: (BurnerRead<List<BurnerCode>>) -> Unit) {
            codes.addLast(answer)
        }

        override fun close() {
            closed = true
        }
    }

    private class Fixture(
        site: AutofillSite,
        roles: Set<AutofillRole>,
        host: SidecarHostState = SidecarHostState.Online,
        sidecar: String? = "alice",
    ) {
        private val queue = ArrayDeque<() -> Unit>()
        val controllers = mutableMapOf<String, FakeController>()
        val timers = ArrayDeque<Later>()
        var now = 1_000_000L
        val settings = AutofillSettings.default()
        val model = AutofillFillModel<String>(
            site = site,
            roles = roles,
            openController = { id -> FakeController(id).also { controllers[id] = it } },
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

        fun list(vararg logins: AutofillLogin) {
            controller.logins.removeFirst()(BurnerRead.Ok(logins.toList()))
            posted()
        }

        fun fire(delay: Long) {
            val timer = timers.last { !it.cancelled }
            assertEquals(delay, timer.delay)
            timer.run()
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
                listOf(
                    AutofillChoice("otter", "shop.example", "shop@otter.example"),
                    AutofillChoice("heron", "shop.example", "orders@heron.example"),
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
        late(BurnerRead.Ok(listOf(heron)))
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

    @Test
    fun tooManyLoginsForOneSiteAreRefusedRatherThanShownInPart() {
        val fixture = Fixture(site, setOf(AutofillRole.PASSWORD))
        val many = (0..fixture.settings.maxLoginCount).map { heron.copy(entryId = "h$it") }
        fixture.list(*many.toTypedArray())
        assertEquals(
            AutofillFillUi.Refused(BurnerFailure(AutofillFillModel.CODE_TOO_MANY_LOGINS, "")),
            fixture.model.ui,
        )
    }

    @Test
    fun aFormWithOnlyAUsernameFillsTheListedUsernameWithoutReadingASecret() {
        val fixture = Fixture(site, setOf(AutofillRole.USERNAME))
        fixture.list(heron)
        assertTrue(fixture.controller.secrets.isEmpty())
        assertEquals(mapOf(AutofillRole.USERNAME to "orders@heron.example"), filled(fixture.model.ui))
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
