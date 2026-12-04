package com.bringyour.network.ui.burner.compose

import com.bringyour.network.ui.burner.BurnerAddressKind
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerMessage
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.burnerNotMine
import com.bringyour.network.ui.burner.burnerText
import java.util.Locale

/*
 * A message as the person writes it: its addresses, its subject and its text,
 * and what an answer or a message sent on starts as. Plain functions, so the
 * JVM tests cover every case. The core judges what may be sent; what is
 * judged here is only what it could not read.
 */

/** What the person is doing. */
internal enum class BurnerComposeKind { NEW, REPLY, FORWARD }

/** Who a message goes to. */
internal enum class BurnerRecipientField { TO, CC, BCC }

/** One of To, Cc and Bcc: the addresses entered, and what is being typed after them. */
internal data class BurnerRecipients(
    val entered: List<String> = listOf(),
    val typed: String = "",
) {
    // what is being typed counts as entered: nobody has to finish it first
    val all: List<String> get() = burnerEntered(this).entered

    override fun toString(): String = "BurnerRecipients"
}

/** What the person wrote. Never logged: kept out of a crash report's text too. */
internal data class BurnerComposeForm(
    // "" while none is chosen
    val from: String = "",
    val to: BurnerRecipients = BurnerRecipients(),
    val cc: BurnerRecipients = BurnerRecipients(),
    val bcc: BurnerRecipients = BurnerRecipients(),
    val subject: String = "",
    val text: String = "",
) {
    val recipients: List<String> get() = (to.all + cc.all + bcc.all).distinctBy { burnerAddressKey(it) }

    override fun toString(): String = "BurnerComposeForm"
}

internal fun BurnerComposeForm.field(field: BurnerRecipientField): BurnerRecipients = when (field) {
    BurnerRecipientField.TO -> to
    BurnerRecipientField.CC -> cc
    BurnerRecipientField.BCC -> bcc
}

internal fun BurnerComposeForm.with(field: BurnerRecipientField, recipients: BurnerRecipients): BurnerComposeForm =
    when (field) {
        BurnerRecipientField.TO -> copy(to = recipients)
        BurnerRecipientField.CC -> copy(cc = recipients)
        BurnerRecipientField.BCC -> copy(bcc = recipients)
    }

/** The form with what is being typed entered, in every field. */
internal fun BurnerComposeForm.entered(): BurnerComposeForm =
    copy(to = burnerEntered(to), cc = burnerEntered(cc), bcc = burnerEntered(bcc))

/** The message to ask the sdk for, null while the form is not one it could take. */
internal fun burnerDraft(form: BurnerComposeForm, settings: BurnerComposeSettings): BurnerDraft? {
    val recipients = form.recipients
    if (form.from.isEmpty() || recipients.isEmpty() || settings.recipientMaxCount < recipients.size) {
        return null
    }
    if (!recipients.all { burnerIsAddress(it, settings) }) {
        return null
    }
    return BurnerDraft(
        from = form.from,
        to = form.to.all,
        cc = form.cc.all,
        bcc = form.bcc.all,
        subject = form.subject,
        text = form.text,
    )
}

/** Whether the person wrote anything into a form that started as [start]. An address to write from is no content. */
internal fun burnerWritten(form: BurnerComposeForm, start: BurnerComposeForm): Boolean =
    form.entered().copy(from = "") != start.entered().copy(from = "")

// what ends an address in a line of them
private const val BURNER_RECIPIENT_ENDS = ",;\n\r\t"

// what no address holds outside a quoted name, which the app does not take
private const val BURNER_NOT_IN_ADDRESS = "<>,;:\"()[]\\"

/**
 * What the person typed into a field of addresses: the addresses a comma, a
 * semicolon or a new line ended are entered, and so is one that a space
 * follows. The rest is still being typed.
 */
internal fun burnerTyped(recipients: BurnerRecipients, text: String): BurnerRecipients {
    val last = burnerLastEnd(text)
    val rest = if (last < 0) text else text.substring(last + 1)
    val done = if (last < 0) listOf() else burnerRecipientsIn(text.substring(0, last))
    val entered = recipients.copy(entered = burnerAdded(recipients.entered, done), typed = rest.trimStart())
    val word = rest.trim()
    // a space after an address ends it; one inside a name does not
    return if (rest.lastOrNull()?.isWhitespace() == true && '@' in word && ' ' !in word) burnerEntered(entered) else entered
}

/** [recipients] with what is being typed entered. */
internal fun burnerEntered(recipients: BurnerRecipients): BurnerRecipients = BurnerRecipients(
    entered = burnerAdded(recipients.entered, burnerRecipientsIn(recipients.typed)),
    typed = "",
)

internal fun burnerRemoved(recipients: BurnerRecipients, address: String): BurnerRecipients =
    recipients.copy(entered = recipients.entered.filter { it != address })

private fun burnerAdded(held: List<String>, more: List<String>): List<String> =
    (held + more).distinctBy { burnerAddressKey(it) }

/** One spelling for the addresses a mail server takes as one: a domain has no capitals. */
internal fun burnerAddressKey(address: String): String =
    if ('@' in address) address.substringBeforeLast('@') + "@" + burnerAddressDomain(address) else address

/** The domain of an address, as the sdk names it. */
internal fun burnerAddressDomain(address: String): String =
    address.substringAfterLast('@', "").lowercase(Locale.ROOT)

/**
 * The addresses in a line of them, as a person types or pastes one or a
 * message's own fields hold it: the names beside them are dropped. Text that
 * is no address is kept as it is, so the person sees what is wrong with it.
 */
internal fun burnerRecipientsIn(text: String): List<String> {
    val found = mutableListOf<String>()
    for (part in burnerParts(text)) {
        val line = burnerRecipientText(part)
        val open = line.lastIndexOf('<')
        val close = line.indexOf('>', open + 1)
        val address = if (0 <= open && open < close) line.substring(open + 1, close).trim() else line
        val words = address.split(' ').filter { it.isNotEmpty() }
        // addresses with nothing but a space between them
        found.addAll(if (1 < words.size && words.all { '@' in it }) words else listOf(address))
    }
    return found.filter { it.isNotEmpty() }
}

/** Whether a mail server could read it as an address. Whether it exists is not known before a send. */
internal fun burnerIsAddress(text: String, settings: BurnerComposeSettings): Boolean {
    val local = text.substringBeforeLast('@', "")
    val labels = text.substringAfterLast('@', "").split('.')
    return local.isNotEmpty() && '@' !in local &&
        // a domain no dot is in takes no mail
        1 < labels.size && labels.none { it.isEmpty() } &&
        text.none { it.isWhitespace() || it.isISOControl() || it in BURNER_NOT_IN_ADDRESS } &&
        text.toByteArray(Charsets.UTF_8).size <= settings.addressMaxByteCount
}

// the last mark that ends an address, outside a quoted name and an address in
// angle brackets, -1 for none
private fun burnerLastEnd(text: String): Int {
    var last = -1
    burnerEnds(text) { last = it }
    return last
}

private fun burnerParts(text: String): List<String> {
    val parts = mutableListOf<String>()
    var start = 0
    burnerEnds(text) { end ->
        parts.add(text.substring(start, end))
        start = end + 1
    }
    parts.add(text.substring(start))
    return parts
}

// each mark that ends an address. A quote or a bracket that is never closed
// hides none of them
private fun burnerEnds(text: String, end: (index: Int) -> Unit) {
    var index = 0
    while (index < text.length) {
        when (val character = text[index]) {
            '"' -> text.indexOf('"', index + 1).let { if (0 <= it) index = it }
            '<' -> text.indexOf('>', index + 1).let { if (0 <= it) index = it }
            in BURNER_RECIPIENT_ENDS -> end(index)
            else -> Unit
        }
        index += 1
    }
}

// an address on one line, without the marks nobody sees: one that only looks
// like another is not it
private fun burnerRecipientText(text: String): String =
    burnerLine(text).filterNot { Character.getType(it) == Character.FORMAT.toInt() }.trim()

/** A subject as it may be written: one line, within the core's bound. */
internal fun burnerSubject(text: String, settings: BurnerComposeSettings): String {
    val line = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")
    var end = 0
    var byteCount = 0
    while (end < line.length) {
        val point = line.codePointAt(end)
        byteCount += String(Character.toChars(point)).toByteArray(Charsets.UTF_8).size
        if (settings.subjectMaxByteCount < byteCount) {
            break
        }
        end += Character.charCount(point)
    }
    return line.substring(0, end)
}

/**
 * The addresses a message can go out from: the person's own, the groups they
 * are in, and admin@ for Owners and Admins, who alone see it in a team
 * (Q-UI-5). Whether this device may send as one is the core's to say, and its
 * check says it while the person writes.
 */
internal fun burnerFroms(book: BurnerBook): List<String> {
    if (burnerNotMine(book) != null) {
        return listOf()
    }
    val administers = book.people.any { it.me && it.ownerOrAdmin }
    val own = book.addresses.filter { it.mine && it.kind == BurnerAddressKind.ID }
    val groups = if (BurnerBookPart.GROUPS in book.unavailable) {
        listOf()
    } else {
        book.groups.filter { group -> group.members.any { it.me } }
    }
    val admin = book.addresses.filter { it.kind == BurnerAddressKind.ADMIN && (it.mine || administers) }
    return (own.map { it.address } + groups.map { it.address } + admin.map { it.address }).distinct()
}

/**
 * The address to fill in, "" where the person has to say: the one the screen
 * was opened for, the only one there is, or the one last written from. Which
 * of several is their main one the sdk does not say (AN-53).
 */
internal fun burnerDefaultFrom(froms: List<String>, asked: String, last: String): String = when {
    asked in froms -> asked
    froms.size == 1 -> froms.single()
    last in froms -> last
    else -> ""
}

/** The words an answer and a message sent on begin with, in the person's language. */
internal interface BurnerQuoteWords {
    // "On <when>, <who> wrote:"
    fun wrote(message: BurnerMessage): String

    // "Forwarded message"
    fun forwarded(): String
}

/** What an answer to [message] starts as. */
internal fun burnerReplyForm(message: BurnerMessage, words: BurnerQuoteWords, settings: BurnerComposeSettings): BurnerComposeForm {
    fun addresses(name: String) =
        message.headers.filter { it.name.equals(name, ignoreCase = true) }.flatMap { burnerRecipientsIn(it.value) }
            .filter { burnerIsAddress(it, settings) }

    // an answer to what the person sent goes to whom they sent it
    val to = if (message.mail.sent) {
        addresses("To")
    } else {
        addresses("Reply-To").ifEmpty { addresses("From") }
            .ifEmpty { burnerRecipientsIn(message.mail.from).filter { burnerIsAddress(it, settings) } }
    }
    return BurnerComposeForm(
        from = message.replyFrom,
        to = BurnerRecipients(entered = to.distinctBy { burnerAddressKey(it) }),
        subject = burnerMarkedSubject("Re:", message.mail.subject, settings),
        text = "\n\n" + words.wrote(message) + "\n" + burnerQuote(message.text, settings),
    )
}

/** What [message] sent on starts as. The person says to whom, and from which address. */
internal fun burnerForwardForm(message: BurnerMessage, words: BurnerQuoteWords, settings: BurnerComposeSettings): BurnerComposeForm {
    val headers = BURNER_FORWARD_HEADERS.flatMap { name ->
        message.headers.filter { it.name.equals(name, ignoreCase = true) }.take(1)
    }.map { burnerLine(it.name) + ": " + burnerLine(it.value) }
    val lines = listOf("---------- " + words.forwarded() + " ----------") + headers
    return BurnerComposeForm(
        subject = burnerMarkedSubject("Fwd:", message.mail.subject, settings),
        text = "\n\n" + lines.joinToString("\n") + "\n\n" + burnerCut(burnerText(message.text).trim(), settings),
    )
}

// the fields a message sent on names, by their own names, which no language changes
private val BURNER_FORWARD_HEADERS = listOf("From", "Date", "Subject", "To", "Cc")

// a subject with its mark, which every mail app reads and none translates. One
// that has it keeps it alone
private fun burnerMarkedSubject(mark: String, subject: String, settings: BurnerComposeSettings): String {
    val line = burnerLine(subject)
    return burnerSubject(if (line.startsWith(mark, ignoreCase = true)) line else "$mark $line".trim(), settings)
}

private fun burnerQuote(text: String, settings: BurnerComposeSettings): String =
    burnerCut(burnerText(text).trim(), settings).lines().joinToString("\n") { line ->
        when {
            line.startsWith(">") -> ">$line"
            line.isBlank() -> ">"
            else -> "> $line"
        }
    }

// as much of a text as is quoted, with a mark where it goes on
private fun burnerCut(text: String, settings: BurnerComposeSettings): String {
    if (text.length <= settings.quoteMaxCharCount) {
        return text
    }
    // a letter made of two is never cut in half
    val end = if (text[settings.quoteMaxCharCount - 1].isHighSurrogate()) settings.quoteMaxCharCount - 1 else settings.quoteMaxCharCount
    return text.substring(0, end).trimEnd() + "\n…"
}
