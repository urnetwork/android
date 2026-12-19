package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A T57 limit change is a separate personal action on one verified installation. */
class SkillBudgetControlTest {
    private fun atLimit() = SkillFixtureSource().apply {
        spent = 20
        phase = "stopped"
        live = budgetView()
    }

    @Test fun completedMonthRaiseRequiresTheExactDecisionAndReReadWithoutResume() {
        val source = atLimit()
        val session = source.session
        assertEquals(Long.MAX_VALUE, skillUsd("9223372036.854775807"))
        assertTrue(skillUsd("9223372036.854775808") == null)
        val review = session.reviewLimit(source.detail(), Long.MAX_VALUE)
        assertTrue(source.writes.isEmpty())
        source.answerRaise("done", Long.MAX_VALUE)
        val result = session.raise(review)
        assertFalse(result.pending)
        assertEquals(Long.MAX_VALUE, result.current.limit)
        assertEquals("stopped", source.phase)
        assertTrue(source.opens.isEmpty())
        val request = SidecarJson.parseToJsonElement(source.writes.single()).jsonObject
        assertEquals(JsonPrimitive(Long.MAX_VALUE), request["amount_nano_usd"])
        assertEquals(setOf("input", "action", "review", "amount_nano_usd"), request.keys)
        assertTrue(runCatching { session.raise(review) }.isFailure)
        assertEquals(1, source.writes.size)
    }

    @Test fun noOfferOrChangedInstallationCannotAuthorizeAnAmount() {
        val source = atLimit()
        val session = source.session
        source.live = source.budgetView(digest = null)
        assertTrue(runCatching { session.reviewLimit(source.detail(), 30) }.isFailure)
        source.live = source.budgetView()
        val detail = source.detail()
        val effect = checkNotNull(detail.state.live?.raise)
        assertTrue(runCatching { session.propose(detail, effect) }.isFailure)
        val changed = session.reviewLimit(source.detail(), 30)
        source.old = true
        assertTrue(runCatching { session.raise(changed) }.isFailure)
        source.old = false
        val stale = source.detail()
        source.spent++
        source.live = source.budgetView()
        assertTrue(runCatching { session.reviewLimit(stale, 30) }.isFailure)
        val cancelled = session.reviewLimit(source.detail(), 30)
        source.detail()
        assertTrue(runCatching { session.raise(cancelled) }.isFailure)
        val revoked = session.reviewLimit(source.detail(), 30)
        source.active = false
        assertTrue(runCatching { session.raise(revoked) }.isFailure)
        assertTrue(source.writes.isEmpty() && source.opens.isEmpty())
    }

    @Test fun onlyTheOpaqueReviewIsAvailableOnAnExhaustedCard() {
        val source = atLimit()
        val offer = source.budgetView()
        for (bad in listOf(
            source.budgetView(limit = 21),
            source.budgetView(digest = "unknown"),
            source.budgetView(outcome = "approval_pending"),
            offer.replace("\"period\":", "\"billing_agent_id\":\"legacy\",\"period\":"),
            offer.replace("\"review\":", "\"amount_nano_usd\":30,\"review\":"),
            offer.replace("\"review\":", "\"branch\":\"test\",\"review\":"),
            offer.replace("\"actions\":[", """"actions":[{"action":"raise","review":"${"b".repeat(64)}"},"""),
        )) {
            source.live = bad
            assertTrue(runCatching { source.detail() }.isFailure)
        }
        assertTrue(source.writes.isEmpty() && source.opens.isEmpty())
    }

    @Test fun anUnverifiedReceiptNeverChangesTheLimitOrReplaysTheRequest() {
        fun rejected(outcome: String, limit: Long, change: SkillFixtureSource.() -> Unit = {}) {
            val source = atLimit()
            val session = source.session
            val confirmed = session.reviewLimit(source.detail(), 30)
            source.answerRaise(outcome, limit)
            source.change()
            assertTrue(runCatching { session.raise(confirmed) }.isFailure)
            assertTrue(runCatching { session.raise(confirmed) }.isFailure)
            assertEquals(1, source.writes.size)
            assertTrue(source.opens.isEmpty())
        }
        rejected("done", 20)
        rejected("done", 31)
        rejected("approval_pending", 30)
        rejected("denied", 20)
        rejected("done", 30) { controlAnswer = controlAnswer.replace("2026-12", "2027-01") }
        rejected("done", 30) { controlAnswer = controlAnswer.replace("sample", "different") }
        rejected("approval_pending", 20) { onControl = { live = budgetView() } }
        rejected("done", 30) { onControl = { live = budgetView(limit = 20, digest = null) } }
        rejected("done", 30) { onControl = { old = true } }
        rejected("done", 30) { onControl = { active = false } }
    }
}
