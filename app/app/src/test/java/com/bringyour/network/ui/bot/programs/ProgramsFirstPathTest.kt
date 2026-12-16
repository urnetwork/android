package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * T13's first path on this app (DESIGN-UI T13, "Program progress and
 * activity"; AN-134): Programs().List({"status":true}) and Subscribe("")
 * answer the sdk's JSON, which ProgramsViewModel's adapter decodes
 * (ProgramsJson) and hands to T13's state machine, whose rows the passive
 * row status presents. The answers are the sdk's own goldens
 * (testdata/app/programs, from TestAppProgramsListGolden and
 * TestAppProgramsStatusGolden over the root's ProgramList), so the bytes are
 * the ones the sdk writes. Only the gomobile call itself is left out: a JVM
 * test cannot load the AAR's native library (ANDROID-UI.md 1.4).
 */
class ProgramsFirstPathTest {
    private val migration = "00000000-0000-4000-8000-000000000101"
    private val weekly = "00000000-0000-4000-8000-000000000102"
    private val support = "00000000-0000-4000-8000-000000000103"
    private val nightly = "00000000-0000-4000-8000-000000000104"

    // the goldens' world reads its ages at 2026-12-15T12:00:00Z
    private val goldenNow = 1_797_336_000_000L

    private fun golden(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/programs/$name.json")) { name }
            .bufferedReader().use { it.readText() }

    /** Programs() as ProgramsViewModel's adapter reads it: each answer decoded from the sdk's text. */
    private class SdkTextPrograms(private val listJson: String, val listener: ProgramsListener) : ProgramsController {
        val listens = mutableListOf<Boolean>()

        override fun list(answer: (BotRead<ProgramsList>) -> Unit) =
            answer(BotRead.Ok(ProgramsJson.list(listJson, withStatus = true)))

        override fun listen(on: Boolean) {
            listens += on
        }

        fun subscribed(statusJson: String) {
            ProgramsJson.status(statusJson)?.let(listener::onStatus)
        }

        override fun close() = Unit
    }

    private val posted = ArrayDeque<() -> Unit>()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private fun shown(): Pair<ProgramsScreenModel, SdkTextPrograms> {
        var programs: SdkTextPrograms? = null
        val model = ProgramsScreenModel(post = { posted += it }, clock = { goldenNow })
        model.setTarget(SidecarHostState.Online, "sidecar under one sign-in") { listener ->
            SdkTextPrograms(golden("list-status"), listener).also { programs = it }
        }
        model.show()
        drain()
        return model to checkNotNull(programs)
    }

    private fun ProgramsScreenModel.row(programId: String): ProgramsUiRow =
        (ui.list as ProgramsPart.Ready).sections.flatMap { it.rows }.single { it.row.programId == programId }

    @Test
    fun theListsGoldenDrawsEveryRowWithItsStatus() {
        val (model, programs) = shown()
        // the page listens for the list's changes and every program's status while it shows
        assertEquals(true, programs.listens.last())
        val ready = model.ui.list as ProgramsPart.Ready
        assertEquals(
            listOf(ProgramsSection.RUNNING, ProgramsSection.FAVORITES, ProgramsSection.RECENT, ProgramsSection.OTHER),
            ready.sections.map { it.section },
        )

        // running on this device: its entry's plan, Working, one approval waiting, no guess while it waits
        val running = presentProgramRowStatus(model.row(migration).status) as ProgramRowStatusPresentation.Summary
        val finite = running.progress as ProgramProgressPresentation.Finite
        assertEquals("Migrate the repos", finite.goal)
        assertEquals(1L, finite.finished)
        assertEquals(2L, finite.total)
        assertEquals(0.5, finite.fraction, 0.0)
        assertNull(finite.timeLeftSeconds)
        assertEquals(ProgramRunActivity.Working, running.activity)
        assertEquals(1, running.needsYou)
        assertNull(running.additionalRuns)

        // a favorite with no run seen
        assertEquals(ProgramRowStatusPresentation.NoRuns, presentProgramRowStatus(model.row(weekly).status))

        // idle on another device since five minutes, no plan reported: No goal with its count of agents running
        val idle = presentProgramRowStatus(model.row(support).status) as ProgramRowStatusPresentation.Summary
        assertEquals(ProgramProgressPresentation.NoGoal(agentsRunning = 0), idle.progress)
        assertEquals(ProgramRunActivity.Idle(activeSecondsAgo = 300), idle.activity)

        // stopped at 12 of 20, frozen there, no activity and no guess
        val stopped = presentProgramRowStatus(model.row(nightly).status) as ProgramRowStatusPresentation.Summary
        assertEquals(ProgramRunOutcome.Stopped, stopped.outcome)
        assertEquals(12L, (stopped.progress as ProgramProgressPresentation.Finite).finished)
        assertNull(stopped.activity)
    }

    @Test
    fun subscribesStatusReplacesARowsStatus() {
        val (model, programs) = shown()
        // the stopped program's newest status, as Subscribe sends it: the same object, now running again
        val again = golden("status-stopped")
            .replace("\"runs_running\": 0", "\"runs_running\": 1")
            .replace("\"busy\": \"idle\"", "\"busy\": \"working\"")
            .replace("\"ended\": \"stopped\"", "\"ended\": null")
        programs.subscribed(again)
        drain()
        val working = presentProgramRowStatus(model.row(nightly).status) as ProgramRowStatusPresentation.Summary
        assertNull(working.outcome)
        assertEquals(ProgramRunActivity.Working, working.activity)
        // Subscribe's other goldens are the rows' own objects, so the rows read as they did
        programs.subscribed(golden("status-working"))
        programs.subscribed(golden("status-no-runs"))
        drain()
        assertEquals(ProgramRowStatusPresentation.NoRuns, presentProgramRowStatus(model.row(weekly).status))
        assertEquals(ProgramRunActivity.Working, (presentProgramRowStatus(model.row(migration).status) as ProgramRowStatusPresentation.Summary).activity)
    }
}
