package com.bringyour.network.ui.bot.programs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramRefinementTest {
    @Test
    fun ownerAndModelMustStillMatchTheReviewedChoice() {
        var verified = true
        val seen = mutableListOf<String>()
        val controller = ProgramRefineController({ verified }) { _, review ->
            seen += review
            if (review.isEmpty()) {
                """{"program":"p","enabled":false,"label":"A1","model":"x-high","disclosure":"Provider","cost":"6 to 8 times","approval":"Ask before acting","review":"token"}"""
            } else {
                """{"program":"p","enabled":true,"label":"A1","model":"x-high"}"""
            }
        }
        val choice = ProgramRefineChoice("p", true, "x")
        val preview = controller.preview(choice)
        assertTrue(runCatching { controller.confirm(choice.copy(model = "y"), preview) }.isFailure)
        verified = false
        assertTrue(runCatching { controller.confirm(choice, preview) }.isFailure)
        assertEquals(listOf(""), seen)
        verified = true
        assertTrue(controller.confirm(choice, preview).enabled)
        assertEquals(listOf("", "token"), seen)
    }

    @Test
    fun incompleteCostAndChangedProgramAreRefused() {
        val choice = ProgramRefineChoice("p", true, "x")
        for (json in listOf(
            """{"program":"p","enabled":false,"label":"local","model":"x","review":"token"}""",
            """{"program":"q","enabled":false,"label":"local","model":"x","cost":"estimate","approval":"ask","review":"token"}""",
        )) {
            assertTrue(runCatching { ProgramRefineReview.read(choice, json) }.isFailure)
        }
    }

    @Test
    fun disablingStillRequiresTheOwnersPreviewAndConfirmation() {
        val seen = mutableListOf<String>()
        val controller = ProgramRefineController({ true }) { choice, review ->
            assertTrue(!choice.on && choice.model.isEmpty())
            seen += review
            if (review.isEmpty()) {
                """{"program":"p","enabled":true,"review":"turn-off"}"""
            } else {
                """{"program":"p","enabled":false}"""
            }
        }
        val choice = ProgramRefineChoice("p", false, "")
        val preview = controller.preview(choice)
        assertTrue(preview.shown.enabled)
        assertEquals(listOf(""), seen)
        assertTrue(!controller.confirm(choice, preview).enabled)
        assertEquals(listOf("", "turn-off"), seen)
    }

    @Test
    fun theOwnerMustStillMatchAfterTheReviewLoads() {
        var verified = true
        val controller = ProgramRefineController({ verified }) { _, _ ->
            verified = false
            """{"program":"p","enabled":false,"label":"local","model":"x","cost":"estimate","approval":"ask","review":"token"}"""
        }
        val choice = ProgramRefineChoice("p", true, "x")
        assertTrue(runCatching { controller.preview(choice) }.isFailure)
    }

    @Test
    fun aFreePreviousRunIsDifferentFromAnUnknownAmount() {
        val spend = ProgramRefinementSpend(9000, "plain", 0)
        assertEquals(0L, spend.comparable)
        assertTrue(spend.copy(previousPlainRunId = null).comparable == null)
        assertTrue(spend.copy(previousPlainNanoUsd = null).comparable == null)
        assertTrue(spend.copy(previousPlainNanoUsd = -1).comparable == null)
    }
}
