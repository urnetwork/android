package com.bringyour.network.ui.bot.sessions

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BotSessionsScreenModelTest {
    @Test
    fun entryEditsClearAndGoWhitespaceNeverQueueARead() {
        val fixture = BotSessionsFixture()
        val model = fixture.model
        assertEquals(BotSessionsStatus.Ready, model.ui.status)
        assertTrue(model.ui.query.text.isEmpty())
        model.edit(TextFieldValue("synthetic query"))
        for (blank in listOf("", " \t\r\n", "\u0085", "\u00a0\u2007\u202f")) {
            model.edit(TextFieldValue(blank))
            model.submit()
            assertFalse(model.ui.canSearch)
        }
        model.retry()
        assertTrue(fixture.worker.isEmpty())
        assertTrue(fixture.owner.reads.isEmpty())
    }

    @Test
    fun explicitSearchFromOfflineSendsOnlyTheExactTextAndSuppressesDuplicateSubmit() {
        val fixture = BotSessionsFixture()
        fixture.host = SidecarHostState.Offline("")
        val query = "  synthetic \"quote\" and backslash \\  "
        fixture.model.edit(TextFieldValue(query))
        fixture.model.submit()
        // Moving the caret preserves the answer to this text.
        fixture.model.edit(TextFieldValue(query, selection = TextRange(4)))
        fixture.model.submit()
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
        fixture.model.edit(TextFieldValue("first member query"))
        fixture.model.submit()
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
        fixture.model.edit(TextFieldValue("synthetic query"))
        fixture.model.submit()
        fixture.finish()
        assertEquals(1, fixture.owner.reads.size)
        assertTrue(fixture.model.ui.status is BotSessionsStatus.Host)
        assertTrue(fixture.model.ui.query.text.isEmpty())
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    @Test
    fun sameNetworkMemberReplacementBeforeMainDeliveryDropsTheQueuedReply() {
        val fixture = BotSessionsFixture()
        fixture.model.edit(TextFieldValue("synthetic query"))
        fixture.model.submit()
        fixture.worker.removeFirst()()
        assertEquals(1, fixture.main.size)
        fixture.owner.replaceMember(publish = false)
        assertTrue(fixture.model.presentation(fixture.owner).query.text.isEmpty())
        fixture.finish()
        assertTrue(fixture.model.ui.status is BotSessionsStatus.Host)
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    @Test
    fun aScopeLossObservedByTheWorkerStillRetiresTheQueryAfterTheHostRecovers() {
        val fixture = BotSessionsFixture()
        fixture.model.edit(TextFieldValue("synthetic query"))
        fixture.model.submit()
        fixture.host = SidecarHostState.Paused
        fixture.worker.removeFirst()()
        fixture.host = SidecarHostState.Online
        fixture.finish()
        assertEquals(BotSessionsStatus.Ready, fixture.model.ui.status)
        assertTrue(fixture.model.ui.query.text.isEmpty())
        assertTrue(fixture.owner.reads.isEmpty())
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
            fixture.model.edit(TextFieldValue("synthetic query"))
            fixture.model.submit()
            fixture.worker.removeFirst()()
            fixture.host = closed
            fixture.finish()
            assertEquals(BotSessionsStatus.Host(closed), fixture.model.ui.status)
            assertTrue(fixture.model.ui.query.text.isEmpty())
            assertTrue(fixture.model.ui.rows.isEmpty())
            fixture.model.retry()
            assertTrue(fixture.worker.isEmpty())
        }

        val fixture = BotSessionsFixture()
        fixture.model.edit(TextFieldValue("synthetic query"))
        fixture.model.submit()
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
        fixture.model.edit(TextFieldValue("first synthetic query"))
        fixture.model.submit()
        fixture.worker.removeFirst()()
        fixture.model.edit(TextFieldValue("second synthetic query"))
        fixture.owner.reply = {
            BotSessionsReply.Json("""{"runs":[{"run":"${sessionFixtureId(2)}","last_millis":0}]}""")
        }
        fixture.model.submit()
        fixture.main.removeFirst()()
        assertEquals(BotSessionsStatus.Searching, fixture.model.ui.status)
        assertTrue(fixture.model.ui.rows.isEmpty())
        fixture.finish()
        assertEquals(listOf(sessionFixtureId(2)), fixture.model.ui.rows.map { it.runId })
    }

    @Test
    fun foregroundSidecarAndBorrowedOwnerReplacementInvalidateTheRoute() {
        val fixture = BotSessionsFixture()
        fixture.model.edit(TextFieldValue("synthetic query"))
        fixture.model.submit()
        fixture.finish()
        assertTrue(fixture.model.ui.rows.isNotEmpty())
        val replacement = FakeBotSessionsOwner(requireNotNull(fixture.sidecar))
        assertTrue(fixture.model.presentation(replacement).rows.isEmpty())
        fixture.model.bind(replacement)
        assertTrue(fixture.model.ui.query.text.isEmpty())
        assertTrue(fixture.model.ui.rows.isEmpty())
        fixture.model.edit(TextFieldValue("another synthetic query"))
        fixture.model.submit()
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
        model.edit(TextFieldValue("synthetic query"))
        for ((json, expected) in cases) {
            fixture.owner.reply = { BotSessionsReply.Json(json) }
            model.submit()
            fixture.finish()
            assertEquals(expected, model.ui.status)
            assertTrue(model.ui.rows.isEmpty())
        }
        fixture.owner.reply = {
            BotSessionsReply.Json(
                """{"runs":[{"run":"${sessionFixtureId(2)}","last_millis":0}],"incomplete":{"stopped_early":true}}""",
            )
        }
        model.retry()
        fixture.finish()
        assertEquals(BotSessionsStatus.Partial, model.ui.status)
        assertEquals(listOf(sessionFixtureId(2)), model.ui.rows.map { it.runId })
        fixture.owner.reply = { BotSessionsReply.Refused }
        model.retry()
        fixture.finish()
        assertEquals(BotSessionsStatus.Refused, model.ui.status)
        assertFalse(model.ui.canRetry)
        assertTrue(model.ui.rows.isEmpty())

        fixture.owner.reply = { error("synthetic read failure") }
        model.submit()
        fixture.finish()
        assertEquals(BotSessionsStatus.Failed, model.ui.status)
        fixture.owner.retire()
        model.retry()
        assertTrue(fixture.worker.isEmpty())
    }
}
