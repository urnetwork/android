package com.bringyour.network.ui.bot.intent

import com.bringyour.network.ui.bot.BotEvent
import com.bringyour.network.ui.bot.BotEvents
import com.bringyour.network.ui.bot.BotWorkPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunQuestionsTest {
    private val pair = BotWorkPair(
        "00000000-0000-4000-8000-000000000011",
        "00000000-0000-4000-8000-000000000012",
    )
    private val id = "00000000-0000-4000-8000-000000000013"
    private val identity = """"agent":"${pair.agent}","run":"${pair.run}","id":"$id""""
    private val request = """{$identity,"asked_at":"2026-12-18T12:00:00Z","attended":true,"tainted":false,
        "working":true,"questions":[{"header":"Format","question":"Choose a format","recommended":1,
        "options":[{"label":"Plain","description":"Plain text"},{"label":"List","description":"Bullets"}]}]}"""
    private val card = RunQuestion.pending(pair, "[$request]").single()
    private val source = Source()
    private val book = RunQuestions(pair, source, { it() }, {})

    private class Source : QuestionSource {
        var active = true
        var reads = ArrayDeque<(List<RunQuestion>?) -> Unit>()
        val calls = mutableListOf<String>()
        var receipt: ((Boolean) -> Unit)? = null

        override fun current() = active

        override fun pending(done: (List<RunQuestion>?) -> Unit) {
            reads.add(done)
        }

        override fun answer(card: RunQuestion, response: String, done: (Boolean) -> Unit) {
            calls.add(response)
            receipt = done
        }

        override fun release() {
            active = false
        }
    }

    private fun publish(): QuestionRow {
        book.refresh()
        source.reads.removeFirst()(listOf(card))
        return book.visible().single()
    }

    @Test
    fun anIdenticalQuestionForANewBindingRejectsTheEarlierDraft() {
        val first = publish()
        val next = Source()
        val replacement = RunQuestions(pair, next, { it() }, {})
        replacement.refresh()
        next.reads.removeFirst()(listOf(card))
        val second = replacement.visible().single()
        assertEquals(first.card, second.card)
        val earlier = Answer(0, other = "private draft")
        replacement.send(first, listOf(earlier))
        assertTrue(next.calls.isEmpty())
        assertFalse(earlier.toString().contains("private draft"))
        replacement.send(second, listOf(Answer(0, listOf(1))))
        assertEquals(1, next.calls.size)
    }

    @Test
    fun directAnswerKeepsOriginalIndexAndSubmitsOnlyOnce() {
        val row = publish()
        assertEquals(listOf(1, 0), card.questions.single().order)
        assertTrue(card.working)
        assertFalse(RunQuestion.pending(pair, "[${request.replace("\"working\":true,", "")}]").single().working)
        val answers = listOf(Answer(0, listOf(1)))
        book.send(row, answers)
        book.send(row, answers)
        assertEquals("""{"id":"$id","answers":[{"question":0,"choices":[1]}]}""", source.calls.single())
        val json = """{"type":"question_answered","agent":"${pair.agent}",
            "answer":{$identity,"source":"person","answers":[{"question":0,"choices":[1]}]}}"""
        book.update((BotEvents.decode(json) as BotEvent.Questions).signal)
        source.receipt?.invoke(true)
        assertEquals(listOf("Format · List"), book.visible().single().resolution?.words(card))
    }

    @Test
    fun withdrawalWinsAgainstAStaleReadAndADelayedSend() {
        val row = publish()
        book.refresh()
        val reply = """{"type":"question_answered","agent":"${pair.agent}",
            "answer":{$identity,"source":"withdrawn","why":"Found a preference"}}"""
        assertNull(BotEvents.decode(reply.replace("\"type\"", "\"withheld\":true,\"type\"")))
        val event = BotEvents.decode(reply) as BotEvent.Questions
        book.update(event.signal)
        source.reads.removeLast()(listOf(card))
        source.reads.removeFirst()(listOf(card))
        book.send(row, listOf(Answer(0, listOf(1))))
        assertTrue(source.calls.isEmpty())
        assertEquals("Found a preference", book.visible().single().resolution?.why)
        assertFalse(book.visible().single().pending)
    }

    @Test
    fun requestNeedsMatchingProvenanceEvenWithAnEnclaveName() {
        val event = """{"type":"question","agent":"${pair.agent}","enclave":"host.example","question":$request}"""
        assertNull(BotEvents.decode(event.replaceFirst(pair.agent, pair.run)))
        assertNull(BotEvents.decode(event.replace("Plain\"", "Approve\"")))
        val parsed = BotEvents.decode(event) as BotEvent.Questions
        book.update(parsed.signal)
        assertTrue(book.visible().isEmpty())
        source.reads.removeFirst()(listOf(card))
        assertEquals("host.example", book.visible().single().enclave)
        assertTrue(source.calls.isEmpty())
    }

    @Test
    fun unansweredCardsNeverResolveFromTimeOrAnotherAccountsRead() {
        val row = publish()
        book.refresh()
        book.close()
        source.reads.removeFirst()(listOf(card))
        book.send(row, listOf(Answer(0, listOf(1))))
        assertTrue(source.calls.isEmpty())
        assertTrue(book.visible().isEmpty())
    }

    @Test
    fun automaticDecisionsMustMatchTheExactOriginalRecommendation() {
        val unattended = card.copy(attended = false)
        val decision = QuestionResolution(id, pair.agent, pair.run, "unattended", listOf(Answer(0, listOf(1))))
        assertFalse(decision.matches(card))
        assertTrue(decision.matches(unattended))
        assertFalse(decision.copy(answers = listOf(Answer(0, listOf(0)))).matches(unattended))
        assertFalse(decision.copy(source = "person").matches(unattended))
        assertFalse(decision.copy(source = "withdrawn").matches(card))
        assertTrue(decision.copy(source = "timeout").matches(card))
        assertNull(unattended.response(listOf(Answer(0, listOf(1)))))
        val noDefault = unattended.copy(questions = listOf(card.questions.single().copy(recommended = null)))
        assertFalse(decision.matches(noDefault))
        val blank = decision.copy(answers = listOf(Answer(0)))
        assertTrue(blank.matches(noDefault))
        assertTrue(blank.words(noDefault).isEmpty())
    }

    @Test
    fun replayedQuestionsCannotReopenOrReplaceAnEarlierVerifiedAnswer() {
        val result = QuestionResolution(id, pair.agent, pair.run, "person", listOf(Answer(0, listOf(0))))
        book.update(QuestionSignal(pair, null, result, null))
        source.reads.removeFirst()(listOf(card))
        assertTrue(book.visible().isEmpty())
        book.update(QuestionSignal(pair, card, null, null))
        source.reads.removeFirst()(listOf(card))
        book.update(QuestionSignal(pair, null, result.copy(answers = listOf(Answer(0, listOf(1)))), null))
        source.reads.removeFirst()(listOf(card))
        assertEquals(result, book.visible().single().resolution)
        assertFalse(book.visible().single().pending)
        assertTrue(source.calls.isEmpty())
    }

    @Test
    fun invalidTextAndDuplicateOrUnauthorizedReadsOfferNoAction() {
        val q = card.questions.single()
        assertFalse(q.copy(header = "x".repeat(13)).valid())
        assertFalse(q.copy(question = "x".repeat(301)).valid())
        assertFalse(q.copy(options = q.options + Option("Extra", "One", "α".repeat(1025))).valid())
        assertFalse(q.copy(options = q.options + Option("Extra", "Two\nlines")).valid())
        assertNull(card.response(listOf(Answer(0, other = "bad\u0000answer"))))
        for (rows in listOf(listOf(card, card), listOf(card.copy(attended = false)))) {
            book.refresh()
            source.reads.removeFirst()(rows)
            assertTrue(book.visible().isEmpty())
        }
    }

    @Test
    fun oneReplyForEachQuestionAndOnlyExplicitOtherText() {
        val multi = card.copy(questions = card.questions + card.questions.single().copy(multiple = true))
        val first = Answer(0, other = "Different")
        val last = Answer(1, listOf(1, 0))
        assertNull(multi.response(listOf(first)))
        assertNull(multi.response(listOf(first, last.copy(choices = listOf(1, 1)))))
        assertNull(multi.response(listOf(first, last.copy(other = "cannot combine"))))
        assertNull(multi.response(listOf(first.copy(other = "α".repeat(1025)), last)))
        assertEquals(
            """{"id":"$id","answers":[{"question":0,"other":"Different"},{"question":1,"choices":[1,0]}]}""",
            multi.response(listOf(first, last)),
        )
    }
}
