package com.bringyour.network.ui.bot.review

import com.bringyour.network.ui.bot.BotRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T69 has a read, a quote and a separately confirmed setting. */
class DeliveryReviewTest {
    private class Current : DeliveryController {
        val previews = mutableListOf<(BotRead<DeliveryQuote>) -> Unit>()
        val writes = mutableListOf<DeliveryQuote>()

        override fun current(target: DeliveryReviewTarget, answer: (BotRead<DeliveryChoice?>) -> Unit) {
            answer(BotRead.Ok(DeliveryChoice("auto", true)))
        }

        override fun preview(target: DeliveryReviewTarget, model: String, answer: (BotRead<DeliveryQuote>) -> Unit) {
            previews.add(answer)
        }

        override fun save(target: DeliveryReviewTarget, review: DeliveryQuote, answer: (BotRead<Unit>) -> Unit) {
            writes.add(review)
            answer(BotRead.Ok(Unit))
        }
    }

    private val target = DeliveryReviewTarget()
    private val view = DeliveryQuote(DeliveryChoice("auto", false), "a".repeat(64), "Turn off?", 0uL)

    @Test
    fun replacementAndDismissalInvalidateReview() {
        val model = DeliveryReviewModel(target) { it() }
        val first = Current()
        val next = Current()
        model.bind(first)
        model.visible(true)
        model.choose()
        model.preview("none")
        model.bind(next)
        first.previews.single()(BotRead.Ok(view))
        assertNull(model.ui.pending)
        model.confirm(view)
        model.choose()
        model.preview("none")
        next.previews.single()(BotRead.Ok(view))
        model.confirm(view.copy(quote = "b".repeat(64)))
        model.cancel()
        model.confirm(view)
        assertTrue(first.writes.isEmpty() && next.writes.isEmpty())
        model.choose()
        model.preview("none")
        next.previews.last()(BotRead.Ok(view))
        model.confirm(view)
        model.confirm(view)
        assertEquals(listOf(view), next.writes)
    }

    @Test
    fun hidingThePageRetiresAQuoteAndWrongModelFailsClosed() {
        val model = DeliveryReviewModel(target) { it() }
        val active = Current()
        model.bind(active)
        model.visible(true)
        model.choose()
        model.preview("none")
        model.visible(false)
        active.previews.single()(BotRead.Ok(view))
        model.confirm(view)
        model.visible(true)
        model.choose()
        model.preview("auto")
        active.previews.last()(BotRead.Ok(view))
        assertTrue(model.ui.failed)
        assertTrue(active.writes.isEmpty())
    }

    @Test
    fun absentOrAmbiguousPriceAndDisclosureRefuseConfirmation() {
        val raw = """{"choice":{"on":true,"model":"sample-model-high"},"quote":"${view.quote}","summary":"Company sees what it reviews.","worst_case_nano_usd":123,"disclosure":{"model":"sample-model-high","id":"current","version":1,"label":"AP"}}"""
        val key = "sample-model-high"
        assertEquals(123uL, DeliveryJson.preview(raw, key).worstCaseNanoUsd)
        listOf(
            raw.replace(view.quote, "no"),
            raw.replace("123", "-1"),
            raw.replace("123", "null"),
            raw.replace("version\":1", "version\":0"),
            raw.replace("sample-model-high", "other-model-high"),
            raw.replace("Company", "\\u202eCompany"),
            "{}",
        ).forEach { changed ->
            assertTrue(runCatching { DeliveryJson.preview(changed, key) }.isFailure)
        }
        val read = """{"default":{"on":true,"model":"auto"},"agents":{}}"""
        assertEquals("auto", DeliveryJson.choice(read, target)?.key)
        assertNull(DeliveryJson.choice(read, DeliveryReviewTarget(agent = "regular")))
        assertTrue(runCatching { DeliveryJson.choice("{}", target) }.isFailure)
        assertTrue(runCatching { DeliveryReviewTarget(agent = "regular", program = "other") }.isFailure)
    }
    @Test
    fun draftChoiceNeedsAPositiveScopeAndReplayForThisTemplate() {
        val raw = """{"template":true,"choice":{"on":false,"model":"auto"},"quote":"${view.quote}","summary":"Turn off?","worst_case_nano_usd":0}"""
        val scoped = DeliveryJson.preview(raw, "none", template = true)
        assertTrue(runCatching { DeliveryJson.preview(raw, "none") }.isFailure)
        assertTrue(runCatching { DeliveryJson.preview(raw.replace("true", "false"), "none", template = true) }.isFailure)
        val answers = mutableListOf<(BotRead<DeliveryQuote>) -> Unit>()
        val confirmed = mutableListOf<DeliveryQuote>()
        val draft = DeliveryDraftController(null) { _, answer -> answers.add(answer) }
        val model = DeliveryReviewModel(target, onConfirmed = { confirmed.add(it) }) { it() }
        model.bind(draft)
        model.visible(true)
        fun confirm() {
            model.refresh()
            model.choose()
            model.preview("none")
            answers.removeAt(0)(BotRead.Ok(scoped))
            model.confirm(scoped)
        }
        confirm()
        answers.removeAt(0)(BotRead.Ok(scoped.copy(quote = "b".repeat(64))))
        assertTrue(model.ui.failed)
        confirm()
        model.visible(false)
        answers.removeAt(0)(BotRead.Ok(scoped))
        assertTrue(confirmed.isEmpty())
        model.visible(true)
        confirm()
        answers.removeAt(0)(BotRead.Ok(scoped))
        model.confirm(scoped)
        assertEquals(listOf(scoped), confirmed)
        assertTrue(answers.isEmpty())
    }
}
