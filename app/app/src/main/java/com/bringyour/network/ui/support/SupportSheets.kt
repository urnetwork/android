package com.bringyour.network.ui.support

import android.graphics.Bitmap
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.FoldSafeDialog
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.TextPrimary

/** The sheet the model asks for, if any. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SupportSheetHost(
    ui: SupportUi,
    settings: SupportScreenSettings,
    actions: SupportActions,
) {
    val sheet = ui.sheet ?: return
    FoldSafeModalBottomSheet(
        onDismissRequest = actions::dismissSheet,
        sheetState = rememberFoldSafeSheetState(),
        containerColor = SheetBackground,
    ) {
        when (sheet) {
            is SupportSheet.Notice -> SupportNoticeSheet(sheet = sheet, actions = actions)
            is SupportSheet.Attach -> SupportAttachSheet(sheet = sheet, settings = settings, actions = actions)
            is SupportSheet.Agents -> SupportAgentsSheet(sheet = sheet, actions = actions)
        }
    }
}

/** A dialog the model asks for, if any. */
@Composable
internal fun SupportConfirmHost(confirm: SupportConfirm?, actions: SupportActions) {
    when (confirm) {
        null -> Unit
        is SupportConfirm.Secret -> FoldSafeAlertDialog(
            onDismissRequest = actions::dismissConfirm,
            title = { Text(stringResource(id = R.string.support_secret_title)) },
            text = {
                Column {
                    Text(stringResource(id = R.string.support_secret_text))
                    if (confirm.detail.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        // what the scan found and where, never the text itself
                        Text(confirm.detail, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = actions::dismissConfirm) {
                    Text(stringResource(id = R.string.support_keep_editing))
                }
            },
            dismissButton = {
                TextButton(onClick = actions::sendAnyway) {
                    Text(stringResource(id = R.string.support_send_anyway), color = TextDanger)
                }
            },
        )
        is SupportConfirm.Delete -> FoldSafeAlertDialog(
            onDismissRequest = actions::dismissConfirm,
            title = { Text(stringResource(id = R.string.support_delete_title, confirm.entry)) },
            text = { Text(stringResource(id = R.string.support_delete_text)) },
            confirmButton = {
                TextButton(onClick = actions::confirmDelete) {
                    Text(stringResource(id = R.string.delete), color = TextDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = actions::dismissConfirm) {
                    Text(stringResource(id = R.string.cancel))
                }
            },
        )
        is SupportConfirm.EraseRecord -> FoldSafeAlertDialog(
            onDismissRequest = actions::dismissConfirm,
            title = { Text(stringResource(id = R.string.support_record_title, confirm.entry)) },
            text = {
                Column {
                    Text(stringResource(id = R.string.support_record_text))
                    Spacer(modifier = Modifier.height(8.dp))
                    // said before the act too: only its answer tells whether the person is in a Team
                    Text(stringResource(id = R.string.support_record_team), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            },
            confirmButton = {
                TextButton(onClick = actions::confirmRecordErase) {
                    Text(stringResource(id = R.string.support_record_confirm), color = TextDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = actions::dismissConfirm) {
                    Text(stringResource(id = R.string.cancel))
                }
            },
        )
    }
}

/**
 * The notice whole (S3): who reads what is sent, what could be exposed and
 * what stays private, in the policy's own words and their language. Before
 * the first message it asks, and after each change of its facts; opened from
 * the composer's line later, it only shows.
 */
@Composable
private fun SupportNoticeSheet(sheet: SupportSheet.Notice, actions: SupportActions) {
    val disclosure = sheet.disclosure
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
    ) {
        val titleId = when {
            !sheet.asks -> R.string.support_urnetwork
            sheet.changed || 0 < disclosure.acknowledged -> R.string.support_notice_changed
            else -> R.string.support_first_title
        }
        Text(
            stringResource(id = titleId),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(12.dp))

        // the text runs in its own language's direction, as English does in an
        // Arabic window where the policy has no Arabic
        val direction = remember(disclosure.locale) {
            val textDirection = TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(disclosure.locale))
            if (textDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
        }
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(disclosure.summary, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
            }
        }
        SupportNoticeLines(titleId = R.string.support_exposed, lines = disclosure.exposedLines, direction = direction)
        SupportNoticeLines(titleId = R.string.support_private, lines = disclosure.privateLines, direction = direction)

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            stringResource(id = R.string.support_notice_version, disclosure.id, disclosure.version.toString()),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )

        if (!sheet.asks) {
            Spacer(modifier = Modifier.height(16.dp))
            URButton(onClick = actions::dismissSheet, style = ButtonStyle.OUTLINE) { style ->
                Text(stringResource(id = R.string.close), style = style)
            }
            return@Column
        }
        sheet.error?.let { error ->
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                stringResource(id = R.string.support_not_saved),
                style = MaterialTheme.typography.bodySmall,
                color = TextDanger,
            )
            if (error.isNotEmpty()) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        URButton(onClick = actions::acknowledge, isProcessing = sheet.acknowledging) { style ->
            Text(stringResource(id = R.string.support_understand), style = style)
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = actions::dismissSheet, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(id = R.string.not_now))
        }
    }
}

@Composable
private fun SupportNoticeLines(titleId: Int, lines: List<String>, direction: LayoutDirection) {
    if (lines.isEmpty()) {
        return
    }
    Spacer(modifier = Modifier.height(20.dp))
    Text(
        stringResource(id = titleId),
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        color = TextPrimary,
        modifier = Modifier.semantics { heading() },
    )
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Column(modifier = Modifier.fillMaxWidth()) {
            lines.forEach { line ->
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    Box(
                        modifier = Modifier
                            .padding(top = 8.dp, end = 10.dp)
                            .size(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(TextMuted)
                    )
                    Text(line, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
                }
            }
        }
    }
}

/**
 * What to add to the message (S2): screenshots from the photo picker, this
 * phone's logs, which the sdk cannot attach yet (AN-44), and the support
 * bundle. Each can be seen first, and nothing goes unless it is checked.
 */
@Composable
private fun SupportAttachSheet(
    sheet: SupportSheet.Attach,
    settings: SupportScreenSettings,
    actions: SupportActions,
) {
    // the system's photo picker: the app is given the pictures the person
    // chose there and no others
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(settings.imageMaxCount),
    ) { uris -> actions.chooseImages(uris.map { it.toString() }) }
    SupportAttachContent(
        sheet = sheet,
        settings = settings,
        actions = actions,
        choose = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
}

@Composable
private fun SupportAttachContent(
    sheet: SupportSheet.Attach,
    settings: SupportScreenSettings,
    actions: SupportActions,
    choose: () -> Unit,
) {
    val selection = sheet.selection
    // the index of the screenshot shown whole
    var viewed by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
    ) {
        Text(
            stringResource(id = R.string.support_attach_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(12.dp))

        SupportAttachRow(
            title = stringResource(id = R.string.support_attach_screenshot),
            line = if (selection.images.isEmpty()) {
                ""
            } else {
                pluralStringResource(
                    id = R.plurals.support_screenshots,
                    count = selection.images.size,
                    selection.images.size,
                )
            },
            checked = selection.imagesChecked,
            // a check with nothing chosen chooses
            setChecked = { if (selection.images.isEmpty()) choose() else actions.setImagesChecked(it) },
            enabled = !sheet.readingImages,
        ) {
            if (sheet.readingImages) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = TextMuted, strokeWidth = 2.dp)
            } else if (selection.images.size < settings.imageMaxCount) {
                TextButton(onClick = choose) {
                    Text(stringResource(id = R.string.choose_photo))
                }
            }
        }
        if (selection.images.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(start = 48.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                selection.images.forEachIndexed { index, image ->
                    SupportThumbnail(
                        image = image,
                        edgePixelCount = settings.thumbnailEdgePixelCount,
                        open = { viewed = index },
                        remove = { actions.removeSelectedImage(index) },
                    )
                }
            }
        }
        HorizontalDivider()

        // coming: no checkbox, so nothing looks like it should work
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 48.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Column {
                Text(
                    stringResource(id = R.string.support_attach_device_logs),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextMuted,
                )
                Text(
                    stringResource(id = R.string.coming_soon),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }
        HorizontalDivider()

        if (sheet.followUp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 48.dp, top = 12.dp, bottom = 12.dp),
            ) {
                Column {
                    Text(
                        stringResource(id = R.string.support_attach_bundle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextMuted,
                    )
                    Text(
                        stringResource(id = R.string.support_attach_bundle_reply),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        } else {
            SupportAttachRow(
                title = stringResource(id = R.string.support_attach_bundle),
                line = stringResource(id = R.string.support_attach_bundle_line),
                checked = selection.bundleChecked,
                setChecked = actions::setBundleChecked,
                enabled = true,
            ) {
                TextButton(onClick = actions::previewBundle) {
                    Text(stringResource(id = R.string.support_preview))
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(id = R.string.support_attach_note),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        sheet.notice?.let {
            Spacer(modifier = Modifier.height(8.dp))
            SupportNoticeLine(it)
        }
        Spacer(modifier = Modifier.height(16.dp))
        URButton(onClick = actions::addSelection, enabled = !sheet.readingImages) { style ->
            val count = selection.checkedCount
            Text(
                if (count == 0) {
                    stringResource(id = R.string.done)
                } else {
                    pluralStringResource(id = R.plurals.support_attach_add, count = count, count)
                },
                style = style,
            )
        }
    }

    viewed?.let { index ->
        val image = selection.images.getOrNull(index)
        if (image == null) {
            viewed = null
        } else {
            SupportImageDialog(image = image, settings = settings, close = { viewed = null })
        }
    }
    sheet.preview?.let { preview ->
        SupportBundleDialog(preview = preview, retry = actions::previewBundle, close = actions::closePreview)
    }
}

/** One thing to add: its checkbox, its name and line, and what else it offers. */
@Composable
private fun SupportAttachRow(
    title: String,
    line: String,
    checked: Boolean,
    setChecked: (Boolean) -> Unit,
    enabled: Boolean,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = setChecked)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // the row is the control
            Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp).size(36.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = TextOnBackground)
                if (line.isNotEmpty()) {
                    Text(line, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        }
        trailing()
    }
}

/** A screenshot as it will be sent, small: a tap shows it whole. */
@Composable
private fun SupportThumbnail(image: SupportImage, edgePixelCount: Int, open: () -> Unit, remove: () -> Unit) {
    val bitmap by produceState<Bitmap?>(initialValue = null, image) {
        value = withContext(Dispatchers.Default) { supportThumbnail(image, edgePixelCount) }
    }
    val description = stringResource(id = R.string.support_preview)
    Box {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(PageBackground)
                .clickable(onClickLabel = description, role = Role.Image, onClick = open),
        ) {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = description,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        IconButton(
            onClick = remove,
            modifier = Modifier.align(Alignment.TopEnd).size(28.dp),
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(id = R.string.remove),
                tint = TextOnBackground,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(PageBackground.copy(alpha = 0.7f))
                    .padding(2.dp)
                    .size(16.dp),
            )
        }
    }
}

/** The picture that will be sent, whole. */
@Composable
private fun SupportImageDialog(image: SupportImage, settings: SupportScreenSettings, close: () -> Unit) {
    val bitmap by produceState<Bitmap?>(initialValue = null, image) {
        value = withContext(Dispatchers.Default) { supportThumbnail(image, settings.imageMaxEdgePixelCount) }
    }
    FoldSafeDialog(onDismissRequest = close) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(SheetBackground)
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = stringResource(id = R.string.support_attach_screenshot),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                )
            }
            TextButton(onClick = close) {
                Text(stringResource(id = R.string.close))
            }
        }
    }
}

/** The support bundle whole: every event it holds, as support would read it. */
@Composable
private fun SupportBundleDialog(preview: SupportBundlePreview, retry: () -> Unit, close: () -> Unit) {
    FoldSafeDialog(onDismissRequest = close) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(SheetBackground)
                .padding(16.dp),
        ) {
            Text(
                stringResource(id = R.string.support_attach_bundle),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(modifier = Modifier.height(8.dp))
            when (preview) {
                SupportBundlePreview.Loading -> SkeletonGroup(modifier = Modifier.fillMaxWidth()) {
                    repeat(4) {
                        SkeletonLine(height = 16.dp, modifier = Modifier.padding(vertical = 6.dp))
                    }
                }
                is SupportBundlePreview.Failed -> {
                    SectionLoadError(onRetry = retry)
                    if (preview.message.isNotEmpty()) {
                        Text(preview.message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }
                is SupportBundlePreview.Shown -> SupportBundleLines(
                    bundle = preview.bundle,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = close, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(id = R.string.close))
            }
        }
    }
}

@Composable
private fun SupportBundleLines(bundle: SupportBundle, modifier: Modifier) {
    val context = LocalContext.current
    val codeStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    LazyColumn(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
        item {
            Text(
                pluralStringResource(
                    id = R.plurals.support_bundle_events,
                    count = bundle.events.size,
                    bundle.events.size,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = TextOnBackground,
            )
            if (0 < bundle.omitted) {
                Text(
                    pluralStringResource(
                        id = R.plurals.support_bundle_omitted,
                        count = bundle.omitted,
                        bundle.omitted,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
            // the header's and the events' own names, as support reads them
            bundle.header.forEach { (name, value) ->
                Text(supportCodeLine(name, value), style = codeStyle, color = TextMuted)
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        }
        itemsIndexed(bundle.events) { _, event ->
            Column(modifier = Modifier.padding(bottom = 8.dp)) {
                Text(
                    DateUtils.formatDateTime(
                        context,
                        event.atMillis,
                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                Text(
                    supportEventLine(event),
                    style = codeStyle,
                    color = TextOnBackground,
                )
            }
        }
    }
}

/**
 * What the person's agents may do here (§28.6's support key), which the
 * notice says they can stop: their own act in the app.
 */
@Composable
private fun SupportAgentsSheet(sheet: SupportSheet.Agents, actions: SupportActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
    ) {
        Text(
            stringResource(id = R.string.support_agents),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(12.dp))
        val settings = sheet.settings
        if (settings == null && sheet.error == null) {
            SkeletonGroup(modifier = Modifier.fillMaxWidth()) {
                repeat(2) {
                    SkeletonLine(height = 20.dp, modifier = Modifier.padding(vertical = 14.dp))
                }
            }
        }
        if (settings != null) {
            SupportSwitchRow(
                text = stringResource(id = R.string.support_agents_write),
                checked = settings.agents,
                enabled = !sheet.saving,
                toggle = { actions.setAgents(SupportAgentSwitch.Agents, !settings.agents) },
            )
            SupportSwitchRow(
                text = stringResource(id = R.string.support_agents_logs),
                checked = settings.agentLogs,
                enabled = !sheet.saving && settings.agents,
                toggle = { actions.setAgents(SupportAgentSwitch.AgentLogs, !settings.agentLogs) },
            )
        }
        sheet.automatic?.let { automatic ->
            SupportSwitchRow(
                text = stringResource(id = R.string.support_automatic),
                checked = automatic.on,
                enabled = !sheet.saving && (automatic.on || automatic.allowed),
                toggle = { actions.setAutomatic(!automatic.on) },
            )
            // what it lets go, said before the person turns it on
            Text(
                stringResource(id = R.string.support_automatic_detail, automatic.days),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            if (automatic.on) {
                Text(
                    stringResource(
                        id = R.string.support_automatic_until,
                        DateUtils.formatDateTime(
                            LocalContext.current,
                            automatic.untilMillis,
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH,
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }
        sheet.error?.let { error ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = R.string.support_not_saved),
                style = MaterialTheme.typography.bodySmall,
                color = TextDanger,
            )
            if (error.isNotEmpty()) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
    }
}

@Composable
private fun SupportSwitchRow(text: String, checked: Boolean, enabled: Boolean, toggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) TextOnBackground else TextMuted,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        URSwitch(checked = checked, toggle = toggle, enabled = enabled)
    }
}

@Composable
private fun SupportSheetPreview(content: @Composable () -> Unit) {
    URNetworkTheme {
        Box(modifier = Modifier.background(SheetBackground).padding(top = 24.dp)) {
            content()
        }
    }
}

@Preview
@Composable
private fun SupportNoticeSheetPreview() {
    SupportSheetPreview {
        SupportNoticeSheet(
            sheet = SupportSheet.Notice(previewDisclosure.copy(acknowledged = 0), asks = true),
            actions = PreviewSupportActions,
        )
    }
}

@Preview
@Composable
private fun SupportNoticeChangedPreview() {
    SupportSheetPreview {
        SupportNoticeSheet(
            sheet = SupportSheet.Notice(
                previewDisclosure.copy(version = 2),
                asks = true,
                error = "the vault is not writable",
            ),
            actions = PreviewSupportActions,
        )
    }
}

@Preview
@Composable
private fun SupportAttachSheetPreview() {
    SupportSheetPreview {
        SupportAttachContent(
            sheet = SupportSheet.Attach(selection = SupportAttachments(bundleChecked = true), followUp = false),
            settings = SupportScreenSettings.default(),
            actions = PreviewSupportActions,
            choose = {},
        )
    }
}

@Preview
@Composable
private fun SupportAgentsSheetPreview() {
    SupportSheetPreview {
        SupportAgentsSheet(
            sheet = SupportSheet.Agents(
                SupportAgentSettings(agents = true, agentLogs = false),
                automatic = SupportAutomatic(on = false, untilMillis = 0, days = 30, allowed = true),
            ),
            actions = PreviewSupportActions,
        )
    }
}
