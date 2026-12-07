package com.bringyour.network.ui.bot.sessions

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BotSessionsScreenModelTest {
    @Test
    fun entryEditsClearAndGoWhitespaceNeverQueueARead() {
        val fixture = BotSessionsFixture()
        val model = fixture.model
        assertEquals(BotSessionsStatus.Ready, model.ui.status)
        assertTrue(model.ui.query.text.isEmpty())
        fixture.edit(TextFieldValue("synthetic query"))
        for (blank in listOf("", " \t\r\n", "\u0085", "\u00a0\u2007\u202f")) {
            fixture.edit(TextFieldValue(blank))
            fixture.submit()
            assertFalse(model.ui.canSearch)
        }
        fixture.retry()
        assertTrue(fixture.worker.isEmpty())
        assertTrue(fixture.owner.reads.isEmpty())
    }

    @Test
    fun explicitSearchFromOfflineSendsOnlyTheExactTextAndSuppressesDuplicateSubmit() {
        val fixture = BotSessionsFixture()
        fixture.host = SidecarHostState.Offline("")
        val query = "  synthetic \"quote\" and backslash \\  "
        fixture.edit(TextFieldValue(query))
        fixture.submit()
        // Moving the caret preserves the answer to this text.
        fixture.edit(TextFieldValue(query, selection = TextRange(4)))
        fixture.submit()
        assertEquals(BotSessionsStatus.Searching, fixture.model.ui.status)
        assertEquals(1, fixture.worker.size)
        fixture.finish()
        assertEquals(
            buildJsonObject { put("query", query) },
            SidecarJson.parseToJsonElement(fixture.owner.reads.single()),
        )
        assertEquals(BotSessionsStatus.Matches, fixture.model.ui.status)
        assertEquals(listOf(sessionFixtureId(1)), fixture.model.ui.rows.map { it.runId })
    }

    @Test
    fun sameNetworkAndHarnessCannotKeepAnOldMembersReadBeforeDispatch() {
        val fixture = BotSessionsFixture()
        fixture.edit(TextFieldValue("first member query"))
        fixture.submit()
        fixture.owner.replaceMember()
        fixture.finish()
        assertTrue(fixture.owner.reads.isEmpty())
        assertEquals(BotSessionsStatus.Ready, fixture.model.ui.status)
        assertTrue(fixture.model.ui.query.text.isEmpty())
    }

    @Test
    fun liveBindingIsRecheckedAfterTheWorkerReadWithoutWaitingForFlow() {
        val fixture = BotSessionsFixture()
        fixture.owner.reply = {
            // The member replacement is already live, but its event has yet to arrive.
            fixture.owner.replaceMember(publish = false)
            BotSessionsReply.Json("""{"runs":[{"run":"${sessionFixtureId(2)}","last_millis":0}]}""")
        }
        fixture.edit(TextFieldValue("synthetic query"))
        fixture.submit()
        fixture.finish()
        assertEquals(1, fixture.owner.reads.size)
        assertTrue(fixture.model.ui.status is BotSessionsStatus.Host)
        assertTrue(fixture.model.ui.query.text.isEmpty())
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    @Test
    fun sameNetworkMemberReplacementBeforeMainDeliveryDropsTheQueuedReply() {
        val fixture = BotSessionsFixture()
        fixture.edit(TextFieldValue("synthetic query"))
        fixture.submit()
        fixture.worker.removeFirst()()
        assertEquals(1, fixture.main.size)
        fixture.owner.replaceMember(publish = false)
        assertTrue(fixture.model.presentation(fixture.owner).ui.query.text.isEmpty())
        fixture.finish()
        assertTrue(fixture.model.ui.status is BotSessionsStatus.Host)
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    @Test
    fun aScopeLossObservedByTheWorkerStillRetiresTheQueryAfterTheHostRecovers() {
        val fixture = BotSessionsFixture()
        fixture.edit(TextFieldValue("synthetic query"))
        fixture.submit()
        fixture.host = SidecarHostState.Paused
        fixture.worker.removeFirst()()
        fixture.host = SidecarHostState.Online
        fixture.finish()
        assertEquals(BotSessionsStatus.Ready, fixture.model.ui.status)
        assertTrue(fixture.model.ui.query.text.isEmpty())
        assertTrue(fixture.owner.reads.isEmpty())
    }

    @Test
    fun aFormerMembersImeEditAndSubmitCannotActOnTheReplacementMembersForm() {
        val fixture = BotSessionsFixture()
        val former = fixture.model.presentation(fixture.owner)
        former.onEdit(TextFieldValue("first member query"))
        fixture.owner.replaceMember()

        // The former UI has not been recomposed when its delayed edit arrives.
        former.onEdit(TextFieldValue("late first member query"))
        assertTrue(fixture.model.ui.query.text.isEmpty())

        val current = fixture.model.presentation(fixture.owner)
        assertNotSame(former.inputIdentity, current.inputIdentity)
        current.onEdit(TextFieldValue("replacement member query"))
        assertSame(current.inputIdentity, fixture.model.presentation(fixture.owner).inputIdentity)
        former.onSearch()
        assertEquals("replacement member query", fixture.model.ui.query.text)
        assertTrue(fixture.worker.isEmpty())

        current.onSearch()
        fixture.finish()
        assertEquals(
            buildJsonObject { put("query", "replacement member query") },
            SidecarJson.parseToJsonElement(fixture.owner.reads.single()),
        )
    }

    @Test
    fun aStaleRetryCannotRestartAReadAfterReenteringWithTheSameBorrow() {
        val fixture = BotSessionsFixture()
        fixture.owner.reply = { error("synthetic read failure") }
        fixture.edit(TextFieldValue("former visit query"))
        fixture.submit()
        fixture.finish()
        val former = fixture.model.presentation(fixture.owner)
        assertTrue(former.ui.canRetry)
        fixture.model.bind(null)
        fixture.model.bind(fixture.owner)
        assertNotSame(former.inputIdentity, fixture.model.presentation(fixture.owner).inputIdentity)

        fixture.edit(TextFieldValue("new visit query"))
        fixture.submit()
        fixture.finish()
        former.onRetry()
        assertTrue(fixture.worker.isEmpty())
        assertEquals(BotSessionsStatus.Failed, fixture.model.ui.status)

        fixture.retry()
        fixture.finish()
        assertEquals(3, fixture.owner.reads.size)
    }

    @Test
    fun hostClosureAndOwnerRetirementClearPrivateContentAndStopRetry() {
        val closedStates = listOf(
            SidecarHostState.NotSignedIn,
            SidecarHostState.Locked,
            SidecarHostState.Paused,
            SidecarHostState.Revoked,
            SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_EXPIRED),
        )
        for (closed in closedStates) {
            val fixture = BotSessionsFixture()
            fixture.edit(TextFieldValue("synthetic query"))
            fixture.submit()
            fixture.worker.removeFirst()()
            fixture.host = closed
            fixture.finish()
            assertEquals(BotSessionsStatus.Host(closed), fixture.model.ui.status)
            assertTrue(fixture.model.ui.query.text.isEmpty())
            assertTrue(fixture.model.ui.rows.isEmpty())
            fixture.retry()
            assertTrue(fixture.worker.isEmpty())
        }

        val fixture = BotSessionsFixture()
        fixture.edit(TextFieldValue("synthetic query"))
        fixture.submit()
        fixture.finish()
        fixture.owner.retire()
        fixture.model.synchronize()
        assertTrue(fixture.model.ui.rows.isEmpty())
        assertTrue(fixture.model.ui.query.text.isEmpty())
        assertTrue(fixture.model.ui.status is BotSessionsStatus.Host)
    }

    @Test
    fun staleDeliveryCannotClearOrReplaceANewerQuery() {
        val fixture = BotSessionsFixture()
        fixture.edit(TextFieldValue("first synthetic query"))
        fixture.submit()
        fixture.worker.removeFirst()()
        fixture.edit(TextFieldValue("second synthetic query"))
        fixture.owner.reply = {
            BotSessionsReply.Json("""{"runs":[{"run":"${sessionFixtureId(2)}","last_millis":0}]}""")
        }
        fixture.submit()
        fixture.main.removeFirst()()
        assertEquals(BotSessionsStatus.Searching, fixture.model.ui.status)
        assertTrue(fixture.model.ui.rows.isEmpty())
        fixture.finish()
        assertEquals(listOf(sessionFixtureId(2)), fixture.model.ui.rows.map { it.runId })
    }

    @Test
    fun foregroundSidecarAndBorrowedOwnerReplacementInvalidateTheRoute() {
        val fixture = BotSessionsFixture()
        fixture.edit(TextFieldValue("synthetic query"))
        fixture.submit()
        fixture.finish()
        assertTrue(fixture.model.ui.rows.isNotEmpty())
        val former = fixture.model.presentation(fixture.owner)
        val replacement = FakeBotSessionsOwner(requireNotNull(fixture.sidecar))
        assertTrue(fixture.model.presentation(replacement).ui.rows.isEmpty())
        fixture.model.bind(replacement)
        former.onEdit(TextFieldValue("late former owner input"))
        assertTrue(fixture.model.ui.query.text.isEmpty())
        assertTrue(fixture.model.ui.rows.isEmpty())
        val current = fixture.model.presentation(replacement)
        current.onEdit(TextFieldValue("another synthetic query"))
        current.onSearch()
        assertEquals(1, fixture.worker.size)
        fixture.sidecar = Any()
        fixture.finish()
        assertTrue(replacement.reads.isEmpty())
        assertTrue(fixture.model.ui.status is BotSessionsStatus.Host)
    }

    @Test
    fun resultStatesKeepPartialMatchesAndRetryOnlyWithCurrentAuthority() {
        val fixture = BotSessionsFixture()
        val model = fixture.model
        val cases = listOf(
            """{"runs":[]}""" to BotSessionsStatus.NoMatches,
            """{"runs":[],"incomplete":{"not_searched":["${sessionFixtureId(3)}"]}}""" to BotSessionsStatus.Partial,
            """{"runs":[],"incomplete":{"partially_searched":["${sessionFixtureId(3)}"]}}""" to BotSessionsStatus.Partial,
            """{"runs":[],"incomplete":{"stopped_early":true}}""" to BotSessionsStatus.Partial,
            """{"runs":[],"incomplete":{"history_unavailable":true}}""" to BotSessionsStatus.HistoryUnavailable,
            """{"runs":null}""" to BotSessionsStatus.Failed,
        )
        fixture.edit(TextFieldValue("synthetic query"))
        for ((json, expected) in cases) {
            fixture.owner.reply = { BotSessionsReply.Json(json) }
            fixture.submit()
            fixture.finish()
            assertEquals(expected, model.ui.status)
            assertTrue(model.ui.rows.isEmpty())
        }
        fixture.owner.reply = {
            BotSessionsReply.Json(
                """{"runs":[{"run":"${sessionFixtureId(2)}","last_millis":0}],"incomplete":{"stopped_early":true}}""",
            )
        }
        fixture.retry()
        fixture.finish()
        assertEquals(BotSessionsStatus.Partial, model.ui.status)
        assertEquals(listOf(sessionFixtureId(2)), model.ui.rows.map { it.runId })
        fixture.owner.reply = { BotSessionsReply.Refused }
        fixture.retry()
        fixture.finish()
        assertEquals(BotSessionsStatus.Refused, model.ui.status)
        assertFalse(model.ui.canRetry)
        assertTrue(model.ui.rows.isEmpty())

        fixture.owner.reply = { error("synthetic read failure") }
        fixture.submit()
        fixture.finish()
        assertEquals(BotSessionsStatus.Failed, model.ui.status)
        fixture.owner.retire()
        fixture.retry()
        assertTrue(fixture.worker.isEmpty())
    }
}
