package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarStateWords
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/*
 * The lists of mail as data (DESIGN-UI.md B3, B4, B20): what a list shows for
 * the host's state and what the sdk answered. Plain functions, so the JVM
 * tests cover every state; BurnerMailListScreenModel holds the facts and the
 * screen draws the result. What the sdk did not say is left out, never shown
 * as 0 or as nothing.
 */

/** Which list a screen shows. */
internal sealed interface BurnerMailPlace {
    // B3: every inbox and group together, the categories left out (Q-UI-7)
    data object AllInboxes : BurnerMailPlace

    // B4 and B20: one inbox, with its folders
    data class Inbox(val address: String, val fromGroup: Boolean = false, val groupRepoId: String = "") : BurnerMailPlace {
        val groupScoped: Boolean get() = fromGroup || groupRepoId.isNotEmpty()

        fun matchesGroup(book: BurnerBook): Boolean = groupRepoId.isNotBlank() &&
            BurnerBookPart.GROUPS !in book.unavailable && book.groups.any {
                it.address.equals(address, ignoreCase = true) && it.repoId.equals(groupRepoId, ignoreCase = true)
            }
    }

    // B14: every address under the category's burner label
    data class Category(val label: String) : BurnerMailPlace
}

/** What a list's screen knows. */
internal data class BurnerMailFacts(
    val host: SidecarHostState,
    // a controller is open, so reads can run
    val open: Boolean,
    // the sdk has no mail yet, and the screen still waits for it
    val waitsForMail: Boolean,
    val place: BurnerMailPlace,
    val folder: BurnerFolder,
    // the address All inboxes is narrowed to, "" for every one
    val chip: String,
    val book: BurnerBook?,
    val unread: BurnerLoad<BurnerUnread>,
    // null before the list's first page
    val mail: List<BurnerMail>?,
    val unreadable: Boolean,
    // why the last read of the list's newest mail failed, null where it did not
    val failure: BurnerFailure?,
    val more: BurnerMore,
    val nowMillis: Long,
    val zone: ZoneId,
)

/** The mail past what the list holds. */
internal sealed interface BurnerMore {
    // the list ends here
    data object End : BurnerMore

    // there is more, read as the list nears its end
    data object Ready : BurnerMore

    data object Loading : BurnerMore

    data class Failed(val message: String) : BurnerMore

    // several pages held none of this list's mail: the person says whether to
    // look further back
    data object Paused : BurnerMore
}

/** What fills a list's screen. */
internal sealed interface BurnerMailBody {
    // Burner cannot run where the host stands: the host's words for a person
    data class Host(val words: SidecarStateWords) : BurnerMailBody

    data object Loading : BurnerMailBody

    // this device's mail did not start; the sdk gives no reason
    data object NotReady : BurnerMailBody

    data object GroupUnavailable : BurnerMailBody

    // the list could not be read; the sdk's message
    data class Failed(val message: String) : BurnerMailBody

    // the network has no mail, or the person no mailbox: the sdk's message
    data class MailOff(val message: String) : BurnerMailBody

    data class Mail(val list: BurnerMailList) : BurnerMailBody
}

internal data class BurnerMailList(
    val sections: List<BurnerMailSection>,
    val more: BurnerMore,
    // there is mail here this device could not read
    val unreadable: Boolean,
) {
    val rows: List<BurnerMailRow> get() = sections.flatMap { it.rows }

    // nothing here, and nothing more to look for
    val empty: Boolean get() = sections.isEmpty() && more == BurnerMore.End && !unreadable
}

/** The mail of one day, or of one stretch of days. */
internal data class BurnerMailSection(val day: BurnerDay, val rows: List<BurnerMailRow>)

/** When a message came, as a list groups it. */
internal sealed interface BurnerDay {
    data object Today : BurnerDay

    data object Yesterday : BurnerDay

    data object Week : BurnerDay

    data class Month(val year: Int, val month: Int) : BurnerDay
}

/** One message in a list. Never logged. */
internal data class BurnerMailRow(
    val id: String,
    val sender: BurnerSender,
    val subject: String,
    val snippet: String,
    val timeMillis: Long,
    val day: BurnerDay,
    val unread: Boolean,
    val flagged: Boolean,
    val attachmentCount: Int,
    // where it landed, "" in a list of one address
    val tag: String,
    val label: BurnerLabel,
    // a sign-in code, "" for none
    val code: String,
    // why it is here, in Spam alone
    val spam: BurnerSpamLine?,
) {
    override fun toString(): String = "BurnerMailRow"
}

/** Who a message says it is from. */
internal data class BurnerSender(
    // "" where it gives none
    val name: String,
    val address: String,
    // what the circle before it shows, "" for nothing
    val initial: String,
    // the circle's color, among BurnerMailSettings.senderColorCount
    val color: Int,
) {
    // "" where the message names nobody
    val shown: String get() = name.ifEmpty { address }

    override fun toString(): String = "BurnerSender"
}

/** Why a message is in Spam. */
internal data class BurnerSpamLine(
    val reason: BurnerSpamReason,
    // how sure the filter was, 1 for certain; null for any other reason
    val sure: BigDecimal?,
)

/** What a list's screen is called. */
internal data class BurnerMailTitle(
    // the inbox's name, "" for All inboxes
    val name: String,
    // what the inbox is, null where that is not known
    val kind: BurnerInboxKind?,
    val unread: BurnerCount?,
    // false: no receiver takes its mail
    val receives: Boolean,
)

/** One address All inboxes can be narrowed to. */
internal data class BurnerMailChip(val address: String, val name: String)

/** What fills the screen for [facts]. */
internal fun burnerMailBody(facts: BurnerMailFacts, settings: BurnerMailSettings): BurnerMailBody {
    val words = BurnerMailBody.Host(sidecarStateWords(facts.host))
    if (!sidecarSurfaceShows(facts.host)) {
        return words
    }
    val inbox = facts.place as? BurnerMailPlace.Inbox
    if (inbox?.groupScoped == true &&
        (inbox.groupRepoId.isBlank() || facts.book?.let { !inbox.matchesGroup(it) } == true)
    ) {
        return BurnerMailBody.GroupUnavailable
    }
    val mail = facts.mail
        ?: return when {
            !facts.open && facts.host != SidecarHostState.Online -> words
            !facts.open || facts.waitsForMail -> BurnerMailBody.Loading
            facts.failure == null -> BurnerMailBody.Loading
            facts.failure.code == BurnerFailure.CODE_NO_MAIL -> BurnerMailBody.NotReady
            facts.failure.code == BurnerFailure.CODE_NO_MAILBOX -> BurnerMailBody.MailOff(facts.failure.message)
            else -> BurnerMailBody.Failed(facts.failure.message)
        }
    return BurnerMailBody.Mail(
        BurnerMailList(
            sections = burnerMailSections(mail, facts, settings),
            more = facts.more,
            unreadable = facts.unreadable,
        ),
    )
}

/** The line above the list while something keeps it from being current. */
internal fun burnerMailBanner(facts: BurnerMailFacts, body: BurnerMailBody): BurnerBanner? = when {
    body !is BurnerMailBody.Mail -> null
    facts.host != SidecarHostState.Online -> BurnerBanner.Host(sidecarStateWords(facts.host))
    facts.failure == null || facts.waitsForMail -> null
    else -> BurnerBanner.Stale(facts.failure.message)
}

/** What the list's screen is called. */
internal fun burnerMailTitle(facts: BurnerMailFacts, settings: BurnerMailSettings): BurnerMailTitle {
    val category = facts.place as? BurnerMailPlace.Category
    if (category != null) {
        val listed = facts.book?.categories?.firstOrNull { it.label == category.label }
        val unread = (facts.unread as? BurnerLoad.Read)?.value
        return BurnerMailTitle(
            name = listed?.sites?.firstOrNull()?.let(::burnerSiteName)?.ifEmpty { category.label } ?: category.label,
            kind = null,
            unread = unread?.takeIf { facts.folder == BurnerFolder.INBOX }?.let {
                burnerCount(it.categories[category.label] ?: 0, it.complete, settings.home)
            },
            receives = listed?.state != BurnerCategoryState.PAUSED && listed?.state != BurnerCategoryState.BURNED,
        )
    }
    val address = burnerMailAddress(facts.place, facts.chip)
    val unread = (facts.unread as? BurnerLoad.Read)?.value
    val count = when {
        // the counts are the Inbox folder's
        facts.folder != BurnerFolder.INBOX -> null
        (facts.place as? BurnerMailPlace.Inbox)?.groupScoped == true -> null
        address.isNotEmpty() -> burnerAddressCount(address, facts.unread, settings.home)
        else -> unread?.let { burnerCount(it.inboxes, it.complete, settings.home) }
    }
    val inbox = (facts.place as? BurnerMailPlace.Inbox)?.address
        ?: return BurnerMailTitle(name = "", kind = null, unread = count, receives = true)
    val row = facts.book
        ?.takeIf { burnerNotMine(it) == null }
        ?.let { book -> burnerInboxRows(book, facts.unread, settings.home).firstOrNull { it.address == inbox } }
    return BurnerMailTitle(
        name = burnerInboxName(inbox, facts.book),
        kind = row?.kind,
        unread = count,
        receives = row?.receives ?: true,
    )
}

/**
 * The addresses All inboxes can be narrowed to: the inboxes and groups
 * Burner's home lists. None while there is only one, which is the whole list.
 */
internal fun burnerMailChips(facts: BurnerMailFacts, settings: BurnerMailSettings): List<BurnerMailChip> {
    val book = facts.book ?: return listOf()
    if (facts.place != BurnerMailPlace.AllInboxes || burnerNotMine(book) != null) {
        return listOf()
    }
    val inboxes = burnerInboxRows(book, facts.unread, settings.home).map { it.address }.filter { it.isNotEmpty() }
    val groups = if (BurnerBookPart.GROUPS in book.unavailable) {
        listOf()
    } else {
        burnerGroupRows(book, facts.unread, settings.home).map { it.address }
    }
    val addresses = (inboxes + groups).distinct()
    return if (addresses.size < 2) listOf() else addresses.map { BurnerMailChip(it, burnerInboxName(it, book)) }
}

/** The one address a list is of, "" for every inbox and group. */
internal fun burnerMailAddress(place: BurnerMailPlace, chip: String): String = when (place) {
    BurnerMailPlace.AllInboxes -> chip
    is BurnerMailPlace.Inbox -> place.address
    is BurnerMailPlace.Category -> ""
}

/** An address as its inbox is called: "sam@" under the network's own domain, whole under any other. */
internal fun burnerInboxName(address: String, book: BurnerBook?): String {
    val short = burnerShortAddress(address, book?.let { burnerZone(it) }.orEmpty())
    return if (short == address) address else "$short@"
}

/** The list's rows, grouped by when they came. */
internal fun burnerMailSections(
    mail: List<BurnerMail>,
    facts: BurnerMailFacts,
    settings: BurnerMailSettings,
): List<BurnerMailSection> {
    val tagged = burnerMailAddress(facts.place, facts.chip).isEmpty()
    val sections = mutableListOf<BurnerMailSection>()
    val rows = mutableListOf<BurnerMailRow>()
    // the list is newest first, so a day's mail stands together
    for (message in mail) {
        val day = burnerDay(message.timeMillis, facts.nowMillis, facts.zone, settings)
        if (rows.isNotEmpty() && rows.last().day != day) {
            sections.add(BurnerMailSection(rows.last().day, rows.toList()))
            rows.clear()
        }
        rows.add(
            BurnerMailRow(
                id = message.id,
                sender = burnerSender(message.from, settings),
                subject = burnerLine(message.subject),
                snippet = burnerLine(message.snippet),
                timeMillis = message.timeMillis,
                day = day,
                unread = !message.seen,
                flagged = message.flagged,
                attachmentCount = message.attachmentCount,
                tag = if (tagged) burnerInboxName(message.address, facts.book) else "",
                label = message.label,
                code = message.code,
                spam = if (facts.folder == BurnerFolder.SPAM) burnerSpamLine(message, settings) else null,
            ),
        )
    }
    if (rows.isNotEmpty()) {
        sections.add(BurnerMailSection(rows.last().day, rows.toList()))
    }
    return sections
}

/** When a message came, as a list groups it. A clock ahead of this device's reads as today. */
internal fun burnerDay(timeMillis: Long, nowMillis: Long, zone: ZoneId, settings: BurnerMailSettings): BurnerDay {
    val day: LocalDate = Instant.ofEpochMilli(timeMillis).atZone(zone).toLocalDate()
    val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    return when {
        !day.isBefore(today) -> BurnerDay.Today
        day == today.minusDays(1) -> BurnerDay.Yesterday
        today.minusDays(settings.weekDayCount.toLong()).isBefore(day) -> BurnerDay.Week
        else -> BurnerDay.Month(day.year, day.monthValue)
    }
}

/**
 * Who a message says it is from, out of "Dana <dana@sender.example>". The
 * name is the sender's own claim, so the address stays beside it wherever
 * there is room.
 */
internal fun burnerSender(from: String, settings: BurnerMailSettings): BurnerSender {
    val line = burnerLine(from)
    val open = line.lastIndexOf('<')
    val close = line.indexOf('>', open + 1)
    val named = 0 <= open && open < close
    val name = if (named) line.substring(0, open).trim().removeSurrounding("\"").trim() else ""
    val address = if (named) line.substring(open + 1, close).trim() else line
    val shown = name.ifEmpty { address }
    return BurnerSender(
        name = name,
        address = address,
        initial = burnerInitial(shown),
        color = Math.floorMod(address.lowercase(Locale.ROOT).hashCode(), settings.senderColorCount),
    )
}

// the first letter or digit of it, "" with none
private fun burnerInitial(text: String): String {
    var index = 0
    while (index < text.length) {
        val point = text.codePointAt(index)
        if (Character.isLetterOrDigit(point)) {
            return String(Character.toChars(point)).uppercase(Locale.ROOT)
        }
        index += Character.charCount(point)
    }
    return ""
}

/**
 * A sender's text on one line, without the marks that turn the text after
 * them around: a name that reads backwards could pass for another.
 */
internal fun burnerLine(text: String): String =
    burnerText(text).map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()

/** A sender's text without the marks that turn the text after them around. Its lines stay. */
internal fun burnerText(text: String): String =
    text.filterNot { it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }

/** Why a message is in Spam, null for one that is not. */
internal fun burnerSpamLine(mail: BurnerMail, settings: BurnerMailSettings): BurnerSpamLine? {
    val reason = mail.spamReason ?: return null
    return BurnerSpamLine(
        reason = reason,
        sure = if (reason == BurnerSpamReason.FILTER && 0 < mail.spamScore) {
            BigDecimal(mail.spamScore.coerceAtMost(settings.spamScoreWhole)).divide(BigDecimal(settings.spamScoreWhole))
        } else {
            null
        },
    )
}

/** How sure the filter was, in whole percent of [locale]'s form. Never rounded up: 100% is only for certain. */
internal fun burnerSureText(sure: BigDecimal, locale: Locale): String =
    NumberFormat.getPercentInstance(locale).apply {
        maximumFractionDigits = 0
        roundingMode = RoundingMode.DOWN
    }.format(sure)

/** [mail] as it will be once [flags] are set. A verdict taken back leaves it where it is: only the filter knows. */
internal fun burnerApplied(mail: BurnerMail, flags: BurnerFlags): BurnerMail = mail.copy(
    seen = flags.seen ?: mail.seen,
    flagged = flags.flagged ?: mail.flagged,
    trash = flags.trash ?: mail.trash,
    archived = flags.archive ?: mail.archived,
    verdict = flags.verdict ?: mail.verdict,
    spam = when (flags.verdict) {
        BurnerVerdict.SPAM -> true
        BurnerVerdict.NOT_SPAM -> false
        BurnerVerdict.NONE, null -> mail.spam
    },
    spamReason = when (flags.verdict) {
        BurnerVerdict.SPAM -> BurnerSpamReason.VERDICT
        BurnerVerdict.NOT_SPAM -> null
        BurnerVerdict.NONE, null -> mail.spamReason
    },
)

/**
 * Whether a message belongs in [folder], by the core's rule
 * (mailFolderHolds): trash first, then spam, take it from any other. The
 * screen asks only of a message the person just changed, to take it out of
 * the list at once; the next read says what is true.
 */
internal fun burnerInFolder(folder: BurnerFolder, mail: BurnerMail): Boolean = when {
    folder == BurnerFolder.TRASH -> mail.trash
    mail.trash -> false
    else -> when (folder) {
        BurnerFolder.INBOX -> !mail.spam && !mail.sent && !mail.archived
        BurnerFolder.SENT -> mail.sent
        BurnerFolder.SPAM -> mail.spam
        BurnerFolder.ARCHIVE -> !mail.spam && mail.archived
        BurnerFolder.TRASH -> true
    }
}

/** [held] with each change on its way as if it were done: a message that leaves [folder] is not in it. */
internal fun burnerChanged(held: List<BurnerMail>, changes: List<BurnerChange>, folder: BurnerFolder): List<BurnerMail> {
    if (changes.isEmpty()) {
        return held
    }
    return held.mapNotNull { mail ->
        val own = changes.filter { it.id == mail.id }
        if (own.isEmpty()) {
            mail
        } else {
            val changed = own.fold(mail) { applied, change -> burnerApplied(applied, change.flags) }
            // what was read or flagged stays where it is
            changed.takeIf { own.none { change -> burnerMoves(change.flags) } || burnerInFolder(folder, it) }
        }
    }
}

/** Whether [flags] can take a message to another folder. */
internal fun burnerMoves(flags: BurnerFlags): Boolean =
    flags.trash != null || flags.archive != null || flags.verdict != null

/** A list's mail and where its next page starts, after its newest mail was read again. */
internal data class BurnerReread(val mail: List<BurnerMail>, val nextCursor: String)

/**
 * The list once its newest mail was read again as [page]. What the person
 * scrolled to past the page's end stays as it was, so the list never jumps
 * from under them. A page with none of the list's mail says nothing of what
 * was found further back, so that stays too.
 */
internal fun burnerReread(held: List<BurnerMail>, heldCursor: String, page: BurnerMailPage): BurnerReread {
    val fresh = page.mail.distinctBy { it.id }
    val last = fresh.lastOrNull()
    if (page.nextCursor.isEmpty()) {
        return BurnerReread(fresh, page.nextCursor)
    }
    if (last == null) {
        return if (held.isEmpty()) BurnerReread(fresh, page.nextCursor) else BurnerReread(held, heldCursor)
    }
    val end = held.indexOfFirst { it.id == last.id }
    val past = if (0 <= end) held.drop(end + 1) else held.filter { it.timeMillis < last.timeMillis }
    val ids = fresh.mapTo(mutableSetOf()) { it.id }
    val tail = past.filter { it.id !in ids }
    return if (tail.isEmpty()) BurnerReread(fresh, page.nextCursor) else BurnerReread(fresh + tail, heldCursor)
}

/** The messages beside one in the list it was opened from. */
internal data class BurnerNeighbors(val newer: String?, val older: String?)

internal fun burnerNeighbors(list: List<BurnerMail>, id: String): BurnerNeighbors {
    val index = list.indexOfFirst { it.id == id }
    return if (index < 0) {
        BurnerNeighbors(newer = null, older = null)
    } else {
        BurnerNeighbors(newer = list.getOrNull(index - 1)?.id, older = list.getOrNull(index + 1)?.id)
    }
}
