package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.ui.bot.BotHarnessAgent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T9's and T10's JSON as the sdk writes it (sidecar.SessionSizes from
 * Harness.Runs, sidecar.SessionContinuePlan from Harness.ContinuePlan), read
 * with no sdk loaded. The ids are made up.
 */
class BotSessionListJsonTest {

    private val runA = "6b1f0c52-4d7e-4a8b-9c3d-1e2f3a4b5c6d"
    private val runB = "7c2e1d63-5e8f-4b9c-8d4e-2f3a4b5c6d7e"
    private val runC = "8d3f2e74-6f90-4cad-9e5f-3a4b5c6d7e8f"
    private val agentA = "9e4a3f85-7a01-4dbe-8f6a-4b5c6d7e8f90"
    private val deviceA = "0f5b4a96-8b12-4ecf-9a7b-5c6d7e8f90a1"

    @Test
    fun runsKeepTheSdkOrderWithTheFieldsT9Shows() {
        val runs = BotSessionListJson.runs(
            """
            {"log":"$deviceA","runs":[
              {"run":"$runA","agent":"$agentA","agent_label":"limiter-fix","model":"gemma-4-12b","device":"$deviceA",
               "first_millis":1000,"last_millis":5000,"node_count":12,"blob_count":1,"open":true},
              {"run":"$runB","continues":"$runC","device":"$deviceA","first_millis":800,"last_millis":4000},
              {"run":"$runC","device":"$deviceA","first_millis":700,"last_millis":900}
            ],"by_agent":[],"by_device":[],"node_byte_count":0,"blob_byte_count":0,"vault_byte_count":0}
            """.trimIndent(),
        )
        assertEquals(listOf(runA, runB, runC), runs.map { it.runId })
        val first = runs[0]
        assertEquals(agentA, first.agentId)
        assertEquals("limiter-fix", first.agentLabel)
        assertEquals("gemma-4-12b", first.model)
        assertEquals(deviceA, first.device)
        assertNull(first.continues)
        assertEquals(1000L, first.firstMillis)
        assertEquals(5000L, first.lastMillis)
        assertTrue(first.open)
        // a field the sdk leaves out takes its default
        assertNull(runs[1].agentId)
        assertEquals("", runs[1].agentLabel)
        assertEquals(runC, runs[1].continues)
        assertFalse(runs[1].open)
    }

    @Test
    fun aRowWhoseIdIsNotARunsIsLeftOutAndEachRunShowsOnce() {
        val runs = BotSessionListJson.runs(
            """
            {"runs":[
              {"run":"$runA","last_millis":3},
              {"run":"","last_millis":2},
              {"run":"not-a-run","last_millis":2},
              {"run":"00000000-0000-0000-0000-000000000000","last_millis":2},
              {"run":"${runB.uppercase()}","last_millis":2},
              {"run":"$runA","last_millis":1}
            ]}
            """.trimIndent(),
        )
        assertEquals(listOf(runA), runs.map { it.runId })
        assertEquals(3L, runs.single().lastMillis)
    }

    @Test
    fun idsThatAreNotIdsAreDroppedFromARow() {
        val run = BotSessionListJson.runs(
            """{"runs":[{"run":"$runA","agent":"agent-1","device":"phone","continues":"00000000-0000-0000-0000-000000000000",
            |"first_millis":-5,"last_millis":-1}]}""".trimMargin(),
        ).single()
        assertNull(run.agentId)
        assertEquals("", run.device)
        assertNull(run.continues)
        assertEquals(0L, run.firstMillis)
        assertEquals(0L, run.lastMillis)
    }

    @Test
    fun aLabelIsAnotherDevicesWritingSoItShowsOnOneLineWithNoDirectionMarks() {
        val run = BotSessionListJson.runs(
            """{"runs":[{"run":"$runA","agent_label":"limiter\nfix‮⁦","model":"‮gemma"}]}""",
        ).single()
        assertEquals("limiter fix", run.agentLabel)
        assertEquals("gemma", run.model)
    }

    @Test
    fun anEmptyAnswerHasNoRuns() {
        assertEquals(listOf<BotSessionRun>(), BotSessionListJson.runs("{}"))
        assertEquals(listOf<BotSessionRun>(), BotSessionListJson.runs("""{"runs":[]}"""))
    }

    @Test
    fun theSpecAsksAContinueFromTheRunsTipOnTheModelChosen() {
        val plain = Json.parseToJsonElement(BotSessionListJson.spec(BotSessionSpec(runA))) as JsonObject
        assertEquals(setOf("run", "act"), plain.keys)
        assertEquals(runA, plain.getValue("run").jsonPrimitive.content)
        assertEquals("continue", plain.getValue("act").jsonPrimitive.content)

        val chosen = Json.parseToJsonElement(BotSessionListJson.spec(BotSessionSpec(runA, model = "gemma-4-12b"))) as JsonObject
        assertEquals(setOf("run", "act", "model"), chosen.keys)
        assertEquals("gemma-4-12b", chosen.getValue("model").jsonPrimitive.content)
    }

    @Test
    fun aPlanReadsWhatT10Shows() {
        val plan = BotSessionListJson.plan(
            """
            {"run":"$runA","act":"continue","node":"$runB","entry":"$runC","writer":"$deviceA","agent":"$agentA",
             "model":"gemma-4-12b","previous_model":"claude-opus","previous_model_here":false,
             "node_count":40,"flagged_count":2,"untrusted_count":1,
             "tainted":true,"private":true,"limited_use":true}
            """.trimIndent(),
        )
        assertEquals(runA, plan.runId)
        assertEquals(deviceA, plan.writer)
        assertEquals("gemma-4-12b", plan.model)
        assertEquals("claude-opus", plan.previousModel)
        assertFalse(plan.previousModelHere)
        assertTrue(plan.tainted)
        assertTrue(plan.privateMark)
        assertTrue(plan.limitedUse)
        assertFalse(plan.cut)
        assertFalse(plan.live)
        assertFalse(plan.liveUnknown)
    }

    @Test
    fun aPlanWithPartsNotHeldIsCut() {
        assertTrue(BotSessionListJson.plan("""{"run":"$runA","cut":true}""").cut)
        assertTrue(BotSessionListJson.plan("""{"run":"$runA","pruned_part_count":3}""").cut)
        assertFalse(BotSessionListJson.plan("""{"run":"$runA","pruned_part_count":0}""").cut)
    }

    @Test
    fun aLiveRunOrOneWhoseLivenessIsUnknownIsMarked() {
        val live = BotSessionListJson.plan("""{"run":"$runA","live":true,"live_state":"working"}""")
        assertTrue(live.live)
        assertFalse(live.liveUnknown)
        val unknown = BotSessionListJson.plan("""{"run":"$runA","live_unknown":"the agent's state couldn't be read"}""")
        assertFalse(unknown.live)
        assertTrue(unknown.liveUnknown)
    }

    @Test
    fun thePlansModelsShowOnOneLine() {
        val plan = BotSessionListJson.plan("""{"run":"$runA","model":"gemma\n4","previous_model":"‮opus"}""")
        assertEquals("gemma 4", plan.model)
        assertEquals("opus", plan.previousModel)
    }

    @Test
    fun theAgentRunningARunIsTheOneAgentsNames() {
        val agents = listOf(
            agent(agent = "", run = runB),
            agent(agent = agentA, run = runA),
        )
        assertEquals(agentA, BotSessionListJson.agentOf(agents, runA))
        assertNull(BotSessionListJson.agentOf(agents, runB))
        assertNull(BotSessionListJson.agentOf(agents, runC))
        assertNull(BotSessionListJson.agentOf(listOf(), runA))
    }

    @Test
    fun noSessionDataReachesALog() {
        val run = BotSessionListJson.runs("""{"runs":[{"run":"$runA","agent_label":"limiter-fix"}]}""").single()
        assertFalse(run.toString().contains(runA))
        assertFalse(run.toString().contains("limiter-fix"))
        val plan = BotSessionListJson.plan("""{"run":"$runA","model":"gemma"}""")
        assertFalse(plan.toString().contains(runA))
        assertFalse(BotSessionSpec(runA, "gemma").toString().contains(runA))
        assertFalse(BotSessionContinued(runA, agentA).toString().contains(agentA))
    }

    private fun agent(agent: String, run: String) = BotHarnessAgent(
        agent = agent,
        name = "limiter-fix",
        model = "gemma-4-12b",
        run = run,
        running = false,
        tainted = false,
        contextTokens = 0,
        contextWindow = 0,
    )
}
