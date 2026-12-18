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

class ProgramEditorTest {
    private val parent = "00000000-0000-4000-8000-000000000101"
    private val derived = "00000000-0000-4000-8000-000000000102"
    private val now = 1_797_336_000_000L
    private val expires = "2027-01-01T00:00:00Z"
    private val empty = JsonObject(emptyMap())

    private fun request(step: EditorStep, prior: ProgramEditor? = null, history: Boolean = true) = ProgramRequest(
        ProgramAction.EXPORT, parent, step = step, editor = prior,
        options = buildJsonObject { put("goal", "Report"); put("allow_history", history) },
    )

    private fun review(history: Boolean = true, requiresAck: Boolean = false): ProgramEditor {
        val body = """{"review_id":"review","program_id":"$parent","model":"model","goal":"Report",
            "allow_history":$history,"acknowledgment_required":$requiresAck,"expires":"$expires"}"""
        return ProgramEditor.read(request(EditorStep.REVIEW, history = history), body, now)
    }

    private fun preview(token: String, accepted: Boolean) = """{"proposal":"$token","program_id":"$derived",
        "parent_id":"$parent","model":"model","goal":"Report","expires":"$expires",
        "agents":[{"name":"worker","instructions":"run checks"}],
        "citations":[{"id":"allowed","agent":"worker","untrusted":true}],
        "untrusted":true,"accepted":$accepted,"discarded":false}"""

    @Test
    fun permissionToReadHistoryDoesNotAddItToTheArchive() {
        val reviewed = review()
        assertEquals("review", reviewed.next(EditorStep.PROPOSE, empty, now).exact("editor_review"))
        val proposed = ProgramEditor.read(request(EditorStep.PROPOSE, reviewed), preview("proposal", false), now)
        assertTrue(runCatching { proposed.archive(emptySet(), now) }.isFailure)
        val edit = buildJsonObject { put("worker", "recheck") }
        assertEquals(edit, proposed.next(EditorStep.EDIT, edit, now))
        val edited = ProgramEditor.read(request(EditorStep.EDIT, proposed), preview("edited", false), now)
        val result = ProgramEditor.read(request(EditorStep.ACCEPT, edited), preview("accepted", true), now)
        assertEquals(derived, result.target)
        assertEquals(false, result.archive(emptySet(), now).flag("history"))
        assertEquals(true, result.archive(setOf("allowed"), now).flag("history"))
        assertEquals("accepted", result.archive(setOf("allowed"), now).exact("proposal"))
        assertTrue(runCatching { result.archive(setOf("not-offered"), now) }.isFailure)
        assertTrue(runCatching { result.next(EditorStep.ACCEPT, empty, now) }.isFailure)
    }

    @Test
    fun missingDisclosureOrStaleRotatedAndUnapprovedRepliesCannotAdvance() {
        val reviewed = review()
        assertTrue(runCatching { review(requiresAck = true).next(EditorStep.PROPOSE, empty, now) }.isFailure)
        assertTrue(runCatching { reviewed.next(EditorStep.PROPOSE, empty, Long.MAX_VALUE) }.isFailure)
        assertTrue(runCatching { ProgramEditor.read(request(EditorStep.PROPOSE, review(false)), preview("one", false), now) }.isFailure)
        assertTrue(runCatching { ProgramEditor.read(request(EditorStep.PROPOSE, reviewed), preview("review", false), now) }.isFailure)
        assertTrue(runCatching { ProgramEditor.read(request(EditorStep.PROPOSE, reviewed), preview("two", true), now) }.isFailure)
        assertTrue(runCatching {
            ProgramEditor.read(request(EditorStep.PROPOSE, reviewed), preview("three", false).replace(parent, derived), now)
        }.isFailure)
    }

    @Test
    fun acceptingAPlanRequiresTheExactAgentAndModelFromTheDisplayedProposal() {
        val proposed = preview("proposal", false).replaceFirst("{", "{\"name\":\"Reviewed program\",").replace(
            "\"instructions\"", "\"plan_model\":true,\"model\":\"personal-model\",\"instructions\"",
        )
        val editor = ProgramEditor.read(request(EditorStep.PROPOSE, review()), proposed, now)
        val approved = buildJsonObject { put("worker", "personal-model") }
        for (choices in listOf(empty, buildJsonObject { put("worker", "other") }, buildJsonObject { put("other", "personal-model") })) {
            assertTrue(runCatching { editor.next(EditorStep.ACCEPT, choices, now) }.isFailure)
        }
        assertEquals(approved, editor.next(EditorStep.ACCEPT, approved, now))
        assertTrue(runCatching { editor.next(EditorStep.DISCARD, approved, now) }.isFailure)
    }

    @Test
    fun aBinarySelectionRequiresASecondBoundReview() {
        val options = buildJsonObject { put("history", true) }
        val request = ProgramRequest(ProgramAction.EXPORT, parent, options = options)
        val body = """{"review_id":"archive","program_id":"$parent","expires":"$expires","history":true,
            "agents":[{"name":"worker"}],"counts":[{"category":"sessions","count":1}],"removed_count":0,
            "binary":[{"id":"picture","type":"image/png","size":120,"included":false}]}"""
        val sheet = ProgramReview.read(request, body, now)
        assertNull(sheet.withBinary(setOf("unknown")))
        val included = body.replace("false", "true")
        assertTrue(runCatching { ProgramReview.read(request, included, now) }.isFailure)
        val selected = requireNotNull(sheet.withBinary(setOf("picture")))
        assertEquals(JsonArray(listOf(JsonPrimitive("picture"))), selected["binary"])
        val reviewed = ProgramReview.read(ProgramRequest(ProgramAction.EXPORT, parent, options = selected), included, now)
        assertFalse(reviewed.matches(ProgramAction.SHARE, parent, now))
    }
}
