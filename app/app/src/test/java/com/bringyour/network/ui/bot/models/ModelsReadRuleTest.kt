package com.bringyour.network.ui.bot.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsReadRuleTest {
    @Test
    fun matchesCurrentHostRestrictionWithoutInventingOneForAnOlderHost() {
        val personal = ModelsJson.settings("""{"tee_only":true,"mcp_read_rule":"tee_only"}""")
        assertEquals(ModelsReadRule.PERSONAL, personal.readRule)
        val team = ModelsJson.settings("""{"tee_only":false,"mcp_read_rule":"floor"}""")
        assertEquals(ModelsReadRule.TEAM, team.readRule)
        val both = ModelsJson.settings("""{"tee_only":true,"mcp_read_rule":"floor"}""")
        assertEquals(ModelsReadRule.TEAM, both.readRule)
        val old = ModelsJson.settings("""{"tee_only":true}""")
        assertTrue(old.teeOnly)
        assertNull(old.readRule)
    }

    @Test
    fun rejectsContradictoryOrUnknownRules() {
        listOf(
            """{"tee_only":false,"mcp_read_rule":"tee_only"}""",
            """{"unreadable":true,"mcp_read_rule":"floor"}""",
            """{"tee_only":true,"mcp_read_rule":"on"}""",
        ).forEach { input ->
            assertTrue(runCatching { ModelsJson.settings(input) }.isFailure)
        }
    }
}
