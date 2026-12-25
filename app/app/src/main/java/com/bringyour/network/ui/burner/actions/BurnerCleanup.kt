package com.bringyour.network.ui.burner.actions

import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarBlockBatch
import com.bringyour.sdk.SidecarBlockBatchCallback
import com.bringyour.sdk.SidecarBlockCard
import com.bringyour.sdk.SidecarBlockHistory
import com.bringyour.sdk.SidecarMail
import com.bringyour.sdk.SidecarResult
import com.bringyour.sdk.SidecarResultCallback
import com.bringyour.sdk.StringList
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI
import java.util.UUID

/** Only a list whose core validated its delivery and signed target offers an automatic action. */
internal data class CleanupCard(
    val key: String,
    val name: String,
    val kind: String,
    val verified: Boolean,
    val messages: Int,
    val opened: Int,
    val subjects: List<String>,
    val reasons: List<String>,
    val unsubscribe: String,
    val why: String,
    val choice: String,
) {
    val automatic get() = kind == "list" && unsubscribe in setOf("post", "mailto")
    val primary get() = if (automatic) "unsubscribe_block" else "block"
    val blocked get() = choice == "block" || choice == "unsubscribe_block"
    override fun toString() = "CleanupCard"
}

internal data class CleanupBatch(
    val cards: List<CleanupCard>,
    val review: String,
    val resumed: Boolean,
    val left: Int,
    val done: Boolean,
) {
    val next get() = cards.indexOfFirst { it.choice.isEmpty() }.let { if (it < 0) cards.size else it }
    val ready get() = !done && review.isNotEmpty() && cards.isNotEmpty() && next == cards.size

    /** A second device may have changed the sender or another card. Never auto-confirm a changed batch. */
    fun matchesDirect(preview: CleanupCard) =
        !done && !resumed && cards.singleOrNull() == preview && review.isNotEmpty() && preview.choice.isEmpty()
}

internal data class CleanupEntry(
    val card: CleanupCard,
    val state: String,
    val failure: String,
    val subscribeUrl: String?,
    val unsubscribeUrl: String?,
) {
    override fun toString() = "CleanupEntry"
}

internal data class CleanupHistory(val entries: List<CleanupEntry>, val count: Int, val oldest: Set<String>) {
    override fun toString() = "CleanupHistory"
}

/** A browser action is available only for an explicit, unambiguous HTTPS target. */
internal fun mailWebsite(raw: String?): String? = runCatching {
    val url = URI(raw ?: return null)
    require(url.scheme == "https" && !url.host.isNullOrEmpty() && url.userInfo == null)
    require(url.port == -1 || url.port == 443)
    url.toASCIIString()
}.getOrNull()

internal fun messageUuid(ref: String): String? = runCatching {
    val month = ref.substringBefore('/')
    require(month.matches(Regex("[0-9]{4}(0[1-9]|1[0-2])")))
    val value = ref.substringAfter('/')
    val id = UUID.fromString(value)
    require(id.toString() == value && id != UUID(0L, 0L))
    value
}.getOrNull()

private fun StringList?.strings(max: Int) = this?.let { list ->
    val size = list.len().toInt()
    require(size in 0..max)
    List(size) { list.get(it.toLong()).orEmpty() }
}.orEmpty()

private fun SidecarBlockCard.copyForScreen(): CleanupCard {
    val card = CleanupCard(
        key.orEmpty(), name.orEmpty(), kind.orEmpty(), verified, messages, opened, subjects.strings(3),
        reasons.strings(2), unsubscribe.orEmpty(), why.orEmpty(), decision.orEmpty(),
    )
    require(card.key.isNotBlank() && card.kind in setOf("spam", "list", "other", "person"))
    require(card.opened in 0..card.messages)
    require(card.choice in setOf("", "keep", "later", "block", card.primary))
    return card
}

private fun SidecarBlockBatch.copyForScreen(): CleanupBatch? {
    if (!ok) return null
    val list = cards ?: return null
    val size = list.len().toInt()
    require(size in 0..12 && left >= 0)
    val entries = List(size) { list.get(it.toLong()).copyForScreen() }
    require(entries.map { it.key }.distinct().size == size)
    return CleanupBatch(entries, review.orEmpty(), resumed, left, done)
}

@Serializable
private data class UnsubscribeAnswer(
    val ok: Boolean = false,
    val code: String = "",
    val unsubscribe: State? = null,
) {
    @Serializable
    data class State(val state: String)
}

private val answers = Json { ignoreUnknownKeys = true }

/** Decode only the small set of user-facing outcomes, never raw error details or list URLs. */
internal fun unsubscribeOutcome(text: String): String? = runCatching {
    val answer = answers.decodeFromString<UnsubscribeAnswer>(text)
    if (answer.ok) {
        answer.unsubscribe?.state?.takeIf { it in setOf("pending", "queued", "sent", "refused") }
    } else {
        answer.code.takeIf { it.startsWith("MAIL_UNSUBSCRIBE_") }
    }
}.getOrNull()

internal interface CleanupSource {
    suspend fun batch(spam: Boolean = false): CleanupBatch?
    suspend fun sender(ref: String, preview: Boolean): CleanupBatch?
    suspend fun choose(key: String, choice: String): Boolean
    suspend fun finish(review: String): CleanupBatch?
    suspend fun history(): CleanupHistory?
    suspend fun unblock(key: String): Boolean
}

/** B26 starts no draft until the person taps the primary button on the preview. */
internal suspend fun CleanupSource.confirmSender(ref: String, offered: CleanupCard): CleanupBatch? {
    val started = sender(ref, preview = false) ?: return null
    if (!started.matchesDirect(offered) || !choose(offered.key, offered.primary)) return null
    val current = batch() ?: return null
    if (!current.ready || current.cards.singleOrNull() != offered.copy(choice = offered.primary)) return null
    return finish(current.review)?.takeIf { it.done }
}

internal class SdkCleanup(private val visit: BurnerMailVisit) : CleanupSource {
    private suspend fun result(start: (SidecarMail, SidecarResultCallback) -> Unit) = visit.call { mail ->
        mailReply<SidecarResult> { reply -> start(mail) { answer, error -> reply(answer, error) } }?.takeIf { it.ok }
    }

    private suspend fun read(start: (SidecarMail, SidecarBlockBatchCallback) -> Unit) = visit.call { mail ->
        mailReply<SidecarBlockBatch> { reply -> start(mail) { answer, error -> reply(answer, error) } }?.copyForScreen()
    }

    /** Replaces the addresses handed over before. An empty list is for a person who no longer allows them to be read. */
    suspend fun contacts(addresses: List<String>) = result { mail, answer ->
        mail.setContactAddresses(StringList().apply { addresses.forEach { add(it) } }, answer)
    } != null

    suspend fun count() = result { mail, answer -> mail.getBlockPreviewCount(answer) }
        ?.value?.toIntOrNull()?.takeIf { it in 0..12 }

    override suspend fun batch(spam: Boolean) = read { mail, answer ->
        if (spam) mail.getSpamBlockBatch(answer) else mail.getBlockBatch(answer)
    }

    override suspend fun sender(ref: String, preview: Boolean): CleanupBatch? {
        val uuid = messageUuid(ref) ?: return null
        return read { mail, answer ->
            val id = Sdk.parseId(uuid)
            if (preview) mail.previewBlockSender(id, answer) else mail.blockSender(id, answer)
        }
    }

    override suspend fun choose(key: String, choice: String) = result { mail, answer ->
        mail.decideBlock(key, choice, answer)
    } != null

    override suspend fun finish(review: String) = read { mail, answer -> mail.finishReviewedBlockBatch(review, answer) }

    override suspend fun unblock(key: String) = result { mail, answer -> mail.unblock(key, answer) } != null

    override suspend fun history(): CleanupHistory? = visit.call { mail ->
        val history = mailReply<SidecarBlockHistory> { reply ->
            mail.getBlockHistory { answer, error -> reply(answer, error) }
        }?.takeIf { it.ok && it.count in 0..5000 } ?: return@call null
        val list = history.entries ?: return@call null
        val entries = List(list.len().toInt()) { index ->
            val row = list.get(index.toLong())
            CleanupEntry(
                row.card.copyForScreen(), row.state.orEmpty(), row.failure.orEmpty(),
                mailWebsite(row.subscribeUrl), mailWebsite(row.unsubscribeUrl),
            )
        }
        val oldest = history.oldest
        val keys = List(oldest.len().toInt()) { oldest.get(it.toLong()).key }.toSet()
        CleanupHistory(entries, history.count, keys)
    }

    suspend fun unsubscribe(ref: String): String? = visit.call {
        unsubscribeOutcome(it.inbox().unsubscribe(ref))
    }
}
