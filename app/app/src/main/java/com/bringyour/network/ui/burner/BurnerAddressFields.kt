package com.bringyour.network.ui.burner

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.CursorColor

/** B2's card: the person's own address, the first they make. */
@Composable
internal fun BurnerCreateCard(
    form: BurnerAddressForm,
    // the person sees admin@, which stays beside their own
    adminStays: Boolean,
    open: Boolean,
    actions: BurnerHomeActions,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MainTintedBackgroundBase)
            .border(1.5.dp, Pink.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) {
        Text(
            stringResource(id = R.string.burner_create_title),
            // the sheets' title, a card's size
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 18.sp, lineHeight = 24.sp),
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            stringResource(id = R.string.burner_create_line),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
        if (adminStays) {
            Text(
                stringResource(id = R.string.burner_create_admin_line, leftToRight("admin@")),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        BurnerAddressFields(
            form = form,
            open = open,
            buttonId = R.string.burner_create_button,
            onEdit = actions::editName,
            onCheckAgain = actions::checkNameAgain,
            onCreate = actions::createAddress,
        )
    }
}

/**
 * B9: a second address on the network. Its name in Burner, its place in All
 * inboxes and its notifications are not the sdk's yet (AN-11): rows that say
 * so, with no control to press.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerNewInboxSheet(
    form: BurnerAddressForm,
    open: Boolean,
    actions: BurnerHomeActions,
) {
    FoldSafeModalBottomSheet(
        onDismissRequest = actions::dismissNewInbox,
        sheetState = rememberFoldSafeSheetState(),
        containerColor = SheetBackground,
    ) {
        BurnerNewInboxContent(form = form, open = open, actions = actions)
    }
}

@Composable
private fun BurnerNewInboxContent(
    form: BurnerAddressForm,
    open: Boolean,
    actions: BurnerHomeActions,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
    ) {
        Text(
            stringResource(id = R.string.burner_new_inbox),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(id = R.string.burner_new_inbox_line),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
        Spacer(modifier = Modifier.height(16.dp))
        BurnerAddressFields(
            form = form,
            open = open,
            buttonId = R.string.burner_create_inbox,
            onEdit = actions::editNewInbox,
            onCheckAgain = actions::checkNewInboxAgain,
            onCreate = actions::createInbox,
            showLabel = true,
        ) {
            // coming: no field and no switch, so nothing looks like it should work
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MainTintedBackgroundBase),
            ) {
                BurnerComingRow(titleId = R.string.burner_inbox_name)
                HorizontalDivider()
                BurnerComingRow(titleId = R.string.burner_inbox_in_all)
                HorizontalDivider()
                BurnerComingRow(titleId = R.string.burner_inbox_notify)
            }
        }
    }
}

/** A row for what the sdk does not offer yet: its name and Coming soon. */
@Composable
internal fun BurnerComingRow(@StringRes titleId: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(id = titleId),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(id = R.string.coming_soon),
            style = MaterialTheme.typography.labelMedium,
            color = Pink,
        )
    }
}

/** The name's field, what the sdk says of it, what the last try came to, and the button. */
@Composable
private fun BurnerAddressFields(
    form: BurnerAddressForm,
    open: Boolean,
    @StringRes buttonId: Int,
    onEdit: (String) -> Unit,
    onCheckAgain: () -> Unit,
    onCreate: () -> Unit,
    showLabel: Boolean = false,
    // what stands between the field and the button
    between: @Composable () -> Unit = {},
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val create = {
        keyboard?.hide()
        onCreate()
    }
    if (showLabel) {
        Text(
            stringResource(id = R.string.burner_address_label),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Spacer(modifier = Modifier.height(6.dp))
    }
    BurnerNameField(
        text = form.text,
        suffix = form.suffix,
        enabled = !form.creating,
        onEdit = onEdit,
        onDone = { if (form.canCreate && open) create() },
    )
    BurnerCheckLine(check = form.check, onCheckAgain = onCheckAgain)
    between()
    form.result?.let { BurnerCreateResultLine(it) }
    Spacer(modifier = Modifier.height(16.dp))
    URButton(
        onClick = create,
        enabled = form.canCreate && open,
        isProcessing = form.creating,
    ) { style ->
        Text(
            stringResource(
                // asked again once another device approved it
                id = if (form.result == BurnerCreateResult.Waiting) R.string.try_again else buttonId,
            ),
            style = style,
        )
    }
}

/**
 * The name before the @, with the network's domain after it. An address runs
 * left to right in every language.
 */
@Composable
private fun BurnerNameField(
    text: String,
    suffix: String,
    enabled: Boolean,
    onEdit: (String) -> Unit,
    onDone: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val label = stringResource(id = R.string.burner_address_label)
    val style = MaterialTheme.typography.bodyLarge
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // a long domain gives way, so the name always has room
            val suffixMaxWidth = maxWidth * 0.62f
            BasicTextField(
                value = text,
                onValueChange = onEdit,
                enabled = enabled,
                singleLine = true,
                textStyle = style.merge(TextStyle(color = if (enabled) TextOnBackground else TextMuted)),
                cursorBrush = SolidColor(CursorColor),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                // the whole box is the field, so a tap anywhere in it writes
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = label },
                decorationBox = { field ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(PageBackground)
                            .border(
                                width = if (focused) 2.dp else 1.5.dp,
                                color = if (focused) Pink else TextFaint,
                                shape = RoundedCornerShape(13.dp),
                            )
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                // as wide as the name, so the domain stands right after it
                                .width(IntrinsicSize.Max),
                        ) {
                            if (text.isEmpty()) {
                                Text(
                                    stringResource(id = R.string.burner_name_hint),
                                    style = style,
                                    color = TextFaint,
                                    maxLines = 1,
                                )
                            }
                            field()
                        }
                        if (suffix.isNotEmpty()) {
                            Text(
                                suffix,
                                style = style,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = suffixMaxWidth),
                            )
                        }
                    }
                },
            )
        }
    }
}

/** What the sdk says of the name, in a line whose room is always there. */
@Composable
internal fun BurnerCheckLine(check: BurnerCheck, onCheckAgain: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .padding(horizontal = 2.dp, vertical = 4.dp)
            // read out as it changes
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (check) {
            BurnerCheck.None -> Unit
            BurnerCheck.Checking -> {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = TextMuted, strokeWidth = 2.dp)
                BurnerCheckText(stringResource(id = R.string.burner_check_checking), TextMuted)
            }
            BurnerCheck.Available -> {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Green, modifier = Modifier.size(16.dp))
                BurnerCheckText(stringResource(id = R.string.available), Green)
            }
            is BurnerCheck.Refused -> BurnerCheckText(stringResource(id = check.lineId), Red)
            is BurnerCheck.Failed -> {
                Column(modifier = Modifier.weight(1f)) {
                    BurnerCheckText(stringResource(id = R.string.burner_check_failed), Amber)
                    if (check.message.isNotEmpty()) {
                        BurnerCheckText(check.message, TextMuted)
                    }
                }
                TextButton(onClick = onCheckAgain) {
                    Text(stringResource(id = R.string.try_again))
                }
            }
        }
    }
}

@Composable
private fun BurnerCheckText(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

/** What the last try to create came to. */
@Composable
private fun BurnerCreateResultLine(result: BurnerCreateResult) {
    Spacer(modifier = Modifier.height(12.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        when (result) {
            BurnerCreateResult.AwaitingApproval ->
                BurnerCheckText(stringResource(id = R.string.burner_approval_creates), Amber)
            BurnerCreateResult.Waiting -> {
                BurnerCheckText(stringResource(id = R.string.burner_waiting), Amber)
                // an approval makes no address by itself
                BurnerCheckText(stringResource(id = R.string.burner_waiting_address_line), TextMuted)
            }
            BurnerCreateResult.Unreadable ->
                BurnerCheckText(stringResource(id = R.string.burner_create_unreadable), Amber)
            is BurnerCreateResult.Refused -> {
                BurnerCheckText(stringResource(id = result.lineId), Red)
                if (result.message.isNotEmpty()) {
                    BurnerCheckText(result.message, TextMuted)
                }
            }
        }
    }
}

/** Actions that do nothing, for the previews. */
internal object PreviewBurnerHomeActions : BurnerHomeActions {
    override fun retry() = Unit
    override fun editName(text: String) = Unit
    override fun checkNameAgain() = Unit
    override fun createAddress() = Unit
    override fun openNewInbox() = Unit
    override fun editNewInbox(text: String) = Unit
    override fun checkNewInboxAgain() = Unit
    override fun createInbox() = Unit
    override fun dismissNewInbox() = Unit
}

@Preview
@Composable
private fun BurnerCreateCardPreview() {
    URNetworkTheme {
        BurnerCreateCard(
            form = BurnerAddressForm(text = "sam", suffix = "@net.example", check = BurnerCheck.Available),
            adminStays = true,
            open = true,
            actions = PreviewBurnerHomeActions,
        )
    }
}

@Preview
@Composable
private fun BurnerCreateCardWaitingPreview() {
    URNetworkTheme {
        BurnerCreateCard(
            form = BurnerAddressForm(
                text = "sam",
                suffix = "@net.example",
                check = BurnerCheck.Available,
                result = BurnerCreateResult.Waiting,
            ),
            adminStays = false,
            open = true,
            actions = PreviewBurnerHomeActions,
        )
    }
}

@Preview
@Composable
private fun BurnerNewInboxPreview() {
    URNetworkTheme {
        BurnerNewInboxContent(
            form = BurnerAddressForm(
                text = "postmaster",
                suffix = "@net.example",
                check = BurnerCheck.Refused(R.string.burner_check_reserved),
            ),
            open = true,
            actions = PreviewBurnerHomeActions,
        )
    }
}
