package com.bringyour.network.ui.support

import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Support tab as data: what fills the screen for each state of the host
 * and each answer of the sdk, who a message is from, an item's chip, and the
 * conversation's rows with the outbox folded into it.
 */
class SupportPresentationTest {

    private val settings = SupportScreenSettings.default()
    private val zone = ZoneId.of("UTC")

    private val day1 = 1_796_083_200_000L
    private val day2 = day1 + 24 * 60 * 60 * 1000

    private fun message(
        seq: Long,
        text: String,
        from: String = "you",
        tier: String = "human",
        atMillis: Long = day1,
        reply: Boolean = false,
    ) = SupportMessage(seq, from, tier, text, atMillis, reply)

    private fun reply(seq: Long, text: String, atMillis: Long = day1) =
        message(seq, text, from = "support", tier = "", atMillis = atMillis, reply = true)

    private fun item(
        entry: String,
        vararg messages: SupportMessage,
        status: String = "received",
        fixedIn: String = "",
        updatedMillis: Long = day1,
        waiting: List<String> = listOf(),
        notSent: List<String> = listOf(),
        approvalPending: List<String> = listOf(),
    ) = SupportItem(entry, status, fixedIn, updatedMillis, messages.toList(), waiting, notSent, approvalPending)

    private val disclosure = SupportDisclosure(
        id = SUPPORT_DISCLOSURE_ID, version = 2, revision = 0, locale = "en", summary = "s",
        exposedLines = listOf("e"), privateLines = listOf("p"), acknowledged = 2, changed = false,
    )

    // online, open, with an empty conversation and an acknowledged notice
    private val facts = SupportFacts(
        host = SidecarHostState.Online,
        open = true,
        items = listOf(),
        itemsError = null,
        reach = SupportReach.Reached,
        knownOpen = true,
        disclosure = disclosure,
        disclosureError = null,
        sendError = null,
    )

    private val oneItem = listOf(item("100171", message(1, "hello")))

    private fun body(facts: SupportFacts) =
        supportBody(facts, facts.items?.let { rows(it) }.orEmpty())

    private fun rows(items: List<SupportItem>, sentTexts: Map<String, SupportSentText> = mapOf()) =
        supportRows(items, sentTexts, zone, settings)

    private fun composer(facts: SupportFacts) = supportComposer(facts, body(facts))

    private val everyState = listOf(
        SidecarHostState.Off,
        SidecarHostState.NotSignedIn,
        SidecarHostState.Paused,
        SidecarHostState.Starting,
        SidecarHostState.Locked,
        SidecarHostState.Unenrolled(""),
        SidecarHostState.Unenrolled("expired"),
        SidecarHostState.Unenrolled("session_ended"),
        SidecarHostState.Offline(""),
        SidecarHostState.Online,
        SidecarHostState.Revoked,
        SidecarHostState.Unavailable("not_preview"),
    )

    @Test
    fun callsRunOnlyWhereTheSidecarIsSetUp() {
        assertEquals(
            listOf(SidecarHostState.Offline(""), SidecarHostState.Online),
            everyState.filter { supportRuns(it) },
        )
    }

    @Test
    fun theConversationShowsOnlyWhereItRunsAndOverABackground() {
        assertEquals(
            listOf(SidecarHostState.Paused, SidecarHostState.Starting, SidecarHostState.Offline(""), SidecarHostState.Online),
            everyState.filter { supportShows(it) },
        )
        for (state in everyState.filterNot { supportShows(it) }) {
            val body = body(facts.copy(host = state, open = false, items = oneItem))
            assertTrue("$state $body", body is SupportBody.Host)
            assertEquals("$state", SupportComposer.Hidden, supportComposer(facts.copy(host = state, open = false), body))
        }
    }

    @Test
    fun aPersonWhoLeftIsForgottenAndABackgroundIsNot() {
        assertEquals(
            listOf(SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Unenrolled("session_ended"), SidecarHostState.Revoked),
            everyState.filter { supportForgets(it) },
        )
    }

    @Test
    fun anEmptyConversationIsEmptyOnlyOnceTheServiceAnswered() {
        // the service answered: nothing is written yet
        assertEquals(SupportBody.Empty, body(facts))
        // asked, with no answer yet
        assertEquals(SupportBody.Loading, body(facts.copy(reach = SupportReach.Asking, knownOpen = false)))
        // it answered before, and not now: still open
        assertEquals(SupportBody.Empty, body(facts.copy(reach = SupportReach.Refused("x"))))
    }

    @Test
    fun theServiceOffReadsAsNotOpenWithTheSdksWordsNeverAsAConversation() {
        val off = "support is not available in this release: reach support through the app's form"
        val closed = facts.copy(reach = SupportReach.Refused(off), knownOpen = false)
        assertEquals(SupportBody.NotOpen(off), body(closed))
        // and nothing can be written
        assertEquals(SupportComposer.Hidden, composer(closed))
        assertNull(supportBanner(closed, body(closed)))
    }

    @Test
    fun aPhoneOfflineWithNothingWrittenSaysItIsOfflineNotThatSupportIsShut() {
        val offline = facts.copy(
            host = SidecarHostState.Offline(""),
            reach = SupportReach.Refused("unreachable"),
            knownOpen = false,
        )
        val body = body(offline) as SupportBody.Host
        assertEquals(R.string.sidecar_state_offline, body.words.lineId)
    }

    @Test
    fun aConversationHeldHereShowsWhileTheServiceIsOutOfReachAndTakesMessages() {
        val unreached = facts.copy(items = oneItem, reach = SupportReach.Refused("timed out"), knownOpen = false)
        assertTrue(body(unreached) is SupportBody.Thread)
        assertEquals(SupportBanner.Unreached("timed out"), supportBanner(unreached, body(unreached)))
        // what is sent waits in the outbox
        assertEquals(SupportComposer.Open(disclosure, ready = true), composer(unreached))
    }

    @Test
    fun aReadThatFailedShowsWhyAndKeepsWhatWasRead() {
        assertEquals(SupportBody.Failed("no store"), body(facts.copy(items = null, itemsError = "no store", knownOpen = false)))
        assertEquals(SupportBody.Loading, body(facts.copy(items = null, knownOpen = false)))
        val stale = facts.copy(items = oneItem, itemsError = "no store")
        assertTrue(body(stale) is SupportBody.Thread)
        assertEquals(SupportBanner.Stale("no store"), supportBanner(stale, body(stale)))
    }

    @Test
    fun onTheWayBackFromTheBackgroundTheThreadAndTheDraftStayAndNothingIsSent() {
        val back = facts.copy(host = SidecarHostState.Starting, open = false, items = oneItem, reach = SupportReach.Asking)
        assertTrue(body(back) is SupportBody.Thread)
        val banner = supportBanner(back, body(back)) as SupportBanner.Host
        assertEquals(R.string.sidecar_state_starting, banner.words.lineId)
        assertEquals(SupportComposer.Open(disclosure, ready = false), composer(back))
        // with the first read still to come there is nothing to show but the host's words
        val first = facts.copy(host = SidecarHostState.Starting, open = false, items = null, knownOpen = false)
        assertTrue(body(first) is SupportBody.Host)
        // online with the Sidecar not handed over yet is a wait, not a state to name
        assertEquals(SupportBody.Loading, body(first.copy(host = SidecarHostState.Online)))
    }

    @Test
    fun withoutTheNoticeNothingCanBeWritten() {
        assertEquals(SupportComposer.Waiting, composer(facts.copy(disclosure = null)))
        assertEquals(
            SupportComposer.NoNotice("policy_unavailable"),
            composer(facts.copy(disclosure = null, disclosureError = "policy_unavailable")),
        )
        // back from the background with no notice held: nothing to write in
        assertEquals(SupportComposer.Hidden, composer(facts.copy(disclosure = null, open = false)))
    }

    @Test
    fun theWholeNoticeComesBeforeTheFirstMessageAndAfterEachNewVersion() {
        val never = disclosure.copy(acknowledged = 0)
        assertEquals(SupportComposer.AsksFirst(never), composer(facts.copy(disclosure = never)))
        val older = disclosure.copy(acknowledged = 1)
        assertEquals(SupportComposer.AsksFirst(older), composer(facts.copy(disclosure = older)))
        // a version ahead of the policy's is not this text
        val ahead = disclosure.copy(acknowledged = 3)
        assertEquals(SupportComposer.AsksFirst(ahead), composer(facts.copy(disclosure = ahead)))
        assertEquals(SupportComposer.Open(disclosure, ready = true), composer(facts))
        // it cannot be acknowledged while no Sidecar is open
        assertEquals(SupportComposer.Hidden, composer(facts.copy(disclosure = never, open = false)))
    }

    @Test
    fun aSendThatAnsweredAnErrorClosesTheComposerWithTheSdksWords() {
        assertEquals(SupportComposer.Closed("gone"), composer(facts.copy(sendError = "gone")))
    }

    @Test
    fun theStatusesReadAsTheFeedbackSystemLabelsThem() {
        fun chip(status: String, fixedIn: String = "") = supportChip(status, fixedIn, settings)
        assertEquals(R.string.support_status_received, chip("received")!!.textId)
        assertEquals(R.string.support_status_in_progress, chip("in_progress")!!.textId)
        assertEquals(R.string.support_status_not_planned, chip("wont_fix")!!.textId)
        assertEquals(R.string.support_status_closed, chip("closed")!!.textId)
        assertEquals(R.string.support_status_fixed_next, chip("fixed", "next")!!.textId)
        // a release's number is named
        for (release in listOf("2.31", "2026.11.30-100", "2026.11.24-1234", "7")) {
            assertEquals(SupportChip(R.string.support_status_fixed_in, SupportChipColor.GREEN, release), chip("fixed", release))
        }
        // a server's date, nothing, or anything else says Fixed alone
        for (other in listOf("", "server:2026-11-30", "soon", "2.31 call us", "1".repeat(settings.fixedInMaxCharCount + 1))) {
            assertEquals(other, SupportChip(R.string.support_status_fixed, SupportChipColor.GREEN), chip("fixed", other))
        }
        // a status the app has no words for shows none, never another's
        assertNull(chip("escalated"))
        assertNull(chip(""))
    }

    @Test
    fun whoWroteIsToldByReplyAndTierNeverByTheName() {
        assertEquals(SupportSender.Me, supportSender(message(1, "x")))
        assertEquals(SupportSender.Support, supportSender(reply(2, "x")))
        assertEquals(
            SupportSender.Agent("release-bot", R.string.support_sent_by_agent),
            supportSender(message(1, "x", from = "release-bot", tier = "agent")),
        )
        assertEquals(
            SupportSender.Agent("release-bot", R.string.support_sent_by_agent_approved),
            supportSender(message(1, "x", from = "release-bot", tier = "released")),
        )
        assertEquals(
            SupportSender.Automatic(R.string.support_sent_automatically),
            supportSender(message(1, "x", tier = "auto")),
        )
        // an agent named support, or you, is still an agent
        assertEquals(
            SupportSender.Agent("support", R.string.support_sent_by_agent),
            supportSender(message(1, "x", from = "support", tier = "agent")),
        )
        assertEquals(
            SupportSender.Agent("you", R.string.support_sent_by_agent),
            supportSender(message(1, "x", from = "you", tier = "agent")),
        )
        // the person's own says both; half of it, or a tier the app does not
        // know, is an agent's
        for (half in listOf(
            message(1, "x", tier = ""),
            message(1, "x", tier = "robot"),
            message(1, "x", from = "release-bot", tier = "human"),
            message(1, "x", from = "", tier = "human"),
        )) {
            assertTrue("$half", supportSender(half) is SupportSender.Agent)
        }
    }

    // each row in a few words, for the order
    private fun shape(rows: List<SupportRow>): List<String> = rows.map { row ->
        when (row) {
            is SupportRow.Day -> "day ${LocalDate.ofEpochDay(row.epochDay)}"
            is SupportRow.Message -> (if (row.sender == SupportSender.Support) "support" else "me") + ": ${row.text}"
            is SupportRow.Item -> "#${row.entry}" + if (row.held) "" else " not held"
            is SupportRow.Outbox -> "outbox: ${row.text}"
        }
    }

    @Test
    fun theConversationReadsOldestFirstWithEachItemsNumberAfterItsFirstMessages() {
        val rows = rows(
            listOf(
                // the sdk's order: newest activity first
                item("100172", message(1, "second item", atMillis = day2), updatedMillis = day2),
                item(
                    "100171",
                    message(1, "it drops"),
                    message(2, "every night"),
                    reply(3, "looking"),
                    message(4, "thanks"),
                    status = "in_progress",
                ),
            ),
        )
        assertEquals(
            listOf(
                "day 2026-12-01", "me: it drops", "me: every night", "#100171", "support: looking", "me: thanks",
                "day 2026-12-02", "me: second item", "#100172",
            ),
            shape(rows),
        )
        // every key is the list's own
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }

    @Test
    fun anItemReadWithNoMessagesStillShowsItsNumber() {
        assertEquals(listOf("#100171"), shape(rows(listOf(item("100171")))))
        // an item that opens with support's words
        assertEquals(listOf("#100171", "day 2026-12-01", "support: hi"), shape(rows(listOf(item("100171", reply(1, "hi"))))))
    }

    @Test
    fun aMoveOfSupportsIsTheChipAndNoEmptyBubble() {
        val rows = rows(listOf(item("100171", message(1, "it drops"), reply(2, ""), reply(3, "  "), status = "fixed", fixedIn = "2.31")))
        assertEquals(listOf("day 2026-12-01", "me: it drops", "#100171"), shape(rows))
        assertEquals("2.31", (rows.last() as SupportRow.Item).chip!!.version)
    }

    @Test
    fun theSendersNameShowsAboveTheFirstOfSeveral() {
        val rows = rows(
            listOf(
                item(
                    "100171",
                    message(1, "a", from = "release-bot", tier = "agent"),
                    message(2, "b", from = "release-bot", tier = "agent"),
                    message(3, "c", from = "release-bot", tier = "released"),
                    reply(4, "d"),
                    reply(5, "e"),
                ),
            ),
        ).filterIsInstance<SupportRow.Message>()
        assertEquals(listOf(true, false, true, true, false), rows.map { it.showSender })
    }

    @Test
    fun aMessageOfTheOutboxThatContinuesAnItemGoesUnderItAndRepeatsNothing() {
        val items = listOf(
            // the sdk lists it first, as a line of its own that carries the
            // item's messages over again (AN-41)
            item("100171", message(1, "it drops"), reply(2, "looking"), status = "sending", updatedMillis = day2, waiting = listOf("ref1")),
            item("100172", message(1, "another")),
            item("100171", message(1, "it drops"), reply(2, "looking"), status = "in_progress"),
        )
        val rows = rows(items, mapOf("ref1" to SupportSentText("any news?")))
        assertEquals(
            listOf(
                "day 2026-12-01", "me: another", "#100172",
                "me: it drops", "#100171", "support: looking",
                "day 2026-12-02", "outbox: any news?",
            ),
            shape(rows),
        )
        // the item keeps its own status
        assertEquals(
            R.string.support_status_in_progress,
            rows.filterIsInstance<SupportRow.Item>().single { it.entry == "100171" }.chip!!.textId,
        )
    }

    @Test
    fun theOutboxsMessagesSayWhetherTheyAreSendingWaitingOrNotSent() {
        val rows = rows(
            listOf(
                item("", status = "sending", updatedMillis = day1, waiting = listOf("ref1")),
                item("", status = "sending", updatedMillis = day1, approvalPending = listOf("ref2")),
                item("", status = "not_sent", updatedMillis = day1, notSent = listOf("ref3")),
            ),
        ).filterIsInstance<SupportRow.Outbox>()
        assertEquals(
            mapOf(
                "outbox:ref3" to R.string.support_status_not_sent,
                "outbox:ref2" to R.string.waiting_for_approval,
                "outbox:ref1" to R.string.support_status_sending,
            ),
            rows.associate { it.key to it.chip.textId },
        )
        // a text this screen did not send is not made up
        assertEquals(listOf(null, null, null), rows.map { it.text })
    }

    @Test
    fun aMessageThatContinuesAnItemNotHeldHereShowsTheItemsNumberAlone() {
        val rows = rows(listOf(item("100171", status = "sending", updatedMillis = day1, waiting = listOf("ref1"))))
        assertEquals(listOf("#100171 not held", "day 2026-12-01", "outbox: null"), shape(rows))
        assertNull((rows.first() as SupportRow.Item).chip)
    }

    @Test
    fun aNumberTheSdkAnswersTwiceStillMakesKeysOfItsOwn() {
        // the list ends the screen over one key twice
        val rows = rows(
            listOf(
                item("", status = "sending", waiting = listOf("ref1", "ref1")),
                item("100171", message(0, "a"), message(0, "b"), reply(0, "c")),
            ),
        )
        assertEquals(listOf("day 2026-12-01", "me: a", "me: b", "#100171", "support: c", "outbox: null", "outbox: null"), shape(rows))
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }

    @Test
    fun daysFollowThePersonsOwnZone() {
        val items = listOf(item("100171", message(1, "late", atMillis = day1 + 60 * 60 * 1000)))
        assertEquals("day 2026-12-01", shape(supportRows(items, mapOf(), ZoneId.of("UTC"), settings)).first())
        assertEquals("day 2026-11-30", shape(supportRows(items, mapOf(), ZoneId.of("America/New_York"), settings)).first())
    }

    @Test
    fun eachRefusalHasItsOwnWordsAndOneTheAppDoesNotKnowKeepsTheSdks() {
        val known = listOf(
            "support_off", "support_paused", "rate_limited", "support_queue_full", "too_long", "hidden_text",
            "file_refused", "not_found", "no_host",
        ).map { supportRefusal(it, "detail") }
        assertEquals(known.size, known.map { it.lineId }.toSet().size)
        for (refusal in known) {
            assertNotEquals(R.string.support_refused, refusal.lineId)
            // our words say it, so the sdk's code is not shown beside them
            assertEquals("", refusal.detail)
        }
        assertEquals(
            SupportNotice.Refused(R.string.support_refused, "grant_required: x"),
            supportRefusal("grant_required", "grant_required: x"),
        )
    }

    @Test
    fun theBadgeCountsUpToItsLargestNumber() {
        assertEquals("", supportBadgeText(0, settings))
        assertEquals("", supportBadgeText(-1, settings))
        assertEquals("1", supportBadgeText(1, settings))
        assertEquals("99", supportBadgeText(99, settings))
        assertEquals("99+", supportBadgeText(100, settings))
    }

    @Test
    fun theBundlesLinesKeepItsOwnNames() {
        assertEquals("os: android", supportCodeLine("os", "android"))
        assertEquals(
            "support.message_queued  info  files=1  tainted=false",
            supportEventLine(
                SupportBundleEvent(0, "support", "message_queued", "info", listOf("files" to "1", "tainted" to "false")),
            ),
        )
        assertEquals("app.started", supportEventLine(SupportBundleEvent(0, "app", "started", "", listOf())))
        assertEquals("#100171", supportNumber("100171"))
    }

    @Test
    fun anImageIsScaledDownToItsLongestSideAndNeverUp() {
        assertEquals(SupportImageSize(1080, 2400), supportImageScale(1080, 2400, 3200))
        assertEquals(SupportImageSize(1440, 3200), supportImageScale(1440, 3200, 3200))
        assertEquals(SupportImageSize(3200, 2400), supportImageScale(4000, 3000, 3200))
        // a sliver keeps a pixel
        assertEquals(SupportImageSize(1, 3200), supportImageScale(1, 64_000, 3200))
        assertEquals(1, supportImageSample(1080, 2400, 3200))
        assertEquals(2, supportImageSample(4000, 3000, 3200))
        assertEquals(8, supportImageSample(2400, 1080, 320))
    }

    @Test
    fun theSameTextIsTheSameVersionRevisionAndLanguage() {
        assertTrue(disclosure.isSameText(disclosure.copy(acknowledged = 0)))
        assertFalse(disclosure.isSameText(disclosure.copy(version = 3)))
        assertFalse(disclosure.isSameText(disclosure.copy(revision = 1)))
        assertFalse(disclosure.isSameText(disclosure.copy(locale = "de")))
    }
}
