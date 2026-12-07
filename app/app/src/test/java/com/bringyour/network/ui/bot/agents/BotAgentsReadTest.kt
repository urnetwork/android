package com.bringyour.network.ui.bot.agents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotAgentsReadTest {
    @Test
    fun takesOnlyTheSdkRowsForTheMembersAgents() {
        val result = BotAgentsJson.list(
            """
            {"agents":[
                {"name":"me","person":true},
                {"name":"old","retired":"2026-12-01T10:00:00Z"},
                {"name":"builder","host":"device","harness":"ur 1.0","activity":"Reading"}
            ],"untrusted":false,"more":2,"cursor":"next"}
            """.trimIndent(),
        )
        assertEquals(listOf("builder"), result.rows.map { it.name })
        assertEquals("device", result.rows.single().host)
        assertEquals("Reading", result.rows.single().activity)
        assertNull(result.rows.single().model)
        assertTrue(result.hasMore)
    }

    @Test
    fun malformedOrAmbiguousListsNeverBecomeAnEmptySuccess() {
        for (json in listOf("{}", """{"agents":[{"name":""}]}""", """{"agents":[{"name":"a"},{"name":"a"}]}""")) {
            assertTrue(runCatching { BotAgentsJson.list(json) }.isFailure)
        }
        val empty = BotAgentsJson.list("""{"agents":[]}""")
        assertTrue(empty.rows.isEmpty())
        assertFalse(empty.hasMore)
        assertTrue(BotAgentsJson.list("""{"agents":[{"name":"me","person":true}],"cursor":"next"}""").hasMore)
    }

    @Test
    fun detailUsesTheSingleSelectedGraphNodeAndItsNewestSummary() {
        val json = """
            {"nodes":[{"name":"reviewer","host":"other"},{"name":"builder","model":"local"}],
             "agent":{"name":"builder","summaries":[{"text":"newest"},{"text":"earlier"}]}}
        """.trimIndent()
        assertEquals("""{"agent":"builder"}""", BotAgentsJson.graphRequest("builder"))
        val detail = requireNotNull(BotAgentsJson.graph(json, "builder"))
        assertEquals("builder", detail.row.name)
        assertEquals("local", detail.row.model)
        assertEquals("newest", detail.summary)
        assertNull(BotAgentsJson.graph(json, "reviewer"))
        assertNull(BotAgentsJson.graph("""{"nodes":[{"name":"builder"}],"agent":{"name":"reviewer"}}""", "builder"))
        assertNull(BotAgentsJson.graph("""{"nodes":[{"name":"builder"},{"name":"builder"}],"agent":{"name":"builder"}}""", "builder"))
    }

    @Test
    fun doesNotUseEarlierTextAsAWithheldSummary() {
        val detail = requireNotNull(BotAgentsJson.graph(
            """{"nodes":[{"name":"builder","summary":"older"}],"agent":{"name":"builder","summaries":[{"withheld":true},{"text":"old"}]}}""",
            "builder",
        ))
        assertNull(detail.summary)
    }

    @Test
    fun losingScopeOrLeavingThePageRejectsAHeldReply() {
        val gate = BotAgentsReadGate()
        val accepted = gate.advance()
        assertTrue(gate.accepts(accepted, ownerStillCurrent = true))
        assertFalse(gate.accepts(accepted, ownerStillCurrent = false))
        val afterLeavingAndReopening = gate.advance()
        assertFalse(gate.accepts(accepted, ownerStillCurrent = true))
        assertTrue(gate.accepts(afterLeavingAndReopening, ownerStillCurrent = true))
    }
}
