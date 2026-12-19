package com.bringyour.network.ui.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Harness's events as T1 reads and folds them. The event lines are the
 * sidecar repo's fixtures (testdata/harness/pi-1.5.0/events.jsonl and
 * testdata/harness/events/sidecar.jsonl), with the agent and seq members the
 * sdk adds, and a run scripted from them.
 */
class BotTerminalTest {

    @Test
    fun resultKeepsProblemsAndOnlyLongMeasuredWaits() {
        val terminal = fold(
            """{"type":"agent_end","leftOpen":[{"kind":"problem","title":"Try again"}],"longWaits":[
                {"on":"brief","duration_ms":119999},
                {"on":"approval","call":"push","duration_ms":240000},
                {"on":"provider","duration_ms":120000},
                {"on":"","duration_ms":360000}
            ]}""",
        )
        assertEquals(
            listOf(
                BotTerminalEntry.Line(0, BotLineKind.PROBLEM, "Try again"),
                BotTerminalEntry.Line(1, BotLineKind.WAITED, "approval · push", 240000),
                BotTerminalEntry.Line(2, BotLineKind.WAITED, "provider", 120000),
            ),
            terminal.entries,
        )
    }

    @Test
    fun theRunKeepsProblemTitlesAndTheUntrustedMarker() {
        val terminal = fold(
            """{"type":"agent_end","leftOpen":[{"kind":"question","title":"Pick one"},{"kind":"problem","title":"Go missing","untrusted":true},{"kind":"problem","title":"Broken test"}]}""",
            """{"type":"agent_settled"}""",
        )
        assertEquals(
            listOf(
                BotTerminalEntry.Line(0, BotLineKind.UNTRUSTED_PROBLEM, "Go missing"),
                BotTerminalEntry.Line(1, BotLineKind.PROBLEM, "Broken test"),
            ),
            terminal.entries,
        )
    }

    @Test
    fun commandsShowTheAdmittedHandlerAndKeepTheirLineOffTheCard() {
        val event = BotEvents.decode(
            """{"type":"tool_execution_start","toolCallId":"c","toolName":"ur","commandTool":"evs_write","args":{"command":"ur evs write file","stdin":"content"}}""",
        ) as BotEvent.ToolStart
        assertEquals("evs_write", event.toolName)
        assertTrue(event.args.isEmpty())
        val refused = BotEvents.decode(
            """{"type":"tool_execution_start","toolName":"ur","args":{"command":"unknown"}}""",
        ) as BotEvent.ToolStart
        assertEquals("ur", refused.toolName)
        assertTrue(refused.args.isEmpty())
        val typed = BotEvents.decode(
            """{"type":"tool_execution_start","toolName":"read","commandTool":"other","args":{"path":"file"}}""",
        ) as BotEvent.ToolStart
        assertEquals("read", typed.toolName)
        assertEquals(mapOf("path" to "file"), typed.args)
    }

    private val settings = BotRunSettings.default().copy(terminalEntryMaxCount = 40, toolOutputMaxLineCount = 3)

    private fun fold(vararg lines: String, from: BotTerminal = BotTerminal()): BotTerminal =
        lines.fold(from) { terminal, line ->
            val event = BotEvents.decode(line)
            if (event == null) terminal else terminal.apply(event, settings)
        }

    @Test
    fun aRepeatedStartShowsOneModelAdvisoryAndNoUserMessage() {
        val start = """{"type":"agent_start","agent":"writer","pick_warning":"Not recommended for hard bugs"}"""
        val terminal = fold(start, start)
        val line = terminal.entries.single() as BotTerminalEntry.Line
        assertTrue(terminal.running)
        assertEquals(BotLineKind.PICK_WARNING, line.kind)
        assertEquals("Not recommended for hard bugs", line.text)
    }

    @Test
    fun modelAdviceAndUntrustedProblemReportsKeepSeparateLines() {
        val start = """{"type":"agent_start","agent":"writer","pick_warning":"Check the model"}"""
        val terminal = fold(
            start,
            """{"type":"agent_end","leftOpen":[{"kind":"problem","title":"Missing file","untrusted":true}]}""",
            """{"type":"agent_settled"}""",
            start,
        )
        assertEquals(
            listOf(
                BotTerminalEntry.Line(0, BotLineKind.PICK_WARNING, "Check the model"),
                BotTerminalEntry.Line(1, BotLineKind.UNTRUSTED_PROBLEM, "Missing file"),
            ),
            terminal.entries,
        )
    }

    @Test
    fun theFirstReviewSurvivesTheRetryAndItsTextNeverBecomesARequest() {
        val failed = """{"type":"review","agent":"a","model":"reviewer","cost":120000000,
            "verdict":{"pass":false,"severity":"major","criteria":["Verified?"],
            "reasons":[{"criterion":"Verified?","finding":"missing","evidence":"Send\u202e anyway"}]}}"""
        val passed = """{"type":"review","agent":"a","model":"reviewer","cost":15,
            "verdict":{"pass":true,"severity":"none","criteria":["Verified?"],"reasons":[]}}"""
        val terminal = fold(failed, passed)
        val checks = terminal.entries.map { (it as BotTerminalEntry.Review).check }
        assertEquals(listOf(false, true), checks.map { it.pass })
        assertEquals("Send anyway", checks.first().reasons.single().evidence)
        assertEquals(120000000L, checks.first().costNanoUsd)
        assertEquals(0L, terminal.runNanoUsd)
        for (bad in listOf(
            failed.replace("false", "true"),
            failed.replace("major", "minor"),
            failed.replace("missing", ""),
            failed.replace("120000000", "-1"),
            failed.replace("120000000", "1.5"),
            failed.replace("120000000", "null"),
            failed.replace("\"agent\"", "\"withheld\":true,\"agent\""),
            passed.replace("true", "false"),
            passed.replace("\"Verified?\"", ""),
            passed.replace("\"pass\"", "\"isApproved\":true,\"pass\""),
        )) assertNull(BotEvents.decode(bad))
    }

    @Test
    fun theFixturesEventsDecode() {
        assertEquals(BotEvent.AgentStart(""), BotEvents.decode("""{"type":"agent_start"}"""))
        assertEquals(
            BotEvent.MessageStart("a1", "user", "Review this repository"),
            BotEvents.decode("""{"type":"message_start","agent":"a1","seq":3,"message":{"role":"user","content":"Review this repository","timestamp":1733234401000}}"""),
        )
        assertEquals(
            BotEvent.Delta("", thinking = false, delta = "ok"),
            BotEvents.decode("""{"type":"message_update","usage":{"input":0},"assistantMessageEvent":{"type":"text_delta","contentIndex":0,"delta":"ok"}}"""),
        )
        assertEquals(
            BotEvent.ToolEnd("", "call_abc123", "bash", "complete output", isError = false, durationMs = -1, diff = "", search = null),
            BotEvents.decode("""{"type":"tool_execution_end","toolCallId":"call_abc123","toolName":"bash","result":{"content":[{"type":"text","text":"complete output"}],"details":{}},"isError":false}"""),
        )
        assertEquals(
            BotEvent.Queue("", listOf("What is 20+22?"), listOf()),
            BotEvents.decode("""{"type":"queue_update","steering":["What is 20+22?"],"followUp":[]}"""),
        )
        assertEquals(
            BotEvent.CompactionEnd("", 150_000, 32_000, aborted = false, errorMessage = ""),
            BotEvents.decode("""{"type":"compaction_end","reason":"threshold","result":{"summary":"Summary of conversation...","firstKeptEntryId":"abc123","tokensBefore":150000,"estimatedTokensAfter":32000},"aborted":false,"willRetry":false}"""),
        )
        assertEquals(
            BotEvent.RetryStart("", 1, 3),
            BotEvents.decode("""{"type":"auto_retry_start","attempt":1,"maxAttempts":3,"delayMs":2000,"errorMessage":"529 overloaded"}"""),
        )
        assertEquals(
            BotEvent.ApprovalPending("", "019a0000-0000-7000-8000-000000000001", "tainted_send", "request: tainted_send", tainted = true),
            BotEvents.decode("""{"type":"approval_pending","approvalId":"019a0000-0000-7000-8000-000000000001","kind":"tainted_send","text":"request: tainted_send","evidence":["device","presence"],"tainted":true}"""),
        )
        assertEquals(
            BotEvent.ApprovalResolved("", "019a0000-0000-7000-8000-000000000001", "approved", automatic = false),
            BotEvents.decode("""{"type":"approval_resolved","approvalId":"019a0000-0000-7000-8000-000000000001","state":"approved","channels":["device"]}"""),
        )
        assertEquals(BotEvent.Attestation("", "prov-model-high", "A1"), BotEvents.decode("""{"type":"attestation","model":"prov-model-high","label":"A1","result":{}}"""))
        assertEquals(
            BotEvent.Usage("", "prov-model-high", 1200, 3400),
            BotEvents.decode("""{"type":"usage","model":"prov-model-high","inputTokens":10,"outputTokens":5,"cachedTokens":0,"reasoningTokens":0,"chargeNanoUsd":1200,"runNanoUsd":3400}"""),
        )
        assertEquals(
            BotEvent.Spawned("", "019a0000-0000-7000-8000-000000000002", "reviewer"),
            BotEvents.decode("""{"type":"agent_spawned","child":"019a0000-0000-7000-8000-000000000002","name":"reviewer","model":"local-gemma-4-e2b-off","where":"local","run":"019a0000-0000-7000-8000-000000000003"}"""),
        )
        assertEquals(
            BotEvent.UiRequest("", BotUiRequest("ui-1", "select", "The model failed", "", listOf("retry", "local"), "", "", 0)),
            BotEvents.decode("""{"type":"ui_request","id":"ui-1","method":"select","title":"The model failed","options":["retry","local"]}"""),
        )
        assertEquals(BotEvent.UiResponse("", "ui-1"), BotEvents.decode("""{"type":"ui_response","id":"ui-1","value":"retry"}"""))
        // what this build does not show, and what it cannot read
        assertNull(BotEvents.decode("""{"type":"turn_start"}"""))
        assertNull(BotEvents.decode("""{"type":"attach_status","state":"attached","harness":"ur","mode":"manage"}"""))
        assertNull(BotEvents.decode("not json"))
        assertNull(BotEvents.decode("""{"type":"approval_pending","kind":"x"}"""))
    }

    @Test
    fun aRunFoldsIntoThePromptTheAnswerAndItsStatusLine() {
        val terminal = fold(
            """{"type":"agent_start","agent":"a1"}""",
            """{"type":"message_start","agent":"a1","message":{"role":"user","content":"Fix the flaky limiter test"}}""",
            """{"type":"message_start","agent":"a1","message":{"role":"assistant","content":[]}}""",
            """{"type":"message_update","agent":"a1","assistantMessageEvent":{"type":"thinking_delta","delta":"Look at "}}""",
            """{"type":"message_update","agent":"a1","assistantMessageEvent":{"type":"text_delta","delta":"I'll run "}}""",
            """{"type":"attestation","agent":"a1","model":"chutes-qwen3.8-27b-medium","label":"AP"}""",
            """{"type":"usage","agent":"a1","model":"chutes-qwen3.8-27b-medium","chargeNanoUsd":1200000,"runNanoUsd":40000000}""",
            // a dropped delta: message_end's content is what stays
            """{"type":"message_end","agent":"a1","message":{"role":"assistant","model":"chutes-qwen3.8-27b-medium","content":[{"type":"thinking","thinking":"Look at the test"},{"type":"text","text":"I'll run the test first."}]}}""",
        )
        assertTrue(terminal.running)
        val entries = terminal.entries
        assertEquals(BotTerminalEntry.Prompt(0, "Fix the flaky limiter test"), entries[0])
        assertEquals(BotTerminalEntry.Assistant(1, "I'll run the test first.", "Look at the test", writing = false), entries[1])
        assertEquals(BotTerminalEntry.Status(2, "chutes-qwen3.8-27b-medium", "AP", 1_200_000, 40_000_000), entries[2])
        assertEquals(3, entries.size)
        assertEquals(40_000_000L, terminal.runNanoUsd)
    }

    @Test
    fun aUsageAfterTheAnswerLandsOnItsStatusLine() {
        val terminal = fold(
            """{"type":"message_end","agent":"a1","message":{"role":"assistant","model":"m","content":[{"type":"text","text":"done"}]}}""",
            """{"type":"usage","agent":"a1","model":"m","chargeNanoUsd":500,"runNanoUsd":900}""",
            """{"type":"attestation","agent":"a1","model":"m","label":"local"}""",
        )
        assertEquals(BotTerminalEntry.Status(1, "m", "local", 500, 900), terminal.entries.last())
    }

    @Test
    fun toolCallsAreCardsWithTheirOutputTailAndAnEditsDiff() {
        val terminal = fold(
            """{"type":"tool_execution_start","agent":"a1","toolCallId":"c1","toolName":"bash","args":{"command":"go test ./limiter","timeout":60}}""",
            """{"type":"tool_execution_update","agent":"a1","toolCallId":"c1","partialResult":{"content":[{"type":"text","text":"=== RUN"}]}}""",
            """{"type":"tool_execution_end","agent":"a1","toolCallId":"c1","toolName":"bash","result":{"content":[{"type":"text","text":"1\n2\n3\n4\n5\nexit 1"}]},"isError":true,"durationMs":2100}""",
            """{"type":"tool_execution_start","agent":"a1","toolCallId":"c2","toolName":"edit","args":{"path":"limiter_test.go"}}""",
            """{"type":"tool_execution_end","agent":"a1","toolCallId":"c2","toolName":"edit","result":{"content":[{"type":"text","text":"Successfully replaced 1 block(s) in limiter_test.go."}],"details":{"diff":"-41 time.Sleep(10)\n+41 clock.Advance(10)","firstChangedLine":41}},"isError":false,"durationMs":12}""",
        )
        val bash = terminal.entries[0] as BotTerminalEntry.Tool
        assertEquals("go test ./limiter", bash.summary)
        assertEquals(BotToolState.FAILED, bash.state)
        assertEquals(2100L, bash.durationMs)
        // the output's last lines, and how many came before
        assertEquals(BotOutput(listOf("4", "5", "exit 1"), 3), bash.output)
        val edit = terminal.entries[1] as BotTerminalEntry.Tool
        assertEquals("limiter_test.go", edit.summary)
        assertEquals(BotToolState.DONE, edit.state)
        assertEquals(1, edit.diff.added)
        assertEquals(1, edit.diff.removed)
        assertEquals(listOf(BotDiffKind.REMOVED, BotDiffKind.ADDED), edit.diff.lines.map { it.kind })
    }

    @Test
    fun aWebSearchCarriesItsResultsAndTheDisclosureItNamesNeverItsWords() {
        val terminal = fold(
            """{"type":"tool_execution_start","agent":"a1","toolCallId":"s1","toolName":"web_search","args":{"objective":"limiter flakes"}}""",
            """{"type":"tool_execution_end","agent":"a1","toolCallId":"s1","toolName":"web_search","result":{"content":[{"type":"text","text":"2 results"}],"details":{"kind":"web_search","keep":false,"objective":"limiter flakes","queries":["go limiter flaky"],"mode":"fast","results":[{"title":"Flaky tests","url":"https://example.com/a","site":"example.com"}],"price_nano_usd":12000000,"disclosure":{"id":"search:parallel","version":3,"summary":"words from the event"}}},"isError":false}""",
        )
        val search = (terminal.entries[0] as BotTerminalEntry.Tool).search!!
        assertEquals("limiter flakes", search.objective)
        assertEquals(listOf(BotSearchResult("Flaky tests", "https://example.com/a", "example.com")), search.results)
        assertEquals(12_000_000L, search.priceNanoUsd)
        assertEquals("search:parallel", search.disclosureId)
        assertEquals(3L, search.disclosureVersion)
    }

    @Test
    fun approvalsAndDialogsWaitInlineUntilResolved() {
        var terminal = fold(
            """{"type":"approval_pending","agent":"a1","approvalId":"p1","kind":"send","text":"send mail to sam","evidence":[],"tainted":false}""",
            """{"type":"ui_request","agent":"a1","id":"u1","method":"confirm","title":"Delete the branch?"}""",
        )
        assertEquals(listOf("p1"), terminal.pendingApprovals.map { it.approvalId })
        assertEquals(listOf("u1"), terminal.openRequests.map { it.request.id })
        terminal = fold(
            """{"type":"approval_resolved","agent":"a1","approvalId":"p1","state":"approved","channels":["auto"],"auto":{},"note":"approved automatically"}""",
            """{"type":"ui_response","agent":"a1","id":"u1","confirmed":true}""",
            from = terminal,
        )
        assertTrue(terminal.pendingApprovals.isEmpty())
        assertTrue(terminal.openRequests.isEmpty())
        val approval = terminal.entries[0] as BotTerminalEntry.Approval
        assertEquals("approved", approval.state)
        assertTrue(approval.automatic)
    }

    @Test
    fun linesForCompactionRetriesHelpersAndTheEnd() {
        val terminal = fold(
            """{"type":"compaction_start","agent":"a1","reason":"manual"}""",
            """{"type":"compaction_end","agent":"a1","result":{"tokensBefore":79000,"estimatedTokensAfter":12000},"aborted":false}""",
            """{"type":"auto_retry_start","agent":"a1","attempt":2,"maxAttempts":3}""",
            """{"type":"agent_spawned","agent":"a1","child":"c","name":"reviewer"}""",
            """{"type":"agent_exited","agent":"a1","child":"c","name":"reviewer"}""",
            """{"type":"agent_settled","agent":"a1","aborted":true}""",
        )
        assertFalse(terminal.compacting)
        assertEquals(
            listOf(BotLineKind.COMPACTED, BotLineKind.RETRYING, BotLineKind.SPAWNED, BotLineKind.EXITED, BotLineKind.ABORTED),
            terminal.entries.map { (it as BotTerminalEntry.Line).kind },
        )
        val compacted = terminal.entries[0] as BotTerminalEntry.Line
        assertEquals(79_000L, compacted.first)
        assertEquals(12_000L, compacted.second)
        val failed = fold("""{"type":"agent_settled","agent":"a1","aborted":false,"errorMessage":"budget spent"}""")
        assertEquals(BotTerminalEntry.Line(0, BotLineKind.FAILED, "budget spent"), failed.entries.single())
    }

    @Test
    fun theTerminalKeepsItsNewestEntriesAndSaysSo() {
        val small = settings.copy(terminalEntryMaxCount = 3)
        var terminal = BotTerminal()
        for (i in 0 until 5) {
            terminal = terminal.apply(BotEvent.MessageStart("a1", "user", "prompt $i"), small)
        }
        assertEquals(listOf("prompt 2", "prompt 3", "prompt 4"), terminal.entries.map { (it as BotTerminalEntry.Prompt).text })
        assertEquals(2L, terminal.trimmed)
        // keys stay each entry's own
        assertEquals(listOf(2L, 3L, 4L), terminal.entries.map { it.key })
    }

    @Test
    fun anEndedSessionClosesWhatWaitedOnIt() {
        val terminal = fold(
            """{"type":"agent_start","agent":"a1"}""",
            """{"type":"tool_execution_start","agent":"a1","toolCallId":"c1","toolName":"bash","args":{"command":"sleep 100"}}""",
            """{"type":"ui_request","agent":"a1","id":"u1","method":"input","title":"Name?"}""",
        ).ended(settings)
        assertFalse(terminal.running)
        assertEquals(BotToolState.FAILED, (terminal.entries[0] as BotTerminalEntry.Tool).state)
        assertTrue(terminal.openRequests.isEmpty())
        assertEquals(BotLineKind.ENDED, (terminal.entries.last() as BotTerminalEntry.Line).kind)
    }

    @Test
    fun anEventsStringsAreSanitized() {
        val event = BotEvents.decode(
            """{"type":"message_end","agent":"a1","message":{"role":"assistant","content":[{"type":"text","text":"safe‮txt.exe"}]}}""",
        ) as BotEvent.MessageEnd
        assertEquals("safetxt.exe", event.text)
    }
}
