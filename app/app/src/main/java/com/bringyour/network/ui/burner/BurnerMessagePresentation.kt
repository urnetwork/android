package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarStateWords
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import java.net.IDN
import java.net.URI
import java.util.Locale

/*
 * One message as data (DESIGN-UI.md B12). Plain functions, so the JVM tests
 * cover every state; BurnerMessageScreenModel holds the facts and the screen
 * draws the result.
 */

/** What the message's screen knows. */
internal data class BurnerMessageFacts(
    val host: SidecarHostState,
    // a controller is open, so reads can run
    val open: Boolean,
    // the sdk has no mail yet, and the screen still waits for it
    val waitsForMail: Boolean,
    // null before the message was read
    val message: BurnerMessage?,
    // why the last read failed, null where it did not
    val failure: BurnerFailure?,
    val neighbors: BurnerNeighbors,
)

/** What fills the message's screen. */
internal sealed interface BurnerMessageBody {
    // Burner cannot run where the host stands: the host's words for a person
    data class Host(val words: SidecarStateWords) : BurnerMessageBody

    data object Loading : BurnerMessageBody

    // this device's mail did not start; the sdk gives no reason
    data object NotReady : BurnerMessageBody

    // it could not be read; the sdk's message
    data class Failed(val message: String) : BurnerMessageBody

    // this device holds no such message, or no longer
    data object Gone : BurnerMessageBody

    data class Message(val view: BurnerMessageView) : BurnerMessageBody
}

/** B12. Never logged. */
internal data class BurnerMessageView(
    val subject: String,
    val sender: BurnerSender,
    // where it landed
    val address: String,
    val timeMillis: Long,
    // the category it landed in, by its label, "" for an inbox or a group
    val category: String,
    val flagged: Boolean,
    val label: BurnerLabel,
    // the sdk's words on what the label rests on
    val labelStatement: String,
    // a sign-in code, "" for none
    val code: String,
    val text: String,
    val links: List<BurnerLink>,
    val attachments: List<BurnerAttachment>,
    val headers: List<BurnerHeader>,
    // the address a reply goes out from, "" for none
    val replyFrom: String,
    // why it is in Spam, null where it is not
    val spam: BurnerSpamLine?,
    val inTrash: Boolean,
    // what the person can do with it, in the order the bar shows them
    val bar: List<BurnerMessageAct>,
    // and in the menu
    val menu: List<BurnerMessageAct>,
    val received: Boolean = false,
    val listMail: Boolean = false,
) {
    override fun toString(): String = "BurnerMessageView"
}

/** What a person can do with a message. */
internal enum class BurnerMessageAct {
    REPLY,
    FORWARD,
    ARCHIVE,
    TO_INBOX,
    TRASH,
    PUT_BACK,
    NOT_SPAM,
    SPAM,
    FLAG,
    UNFLAG,
    UNREAD,
}

/** An address on the web in a message's text, as a tap may open it. */
internal data class BurnerLink(
    // where it stands in the text
    val start: Int,
    val end: Int,
    val url: String,
    // whose it is, in the letters addresses are made of
    val host: String,
) {
    override fun toString(): String = "BurnerLink"
}

/** What fills the screen for [facts]. */
internal fun burnerMessageBody(facts: BurnerMessageFacts, settings: BurnerMailSettings): BurnerMessageBody {
    val words = BurnerMessageBody.Host(sidecarStateWords(facts.host))
    if (!sidecarSurfaceShows(facts.host)) {
        return words
    }
    if (facts.failure?.code == BurnerFailure.CODE_INVALID) {
        return BurnerMessageBody.Gone
    }
    val message = facts.message
        ?: return when {
            !facts.open && facts.host != SidecarHostState.Online -> words
            !facts.open || facts.waitsForMail -> BurnerMessageBody.Loading
            facts.failure == null -> BurnerMessageBody.Loading
            facts.failure.code == BurnerFailure.CODE_NO_MAIL -> BurnerMessageBody.NotReady
            else -> BurnerMessageBody.Failed(facts.failure.message)
        }
    return BurnerMessageBody.Message(burnerMessageView(message, settings))
}

/** The line above the message while something keeps it from being current. */
internal fun burnerMessageBanner(facts: BurnerMessageFacts, body: BurnerMessageBody): BurnerBanner? = when {
    body !is BurnerMessageBody.Message -> null
    facts.host != SidecarHostState.Online -> BurnerBanner.Host(sidecarStateWords(facts.host))
    facts.failure == null || facts.waitsForMail -> null
    else -> BurnerBanner.Stale(facts.failure.message)
}

internal fun burnerMessageView(message: BurnerMessage, settings: BurnerMailSettings): BurnerMessageView {
    val mail = message.mail
    val text = burnerText(message.text).trim()
    return BurnerMessageView(
        subject = burnerLine(mail.subject),
        sender = burnerSender(mail.from, settings),
        address = mail.address,
        timeMillis = mail.timeMillis,
        category = mail.burnerLabel,
        flagged = mail.flagged,
        label = mail.label,
        labelStatement = message.labelStatement,
        code = mail.code,
        text = text,
        links = burnerLinks(text, settings),
        attachments = message.attachments.map { it.copy(name = burnerLine(it.name), type = burnerLine(it.type)) },
        headers = message.headers.filter { it.name in BURNER_HEADERS }
            .map { BurnerHeader(it.name, burnerLine(it.value)) }
            .filter { it.value.isNotEmpty() },
        replyFrom = message.replyFrom,
        spam = burnerSpamLine(mail, settings),
        inTrash = mail.trash,
        bar = burnerMessageBar(mail, canReply = message.replyFrom.isNotEmpty()),
        menu = burnerMessageMenu(mail),
        received = !mail.sent && mail.burnerLabel.isEmpty(),
        listMail = message.listMail,
    )
}

// the header fields a person can make sense of, by their own names
private val BURNER_HEADERS = setOf("From", "Sender", "Reply-To", "To", "Cc", "Date")

/** What the bar under a message offers. */
internal fun burnerMessageBar(mail: BurnerMail, canReply: Boolean): List<BurnerMessageAct> = when {
    mail.trash -> listOf(BurnerMessageAct.PUT_BACK)
    mail.spam -> listOf(BurnerMessageAct.NOT_SPAM, BurnerMessageAct.TRASH)
    else -> listOfNotNull(
        BurnerMessageAct.REPLY.takeIf { canReply },
        BurnerMessageAct.FORWARD,
        // a copy of what was sent is in no inbox to be archived from
        when {
            mail.archived -> BurnerMessageAct.TO_INBOX
            mail.sent -> null
            else -> BurnerMessageAct.ARCHIVE
        },
        BurnerMessageAct.TRASH,
    )
}

/** What the menu of a message offers. */
internal fun burnerMessageMenu(mail: BurnerMail): List<BurnerMessageAct> = listOfNotNull(
    if (mail.flagged) BurnerMessageAct.UNFLAG else BurnerMessageAct.FLAG,
    BurnerMessageAct.UNREAD,
    BurnerMessageAct.SPAM.takeIf { !mail.spam && !mail.sent && !mail.trash },
)

/** The change an act makes of a message, null for one that opens another screen. */
internal fun burnerChangeKind(act: BurnerMessageAct): BurnerChangeKind? = when (act) {
    BurnerMessageAct.REPLY, BurnerMessageAct.FORWARD -> null
    BurnerMessageAct.ARCHIVE -> BurnerChangeKind.ARCHIVE
    BurnerMessageAct.TO_INBOX -> BurnerChangeKind.TO_INBOX
    BurnerMessageAct.TRASH -> BurnerChangeKind.TRASH
    BurnerMessageAct.PUT_BACK -> BurnerChangeKind.PUT_BACK
    BurnerMessageAct.NOT_SPAM -> BurnerChangeKind.NOT_SPAM
    BurnerMessageAct.SPAM -> BurnerChangeKind.SPAM
    BurnerMessageAct.FLAG -> BurnerChangeKind.FLAG
    BurnerMessageAct.UNFLAG -> BurnerChangeKind.UNFLAG
    BurnerMessageAct.UNREAD -> BurnerChangeKind.UNSEEN
}

/** Whether an act is done with the message: its screen goes back to the list. */
internal fun burnerActLeaves(act: BurnerMessageAct): Boolean = when (act) {
    BurnerMessageAct.ARCHIVE,
    BurnerMessageAct.TO_INBOX,
    BurnerMessageAct.TRASH,
    BurnerMessageAct.PUT_BACK,
    BurnerMessageAct.NOT_SPAM,
    BurnerMessageAct.SPAM,
    BurnerMessageAct.UNREAD -> true
    BurnerMessageAct.REPLY,
    BurnerMessageAct.FORWARD,
    BurnerMessageAct.FLAG,
    BurnerMessageAct.UNFLAG -> false
}

/**
 * The addresses on the web in a message's text. An address is one the person
 * can judge before it opens: http or https, with a host, with no name and
 * password before it (which make one host look like another) and no longer
 * than the settings' bound. Anything else stays plain text.
 */
internal fun burnerLinks(text: String, settings: BurnerMailSettings): List<BurnerLink> =
    BURNER_LINK.findAll(text).mapNotNull { match ->
        val url = burnerLinkEnd(match.value)
        val host = burnerLinkHost(url)
        if (host.isEmpty() || settings.linkMaxCharCount < url.length) {
            null
        } else {
            BurnerLink(start = match.range.first, end = match.range.first + url.length, url = url, host = host)
        }
    }.toList()

private val BURNER_LINK = Regex("""\bhttps?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

// what ends a sentence rather than the address in it
private const val BURNER_LINK_ENDS = ".,;:!?'*_"

private fun burnerLinkEnd(found: String): String {
    var url = found
    while (url.isNotEmpty()) {
        val last = url.last()
        val open = when (last) {
            ')' -> '('
            ']' -> '['
            '}' -> '{'
            else -> null
        }
        val ends = when {
            // a bracket the address did not open closes the text around it
            open != null -> url.count { it == open } < url.count { it == last }
            else -> last in BURNER_LINK_ENDS
        }
        if (!ends) {
            break
        }
        url = url.dropLast(1)
    }
    return url
}

// whose address it is, "" for one that is not plainly anyone's
private fun burnerLinkHost(url: String): String = try {
    val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    if (authority.contains('@') || authority.contains('%') || authority.contains('\\')) {
        ""
    } else {
        // letters that only look like others become the code they stand for
        val ascii = IDN.toASCII(authority.substringBefore(':')).lowercase(Locale.ROOT)
        URI("https", ascii, "/", null).host.orEmpty()
    }
} catch (e: Exception) {
    ""
}
