package com.bringyour.network.ui.bot.programs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Programs()'s JSON in the app's types, over the sdk's own goldens
 * (sdk testdata/app/programs, written by TestAppProgramsListGolden and
 * TestAppProgramsStatusGolden; copied byte for byte) and over answers the
 * decoder must refuse or leave out. The goldens' ids are the sdk test's.
 */
class ProgramsJsonTest {

    @Test
    fun theListCarriesOpenProblemsAndDefaultsOldRowsToNone() {
        fun count(extra: String): Int {
            val raw = """{"all":[{"id":"$weekly","name":"Weekly","agents_running":0,"agents_total":1$extra}]}"""
            return ProgramsJson.list(raw, withStatus = false).sections.single().rows.single().problemCount
        }
        assertEquals(2, count(""","problem_count":2"""))
        assertEquals(0, count(""))
        assertEquals(0, count(""","problem_count":-1"""))
    }
    private val migration = "00000000-0000-4000-8000-000000000101"
    private val weekly = "00000000-0000-4000-8000-000000000102"
    private val support = "00000000-0000-4000-8000-000000000103"
    private val nightly = "00000000-0000-4000-8000-000000000104"

    private fun golden(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/programs/$name.json")) { name }
            .bufferedReader().use { it.readText() }

    @Test
    fun listStatusGoldenHoldsEachProgramOnceInItsFirstSection() {
        val list = ProgramsJson.list(golden("list-status"), withStatus = true)
        assertEquals(
            listOf(ProgramsSection.RUNNING, ProgramsSection.FAVORITES, ProgramsSection.RECENT, ProgramsSection.OTHER),
            list.sections.map { it.section },
        )
        assertEquals(
            listOf(listOf("Repo migration"), listOf("Weekly report"), listOf("Support mail"), listOf("Nightly review")),
            list.sections.map { section -> section.rows.map { it.name } },
        )
        // only a source that failed makes the list partial; the schedules' not_built does not
        assertFalse(list.partial)
        val running = list.sections.first().rows.single()
        assertEquals(migration, running.programId)
        assertEquals(1, running.agentsRunning)
        assertEquals(1, running.agentsTotal)
        assertEquals(listOf(ProgramPlace(ProgramPlaceKind.THIS_DEVICE, "", 1)), running.places)
        assertEquals(0L, running.spendTodayNanoUsd)
        assertNull(running.nextRunMillis)
        assertFalse(running.schedulePaused)
        assertTrue(list.sections[1].rows.single().favorite)
        assertEquals(setOf(migration, weekly, support, nightly), list.statuses.keys)
        val status = (list.statuses.getValue(migration) as ProgramStatusRead.Known).report
        assertEquals("00000000-0000-4000-8000-000000000401", status.run)
        assertEquals(1, status.needsYou)
    }

    @Test
    fun statusGoldensKeepEveryStatedField() {
        val working = checkNotNull(ProgramsJson.status(golden("status-working")))
        assertEquals(migration, working.programId)
        assertEquals(1, working.version)
        assertTrue(working.runStated)
        assertEquals(1, working.runsRunning)
        assertEquals("working", working.busy)
        assertEquals(1_797_336_000_000L, working.lastActiveMillis)
        assertEquals(1, working.needsYou)
        val progress = checkNotNull(working.progress)
        assertEquals("steps", progress.kind)
        assertEquals("Migrate the repos", progress.goal)
        assertEquals(listOf(1L, 0L, 0L, 1L, 2L), listOf(progress.done, progress.failed, progress.skipped, progress.open, progress.total))
        assertEquals(0.5, checkNotNull(progress.fraction), 0.0)
        // the guess is null while something waits on the person
        assertNull(progress.timeLeftSeconds)
        assertNull(progress.ended)

        val noRuns = checkNotNull(ProgramsJson.status(golden("status-no-runs")))
        assertNull(noRuns.run)
        assertTrue(noRuns.runStated)
        assertNull(noRuns.lastActiveMillis)

        val stopped = checkNotNull(ProgramsJson.status(golden("status-stopped")))
        assertEquals("stopped", stopped.progress?.ended)
        assertEquals(0, stopped.runsRunning)

        val elsewhere = checkNotNull(ProgramsJson.status(golden("status-idle-elsewhere")))
        assertEquals("idle", elsewhere.busy)
        assertEquals("none", elsewhere.progress?.kind)
        assertNull(elsewhere.progress?.goal)
    }

    @Test
    fun aListWithoutStatusReadsNoStatusesAndARowWithoutOneIsUnavailable() {
        val plain = ProgramsJson.list(golden("list-status"), withStatus = false)
        assertTrue(plain.statuses.isEmpty())
        val noStatus = """{"running":[{"id":"$migration","name":"Repo migration","favorite":false,"agents_running":1,""" +
            """"agents_total":1,"places":[],"spend_today_nano_usd":null}],"unavailable":[{"source":"agents","reason":"unavailable"}]}"""
        val list = ProgramsJson.list(noStatus, withStatus = true)
        assertEquals(ProgramStatusRead.Unavailable, list.statuses[migration])
        assertTrue(list.partial)
        assertNull(list.sections.single().rows.single().spendTodayNanoUsd)
    }

    @Test
    fun aRowWithoutAValidIdNameOrCountsIsLeftOut() {
        val rows = listOf(
            """{"id":"not-an-id","name":"A","agents_running":0,"agents_total":0}""",
            """{"id":"00000000-0000-0000-0000-000000000000","name":"B","agents_running":0,"agents_total":0}""",
            """{"id":"$migration","name":"  ","agents_running":0,"agents_total":0}""",
            """{"id":"$migration","name":"C","agents_total":1}""",
            """{"id":"$migration","name":"D","agents_running":2,"agents_total":1}""",
            // an id spelled other than the sdk's canonical lowercase
            """{"id":"0F5B4A96-8B12-4ECF-9A7B-5C6D7E8F90A1","name":"E","agents_running":0,"agents_total":0}""",
        )
        val list = ProgramsJson.list("""{"all":[${rows.joinToString(",")}]}""", withStatus = false)
        assertTrue(list.sections.isEmpty())
    }

    @Test
    fun aStatusOfAnotherProgramThanItsRowIsUnavailableAndTextIsCleaned() {
        val status = golden("status-working").replace("Migrate the repos", "Migrate\\u202e the\\u0007 repos")
        val wrongRow = """{"all":[{"id":"$weekly","name":"Weekly\u0000 report","agents_running":0,"agents_total":0,"status":$status}]}"""
        val list = ProgramsJson.list(wrongRow, withStatus = true)
        assertEquals(ProgramStatusRead.Unavailable, list.statuses[weekly])
        assertEquals("Weekly report", list.sections.single().rows.single().name)
        assertEquals("Migrate the repos", ProgramsJson.status(status)?.progress?.goal)
    }

    @Test
    fun aStatusLeftOutOrMistypedReadsAsAbsentNeverZero() {
        assertNull(ProgramsJson.status("""{"v":1}"""))
        assertNull(ProgramsJson.status("""[]"""))
        val sparse = checkNotNull(ProgramsJson.status("""{"program":"$migration","runs_running":"2","needs_you":1.5,"progress":{"done":"3"}}"""))
        assertNull(sparse.version)
        assertFalse(sparse.runStated)
        assertNull(sparse.runsRunning)
        assertNull(sparse.needsYou)
        assertNull(sparse.progress?.done)
        assertNull(sparse.progress?.kind)
        val badRun = checkNotNull(ProgramsJson.status("""{"program":"$migration","run":"elsewhere"}"""))
        assertFalse(badRun.runStated)
    }
}
