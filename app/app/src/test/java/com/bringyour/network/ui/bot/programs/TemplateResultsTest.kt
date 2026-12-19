package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shared sealed answers for the T52 and T53 presenter and screen cases. */
internal open class TemplateResultsExamples {
    val program = "66cf0efa-c74c-4f66-94c4-056e0f2f38d2"
    val entry = "c69aee64-e371-449d-ad28-7def0848ab0d"
    val finding = "5112fb17-2132-41a4-beae-50f91619636d"
    val checks = """
        {"program_id":"$program","entry_id":"$entry","rows":[
        {"language":"Go","tool":"lint","state":"paused","fixed":1,"left":0,"can_resume":true,
        "health":{"rule":"Go/lint","reported":20,"acted_on":7,"not_useful":3,"measured":true,"paused":true,"holds":false},
        "findings":[{"id":"$finding","rule":"nest","place":"private.go","message":"private warning","fix":"return",
        "not_useful":false,"can_mark":true}]}],
        "fast":{"p90_millis":500,"budget_millis":500,"within_budget":true,
        "slowest":[{"test":"TestOne","millis":400}]},
        "open":{"pull":"#7","ci":"green"},"changes":{"pull":"#6","ci":"pending"}}
    """.trimIndent()

    inner class Reader : TemplateGateway {
        val changes = mutableListOf<String>()
        var valid = true
        var failure = false
        var response = checks
        override fun templates() = error("unexpected gallery")
        override fun preview(request: String) = error("unexpected preview")
        override fun install(request: String) = error("unexpected install")
        override fun installedVersion(upgrade: TemplateUpgrade) = error("unexpected update")
        override fun checks(id: String): String {
            assertEquals(program, id)
            return response
        }

        override fun report(id: String) = report
        override fun mark(request: String) {
            changes.add(request)
            if (failure) error("response lost")
        }

        override fun resume(request: String) {
            changes.add(request)
        }

        fun open() = TemplateSession(this) { valid }
    }

    val scores = """{"pass":0.5,"pass_all":0.3,"nano_usd_per_pass":12}"""
    private fun arm(text: String) = """
        {"text":"$text","pass_all":0.3,"metrics":{"success":0.5,"nano_usd_per_pass":12,"minutes_per_pass":1.5}}
    """.trimIndent()

    val report = """
        {"program_id":"$program","entry_id":"$entry","report":{
        "preview":{"path":"rules.md","rule_sha256":"${"a".repeat(64)}","model":"model","cli_version":"1.0",
        "tasks":2,"arms":3,"runs":3,"total_runs":18,"margin":0.05,"minimum_points":198},
        "tasks":["task A","task B"],"arms":[${arm("")},${arm("rule")},${arm("alternative")}],
        "gain":0,"low":-1,"high":1,"wording_spread":0,"verdict":"no detectable difference"},
        "drafts":[{"model":"draft model","change":{"path":"rules.md","action":"update","before":"rule","after":"draft"},
        "before":$scores,"after":$scores,"report":{
        "preview":{"draftedFrom":["task A"],"measuredOn":["task B"],"margin":0.05,"minimumPoints":281},
        "scope":"how the agents work","gain":0,"low":-1,"high":1,"wordingSpread":0,
        "verdict":"no detectable difference"}}]}
    """.trimIndent()
}

internal class TemplateResultsTest : TemplateResultsExamples() {
    @Test
    fun aSealedPauseDoesNotImplyACompletedRun() {
        val summary = """
            {"program_id":"$program","entry_id":"$entry","rows":[
            {"language":"Go","tool":"lint","state":"paused","fixed":0,"left":0,"can_resume":false,
            "health":{"rule":"Go/lint","reported":20,"acted_on":7,"not_useful":3,"measured":true,"paused":true,"holds":false}}]}
        """.trimIndent()
        val view = TemplateResults.read(program, summary)
        val row = view.rows.single()
        assertTrue(row.health.paused)
        assertFalse(row.canResume)
        assertFalse(row.hasRunCounts)
        assertEquals("15% · 3/20", row.health.rates(Locale.US)!!.notUseful)
        assertTrue(runCatching { view.change(row, null) }.isFailure)
        assertTrue(TemplateResults.read(program, checks).rows.single().hasRunCounts)
    }

    @Test
    fun percentagesWaitForTheFirstMeasuredWindow() {
        val early = TemplateHistory("Go/lint", 19, 7, 2, measured = false, paused = false, holds = false)
        assertNull(early.rates(Locale.US))
        val measured = TemplateResults.read(program, checks).rows.single().health
        val rates = checkNotNull(measured.rates(Locale.US))
        assertEquals("35% · 7/20", rates.actedOn)
        assertEquals("15% · 3/20", rates.notUseful)
        val later = TemplateHistory("Go/lint", 50, 8, 2, measured = true, paused = false, holds = false)
        assertEquals("4% · 2/50", later.rates(Locale.US)!!.notUseful)
    }

    @Test
    fun oneTapSendsOnlyTheRowIdentityAndReopensTheChecks() {
        val reader = Reader()
        val session = reader.open()
        val view = session.checks(program)
        val row = view.rows.single()
        assertEquals(7, row.health.actedOn)
        assertEquals(1, row.fixed)
        assertEquals("#7", view.open!!.pull)
        assertEquals("pending", view.changes!!.ci)
        assertTrue(view.fast!!.withinBudget)
        assertFalse(row.findings.single().toString().contains("private"))
        val next = session.change(view, row, row.findings.single())
        val mark = SidecarJson.decodeFromString<JsonObject>(reader.changes.single())
        assertEquals(setOf("program_id", "entry_id", "rule", "finding_id"), mark.keys)
        assertEquals(program, mark.getValue("program_id").jsonPrimitive.content)
        assertEquals(entry, mark.getValue("entry_id").jsonPrimitive.content)
        assertEquals("Go/lint", mark.getValue("rule").jsonPrimitive.content)
        assertEquals(finding, mark.getValue("finding_id").jsonPrimitive.content)
        session.change(next, next.rows.single(), null)
        val resume = SidecarJson.decodeFromString<JsonObject>(reader.changes.last())
        assertEquals(mark - "finding_id", resume)
        assertEquals(2, reader.changes.size)
    }

    @Test
    fun staleRowsDisabledActionsAndClosedHostsNeverWrite() {
        val reader = Reader()
        val session = reader.open()
        val stale = session.checks(program)
        val latest = session.checks(program)
        assertTrue(runCatching { session.change(latest, stale.rows.single(), null) }.isFailure)
        assertTrue(runCatching { session.change(stale, stale.rows.single(), null) }.isFailure)
        reader.response = checks.replace("\"can_mark\":true", "\"can_mark\":false")
            .replace("\"can_resume\":true", "\"can_resume\":false")
        val disabled = session.checks(program)
        val row = disabled.rows.single()
        assertTrue(runCatching { session.change(disabled, row, row.findings.single()) }.isFailure)
        val denied = session.checks(program)
        assertTrue(runCatching { session.change(denied, denied.rows.single(), null) }.isFailure)
        reader.response = checks
        val active = session.checks(program)
        reader.valid = false
        assertTrue(runCatching { session.change(active, active.rows.single(), null) }.isFailure)
        session.close()
        reader.valid = true
        assertTrue(runCatching { session.checks(program) }.isFailure)
        assertTrue(reader.changes.isEmpty())
    }

    @Test
    fun anUncertainWriteIsNeverRetried() {
        val reader = Reader()
        reader.failure = true
        val session = reader.open()
        val view = session.checks(program)
        val row = view.rows.single()
        repeat(2) {
            assertTrue(runCatching { session.change(view, row, row.findings.single()) }.isFailure)
        }
        assertEquals(1, reader.changes.size)
    }

    @Test
    fun rejectConflictingCountsIdentitiesAndDirectionOverrides() {
        for (other in listOf(
            checks.replace(program, entry),
            checks.replace(entry, "garbage"),
            checks.replace("Go/lint", "Go/other"),
            checks.replace("\"left\":0", "\"left\":1"),
            checks.replace("\"reported\":20", "\"reported\":51"),
            checks.replace("\"not_useful\":false", "\"not_useful\":true"),
            checks.replace("private.go", "private\u202ego"),
            checks.replace("private warning", "private\u202ewarning"),
        )) {
            assertTrue(runCatching { TemplateResults.read(program, other) }.isFailure)
        }
    }

    @Test
    fun retainThePlannedEffectAndTheDraftPartition() {
        val view = Reader().open().report(program)
        assertEquals(198, view.report.preview.minimumPoints)
        assertEquals("no detectable difference", view.report.verdict)
        assertEquals(3, view.report.arms.size)
        val draft = view.drafts.single()
        assertEquals(listOf("task A"), draft.report.preview.draftedFrom)
        assertEquals(listOf("task B"), draft.report.preview.measuredOn)
        assertEquals(281, draft.report.preview.minimumPoints)
        assertEquals("rule", draft.change.before)
        assertNull(draft.pull)
        assertFalse(view.toString().contains("rules.md"))
        for (other in listOf(
            report.replace(program, entry),
            report.replace("\"total_runs\":18", "\"total_runs\":21"),
            report.replace("\"measuredOn\":[\"task B\"]", "\"measuredOn\":[\"task A\"]"),
            report.replace("\"before\":\"rule\"", "\"before\":\"different\""),
            report.replace("\"after\":\"draft\"", "\"after\":\"\u202edraft\""),
            report.replace("\"before\":$scores", "\"pull\":{\"pull\":\"#1\",\"ci\":\"green\"},\"before\":$scores"),
        )) {
            assertTrue(runCatching { TemplateReport.read(program, other) }.isFailure)
        }
    }

    @Test
    fun abandonDelayedChecksAndIgnoreRepeatedActionsAcrossPages() {
        val reader = Reader()
        val queue = mutableListOf<() -> Unit>()
        val owner = object : TemplateController {
            override fun openTemplateSession() = reader.open()
            override fun onTemplateWorker(block: () -> Unit) {
                queue.add(block)
            }
        }
        val pages = TemplatePageModel { it() }
        pages.bind(owner)
        pages.checks(program)
        queue.removeAt(0).invoke()
        val page = pages.page as TemplatePage.Checks
        val row = page.result.rows.single()
        pages.resume(page, row)
        pages.mark(page, row, row.findings.single())
        assertEquals(1, queue.size)
        pages.bind(null)
        queue.removeAt(0).invoke()
        assertNull(pages.page)
        assertTrue(reader.changes.isEmpty())
        pages.bind(owner)
        pages.report(program)
        queue.removeAt(0).invoke()
        assertTrue(pages.page is TemplatePage.Report)
        pages.close()
    }
}
