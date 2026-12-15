package com.bringyour.network.ui.bot.limit

import com.bringyour.network.ui.bot.BotRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T23's cards over a fake Plans(): every call is recorded and answered by
 * the test, and every answer reaches the model through the posted queue, as
 * the main thread would run it. Nothing here loads the sdk.
 */
class PlanLimitScreenModelTest {

    private class FakePlans : PlanLimitController {
        val calls = mutableListOf<String>()
        private val limitsAnswers = ArrayDeque<(BotRead<PlanLimitsList>) -> Unit>()
        private val actAnswers = ArrayDeque<(BotRead<Unit>) -> Unit>()

        override fun limits(answer: (BotRead<PlanLimitsList>) -> Unit) {
            calls += "limits"
            limitsAnswers.addLast(answer)
        }

        override fun choose(id: String, choice: PlanLimitChoice, answer: (BotRead<Unit>) -> Unit) {
            calls += "choose:$id:$choice"
            actAnswers.addLast(answer)
        }

        override fun setAlwaysWait(on: Boolean, answer: (BotRead<Unit>) -> Unit) {
            calls += "alwaysWait:$on"
            actAnswers.addLast(answer)
        }

        override fun close() {
            calls += "close"
        }

        fun waitingLimits(): Int = limitsAnswers.size

        fun answerLimits(read: BotRead<PlanLimitsList>) = limitsAnswers.removeFirst()(read)

        fun answerAct(read: BotRead<Unit>) = actAnswers.removeFirst()(read)
    }

    private val posted = ArrayDeque<() -> Unit>()
    private val model = PlanLimitScreenModel(post = { posted += it })
    private val plans = FakePlans()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private val chatgpt = PlanLimit(
        id = "limit-1",
        provider = "chatgpt",
        resetAtMillis = 1_797_000_000_000,
        localModel = "gemma-3-4b",
        paid = PlanLimitPaid("chutes-qwen3.8-27b", 600_000_000, 2_400_000_000),
    )
    private val grok = PlanLimit(id = "limit-2", provider = "grok", resetAtMillis = 0, localModel = "", paid = null)

    private fun shown(limits: List<PlanLimit>, alwaysWait: Boolean = false) {
        model.setTarget(plans)
        model.setVisible(true)
        plans.answerLimits(BotRead.Ok(PlanLimitsList.Ready(limits, alwaysWait)))
        drain()
    }

    @Test
    fun nothingIsSentBeforeThePersonPicks() {
        shown(listOf(chatgpt))
        assertEquals(PlanLimitPart.Ready(listOf(chatgpt), alwaysWait = false), model.ui.limits)
        // the card shows its three choices and waits: only the read went out
        assertEquals(listOf(PlanLimitChoice.Wait, PlanLimitChoice.Local("gemma-3-4b"), PlanLimitChoice.Paid("chutes-qwen3.8-27b")), planLimitChoices(chatgpt))
        assertEquals(listOf("limits"), plans.calls)
    }

    @Test
    fun eachChoiceIsSentForItsLimitAlone() {
        shown(listOf(chatgpt, grok))
        model.choose("limit-1", PlanLimitChoice.Paid("chutes-qwen3.8-27b"))
        assertTrue("limit-1" in model.ui.sending)
        // a second tap while it is on its way sends nothing
        model.choose("limit-1", PlanLimitChoice.Wait)
        model.choose("limit-2", PlanLimitChoice.Wait)
        assertEquals(
            listOf("limits", "choose:limit-1:${PlanLimitChoice.Paid("chutes-qwen3.8-27b")}", "choose:limit-2:${PlanLimitChoice.Wait}"),
            plans.calls,
        )
        plans.answerAct(BotRead.Ok(Unit))
        drain()
        // an answered limit is read again, and leaves the list
        assertEquals("limits", plans.calls.last())
        assertFalse("limit-1" in model.ui.sending)

        val local = PlanLimitScreenModelTest()
        local.shown(listOf(chatgpt))
        local.model.choose("limit-1", PlanLimitChoice.Local("gemma-3-4b"))
        assertEquals("choose:limit-1:${PlanLimitChoice.Local("gemma-3-4b")}", local.plans.calls.last())
    }

    @Test
    fun aChoiceTheLimitDoesNotOfferIsNeverSent() {
        shown(listOf(grok))
        // no local model here, no paid one, and none by another name
        assertEquals(listOf(PlanLimitChoice.Wait), planLimitChoices(grok))
        model.choose("limit-2", PlanLimitChoice.Local("gemma-3-4b"))
        model.choose("limit-2", PlanLimitChoice.Paid("chutes-qwen3.8-27b"))
        model.choose("limit-9", PlanLimitChoice.Wait)
        assertEquals(listOf("limits"), plans.calls)
        assertFalse(model.offers(chatgpt, PlanLimitChoice.Paid("openrouter-kimi-k3")))
        assertFalse(model.offers(chatgpt, PlanLimitChoice.Local("gemma-3-1b")))
    }

    @Test
    fun alwaysWaitIsKeptThroughTheController() {
        shown(listOf(chatgpt))
        model.setAlwaysWait(true)
        assertTrue(model.ui.changingAlwaysWait)
        assertEquals("alwaysWait:true", plans.calls.last())
        plans.answerAct(BotRead.Ok(Unit))
        drain()
        assertEquals("limits", plans.calls.last())
        plans.answerLimits(BotRead.Ok(PlanLimitsList.Ready(listOf(chatgpt), alwaysWait = true)))
        drain()
        assertEquals(PlanLimitPart.Ready(listOf(chatgpt), alwaysWait = true), model.ui.limits)
        // kept already: nothing more is sent
        val before = plans.calls.size
        model.setAlwaysWait(true)
        assertEquals(before, plans.calls.size)
        // keeping it picks nothing for a limit that waits
        assertFalse(plans.calls.any { it.startsWith("choose:") })
    }

    @Test
    fun aLimitThatArrivesWhileTheAppIsAwayShowsAtTheNextAppearance() {
        shown(listOf())
        model.setVisible(false)
        // Plans() tells of a new limit while the screen is away: nothing is read until it shows again
        model.listener.onPlanLimitsChanged()
        drain()
        assertEquals(0, plans.waitingLimits())
        model.setVisible(true)
        assertEquals(1, plans.waitingLimits())
        plans.answerLimits(BotRead.Ok(PlanLimitsList.Ready(listOf(chatgpt), alwaysWait = false)))
        drain()
        assertEquals(PlanLimitPart.Ready(listOf(chatgpt), alwaysWait = false), model.ui.limits)
        // while it shows, Plans()' news is read at once, and a change during a read reads once more after it
        model.listener.onPlanLimitsChanged()
        model.listener.onPlanLimitsChanged()
        drain()
        assertEquals(1, plans.waitingLimits())
        plans.answerLimits(BotRead.Ok(PlanLimitsList.Ready(listOf(chatgpt, grok), alwaysWait = false)))
        drain()
        assertEquals(1, plans.waitingLimits())
    }

    @Test
    fun whileTheSdkReportsNoLimitNothingShowsAndNothingIsSent() {
        model.setTarget(ComingPlanLimitController())
        model.setVisible(true)
        drain()
        assertEquals(PlanLimitPart.Coming, model.ui.limits)
        model.choose("limit-1", PlanLimitChoice.Wait)
        model.setAlwaysWait(true)
        assertEquals(PlanLimitPart.Coming, model.ui.limits)
        assertFalse(model.ui.changingAlwaysWait)
    }

    @Test
    fun aChoiceThatDidNotTakeSaysSo() {
        shown(listOf(chatgpt))
        model.choose("limit-1", PlanLimitChoice.Wait)
        plans.answerAct(BotRead.Failed(""))
        drain()
        assertEquals(PlanLimitAct.CHOOSE, model.ui.failed)
        model.dismissFailure()
        assertEquals(null, model.ui.failed)
    }

    @Test
    fun anAnswerForAnEarlierTargetIsDropped() {
        shown(listOf(chatgpt))
        model.choose("limit-1", PlanLimitChoice.Wait)
        model.setTarget(FakePlans())
        plans.answerAct(BotRead.Failed(""))
        drain()
        assertEquals(null, model.ui.failed)
        assertTrue(model.ui.sending.isEmpty())
    }
}
