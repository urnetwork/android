package com.bringyour.network.ui.account.folders

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowIcon
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** One folder: who can change files in it, and the folders in it. Its path stands whole on the page, which the bar would cut. */
@Composable
internal fun FolderPage(ui: FoldersUi, folder: FoldersFolder, actions: FoldersActions) {
    val everybody = stringResource(R.string.repo_folders_folder_everybody)
    val nobody = stringResource(R.string.repo_folders_folder_nobody)
    val writers = stringResource(R.string.repo_folders_folder_writers)
    val partly = stringResource(R.string.repo_folders_folder_partly)
    val rules = stringResource(R.string.repo_folders_folder_rules)
    val start = stringResource(R.string.repo_folders_start)
    val dismiss = stringResource(R.string.dismiss)
    val notice = ui.notice?.let { foldersNotice(it) }
    val browse = browseWords()
    KitScreen(title = stringResource(R.string.repo_folders_title), onBack = actions::closeFolder) {
        KitColumn(state = rememberFoldersList(ui.notice)) {
            block("path") { KitText(folderTitle(folder.path), KitType.heading, TextPrimary, Modifier.semantics { heading() }) }
            foldersNotice(notice, dismiss, actions)
            folderUp(folder.path, onOpen = actions::openFolder)
            if (folder.everybody) {
                note(everybody, key = "everybody")
            } else {
                if (folder.writers.isEmpty() && folder.partly.isEmpty()) note(nobody, key = "nobody")
                people("writers", writers, folder.writers)
                people("partly", partly, folder.partly)
            }
            if (folder.rules.isNotEmpty()) {
                title(rules, key = "title:rules")
                rows(folder.rules, key = { "rule:" + it.key }) { FoldersRuleRow(it, actions) }
            }
            if (ui.canChange && folder.path.isNotEmpty()) {
                block("start") {
                    KitButton(KitAction(start, enabled = ui.canStart) { actions.startRuleFor(folder.path) }, KitWeight.Secondary, fill = true)
                }
            }
            folders(folder.browse, browse, onOpen = actions::openFolder)
        }
    }
}

private fun KitColumnScope.people(key: String, title: String, people: List<FoldersPerson>) {
    if (people.isEmpty()) return
    title(title, key = "title:$key")
    rows(people, key = { key + ":" + it.key }) { FoldersPersonRow(it) }
}

internal class BrowseWords(val unavailable: String, val none: String, val more: String)

@Composable
internal fun browseWords() = BrowseWords(
    unavailable = stringResource(R.string.repo_folders_browse_unavailable),
    none = stringResource(R.string.repo_folders_folder_none),
    more = stringResource(R.string.repo_folders_browse_more),
)

/** The folder that [path] is in, one up. */
internal fun KitColumnScope.folderUp(path: String, enabled: Boolean = true, onOpen: (path: String) -> Unit) {
    if (path.isEmpty()) return
    val up = path.substringBeforeLast('/', "")
    group("up") {
        KitRow(folderTitle(up), titleLines = KIT_WHOLE, enabled = enabled, onClick = { onOpen(up) }, leading = { KitRowIcon(Icons.Filled.KeyboardArrowUp) })
    }
}

/** The folders in one, to look into, and with [onAdd] to take. */
internal fun KitColumnScope.folders(
    browse: FoldersBrowse,
    words: BrowseWords,
    enabled: Boolean = true,
    add: String = "",
    onAdd: ((path: String) -> Unit)? = null,
    onOpen: (path: String) -> Unit,
) {
    when (browse.readId) {
        Sdk.SidecarReadLoading -> block("folders:loading") { KitSkeleton(3, lines = 1) }
        Sdk.SidecarReadContent -> {
            rows(browse.names, key = { "folder:$it" }) { name ->
                val path = if (browse.path.isEmpty()) name else browse.path + "/" + name
                KitRow(
                    othersName(name),
                    titleLines = KIT_WHOLE,
                    end = if (onAdd == null) KitEnd.Go() else KitEnd.Act(KitAction(add, enabled = enabled) { onAdd(path) }),
                    enabled = enabled,
                    onClick = { onOpen(path) },
                )
            }
            if (browse.more) note(words.more, key = "folders:more")
        }
        Sdk.SidecarReadEmpty -> note(words.none, key = "folders:none")
        else -> note(words.unavailable, key = "folders:unavailable")
    }
}
