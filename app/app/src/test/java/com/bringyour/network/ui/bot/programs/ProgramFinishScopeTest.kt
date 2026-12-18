package com.bringyour.network.ui.bot.programs

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramFinishScopeTest {
    private fun row(branch: String = "work", practice: String = "merge") = buildJsonObject {
        put("repository", "app")
        put("branch", branch)
        put("target", "main")
        put("remote", "origin")
        put("destination", "git.example/app")
        put("practice", practice)
    }

    private fun scope(vararg rows: JsonObject) = buildJsonObject { put("finish_threads", JsonArray(rows.toList())) }

    @Test
    fun omissionIsPreservedAndNeitherEndpointCanWidenOrDropAChoice() {
        val none = JsonObject(emptyMap())
        val both = scope(row("task-a"), row("task-b", "pull_request"))
        assertTrue(matchesStandingScope(none, null))
        assertTrue(matchesStandingScope(both, both))
        assertFalse(matchesStandingScope(both, null))
        assertFalse(matchesStandingScope(none, both))
        assertFalse(matchesStandingScope(scope(row("task-a")), both))
        assertFalse(matchesStandingScope(scope(), scope()))
        val unknown = buildJsonObject { put("unknown", JsonArray(emptyList())) }
        assertFalse(matchesStandingScope(unknown, null))
        assertFalse(matchesStandingScope(none, unknown))
    }

    @Test
    fun unrecognizedFieldsAndConflictingSourceBranchesStopBeforeReview() {
        val first = row("task-a")
        val second = row("task-b", "pull_request")
        assertEquals(listOf(first, second), orderedFinishes(listOf(second, first)))
        assertNull(orderedFinishes(listOf(first, row("task-a", "pull_request"))))
        val reversed = scope(second, first)
        assertFalse(matchesStandingScope(reversed, reversed))
        for (entry in listOf(
            row("work/*"), row("main"), row(practice = "force"), JsonObject(first - "remote"),
            JsonObject(first + ("extra" to JsonPrimitive("unknown"))),
            JsonObject(first + ("destination" to JsonPrimitive("https://token@git.example/app"))),
        )) {
            assertNull(orderedFinishes(listOf(entry)))
            assertFalse(matchesStandingScope(scope(entry), scope(entry)))
        }
    }
}
