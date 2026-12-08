package com.bringyour.network.ui.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What T1 shows of what the sdk said: the pills' words, the cards' lines and the slash commands. */
class BotRunPresentationTest {

    @Test
    fun usdIsWrittenToTheMicroDollarWithAtLeastTwoDecimals() {
        assertEquals("$12.40", botUsd(12_400_000_000))
        assertEquals("$0.00", botUsd(0))
        assertEquals("$0.04", botUsd(40_000_000))
        assertEquals("$0.0012", botUsd(1_200_000))
        assertEquals("$0.012", botUsd(12_000_000))
        // past the micro-dollar, rounded half up
        assertEquals("$0.000001", botUsd(1_200))
        assertEquals("$0.000002", botUsd(1_500))
        assertEquals("-$1.50", botUsd(-1_500_000_000))
    }

    @Test
    fun slashCommandsAreReadAndAMessageIsNot() {
        assertEquals(BotSlash.New, botSlash("/new"))
        assertEquals(BotSlash.Compact(""), botSlash("/compact"))
        assertEquals(BotSlash.Compact("the limiter test"), botSlash("  /compact   the limiter test "))
        assertEquals(BotSlash.Model("qwen3.8-27b"), botSlash("/model qwen3.8-27b"))
        assertEquals(BotSlash.Model(""), botSlash("/MODEL"))
        assertEquals(BotSlash.Unknown("/sessions"), botSlash("/sessions"))
        assertNull(botSlash("fix the flaky test"))
        assertNull(botSlash("/ not a command"))
        assertNull(botSlash("/"))
    }

    @Test
    fun theModelPillDropsTheProviderAndTheEffort() {
        val entry = BotModelEntry(
            name = "chutes-qwen3.8-27b-medium",
            names = listOf("chutes-qwen3.8-27b-low", "chutes-qwen3.8-27b-medium", "chutes-qwen3.8-27b-high"),
            alias = "chutes-qwen3.8-27b",
            provider = "chutes",
            label = "A1",
            efforts = listOf("low", "medium", "high"),
            contextWindow = 128_000,
            unavailable = "",
            disclosureLine = "",
        )
        assertEquals("qwen3.8-27b", botModelShortName("chutes-qwen3.8-27b-medium", entry))
        assertEquals("qwen3.8-27b", botModelShortName("chutes-qwen3.8-27b-high", entry))
        assertEquals("qwen3.8-27b", botModelShortName("chutes-qwen3.8-27b", entry))
        // a model the catalog does not have shows as named
        assertEquals("other-model", botModelShortName("other-model", null))
        assertEquals(BotAssurance.TEE, botAssurance("A1"))
        assertEquals(BotAssurance.TEE, botAssurance("A2"))
        assertEquals(BotAssurance.PROVIDER, botAssurance("AP"))
        assertEquals(BotAssurance.NONE, botAssurance("none"))
        assertEquals(BotAssurance.LOCAL, botAssurance("local"))
        assertEquals(BotAssurance.UNKNOWN, botAssurance(""))
    }

    @Test
    fun theContextShareAndTheAgentCount() {
        assertEquals(62, botContextPercent(79_360, 128_000))
        assertEquals(100, botContextPercent(200_000, 128_000))
        assertNull(botContextPercent(10, 0))
        val count = botAgentCount(
            listOf(
                BotMemberAgentRow(retired = false, state = "working"),
                BotMemberAgentRow(retired = false, state = "waiting"),
                BotMemberAgentRow(retired = false, state = "offline"),
                BotMemberAgentRow(retired = true, state = "working"),
                BotMemberAgentRow(retired = false, state = "idle"),
            ),
        )
        assertEquals(BotAgentCount(active = 3, waiting = true), count)
        assertEquals(BotAgentCount(0, false), botAgentCount(listOf()))
    }

    @Test
    fun aToolCallsLineOutputAndDiff() {
        assertEquals("go test ./limiter", botToolSummary(mapOf("command" to "go test ./limiter", "timeout" to "60"), 120))
        assertEquals("limiter.go", botToolSummary(mapOf("command" to "x", "path" to "limiter.go"), 120))
        assertEquals("abc…", botToolSummary(mapOf("path" to "abcdefgh"), 4))
        assertEquals("a b", botToolSummary(mapOf("query" to "a\nb"), 120))
        assertEquals("", botToolSummary(mapOf("other" to "x"), 120))

        assertEquals(BotOutput(listOf("4", "5"), 3), botOutputTail("1\n2\n3\n4\n5\n", 2))
        assertEquals(BotOutput(listOf("one"), 0), botOutputTail("one", 2))
        assertEquals(BotOutput(listOf(), 0), botOutputTail("", 2))

        val diff = botDiff("-12 old line\n+12 new line\n+13 added", 2)
        assertEquals(1, diff.removed)
        assertEquals(2, diff.added)
        assertEquals(1, diff.omitted)
        assertEquals(listOf(BotDiffKind.REMOVED, BotDiffKind.ADDED), diff.lines.map { it.kind })
        assertEquals(BotDiff(listOf(), 0, 0, 0), botDiff("", 2))
    }

    @Test
    fun anEventsTextKeepsLinesAndLosesWhatCouldDisguiseIt() {
        assertEquals("plain\ttext\nnext", botSanitize("plain\ttext\r\nnext"))
        assertEquals("evil.exe", botSanitize("evil‮.exe"))
        assertEquals("ab", botSanitize("a\u0000\u001Bb"))
        assertEquals("abc", botKeepEnd("xxabc", 3))
        assertEquals("ab", botKeepEnd("ab", 3))
    }
}
