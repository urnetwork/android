package com.bringyour.network.ui.burner.actions

/** A one-card preview never creates an open cleanup. Only a confirmed batch reaches Done. */
internal sealed interface CleanupPage {
    data class Review(val batch: CleanupBatch, val index: Int, val editing: Boolean = false) : CleanupPage
    data class Single(val ref: String, val offered: CleanupCard) : CleanupPage
    data class History(val history: CleanupHistory) : CleanupPage
    data class Outcome(val outcome: String) : CleanupPage
}

internal class CleanupFlow(private val source: CleanupSource) {
    suspend fun open(spam: Boolean = false): CleanupPage.Review? {
        val batch = source.batch(spam)?.takeUnless { it.done } ?: return null
        return CleanupPage.Review(batch, batch.next)
    }

    suspend fun preview(ref: String): CleanupPage.Single? {
        val batch = source.sender(ref, preview = true) ?: return null
        val offered = batch.cards.singleOrNull() ?: return null
        if (batch.done || batch.resumed || batch.review.isNotEmpty() || offered.choice.isNotEmpty()) return null
        return CleanupPage.Single(ref, offered)
    }

    suspend fun confirm(page: CleanupPage.Single): CleanupPage.Review? =
        source.confirmSender(page.ref, page.offered)?.let { CleanupPage.Review(it, it.cards.size) }

    suspend fun choose(page: CleanupPage.Review, choice: String): CleanupPage.Review? {
        val batch = page.batch
        val card = batch.cards.getOrNull(page.index) ?: return null
        if (batch.done || choice !in setOf("keep", "later", card.primary)) return null
        if (!source.choose(card.key, choice)) return null
        val current = source.batch() ?: return null
        val expected = batch.cards.toMutableList().apply { set(page.index, card.copy(choice = choice)) }
        if (current.done || current.cards != expected || current.review.isEmpty()) return null
        val index = if (page.editing) current.next else minOf(page.index + 1, current.next)
        return CleanupPage.Review(current.copy(resumed = batch.resumed), index)
    }

    suspend fun done(page: CleanupPage.Review): CleanupPage.Review? {
        if (!page.batch.ready || page.index != page.batch.cards.size) return null
        val current = source.finish(page.batch.review)?.takeIf { it.done } ?: return null
        return CleanupPage.Review(current, current.cards.size)
    }

    suspend fun history() = source.history()?.let { CleanupPage.History(it) }

    suspend fun change(entry: CleanupEntry): CleanupPage.Review? {
        val choice = if (entry.state == "kept") "block" else "keep"
        if (!source.choose(entry.card.key, choice)) return null
        val current = source.batch() ?: return null
        if (current.done || current.cards.singleOrNull() != entry.card.copy(choice = choice)) return null
        return CleanupPage.Review(current, 1)
    }

    suspend fun unblock(entry: CleanupEntry): CleanupPage.History? =
        if (source.unblock(entry.card.key)) history() else null
}
