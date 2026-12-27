package com.bringyour.network.ui.account.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.rememberKitAskedPage

/**
 * Makes a rule or changes one: who, then where they may change files. What the
 * rule can't do stands at the end of the page, and Save waits until it was on
 * screen. A folder that isn't there may be written.
 */
@Composable
internal fun FoldersRulePage(sheet: FoldersSheet, actions: FoldersActions) {
    val enabled = !sheet.sending
    val notes = sheet.noteIds.mapNotNull { id -> foldersNote(id)?.let { id to stringResource(it) } }
    // what the person sets on the page is no part of what it says
    val asked = rememberKitAskedPage(notes.joinToString("\n") { it.second })
    val written = rememberWrittenFolder(sheet)
    val words = FoldersRuleWords(
        who = stringResource(R.string.repo_folders_who),
        search = stringResource(R.string.repo_folders_who_search),
        noMatch = stringResource(R.string.bot_agents_no_match),
        mayChange = stringResource(R.string.repo_folders_may_change),
        remove = stringResource(R.string.remove),
        add = stringResource(R.string.repo_folders_add_folder),
    )
    val browse = browseWords()
    val at = folderTitle(sheet.browse.path)
    KitScreen(
        title = stringResource(if (sheet.isNew) R.string.repo_folders_start else R.string.repo_folders_edit),
        onBack = actions::closeSheet,
        foot = {
            if (sheet.errorId.isNotEmpty()) KitMessage(stringResource(foldersError(sheet.errorId)), inCard = true)
            KitButton(
                KitAction(stringResource(R.string.save), enabled = sheet.canSave && enabled && asked.read) { actions.save(sheet.id) },
                KitWeight.Primary,
                fill = true,
                busy = sheet.sending,
            )
        },
    ) {
        KitAskedPage(asked) {
            who(sheet, words, enabled, actions)
            title(words.mayChange, key = "title:may-change")
            rows(sheet.folders, key = { "chosen:$it" }) { folder ->
                KitRow(
                    othersName(folder),
                    titleLines = KIT_WHOLE,
                    end = KitEnd.Act(KitAction(words.remove, enabled = enabled) {
                        written.other()
                        actions.removeFolder(sheet.id, folder)
                    }),
                    enabled = enabled,
                )
            }
            block("write") {
                WriteFolder(written, sheet, words.add) {
                    written.sent(sheet)
                    actions.addFolder(sheet.id, written.field.text)
                }
            }
            title(at, key = "title:browse")
            folderUp(sheet.browse.path, enabled) { actions.browseTo(sheet.id, it) }
            folders(sheet.browse, browse, enabled, words.add, onAdd = {
                written.other()
                actions.addFolder(sheet.id, it)
            }) { actions.browseTo(sheet.id, it) }
            notes.forEach { (id, text) -> note(text, key = "note:$id") }
        }
    }
}

// read before the column, whose scope is no composition
private class FoldersRuleWords(val who: String, val search: String, val noMatch: String, val mayChange: String, val remove: String, val add: String)

private fun KitColumnScope.who(sheet: FoldersSheet, words: FoldersRuleWords, enabled: Boolean, actions: FoldersActions) {
    title(words.who, key = "title:who")
    val who = sheet.who
    if (who != null) {
        // that of a rule there is stays as it is
        group("who") {
            if (sheet.isNew) WhoRow(who, enabled, KitEnd.Go()) { actions.setWho(sheet.id, "") } else WhoRow(who, enabled, KitEnd.None, onClick = null)
        }
        return
    }
    block("who:search") { KitListSearch(sheet.whoQuery, words.search) { actions.searchWho(sheet.id, it) } }
    if (sheet.choices.isEmpty()) note(words.noMatch, key = "who:none")
    rows(sheet.choices, key = { "who:" + it.key }) { choice ->
        WhoRow(choice, enabled, KitEnd.Choice(false)) { actions.setWho(sheet.id, choice.key) }
    }
    more(if (sheet.moreChoices) KitMore.Ready else KitMore.End, failed = "", key = "who:more") { actions.moreChoices(sheet.id) }
}

@Composable
private fun WhoRow(who: FoldersWho, enabled: Boolean, end: KitEnd, onClick: (() -> Unit)?) = KitRow(
    whoName(who),
    titleLines = KIT_WHOLE,
    supporting = whoFacts(who),
    supportingTone = if (who.gone) KitTone.Caution else KitTone.Neutral,
    end = end,
    enabled = enabled,
    onClick = onClick,
)

/** The folder that the person writes. The field is emptied once the rule has it, and keeps one that was refused. */
private class WrittenFolder(field: TextFieldValue) {
    var field by mutableStateOf(field)

    // the folders of the rule as this one was sent; null once it was answered
    private var before: List<String>? = null

    fun type(next: TextFieldValue) {
        if (next.text != field.text) before = null
        field = next
    }

    fun sent(sheet: FoldersSheet) {
        before = sheet.folders
    }

    /** What the rule has next comes from elsewhere on the page. */
    fun other() {
        before = null
    }

    fun hear(sheet: FoldersSheet) {
        val folders = before ?: return
        if (sheet.folders != folders && sheet.pathErrorId.isEmpty()) field = TextFieldValue()
        before = null
    }
}

@Composable
private fun rememberWrittenFolder(sheet: FoldersSheet): WrittenFolder {
    var kept by rememberSaveable(sheet.id, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val written = remember(sheet.id) { WrittenFolder(kept) }
    kept = written.field
    LaunchedEffect(sheet.folders, sheet.pathErrorId) { written.hear(sheet) }
    return written
}

@Composable
private fun WriteFolder(written: WrittenFolder, sheet: FoldersSheet, add: String, onAdd: () -> Unit) {
    val error = pathErrorWords(sheet.pathErrorId)
    val canAdd = !sheet.sending && written.field.text.isNotBlank()
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        URTextInput(
            value = written.field,
            onValueChange = written::type,
            onDone = { if (canAdd) onAdd() },
            label = add,
            placeholder = stringResource(R.string.repo_folders_folder_hint),
            isValid = error == null,
            supportingText = error?.let { stringResource(it) },
            enabled = !sheet.sending,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        )
        KitButton(KitAction(add, enabled = canAdd, onClick = onAdd), KitWeight.Secondary, fill = true)
    }
}
