package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KIT_DISABLED
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitMenuContent
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** One line of tools, which scrolls sideways where it is longer than its place. */
@Composable
internal fun ToolLine(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val name = stringResource(R.string.file_doc_tools)
    Row(
        modifier.semantics { contentDescription = name }.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** A tool that does something at once. */
@Composable
internal fun Tool(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, Modifier.focusRing(CircleShape).pointerHoverIcon(PointerIcon.Hand), enabled, colors = kitIconColors()) {
        Icon(icon, label)
    }
}

/** A tool that is on or off: on, it is filled. */
@Composable
internal fun ToolSwitch(icon: ImageVector, label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    IconToggleButton(
        checked = on,
        onCheckedChange = onChange,
        enabled = enabled,
        modifier = Modifier.focusRing(CircleShape).pointerHoverIcon(PointerIcon.Hand),
        colors = IconButtonDefaults.iconToggleButtonColors(
            containerColor = Color.Transparent,
            contentColor = TextMuted,
            disabledContentColor = TextMuted.copy(alpha = KIT_DISABLED),
            checkedContainerColor = ButtonBlue,
            checkedContentColor = OnHueFill,
        ),
    ) { Icon(icon, label) }
}

/** A tool with a menu: its [icon], or [words] that say what is chosen. */
@Composable
internal fun ToolMenu(label: String, actions: List<KitAction>, icon: ImageVector? = null, words: String = "", enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Box {
        if (icon != null) {
            Tool(icon, label, enabled) { open = true }
        } else {
            Row(
                Modifier
                    .focusRing(KitShape.small)
                    .clip(KitShape.small)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(enabled = enabled, role = Role.DropdownList) { open = true }
                    .heightIn(min = KitSpace.target)
                    .padding(start = KitSpace.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val color = if (enabled) TextPrimary else TextMuted
                Text(words, style = KitType.body, color = color, maxLines = 1)
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = color)
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }, shape = KitShape.small, containerColor = MainTintedBackgroundBase, border = FloatingEdgeBorder) {
            KitMenuContent(actions) { open = false }
        }
    }
}

/** What a page's tools do to the text or the row that the person is in. */
@Composable
internal fun RowScope.PageTools(document: DocumentUi, page: PageUi, state: PageState, actions: DocumentActions, onLink: () -> Unit) {
    val place = state.place
    val row = place?.let { state.rows.byId[it.rowId] }
    val writes = state.writes
    val isMarkdown = document.kindId == Sdk.FileDocumentMarkdown
    val act = { rowId: Long?, change: (Long) -> Unit ->
        if (rowId != null) {
            state.flush()
            change(rowId)
        }
    }
    val cell = row?.cells?.firstOrNull { it.row == place.row && it.column == place.column }
    if (row != null && cell != null) {
        ToolMenu(stringResource(R.string.file_doc_row_table), tableActions(row, cell, state, actions), icon = Icons.Filled.TableChart)
    } else {
        val kinds = listOfNotNull(
            Sdk.FileRowText to 0, Sdk.FileRowHeading to 1, Sdk.FileRowHeading to 2, Sdk.FileRowHeading to 3,
            Sdk.FileRowBullet to 0, Sdk.FileRowNumber to 0, Sdk.FileRowCheck to 0, (Sdk.FileRowCode to 0).takeIf { isMarkdown },
        )
        ToolMenu(
            label = stringResource(R.string.file_doc_tools),
            words = rowWords(page.selectedKindId, page.selectedLevel),
            enabled = writes,
            actions = kinds.map { (kindId, level) ->
                val chosen = kindId == page.selectedKindId && (level == 0 || level == page.selectedLevel)
                KitAction(rowWords(kindId, level), checked = chosen) { act(place?.rowId) { actions.setRowKind(it, kindId, level) } }
            },
        )
    }
    val style = @Composable { icon: ImageVector, words: Int, kindId: String ->
        ToolSwitch(icon, stringResource(words), kindId in page.styleIds, writes) { on -> act(place?.rowId) { actions.styleSelection(kindId, on) } }
    }
    style(Icons.Filled.FormatBold, R.string.file_doc_style_bold, Sdk.FileMarkBold)
    style(Icons.Filled.FormatItalic, R.string.file_doc_style_italic, Sdk.FileMarkItalic)
    style(Icons.Filled.FormatStrikethrough, R.string.file_doc_style_strike, Sdk.FileMarkStrike)
    if (page.canUnderline) style(Icons.Filled.FormatUnderlined, R.string.file_doc_style_underline, Sdk.FileMarkUnderline)
    if (isMarkdown) style(Icons.Filled.Code, R.string.file_doc_style_code, Sdk.FileMarkCode)
    ToolSwitch(Icons.Filled.Link, stringResource(R.string.file_doc_style_link), page.selectedLink.isNotEmpty(), writes) {
        state.flush()
        onLink()
    }
    Tool(Icons.AutoMirrored.Filled.FormatIndentIncrease, stringResource(R.string.file_doc_deeper), writes && page.canIndent) { act(place?.rowId) { actions.indentRow(it, true) } }
    Tool(Icons.AutoMirrored.Filled.FormatIndentDecrease, stringResource(R.string.file_doc_less_deep), writes && page.canOutdent) { act(place?.rowId) { actions.indentRow(it, false) } }
    ToolMenu(
        stringResource(R.string.file_doc_add),
        icon = Icons.Filled.Add,
        enabled = place != null,
        actions = listOf(Sdk.FileRowTable, Sdk.FileRowLine).map { kindId ->
            KitAction(rowWords(kindId)) { act(place?.rowId) { actions.addRow(it, kindId, 0) } }
        },
    )
    // letters are deleted as letters; a picture, a line and a table go as a whole
    if (row != null && (!row.isText || row.kindId == Sdk.FileRowCode)) {
        Tool(Icons.Filled.DeleteOutline, stringResource(R.string.remove)) {
            act(row.id) {
                actions.removeRow(it)
                state.leave()
            }
        }
    }
}

/** Where a piece of text leads. The address is only written here: it is opened from the page, by a tap of its own. */
@Composable
internal fun AddressSheet(held: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    TextSheet(
        title = stringResource(R.string.file_doc_style_link),
        label = stringResource(R.string.file_doc_link_address),
        held = held,
        keyboard = KeyboardType.Uri,
        remove = if (held.isEmpty()) null else KitAction(stringResource(R.string.remove), danger = true) { onDone("") },
        onDone = onDone,
        onDismiss = onDismiss,
    )
}

/** One text that is asked for: an address, a sheet's name, a note. */
@Composable
internal fun TextSheet(
    title: String,
    held: String,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
    label: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    lines: Int = 1,
    remove: KitAction? = null,
) {
    var typed by remember { mutableStateOf(TextFieldValue(held, TextRange(0, held.length))) }
    val requester = remember { FocusRequester() }
    LaunchedEffect(requester) { requester.requestFocus() }
    val done = { if (typed.text.isNotBlank()) onDone(typed.text) }
    KitSheet(
        title = title,
        onDismiss = onDismiss,
        foot = {
            val primary = @Composable {
                KitButton(KitAction(stringResource(R.string.done), enabled = typed.text.isNotBlank(), onClick = done), KitWeight.Primary, fill = true)
            }
            if (remove == null) primary() else KitButtonPair(secondary = { KitButton(remove, KitWeight.Secondary) }, primary = primary)
        },
    ) {
        URTextInput(
            value = typed,
            onValueChange = { typed = it },
            label = label,
            onDone = done,
            modifier = Modifier.focusRequester(requester),
            maxLines = lines,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        )
    }
}
