package com.bringyour.network.ui.bot.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.bytes
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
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
import com.bringyour.network.ui.theme.TextPrimary

/** T46: the few files it may be, each with why, or all their names by the place they are in. */
@Composable
internal fun FilesFrame(ui: BotFileUi, actions: BotFileActions) {
    val looking = if (ui.path.isEmpty()) ui.words else ui.path
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(looking)) }
    val cards = ui.cards
    val none = stringResource(R.string.search_none_found, looking.trim())
    val back = { actions.back(false) }
    BackHandler(onBack = back)
    KitScreen(title = stringResource(R.string.bot_file_which), onBack = back) {
        KitColumn {
            block("search") {
                KitSearch(
                    value = typed,
                    onChange = { typed = it },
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
            ui.coverage.forEach { note(untrusted(it), key = "coverage:$it") }
            when {
                cards == null -> if (ui.busy) block("looking") { KitSkeleton(3) }
                cards.isEmpty() -> note(none, key = "none")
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
                else -> cards.forEach { card ->
                    group("card:" + card.key) {
                        // each draft of one file is a place of its own to go on from
                        BotFileDetails(card, enabled = !ui.busy) { actions.choose(card.key, card.draftIds.singleOrNull().orEmpty()) }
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
                    }
                }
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
        }
    }
}

/** T43: a file's name, why it was found, where it is and its first lines. The whole card opens it. */
@Composable
internal fun BotFileDetails(card: BotFileCard, enabled: Boolean = true, onOpen: () -> Unit) {
    Column(
        Modifier
            .clickable(enabled = enabled, onClickLabel = stringResource(R.string.migration_bar_open), role = Role.Button, onClick = onOpen)
            .fillMaxWidth()
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        Text(untrusted(card.name), style = KitType.body, color = TextPrimary)
        KitNote(kitFacts(untrusted(card.path), untrusted(card.why)).orEmpty())
        kitFacts(untrusted(card.location), bytes(card.byteCount), changedBy(card.writer, card.changedAtMillis))?.let { KitNote(it) }
        if (card.preview.isNotEmpty()) {
            KitTabText(AnnotatedString(untrusted(card.preview)), KitType.code, TextPrimary, softWrap = false, maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
        if (card.readOnly.isNotEmpty()) KitNote(kitFacts(stringResource(R.string.bot_file_cant_edit), untrusted(card.readOnly)).orEmpty())
        if (card.draftIds.isNotEmpty()) KitNote(stringResource(R.string.bot_file_draft))
    }
}
