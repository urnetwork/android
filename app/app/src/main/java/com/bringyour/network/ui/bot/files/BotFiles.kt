package com.bringyour.network.ui.bot.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.bytes
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTabText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.theme.TextPrimary

/** T46: the few files it may be, each with why, or all their names by the place they are in. */
@Composable
internal fun FilesFrame(ui: BotFileUi, actions: BotFileActions, onMail: ((messageId: String) -> Unit)? = null) {
    val looking = if (ui.path.isEmpty()) ui.words else ui.path
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(looking)) }
    val cards = ui.cards
    val none = stringResource(R.string.search_none_found, looking.trim())
    val back = { actions.back(false) }
    // what a deleted mail found stays folded away, and is again for other words
    var deletedShown by rememberSaveable(looking) { mutableStateOf(false) }
    // a file on its way out of sidecar, once the person said so under the warning: its path, and Share or Export
    var handing by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val handOver = { card: BotFileCard, act: Int -> handing = card.path to act }
    val deleted = if (ui.deletedCount == 0) "" else pluralStringResource(R.plurals.bot_file_deleted_mail, ui.deletedCount, ui.deletedCount)
    BackHandler(onBack = back)
    KitScreen(title = stringResource(R.string.bot_file_which), onBack = back) {
        KitColumn {
            block("search") {
                KitSearch(
                    value = typed,
                    onChange = {
                        val changed = it.text != typed.text
                        typed = it
                        if (changed && it.text.isNotBlank()) actions.type(it.text)
                    },
                    label = stringResource(R.string.bot_sessions_search_action),
                    onSearch = { if (ui.canSearch && typed.text.isNotBlank()) actions.search(typed.text, ui.namesOnly) },
                )
            }
            if (ui.failedId.isNotEmpty()) {
                block("failed") {
                    KitMessage(
                        stringResource(if (ui.offline) R.string.bot_file_find_offline else R.string.load_failed),
                        action = KitAction(stringResource(R.string.retry), enabled = !ui.busy) { actions.search("", ui.namesOnly) },
                    )
                }
            }
            // where was not looked, before what was found elsewhere
            ui.coverage.filter { it != ui.awayLine }.forEach { note(untrusted(it), key = "coverage:$it") }
            // the repositories whose names this phone had no room for: they are fetched when the person asks
            if (0 < ui.awayCount) {
                block("away") {
                    KitMessage(
                        pluralStringResource(R.plurals.bot_file_repos_away_device, ui.awayCount, ui.awayCount),
                        action = KitAction(stringResource(R.string.bot_file_search_more), enabled = ui.canSearchMore) { actions.searchMore() },
                        inCard = true,
                    )
                }
            }
            when {
                cards.isNullOrEmpty() && (ui.busy || ui.reading) -> block("looking") { KitSkeleton(3) }
                cards == null -> Unit
                // one that only a deleted mail names is said under it
                cards.isEmpty() -> if (ui.deletedCount == 0) note(none, key = "none")
                ui.namesOnly -> cards.groupBy { it.location }.forEach { (place, files) ->
                    if (place.isNotEmpty()) title(untrusted(place), key = "place:$place")
                    rows(files, key = { "file:" + it.key }) { card ->
                        KitRow(
                            title = untrusted(card.name),
                            supporting = untrusted(card.path),
                            end = KitEnd.Go(),
                            enabled = !ui.busy,
                            onClick = { actions.choose(card.key, "") },
                        )
                    }
                }
                else -> found(cards, ui, actions, handOver, onMail)
            }
            if (0 < ui.moreCount) {
                block("more") {
                    KitButton(
                        KitAction(
                            stringResource(R.string.bot_sessions_group_count, stringResource(R.string.bot_run_show_more), ui.moreCount),
                            enabled = ui.canSearch,
                        ) { actions.search("", true) },
                        KitWeight.Text,
                    )
                }
            }
            if (deleted.isNotEmpty()) {
                fold(deleted, deletedShown, key = "deleted") { deletedShown = !deletedShown }
                if (deletedShown) found(ui.deletedCards, ui, actions, handOver, onMail)
            }
        }
    }
    handing?.let { (path, act) ->
        KitConfirm(
            title = stringResource(act),
            body = stringResource(R.string.bot_file_warning),
            confirm = KitAction(stringResource(act)) {
                handing = null
                actions.handOver(path, act == R.string.share)
            },
            onDismiss = { handing = null },
        )
    }
}

// what a card offers for a file that the editor can't take
private val HAND_OVER = listOf(R.string.share, R.string.bot_file_export)

/** The files, a card each. The first tap shows the first lines of one, and a tap on those opens it. */
private fun KitColumnScope.found(
    cards: List<BotFileCard>,
    ui: BotFileUi,
    actions: BotFileActions,
    onHandOver: (card: BotFileCard, act: Int) -> Unit,
    onMail: ((messageId: String) -> Unit)?,
) {
    cards.forEach { card ->
        group("card:" + card.key) {
            var shown by rememberSaveable(card.key) { mutableStateOf(false) }
            // each draft of one file is a place of its own to go on from
            val open = { actions.choose(card.key, card.draftIds.singleOrNull().orEmpty()) }
            // while the contents are looked in, its lines are still to come
            val previews = ui.reading || card.preview.isNotEmpty()
            BotFileDetails(
                card,
                enabled = !ui.busy,
                shown = shown,
                onMail = onMail,
                onTap = if (previews) ({ shown = !shown }) else open,
                onOpen = open,
            )
            if (1 < card.draftIds.size) {
                card.draftIds.forEachIndexed { index, id ->
                    KitRow(
                        title = stringResource(R.string.bot_file_draft_number, index + 1),
                        end = KitEnd.Go(),
                        enabled = !ui.busy,
                        onClick = { actions.choose(card.key, id) },
                    )
                }
            }
            if (card.handOver) {
                for (act in HAND_OVER) KitRow(title = stringResource(act), enabled = !ui.busy, onClick = { onHandOver(card, act) })
            }
        }
    }
}

/**
 * T43: a file's name, why it was found, where it is and who changed it, with
 * its first lines while they are [shown]. A tap on the card is [onTap], one on
 * the lines [onOpen], and one on the words of a mail opens that mail.
 */
@Composable
internal fun BotFileDetails(
    card: BotFileCard,
    enabled: Boolean = true,
    shown: Boolean = true,
    onMail: ((messageId: String) -> Unit)? = null,
    onTap: (() -> Unit)? = null,
    onOpen: () -> Unit,
) {
    val open = stringResource(R.string.migration_bar_open)
    Column(
        Modifier
            .clickable(enabled = enabled, onClickLabel = if (onTap == null) open else null, role = Role.Button, onClick = onTap ?: onOpen)
            .fillMaxWidth()
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        Text(untrusted(card.name), style = KitType.body, color = TextPrimary)
        KitNote(kitFacts(untrusted(card.path), if (card.mail == null) untrusted(card.why) else null).orEmpty())
        card.mail?.let { FoundByMail(it, onMail) }
        kitFacts(untrusted(card.location), bytes(card.byteCount), changedBy(card.change))?.let { KitNote(it) }
        if (shown && card.preview.isNotEmpty()) {
            KitTabText(
                AnnotatedString(untrusted(card.preview)), KitType.code, TextPrimary, softWrap = false, maxLines = 5, overflow = TextOverflow.Ellipsis,
                modifier = if (onTap == null) Modifier else Modifier.clickable(enabled = enabled, onClickLabel = open, role = Role.Button, onClick = onOpen).fillMaxWidth(),
            )
        }
        if (card.readOnly.isNotEmpty()) KitNote(kitFacts(stringResource(R.string.bot_file_cant_edit), untrusted(card.readOnly)).orEmpty())
        if (card.draftIds.isNotEmpty()) KitNote(stringResource(R.string.bot_file_draft))
        if (card.openIn.isNotEmpty()) KitNote(stringResource(R.string.bot_file_open_in, untrusted(card.openIn), untrusted(card.openOn)))
    }
}

/** "Dana wrote “the hotel by the river” on Dec 14", with what was searched for in bold. A tap opens the mail. */
@Composable
private fun FoundByMail(mail: BotFileMail, onMail: ((messageId: String) -> Unit)?) {
    val words = untrusted(mail.words)
    val date = pageDate(mail.atMillis)
    val line = if (mail.own) stringResource(R.string.bot_file_why_mail_you, words, date) else stringResource(R.string.bot_file_why_mail, untrusted(mail.from), words, date)
    val marked = remember(line, mail) { markedWords(line, mail.words, mail.marks) }
    Text(
        marked,
        style = KitType.detail,
        color = TextPrimary,
        modifier = if (onMail == null || mail.messageId.isEmpty()) {
            Modifier
        } else {
            Modifier.clickable(role = Role.Button) { onMail(mail.messageId) }.fillMaxWidth().heightIn(min = KitSpace.target).wrapContentHeight()
        },
    )
}

/** [line] with the [marks] of [words] in bold, wherever the language puts the words in it. */
internal fun markedWords(line: String, words: String, marks: List<IntRange>): AnnotatedString = buildAnnotatedString {
    append(line)
    // the name before them can hold the same words
    val start = line.lastIndexOf(words)
    if (words.isEmpty() || start < 0) return@buildAnnotatedString
    for (mark in marks) {
        if (mark.isEmpty() || mark.first < 0 || words.length <= mark.last) continue
        addStyle(SpanStyle(fontWeight = FontWeight.Bold), start + mark.first, start + mark.last + 1)
    }
}
