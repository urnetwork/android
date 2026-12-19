package com.bringyour.network.ui.bot.amplifiers

import com.bringyour.network.ui.bot.models.ModelPickerProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramAttemptsTest {
    private val program = "00000000-0000-4000-8000-000000000101"
    private val old = "00000000-0000-4000-8000-000000000102"
    private val next = "00000000-0000-4000-8000-000000000103"
    private val pick = ModelPickerProgram(program, old, "files", "small+mentor:large")

    private fun read(
        source: ModelPickerProgram = pick,
        name: String = "Report",
        entry: String = "writer",
        single: Boolean = false,
        trusted: Boolean = false,
        favorite: Boolean = false,
    ) = requireNotNull(ProgramAttempts.forOwner(true, name, entry, source, single, trusted, favorite))

    @Test
    fun noChoiceIsInferredOnOlderHostsOrForTaggedDevices() {
        assertNull(ProgramAttempts.forOwner(true, "Report", "writer", pick, null, trusted = false, favorite = false))
        assertNull(ProgramAttempts.forOwner(false, "Report", "writer", pick, false, trusted = false, favorite = false))
        assertNull(ProgramAttempts.forOwner(true, "Report", null, pick, true, trusted = false, favorite = false))
        assertNull(ProgramAttempts.forOwner(true, "Report", "writer", null, true, trusted = false, favorite = false))
        assertNull(ProgramAttempts.forOwner(true, "Report", "writer", pick.copy(version = ""), false, trusted = false, favorite = false))
        assertNull(ProgramAttempts.forOwner(true, "Report", "writer", pick.copy(id = "small+other:large"), true, trusted = false, favorite = false))
    }

    @Test
    fun aLegacyReviewerIsNotAnAliasForTheSignedMentorPair() {
        val legacy = pick.copy(id = "small+review:large")
        assertNull(ProgramAttempts.forOwner(true, "Report", "writer", legacy, true, trusted = true, favorite = false))
        assertEquals("large", ProgramModels.read(pick.id)?.mentor)
    }

    @Test
    fun confirmationInvertsTheExactEntryOnceAndReturnsOnlyTheNewRead() {
        for (single in listOf(false, true)) {
            val shown = read(single = single)
            val after = read(pick.copy(version = next), single = !single)
            var writes = 0
            var reads = 0
            val result = shown.confirm(
                program, { true },
                read = { target ->
                    assertEquals(program, target)
                    reads++
                    if (writes == 0) read(single = single) else after
                },
                setting = { it },
            ) { id, version, newSingle, confirmed ->
                assertEquals(1, reads)
                assertEquals(program, id)
                assertEquals(old, version)
                assertEquals(!single, newSingle)
                assertTrue(confirmed)
                writes++
            }
            assertEquals(1, writes)
            assertEquals(2, reads)
            assertSame(after, result)
            assertEquals(single, result.parallel)
            assertEquals(!single, shown.parallel)
        }
    }

    @Test
    fun changedScopeOrVersionRequiresAnotherConfirmation() {
        val shown = read()
        for (stale in listOf(
            null, read(pick.copy(programId = next)), read(pick.copy(version = next)),
            read(pick.copy(task = "code")), read(pick.copy(id = "small+fallback:large")),
            read(name = "Changed"), read(entry = "another"), read(single = true), read(trusted = true), read(favorite = true),
        )) {
            var written = false
            assertTrue(runCatching {
                shown.confirm(program, { true }, { stale }, { it }) { _, _, _, _ -> written = true }
            }.isFailure)
            assertFalse(written)
        }
        var called = false
        assertTrue(runCatching {
            shown.confirm(next, { true }, { called = true; shown }, { it }) { _, _, _, _ -> called = true }
        }.isFailure)
        assertFalse(called)
    }

    @Test
    fun losingSignInAtAnyBoundaryRefusesTheActionOrItsResult() {
        for (boundary in 1..4) {
            var checks = 0
            var writes = 0
            var reads = 0
            assertTrue(runCatching {
                read().confirm(
                    program, { ++checks != boundary },
                    read = { if (++reads == 1) read() else read(pick.copy(version = next), single = true) },
                    setting = { it },
                ) { _, _, _, _ -> writes++ }
            }.isFailure)
            assertEquals(boundary, checks)
            assertEquals(if (boundary <= 2) 0 else 1, writes)
            assertEquals(if (boundary == 1) 0 else if (boundary < 4) 1 else 2, reads)
        }
    }

    @Test
    fun aLostResponseNeverReplaysTheWriteOrClaimsToKnowTheOutcome() {
        var reads = 0
        var writes = 0
        val outcome = runCatching {
            read().confirm(program, { true }, { reads++; read() }, { it }) { _, _, _, _ ->
                writes++
                error("Reply lost")
            }
        }
        assertTrue(outcome.isFailure)
        assertEquals(1, writes)
        assertEquals(1, reads)
    }

    @Test
    fun aSuccessfulWriteWithoutAnExactNewVersionIsNeverShownAsSuccessOrRetried() {
        val fresh = pick.copy(version = next)
        for (wrong in listOf(
            null, read(), read(single = true), read(fresh), read(fresh.copy(programId = old), single = true),
            read(fresh.copy(id = "other"), single = true), read(fresh, entry = "other", single = true),
            read(fresh, trusted = true, single = true), read(fresh, favorite = true, single = true),
        )) {
            var writes = 0
            assertTrue(runCatching {
                read().confirm(program, { true }, { if (writes == 0) read() else wrong }, { it }) { _, _, _, _ -> writes++ }
            }.isFailure)
            assertEquals(1, writes)
        }
    }
}
