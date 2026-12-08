package com.bringyour.network.ui.bot.sessions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotSessionsJsonTest {
    @Test
    fun equalTimeAndEqualAgentLabelKeepTheSdkOrderAndDistinctRunKeys() {
        val first = sessionFixtureId(1)
        val second = sessionFixtureId(2)
        val third = sessionFixtureId(3)
        val predecessor = sessionFixtureId(4)
        val agent = sessionFixtureId(5)
        val json = """
            {
                "runs": [
                    {"run":"$second","agent":"$agent","agent_label":"Synthetic agent","last_millis":8,"open":true},
                    {"run":"$first","agent":"$agent","agent_label":"Synthetic agent","last_millis":8,"continues":"$predecessor"},
                    {"run":"$third","last_millis":7,"device":"${sessionFixtureId(6)}","title":"discard this"}
                ],
                "tree":[{"text":"synthetic private body"}]
            }
        """.trimIndent()
        val answer = decodeBotSessions(BotSessionsReply.Json(json)) as BotSessionsResult.Matches
        assertEquals(BotSessionsCoverage.Complete, answer.coverage)
        assertEquals(listOf(second, first, third), answer.rows.map { it.runId })
        assertEquals(listOf("Synthetic agent", "Synthetic agent", null), answer.rows.map { it.agentLabel })
        assertNull(answer.rows.last().agentId)
        val selection = BotSessionsSelection(agent, first)
        assertFalse(answer.rows[0].isSelected(selection))
        assertTrue(answer.rows[1].isSelected(selection))
        assertFalse(answer.rows[1].isSelected(selection.copy(agentId = sessionFixtureId(7))))
        assertFalse(answer.rows[1].isSelected(null))
        assertFalse(answer.toString().contains(first))
        assertFalse(answer.toString().contains("Synthetic agent"))
    }

    @Test
    fun invalidRootAndUnusableRunKeysAreErrors() {
        val id = sessionFixtureId(1)
        for (json in listOf(
            "",
            "null",
            "{}",
            """{"runs":null}""",
            """{"runs":"invalid"}""",
            """{"runs":[{"run":"$id","last_millis":0},{"run":"$id","last_millis":0}]}""",
            """{"runs":[{"run":"not a uuid","last_millis":0}]}""",
            """{"runs":[{"run":"$id","last_millis":-1}]}""",
        )) {
            assertEquals(BotSessionsResult.Failed, decodeBotSessions(BotSessionsReply.Json(json)))
        }
    }

    @Test
    fun anUnfinishedSearchWithRowsKeepsThemAndAnAgentIdMayHaveNoLabel() {
        val id = sessionFixtureId(1)
        val agent = sessionFixtureId(2)
        val json = """{"runs":[{"run":"$id","agent":"$agent","last_millis":0}],"incomplete":{"history_unavailable":true}}"""
        val answer = decodeBotSessions(BotSessionsReply.Json(json)) as BotSessionsResult.Matches
        assertEquals(BotSessionsCoverage.Partial, answer.coverage)
        assertEquals(agent, answer.rows.single().agentId)
        assertNull(answer.rows.single().agentLabel)
    }
}
