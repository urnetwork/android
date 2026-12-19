package com.bringyour.network.ui.burner.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerCleanupTest {
    private val mailing = CleanupCard(
        "list:news.example", "News", "list", true, 38, 2, listOf("News"), listOf("mailing_list"),
        "post", "", "",
    )
    private val spam = mailing.copy(key = "address:offers@example.com", kind = "spam")

    private inner class Book : CleanupSource {
        var calls = mutableListOf<String>()
        var cards = listOf(mailing, spam)
        var direct = mailing
        var revision = 1
        var finished = false

        private fun snapshot() = CleanupBatch(cards, revision.toString(), true, 0, false)

        override suspend fun batch(spam: Boolean): CleanupBatch {
            calls += if (spam) "spam" else "batch"
            return snapshot()
        }

        override suspend fun sender(ref: String, preview: Boolean): CleanupBatch {
            calls += if (preview) "preview" else "sender"
            if (!preview) cards = listOf(direct)
            return CleanupBatch(listOf(direct), if (preview) "" else "1", false, 0, false)
        }

        override suspend fun choose(key: String, choice: String): Boolean {
            calls += choice
            cards = cards.map { if (it.key == key) it.copy(choice = choice) else it }
            revision++
            return true
        }

        override suspend fun finish(review: String): CleanupBatch? {
            calls += "finish"
            if (review != revision.toString()) return null
            finished = true
            return snapshot().copy(done = true)
        }

        override suspend fun history() = CleanupHistory(emptyList(), 0, emptySet())
        override suspend fun unblock(key: String) = false
    }

    @Test
    fun noEffectUntilTheReviewedSummaryIsConfirmed() = runBlocking {
        val book = Book()
        val flow = CleanupFlow(book)
        val first = requireNotNull(flow.open(spam = true))
        assertEquals(listOf("spam"), book.calls)
        assertNull(flow.done(first))
        val next = requireNotNull(flow.choose(first, mailing.primary))
        assertNull(flow.choose(next, "unsubscribe_block"))
        val summary = requireNotNull(flow.choose(next, "later"))
        assertTrue(summary.batch.ready)
        val revised = requireNotNull(flow.choose(summary.copy(index = 0, editing = true), "keep"))
        assertEquals(2, revised.index)
        assertFalse(book.finished)
        assertNull(flow.done(summary))
        assertFalse(book.finished)
        assertTrue(requireNotNull(flow.done(revised)).batch.done)
        assertTrue(book.finished)
    }

    @Test
    fun cancellationAndChangedSenderCannotCommit() = runBlocking {
        val book = Book()
        val flow = CleanupFlow(book)
        val preview = requireNotNull(flow.preview("ref"))
        assertEquals(listOf("preview"), book.calls)
        book.direct = spam
        assertNull(flow.confirm(preview))
        assertEquals(listOf("preview", "sender"), book.calls)
        assertFalse(book.finished)
        val current = requireNotNull(flow.preview("ref"))
        assertTrue(requireNotNull(flow.confirm(current)).batch.done)
        assertEquals("block", book.cards.single().choice)
    }

    @Test
    fun noRawFailureOrUntrustedUrlIsPresented() {
        assertNull(mailWebsite("https://owner@lists.example/"))
        assertNull(mailWebsite("http://lists.example/join"))
        assertNull(mailWebsite("intent://open"))
        assertNull(mailWebsite("https://lists.example:22/join"))
        assertEquals("https://lists.example/join", mailWebsite("https://lists.example/join"))
        assertNull(unsubscribeOutcome("""{"ok":false,"message":"private"}"""))
        assertNull(unsubscribeOutcome("""{"ok":true,"unsubscribe":{"state":"wrong"}}"""))
        assertEquals("queued", unsubscribeOutcome("""{"ok":true,"unsubscribe":{"state":"queued","status":202}}"""))
        val id = "c34e984d-07f6-4d77-b3a6-1d602c83651f"
        assertEquals(id, messageUuid("202612/" + id))
        assertNull(messageUuid("202613/" + id))
        assertNull(messageUuid(id))
    }
}
