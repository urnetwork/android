package com.bringyour.network.ui.burner

/**
 * What the mail screens (B3, B4, B12, B20) ask of one open Sidecar: its
 * Mail's Inbox(), and its Book() for the addresses (the sdk's
 * sidecar_mail_inbox.go and sidecar_mail_book.go). Every call returns at once
 * and answers once, on any thread.
 *
 * Nothing here names a `com.bringyour.sdk` type, so a JVM test drives the
 * screens over a fake.
 */
internal interface BurnerMailController : BurnerSource {
    // the addresses and groups: the lists' names and chips
    fun book(answer: (BurnerRead<BurnerBook>) -> Unit)

    // the unread counts
    fun unread(answer: (BurnerRead<BurnerUnread>) -> Unit)

    // one page of a list, newest first
    fun list(request: BurnerListRequest, answer: (BurnerRead<BurnerMailPage>) -> Unit)

    // one message. Reading marks nothing
    fun read(id: String, answer: (BurnerRead<BurnerMessage>) -> Unit)
}

/** The folders of one inbox, as the sdk's List names them. */
internal enum class BurnerFolder(val word: String) {
    INBOX("inbox"),
    SENT("sent"),
    SPAM("spam"),
    ARCHIVE("archive"),
    TRASH("trash"),
}

/** One page to ask for. */
internal data class BurnerListRequest(
    val folder: BurnerFolder,
    // the mail that landed here, "" for every inbox and group but the
    // categories (Q-UI-7)
    val address: String,
    // where an earlier page ended, "" for the newest
    val cursor: String,
    val limit: Int,
    val burnerLabel: String? = null,
)

/** List. */
internal data class BurnerMailPage(
    val mail: List<BurnerMail>,
    // what the next page is asked for with, "" after the last
    val nextCursor: String,
    // there is mail here the sdk could not read, which it lists nowhere
    val unreadable: Boolean,
)

/** Filters a native address page without changing its traversal cursor. */
internal fun BurnerMailPage.forGroup(address: String, repoId: String): BurnerMailPage {
    val landedHere = mail.filter { it.address.equals(address, ignoreCase = true) }
    return copy(
        mail = landedHere.filter { repoId.isNotBlank() && it.repoId.equals(repoId, ignoreCase = true) },
        unreadable = unreadable || landedHere.any { it.repoId.isBlank() },
    )
}

/** What the receiver says of how a message came (§15.5). */
internal enum class BurnerLabel {
    VALIDATED,
    OPPORTUNISTIC,

    // a device of this network signed it
    MEMBER,

    // a copy of what was sent, which nobody received
    NONE,

    // a word the app does not know: never shown as one it does
    UNKNOWN,
}

/** Why a message is in Spam. */
internal enum class BurnerSpamReason {
    // the person said so
    VERDICT,

    // its sender's check failed
    SENDER_CHECK,

    // the mailbox's filter
    FILTER,

    // a reason the app does not know
    UNKNOWN,
}

/** What the person said of a message. */
internal enum class BurnerVerdict(val word: String) {
    NONE("none"),
    SPAM("spam"),
    NOT_SPAM("not_spam"),
}

/**
 * One message as a list names it. Never logged: its text is kept out of a
 * crash report's too.
 */
internal data class BurnerMail(
    // <yyyymm>/<message id>
    val id: String,
    // where it landed
    val address: String,
    // the category's label, "" for an inbox or a group
    val burnerLabel: String,
    val timeMillis: Long,
    val from: String,
    val subject: String,
    // the text's start
    val snippet: String,
    val attachmentCount: Int,
    val seen: Boolean,
    val flagged: Boolean,
    val trash: Boolean,
    val archived: Boolean,
    // a copy of what the person sent
    val sent: Boolean,
    val spam: Boolean,
    // null for one that is not spam
    val spamReason: BurnerSpamReason?,
    // how sure the filter was, in thousandths
    val spamScore: Int,
    val verdict: BurnerVerdict,
    val label: BurnerLabel,
    // a sign-in code the receiver found in it, "" for none
    val code: String,
    // the repo that holds this row, "" where it was not given
    val repoId: String = "",
) {
    override fun toString(): String = "BurnerMail"
}

/** One message as Read answers it: its text alone, so no picture in it is fetched (Q-UI-21). */
internal data class BurnerMessage(
    val mail: BurnerMail,
    val headers: List<BurnerHeader>,
    val text: String,
    val attachments: List<BurnerAttachment>,
    // the sdk's words on what the label rests on
    val labelStatement: String,
    // the address a reply goes out from, "" for none
    val replyFrom: String,
    val listMail: Boolean = false,
) {
    override fun toString(): String = "BurnerMessage"
}

/** One header field of a message, one line. */
internal data class BurnerHeader(val name: String, val value: String) {
    override fun toString(): String = "BurnerHeader"
}

/** What an attachment is. Its bytes are nowhere here: no call reads them (AN-62). */
internal data class BurnerAttachment(val name: String, val type: String, val byteCount: Long) {
    override fun toString(): String = "BurnerAttachment"
}

/** What a change sets of a message. Null keeps what it has. */
internal data class BurnerFlags(
    val seen: Boolean? = null,
    val flagged: Boolean? = null,
    val trash: Boolean? = null,
    val archive: Boolean? = null,
    val verdict: BurnerVerdict? = null,
)
