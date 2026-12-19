package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * The sdk's inbox answers and the requests it takes, as JSON text
 * (sidecar_mail_inbox.go). Text that is not the answer it should be is a
 * failed read, never an empty one: an empty list would hide a person's mail.
 */
internal object BurnerMailJson {
    /** Inbox().List. */
    fun page(json: String): BurnerRead<BurnerMailPage> = BurnerJson.answer(json) {
        val page = SidecarJson.decodeFromString<PageJson>(json)
        require(page.ok == true) { "a page without ok" }
        BurnerMailPage(
            mail = requireNotNull(page.messages) { "a page without its messages" }.map { mailOf(it) },
            nextCursor = page.nextCursor,
            unreadable = 0 < page.unreadable,
        )
    }

    /** Inbox().Read. */
    fun message(json: String): BurnerRead<BurnerMessage> = BurnerJson.answer(json) {
        val answer = SidecarJson.decodeFromString<ReadJson>(json)
        require(answer.ok == true) { "a message without ok" }
        // a message is a list's, with its own fields beside
        val read = requireNotNull(answer.read) { "no message" }
        val written = requireNotNull(read.text) { "a message without its words" }
        BurnerMessage(
            mail = mailOf(read),
            headers = read.headers.orEmpty().map { BurnerHeader(name = it.name, value = it.value) },
            text = written,
            attachments = read.attachments.orEmpty().map {
                BurnerAttachment(name = it.name, type = it.type, byteCount = it.byteCount.coerceAtLeast(0))
            },
            labelStatement = read.tlsStatement,
            replyFrom = read.replyFrom,
            listMail = read.listMail,
        )
    }

    /** How many messages Inbox().Flag's answer says the filter could not be taught. */
    fun teachFailed(json: String): Int =
        runCatching { SidecarJson.decodeFromString<FlagJson>(json).teachFailed }.getOrDefault(0)

    /** Inbox().List's request. Its fields are the sdk's, which refuses one it does not know. */
    fun listRequest(request: BurnerListRequest): String = buildJsonObject {
        put("folder", request.folder.word)
        when {
            request.burnerLabel != null -> putJsonArray("burner_labels") { add(request.burnerLabel) }
            request.address.isNotEmpty() -> putJsonArray("addresses") { add(request.address) }
            else -> put("inboxes", true)
        }
        if (request.cursor.isNotEmpty()) {
            put("cursor", request.cursor)
        }
        put("limit", request.limit)
    }.toString()

    /** Inbox().Flag's request: only what changes is in it. */
    fun flagRequest(id: String, flags: BurnerFlags): String = buildJsonObject {
        putJsonArray("ids") { add(id) }
        flags.seen?.let { put("seen", it) }
        flags.flagged?.let { put("flagged", it) }
        flags.trash?.let { put("trash", it) }
        flags.archive?.let { put("archive", it) }
        flags.verdict?.let { put("verdict", JsonPrimitive(it.word)) }
    }.toString()

    private fun mailOf(json: MailJson): BurnerMail {
        require(json.id.isNotEmpty()) { "a message without its id" }
        val spam = requireNotNull(json.spam) { "a message without its folder" }
        return BurnerMail(
            id = json.id,
            address = json.address,
            burnerLabel = json.burnerLabel,
            timeMillis = json.timeMillis.coerceAtLeast(0),
            from = json.from,
            subject = json.subject,
            snippet = json.snippet,
            attachmentCount = json.attachmentCount.coerceAtLeast(0),
            seen = requireNotNull(json.seen) { "a message without seen" },
            flagged = json.flagged,
            trash = json.trash,
            archived = json.archived,
            sent = LABEL_SENT in json.labels.orEmpty(),
            spam = spam,
            spamReason = if (!spam) {
                null
            } else {
                when (json.spamReason) {
                    "verdict" -> BurnerSpamReason.VERDICT
                    "sender_check" -> BurnerSpamReason.SENDER_CHECK
                    "filter" -> BurnerSpamReason.FILTER
                    else -> BurnerSpamReason.UNKNOWN
                }
            },
            spamScore = json.spamScore,
            verdict = BurnerVerdict.entries.firstOrNull { it.word == json.verdict } ?: BurnerVerdict.NONE,
            label = when (json.tlsLabel) {
                "validated" -> BurnerLabel.VALIDATED
                "opportunistic" -> BurnerLabel.OPPORTUNISTIC
                "member-signed" -> BurnerLabel.MEMBER
                "no label" -> BurnerLabel.NONE
                else -> BurnerLabel.UNKNOWN
            },
            code = json.code,
            repoId = json.repoId.orEmpty(),
        )
    }

    // the label the core sets on a copy of what was sent
    private const val LABEL_SENT = "sent"
}

@Serializable
private class PageJson(
    val ok: Boolean? = null,
    val messages: List<MailJson>? = null,
    @SerialName("next_cursor") val nextCursor: String = "",
    val unreadable: Int = 0,
)

@Serializable
private class ReadJson(
    val ok: Boolean? = null,
    val read: MailJson? = null,
)

// a list's message, and Read's, which adds the fields at its end
@Serializable
private class MailJson(
    @SerialName("list_mail") val listMail: Boolean = false,
    val id: String = "",
    @SerialName("repo_id") val repoId: String? = null,
    val address: String = "",
    @SerialName("burner_label") val burnerLabel: String = "",
    @SerialName("time_millis") val timeMillis: Long = 0,
    val from: String = "",
    val subject: String = "",
    val snippet: String = "",
    @SerialName("attachment_count") val attachmentCount: Int = 0,
    val seen: Boolean? = null,
    val flagged: Boolean = false,
    val trash: Boolean = false,
    val archived: Boolean = false,
    val labels: List<String>? = null,
    val spam: Boolean? = null,
    @SerialName("spam_reason") val spamReason: String = "",
    @SerialName("spam_score") val spamScore: Int = 0,
    val verdict: String = "",
    @SerialName("tls_label") val tlsLabel: String = "",
    val code: String = "",
    val headers: List<HeaderJson>? = null,
    val text: String? = null,
    val attachments: List<AttachmentJson>? = null,
    @SerialName("tls_statement") val tlsStatement: String = "",
    @SerialName("reply_from") val replyFrom: String = "",
)

@Serializable
private class HeaderJson(
    val name: String = "",
    val value: String = "",
)

@Serializable
private class AttachmentJson(
    val name: String = "",
    val type: String = "",
    @SerialName("byte_count") val byteCount: Long = 0,
)

@Serializable
private class FlagJson(
    @SerialName("teach_failed") val teachFailed: Int = 0,
)
