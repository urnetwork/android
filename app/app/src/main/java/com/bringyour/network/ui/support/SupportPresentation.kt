package com.bringyour.network.ui.support

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarStateWords
import com.bringyour.network.sidecar.sidecarStateWords
import java.time.Instant
import java.time.ZoneId

/*
 * The Support tab as data (DESIGN-UI.md S1 to S3; DESIGN-COMPUTE §28.5,
 * §28.13): what the screen shows for the host's state, what the sdk answered
 * and what the person is doing. Plain functions, so the JVM tests cover every
 * state; SupportScreenModel holds the facts and the screens draw the result.
 */

/** Whether the service answered this screen's last wake. */
internal sealed interface SupportReach {
    // asked, with no answer yet
    data object Asking : SupportReach

    data object Reached : SupportReach

    // refused, with the sdk's own message: switched off, or not reached
    data class Refused(val message: String) : SupportReach
}

/** What the screen knows: the host's state and what the sdk last answered. */
internal data class SupportFacts(
    val host: SidecarHostState,
    // a controller is open, so reads and sends can run
    val open: Boolean,
    // null before the first read of the signed-in person's conversation
    val items: List<SupportItem>?,
    // why the last read failed, null where it did not
    val itemsError: String?,
    val reach: SupportReach,
    // the service answered this person at least once, so support is open to them
    val knownOpen: Boolean,
    val disclosure: SupportDisclosure?,
    val disclosureError: String?,
    // a Send that answered an error in place of an answer: nothing more is
    // written until the service answers again
    val sendError: String?,
)

/** What fills the tab. */
internal sealed interface SupportBody {
    // support cannot run where the host stands: the host's words for a person
    data class Host(val words: SidecarStateWords) : SupportBody

    data object Loading : SupportBody

    // the conversation could not be read; the sdk's message
    data class Failed(val message: String) : SupportBody

    // the sdk refused and nothing shows support was ever open here: support is
    // not open yet, never an empty conversation
    data class NotOpen(val message: String) : SupportBody

    // open, with nothing written yet
    data object Empty : SupportBody

    data class Thread(val rows: List<SupportRow>) : SupportBody
}

/** The line above a conversation that shows while something keeps it from being current. */
internal sealed interface SupportBanner {
    data class Host(val words: SidecarStateWords) : SupportBanner

    // the service did not answer: what is sent now waits on this device
    data class Unreached(val message: String) : SupportBanner

    // the last read failed; what shows is the one before it
    data class Stale(val message: String) : SupportBanner
}

/** Where the person writes. */
internal sealed interface SupportComposer {
    // nothing to write to
    data object Hidden : SupportComposer

    // the notice is being read
    data object Waiting : SupportComposer

    // the notice could not be read, so nothing may be sent
    data class NoNotice(val message: String) : SupportComposer

    // the last send answered an error; the sdk's message
    data class Closed(val message: String) : SupportComposer

    // the whole notice comes first (S3)
    data class AsksFirst(val disclosure: SupportDisclosure) : SupportComposer

    // [ready] is false on the way back from the background, where the draft
    // shows and nothing can be sent yet
    data class Open(val disclosure: SupportDisclosure, val ready: Boolean) : SupportComposer
}

/** Who wrote a message, told by the sdk's reply and tier fields. */
internal sealed interface SupportSender {
    data object Me : SupportSender

    data class Agent(val name: String, @StringRes val lineId: Int) : SupportSender

    // the app's own enumerated report (§28.5's auto tier)
    data class Automatic(@StringRes val lineId: Int) : SupportSender

    data object Support : SupportSender
}

internal enum class SupportChipColor { GREEN, AMBER, BLUE, GRAY, RED }

/** A status chip: its words, and the version a "Fixed in" names. */
internal data class SupportChip(
    @StringRes val textId: Int,
    val color: SupportChipColor,
    val version: String? = null,
)

/** One row of the conversation, oldest first. */
internal sealed interface SupportRow {
    // what the row is, steady while the conversation grows
    val key: String

    data class Day(val epochDay: Long, override val key: String) : SupportRow

    data class Message(
        override val key: String,
        val sender: SupportSender,
        val text: String,
        // the sender's name shows above the first of several in a row
        val showSender: Boolean,
    ) : SupportRow

    // an item's number and status
    data class Item(
        override val key: String,
        val entry: String,
        // null for a status the app has no words for, or an item it does not hold
        val chip: SupportChip?,
        // the item is support's, so it can be continued and deleted
        val held: Boolean,
    ) : SupportRow

    // a message still on this device
    data class Outbox(
        override val key: String,
        // what was sent, or null where this screen did not send it: the sdk
        // lists an outbox message without its text (AN-41)
        val text: String?,
        val chip: SupportChip,
    ) : SupportRow
}

/** What a message sent from this screen said, kept while it waits in the outbox. */
internal data class SupportSentText(val text: String)

/**
 * Whether the conversation in memory may show while the host stands at
 * [host]: where support runs, and over a background, so the screen does not
 * go blank on the way back. Every other state hides it.
 */
internal fun supportShows(host: SidecarHostState): Boolean = when (host) {
    SidecarHostState.Online,
    is SidecarHostState.Offline,
    SidecarHostState.Paused,
    SidecarHostState.Starting -> true
    else -> false
}

/** Whether support's calls can run: the sidecar is set up, online or off. */
internal fun supportRuns(host: SidecarHostState): Boolean =
    host == SidecarHostState.Online || host is SidecarHostState.Offline

/**
 * Whether the person whose conversation this is has left the device: a
 * sign-out, a removal from the network, the gate closed. What the screen
 * holds of them, the draft among it, goes.
 */
internal fun supportForgets(host: SidecarHostState): Boolean = when (host) {
    SidecarHostState.Off,
    SidecarHostState.NotSignedIn,
    SidecarHostState.Revoked -> true
    is SidecarHostState.Unenrolled -> host.reason == SidecarHostState.CORE_REASON_SESSION_ENDED
    else -> false
}

/** What fills the tab for [facts], whose conversation is [rows]. */
internal fun supportBody(facts: SupportFacts, rows: List<SupportRow>): SupportBody {
    val words = SupportBody.Host(sidecarStateWords(facts.host))
    return when {
        !supportShows(facts.host) -> words
        facts.items != null && rows.isNotEmpty() -> SupportBody.Thread(rows)
        facts.items != null && facts.knownOpen -> SupportBody.Empty
        // coming back, with nothing to show meanwhile
        !facts.open && facts.host == SidecarHostState.Online -> SupportBody.Loading
        !facts.open -> words
        facts.items == null && facts.itemsError != null -> SupportBody.Failed(facts.itemsError)
        facts.items == null -> SupportBody.Loading
        // an empty conversation that nothing shows was ever open: only the
        // service can say whether support is
        facts.host is SidecarHostState.Offline -> words
        facts.reach is SupportReach.Refused -> SupportBody.NotOpen(facts.reach.message)
        else -> SupportBody.Loading
    }
}

internal fun supportBanner(facts: SupportFacts, body: SupportBody): SupportBanner? = when {
    body !is SupportBody.Thread && body != SupportBody.Empty -> null
    facts.host != SidecarHostState.Online -> SupportBanner.Host(sidecarStateWords(facts.host))
    facts.reach is SupportReach.Refused -> SupportBanner.Unreached(facts.reach.message)
    facts.itemsError != null -> SupportBanner.Stale(facts.itemsError)
    else -> null
}

/**
 * Where the person writes. Without the notice's text nothing is sent: the
 * composer shows its line above every message, and its whole text before the
 * first (§28.13).
 */
internal fun supportComposer(facts: SupportFacts, body: SupportBody): SupportComposer = when {
    body !is SupportBody.Thread && body != SupportBody.Empty -> SupportComposer.Hidden
    facts.sendError != null -> SupportComposer.Closed(facts.sendError)
    facts.disclosure != null && facts.disclosure.acknowledgedNow ->
        SupportComposer.Open(facts.disclosure, ready = facts.open)
    !facts.open -> SupportComposer.Hidden
    facts.disclosure != null -> SupportComposer.AsksFirst(facts.disclosure)
    facts.disclosureError != null -> SupportComposer.NoNotice(facts.disclosureError)
    else -> SupportComposer.Waiting
}

/**
 * An item's status as FB section 6 labels it on every surface. A status the
 * app has no words for shows no chip, never another one's.
 */
internal fun supportChip(status: String, fixedIn: String, settings: SupportScreenSettings): SupportChip? = when (status) {
    "received" -> SupportChip(R.string.support_status_received, SupportChipColor.BLUE)
    "in_progress" -> SupportChip(R.string.support_status_in_progress, SupportChipColor.AMBER)
    "fixed" -> when {
        fixedIn == FIXED_IN_NEXT -> SupportChip(R.string.support_status_fixed_next, SupportChipColor.GREEN)
        // a release's number; a server's date and anything else say Fixed alone
        fixedIn.length <= settings.fixedInMaxCharCount && releasePattern.matches(fixedIn) ->
            SupportChip(R.string.support_status_fixed_in, SupportChipColor.GREEN, version = fixedIn)
        else -> SupportChip(R.string.support_status_fixed, SupportChipColor.GREEN)
    }
    "wont_fix" -> SupportChip(R.string.support_status_not_planned, SupportChipColor.GRAY)
    "closed" -> SupportChip(R.string.support_status_closed, SupportChipColor.GRAY)
    else -> null
}

private const val FIXED_IN_NEXT = "next"

private val releasePattern = Regex("^[0-9]+(\\.[0-9]+)*([-+][0-9A-Za-z.]+)?$")

/**
 * Who wrote [message]. A name alone never says, since an agent may be named
 * "you" or "support". Support's is the reply; the person's is the one that
 * says you and tier human, both; and anything else is an agent's, named with
 * how it was sent (§28.5), so no agent's words read as the person's own.
 */
internal fun supportSender(message: SupportMessage): SupportSender = when {
    message.reply -> SupportSender.Support
    message.tier == TIER_AUTO -> SupportSender.Automatic(R.string.support_sent_automatically)
    message.tier == TIER_HUMAN && message.from == FROM_YOU -> SupportSender.Me
    message.tier == TIER_RELEASED -> SupportSender.Agent(message.from, R.string.support_sent_by_agent_approved)
    else -> SupportSender.Agent(message.from, R.string.support_sent_by_agent)
}

private const val TIER_HUMAN = "human"
private const val TIER_RELEASED = "released"
private const val TIER_AUTO = "auto"
private const val FROM_YOU = "you"

/** An item with the messages of the outbox that continue it. */
private class SupportGroup {
    var item: SupportItem? = null
    val outbox = mutableListOf<SupportItem>()
}

/**
 * The conversation as rows, oldest first, so the newest is at the composer.
 *
 * [items] is the sdk's list, newest activity first. Each item is a block: its
 * messages up to support's first reply, its number and status, then the rest.
 * A message in the outbox that continues an item goes under it: the sdk lists
 * it as a line of its own that carries the item's messages again (AN-41),
 * which are not drawn twice. A day shows above the first row of each day.
 */
internal fun supportRows(
    items: List<SupportItem>,
    sentTexts: Map<String, SupportSentText>,
    zone: ZoneId,
    settings: SupportScreenSettings,
): List<SupportRow> {
    val groups = LinkedHashMap<String, SupportGroup>()
    items.forEachIndexed { index, item ->
        val key = item.entry.ifEmpty { "outbox:$index" }
        val group = groups.getOrPut(key) { SupportGroup() }
        if (item.inOutbox) {
            group.outbox.add(item)
        } else if (group.item == null) {
            group.item = item
        }
    }
    val rows = mutableListOf<SupportRow>()
    // a list with one key twice ends the screen, so a seq or a client_ref the
    // sdk answers twice still makes two keys
    val keys = mutableSetOf<String>()
    fun unique(key: String): String {
        var name = key
        var count = 1
        while (!keys.add(name)) {
            count += 1
            name = "$key~$count"
        }
        return name
    }
    var day: Long? = null
    // each row under the day it belongs to; a row with no time takes the one above
    fun add(atMillis: Long, row: SupportRow) {
        if (0 < atMillis) {
            val epochDay = Instant.ofEpochMilli(atMillis).atZone(zone).toLocalDate().toEpochDay()
            if (epochDay != day) {
                day = epochDay
                rows.add(SupportRow.Day(epochDay, key = "day:$epochDay:${row.key}"))
            }
        }
        rows.add(row)
    }
    for ((key, group) in groups.entries.toList().asReversed()) {
        val entry = group.item?.entry ?: group.outbox.first().entry
        // a move of support's is a message with no text: the chip says it
        val messages = group.item?.messages.orEmpty().filter { it.text.isNotBlank() }
        val beforeReply = messages.takeWhile { !it.reply }
        val itemRow = if (entry.isEmpty()) null else SupportRow.Item(
            key = "item:$entry",
            entry = entry,
            chip = group.item?.let { supportChip(it.status, it.fixedIn, settings) },
            held = group.item != null,
        )
        var lastSender: SupportSender? = null
        fun addMessage(message: SupportMessage) {
            val sender = supportSender(message)
            add(
                message.atMillis,
                SupportRow.Message(
                    key = unique("message:$key:${message.seq}"),
                    sender = sender,
                    text = message.text,
                    showSender = sender != lastSender,
                ),
            )
            lastSender = sender
        }
        beforeReply.forEach { addMessage(it) }
        itemRow?.let { row ->
            add(0, row)
            lastSender = null
        }
        messages.drop(beforeReply.size).forEach { addMessage(it) }
        for (line in group.outbox.asReversed()) {
            outboxRows(line, sentTexts).forEach { add(line.updatedMillis, it.copy(key = unique(it.key))) }
        }
    }
    return rows
}

private fun outboxRows(line: SupportItem, sentTexts: Map<String, SupportSentText>): List<SupportRow.Outbox> {
    fun row(clientRef: String, chip: SupportChip) = SupportRow.Outbox(
        key = "outbox:$clientRef",
        text = sentTexts[clientRef]?.text,
        chip = chip,
    )
    return line.waiting.map {
        row(it, SupportChip(R.string.support_status_sending, SupportChipColor.GRAY))
    } + line.approvalPending.map {
        row(it, SupportChip(R.string.waiting_for_approval, SupportChipColor.AMBER))
    } + line.notSent.map {
        row(it, SupportChip(R.string.support_status_not_sent, SupportChipColor.RED))
    }
}

/** A line above the composer on what just happened, until the next act. */
internal sealed interface SupportNotice {
    // the sdk refused the message: our words, and the sdk's detail where the
    // code is one the app has no words for
    data class Refused(@StringRes val lineId: Int, val detail: String) : SupportNotice

    // the message may or may not have gone
    data object Unreadable : SupportNotice

    data class DeleteFailed(val entry: String, val message: String) : SupportNotice

    // an image that could not be read, or made small enough to send
    data object ImageRefused : SupportNotice

    data class ImageLimit(val count: Int) : SupportNotice
}

/**
 * The words for a refusal of the person's message (the core's SupportRefusal).
 * Two codes have none here: disclosure_required opens the notice and
 * secret_warned asks, in place of a line.
 */
internal fun supportRefusal(code: String, detail: String): SupportNotice.Refused {
    val lineId = when (code) {
        "support_off" -> R.string.support_refused_off
        "support_paused" -> R.string.support_refused_paused
        "rate_limited" -> R.string.support_refused_rate
        "support_queue_full" -> R.string.support_refused_queue
        "too_long" -> R.string.support_refused_long
        "hidden_text" -> R.string.support_refused_hidden
        "file_refused" -> R.string.support_image_refused
        "not_found" -> R.string.support_refused_not_found
        "no_host" -> R.string.support_not_open
        else -> return SupportNotice.Refused(R.string.support_refused, detail)
    }
    return SupportNotice.Refused(lineId, "")
}

/** The tab's badge: how many replies the person has not read, "" for none. */
internal fun supportBadgeText(unread: Int, settings: SupportScreenSettings): String = when {
    unread <= 0 -> ""
    settings.badgeMaxCount < unread -> "${settings.badgeMaxCount}+"
    else -> unread.toString()
}

/** An item's number as FB writes it: the same in every language. */
internal fun supportNumber(entry: String): String = "#$entry"

/** A header field of the support bundle under its own name, as support reads it. */
internal fun supportCodeLine(name: String, value: String): String = "$name: $value"

/** An event of the support bundle: what it is, how bad, and each field under its own name. */
internal fun supportEventLine(event: SupportBundleEvent): String {
    val line = StringBuilder("${event.component}.${event.code}")
    if (event.severity.isNotEmpty()) {
        line.append("  ${event.severity}")
    }
    event.fields.forEach { (name, value) -> line.append("  $name=$value") }
    return line.toString()
}
