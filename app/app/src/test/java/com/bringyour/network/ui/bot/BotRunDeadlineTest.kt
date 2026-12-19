package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.BotDeadlineAction.Choice
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The wire uses seconds for absolute UTC instants and nanoseconds for extensions. */
class BotRunDeadlineTest {
    private val agent = "12345678-1234-1234-1234-123456789abc"
    private val run = "12345678-1234-1234-1234-123456789abd"
    private val card = """{
        "agent":"$agent","at":"2026-04-01T17:02:01Z",
        "clock":{"run":"$run","revision":8,"due":"2026-04-01T17:00:00Z","phase":"Overdue"},
        "fit":{"cuts":[{"step":"OAuth","why":"40 min behind"}],"skeleton_working":true},
        "results":[{"index":1,"stage":"tried, not kept","detail":"timeout"}],
        "hosts":[
            {"sidecar_id":"one","physical":1,"logical":1,"load":1,"total":4096,"available":512},
            {"sidecar_id":"two","physical":2,"logical":6,"load":0,"total":2048,"available":256,
             "volumes":[{"total":1024,"free":24}]}
        ]
    }"""

    @Test
    fun overdueClockAndWeightedLoadUseOnlyTheObservedHostsAndTime() {
        val value = BotDeadlineJson.decode(agent, card)
        assertEquals(BotWorkPair(agent, run), value.pair)
        assertEquals(3L, value.overdueMinutes)
        assertEquals(25, value.cpu)
        assertEquals(1000L to 1024L, value.hosts.last().volumes.single())
        assertEquals("OAuth", value.cuts.single().step)
        assertTrue(value.skeleton)
        assertEquals("timeout", value.results.single().detail)
        assertTrue(runCatching { BotDeadlineJson.decode(run, card) }.isFailure)
        assertTrue(runCatching { BotDeadlineJson.decode(agent, card.replace("4096", "128")) }.isFailure)
        assertTrue(runCatching { BotDeadlineJson.decode(agent, card.replace(run, "wrong")) }.isFailure)
    }

    @Test
    fun absoluteTimesRejectGapsRepeatsAndImpossibleDates() {
        val zone = ZoneId.of("America/Chicago")
        assertNull(botDeadlineDate("2026-03-08 02:15", zone))
        assertNull(botDeadlineDate("2026-11-01 01:30", zone))
        assertNull(botDeadlineDate("2026-02-29 11:45", zone))
        assertEquals(Instant.parse("2026-07-01T17:00:00Z"), botDeadlineDate("2026-07-01 12:00", zone))
    }

    @Test
    fun eachEditNamesTheDisplayedRevisionAndOneChoice() {
        val value = BotDeadlineJson.decode(agent, card)
        assertEquals("""{"revision":8,"extend":900000000000}""", value.action(Choice.ADD_QUARTER).json())
        assertEquals("""{"revision":8,"extend":3600000000000}""", value.action(Choice.ADD_HOUR).json())
        assertEquals("""{"revision":8,"due":"2026-04-01T17:02:01Z"}""", value.action(Choice.CHANGE, value.observed).json())
        assertEquals("""{"revision":8,"remove":true}""", value.action(Choice.REMOVE).json())
        assertEquals("""{"revision":8,"stop":true}""", value.action(Choice.STOP).json())
        assertTrue(runCatching { value.action(Choice.REVIEW).json() }.isFailure)
        assertTrue(runCatching { value.action(Choice.CHANGE).json() }.isFailure)
    }

    @Test
    fun eventsContainNoActionAndAWithheldUpdateDoesNotReadTheCard() {
        assertNull(BotEvents.decode("""{"type":"first_pass","agent":"$agent","withheld":true}"""))
        assertEquals(BotEvent.CardChanged(agent), BotEvents.decode("""{"type":"deadline","agent":"$agent","stop":true}"""))
    }

    @Test
    fun aDragUsesTheNextPendingIdAndARestoreRequiresTheExactCut() {
        fun step(id: String, later: Boolean = true, state: String = "todo") =
            BotDeadlineCard.Step(id, 2L, later, false, id, state)

        val active = BotDeadlineJson.decode(agent, card).copy(
            phase = "first pass",
            workRevision = 44,
            steps = listOf(step("main", false), step("a"), step("running", state = "doing"), step("OAuth"), step("z")),
        )
        assertEquals(listOf("a", "OAuth", "z"), active.movable.map { it.id })
        assertEquals(BotDeadlineAction.PlanMove(44, "a", "z", false), active.move("a", 1)?.move)
        assertEquals(BotDeadlineAction.PlanMove(44, "a", "", false), active.move("a", 2)?.move)
        assertEquals(BotDeadlineAction.PlanMove(44, "z", "a", false), active.move("z", 0)?.move)
        assertEquals(BotDeadlineAction.PlanMove(44, "OAuth", "", true), active.move("OAuth")?.move)
        assertNull(active.move("running", 0))
        assertNull(active.move("a"))
        assertNull(active.move("main", 0))
        assertNull(active.move("z", 2))
        assertNull(active.copy(ready = Instant.EPOCH).move("OAuth"))
        assertNull(active.copy(workRevision = 0).move("OAuth"))
    }
}
