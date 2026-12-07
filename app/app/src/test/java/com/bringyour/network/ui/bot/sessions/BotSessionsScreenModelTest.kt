package com.bringyour.network.ui.bot.sessions

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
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
        assertTrue(fixture.presentation().ui.query.text.isEmpty())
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
        val former = fixture.presentation()
        former.onEdit(TextFieldValue("first member query"))
        fixture.owner.replaceMember()

        // The former UI has not been recomposed when its delayed edit arrives.
        former.onEdit(TextFieldValue("late first member query"))
        assertTrue(fixture.model.ui.query.text.isEmpty())

        val current = fixture.presentation()
        assertNotSame(former.inputIdentity, current.inputIdentity)
        current.onEdit(TextFieldValue("replacement member query"))
        assertSame(current.inputIdentity, fixture.presentation().inputIdentity)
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
        val former = fixture.presentation()
        assertTrue(former.ui.canRetry)
        fixture.leave()
        fixture.enter()
        assertNotSame(former.inputIdentity, fixture.presentation().inputIdentity)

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
    fun aFormerBackCannotDismissTheSameOwnersReplacementScope() {
        val fixture = BotSessionsFixture()
        val navigated = mutableListOf<String>()
        val former = fixture.presentation { navigated += "former" }
        fixture.owner.replaceMember()

        val formerBack = requireNotNull(former.onBack)
        assertFalse(formerBack())
        assertTrue(navigated.isEmpty())

        val current = fixture.presentation { navigated += "current" }
        current.onEdit(TextFieldValue("replacement query"))
        current.onSearch()
        assertEquals(1, fixture.worker.size)
        assertFalse(formerBack())
        fixture.finish()
        assertEquals(BotSessionsStatus.Matches, fixture.model.ui.status)

        val currentBack = requireNotNull(current.onBack)
        assertTrue(currentBack())
        assertFalse(currentBack())
        assertEquals(listOf("current"), navigated)
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    @Test
    fun distinctEqualOwnersNeedSeparateRouteKeysAndCannotShareAVisit() {
        val fixture = BotSessionsFixture()
        val sidecar = requireNotNull(fixture.sidecar)
        val formerReader = FakeBotSessionsOwner(sidecar)
        val replacementReader = FakeBotSessionsOwner(sidecar)
        val formerOwner = EqualOwner(formerReader)
        val replacementOwner = EqualOwner(replacementReader)
        assertEquals(formerOwner, replacementOwner)
        assertNotSame(formerOwner, replacementOwner)

        val key = BotSessionsOwnerKey(formerOwner)
        assertEquals(key, BotSessionsOwnerKey(formerOwner))
        assertEquals(key.hashCode(), BotSessionsOwnerKey(formerOwner).hashCode())
        assertNotEquals(key, BotSessionsOwnerKey(replacementOwner))

        var formerBacks = 0
        fixture.enter(formerOwner)
        val formerVisit = fixture.visit
        val former = fixture.presentation { formerBacks += 1 }
        former.onEdit(TextFieldValue("former owner query"))

        // Composition may see the new argument before the lifecycle effect replaces the visit.
        val masked = fixture.model.presentation(replacementOwner, formerVisit)
        assertNull(masked.inputIdentity)
        assertNull(masked.onBack)
        assertTrue(masked.ui.query.text.isEmpty())
        masked.onSearch()
        assertTrue(fixture.worker.isEmpty())

        fixture.enter(replacementOwner)
        fixture.model.unbind(formerVisit)
        val current = fixture.presentation()
        assertNotSame(former.inputIdentity, current.inputIdentity)
        current.onEdit(TextFieldValue("replacement owner query"))
        former.onEdit(TextFieldValue("stale owner query"))
        former.onSearch()
        assertFalse(requireNotNull(former.onBack).invoke())
        assertEquals("replacement owner query", fixture.model.ui.query.text)
        assertEquals(0, formerBacks)
        assertTrue(fixture.worker.isEmpty())

        current.onSearch()
        fixture.finish()
        assertTrue(formerReader.reads.isEmpty())
        assertEquals(
            buildJsonObject { put("query", "replacement owner query") },
            SidecarJson.parseToJsonElement(replacementReader.reads.single()),
        )
    }

    @Test
    fun theCurrentClosedHostCanGoBackBeforeOrAfterItsObserverUpdates() {
        for (observeFirst in listOf(false, true)) {
            val fixture = BotSessionsFixture()
            var exits = 0
            val former = fixture.presentation { exits += 10 }
            fixture.host = SidecarHostState.Locked
            val closed = fixture.presentation { exits += 1 }
            assertEquals(BotSessionsStatus.Host(SidecarHostState.Locked), closed.ui.status)
            if (observeFirst) fixture.model.synchronize()

            // Another closed reason does not replace the visit or bring a reader back.
            fixture.host = SidecarHostState.Revoked
            val back = requireNotNull(closed.onBack)
            assertTrue(back())
            assertFalse(back())
            assertFalse(requireNotNull(former.onBack).invoke())
            assertEquals(1, exits)
        }
    }

    @Test
    fun formerClosedBackAndLifecycleCleanupCannotDismissANewerClosedVisit() {
        val fixture = BotSessionsFixture()
        var exits = 0
        fixture.host = SidecarHostState.Locked
        fixture.model.synchronize()
        val earlierPhase = fixture.presentation { exits += 10 }

        fixture.host = SidecarHostState.Online
        fixture.model.synchronize()
        fixture.host = SidecarHostState.Locked
        fixture.model.synchronize()
        assertFalse(requireNotNull(earlierPhase.onBack).invoke())

        val formerVisit = fixture.visit
        val former = fixture.presentation { exits += 10 }
        fixture.enter()
        fixture.model.unbind(formerVisit)
        assertFalse(requireNotNull(former.onBack).invoke())

        val current = fixture.presentation { exits += 1 }
        assertTrue(requireNotNull(current.onBack).invoke())
        assertEquals(1, exits)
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
        val former = fixture.presentation()
        val replacement = FakeBotSessionsOwner(requireNotNull(fixture.sidecar))
        val formerVisit = fixture.visit
        fixture.enter(replacement)
        assertTrue(fixture.model.presentation(formerVisit.owner, formerVisit).ui.rows.isEmpty())
        former.onEdit(TextFieldValue("late former owner input"))
        assertTrue(fixture.model.ui.query.text.isEmpty())
        assertTrue(fixture.model.ui.rows.isEmpty())
        val current = fixture.presentation()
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

    private class EqualOwner(reader: BotSessionsOwner) : BotSessionsOwner by reader {
        override fun equals(other: Any?): Boolean = other is EqualOwner

        override fun hashCode(): Int = 0
    }
}
