package com.bringyour.network.ui.support

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarStateWords
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.SkeletonBar
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Support tab in the five-tab shell: S1, the conversation with
 * URnetwork's support, over the sdk's Support(). It takes the place of the
 * Feedback tab, whose survey is Account › Settings › Rate URnetwork
 * ([openFeedback]; Q-UI-16).
 *
 * The person's messages and their agents' stand on the right, each agent's
 * under its name with how it was sent; support's replies on the left, as
 * information: plain text, with nothing in it to press. Each item carries its
 * number and its status. The newest is at the composer (DESIGN-UI.md's time
 * order, the mockup's thread). While the service is switched off the screen
 * says support is not open yet, with the sdk's own words, and never shows a
 * made-up conversation.
 */
@Composable
fun SupportConversationScreen(
    openFeedback: () -> Unit = {},
    viewModel: SupportViewModel = hiltViewModel(),
) {
    // the conversation is read, and its replies marked read, only while it shows
    LifecycleStartEffect(viewModel) {
        viewModel.setVisible(true)
        onStopOrDispose { viewModel.setVisible(false) }
    }
    SupportConversation(
        ui = viewModel.ui,
        draft = viewModel.draft,
        composerFocus = viewModel.composerFocus,
        settings = viewModel.settings,
        actions = viewModel.actions,
        openFeedback = openFeedback,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SupportConversation(
    ui: SupportUi,
    draft: String,
    composerFocus: Int,
    settings: SupportScreenSettings,
    actions: SupportActions,
    openFeedback: () -> Unit,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column(modifier = Modifier.semantics(mergeDescendants = true) { heading() }) {
                        Text(stringResource(id = R.string.support), style = TopBarTitleTextStyle)
                        Text(
                            stringResource(id = R.string.support_urnetwork),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                },
                actions = {
                    // where there is something to set: the conversation is open
                    if (ui.open && ui.composer !is SupportComposer.Hidden) {
                        IconButton(onClick = actions::openAgents) {
                            Icon(
                                Icons.Outlined.SmartToy,
                                contentDescription = stringResource(id = R.string.support_agents),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
        bottomBar = {
            SupportComposerBar(
                ui = ui,
                draft = draft,
                composerFocus = composerFocus,
                actions = actions,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .tabletReadableColumn(),
        ) {
            ui.banner?.let { SupportBannerLine(banner = it, retry = actions::retry) }
            SupportRecordCards(cards = ui.records, open = ui.open, actions = actions)
            when (val body = ui.body) {
                is SupportBody.Host -> SupportLines(words = body.words)
                SupportBody.Loading -> SupportLoading()
                is SupportBody.Failed -> SupportFailed(message = body.message, retry = actions::retry)
                is SupportBody.NotOpen -> SupportNotOpen(
                    message = body.message,
                    retry = actions::retry,
                    openFeedback = openFeedback,
                )
                SupportBody.Empty -> SupportEmpty()
                is SupportBody.Thread -> SupportThread(
                    rows = body.rows,
                    deleting = ui.deleting,
                    // a reply needs somewhere to write, or the notice to read first
                    canReply = ui.open &&
                        (ui.composer is SupportComposer.Open || ui.composer is SupportComposer.AsksFirst),
                    canDelete = ui.open,
                    actions = actions,
                )
            }
        }
    }

    SupportSheetHost(ui = ui, settings = settings, actions = actions)
    SupportConfirmHost(confirm = ui.confirm, actions = actions)
}

/** Why the conversation above is not current, in one line. */
@Composable
private fun SupportBannerLine(banner: SupportBanner, retry: () -> Unit) {
    val line = when (banner) {
        is SupportBanner.Host -> stringResource(id = banner.words.lineId)
        is SupportBanner.Unreached -> stringResource(id = R.string.support_unreached)
        is SupportBanner.Stale -> stringResource(id = R.string.load_failed)
    }
    val message = when (banner) {
        is SupportBanner.Host -> banner.words.message
        is SupportBanner.Unreached -> banner.message
        is SupportBanner.Stale -> banner.message
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MainTintedBackgroundBase)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(line, style = MaterialTheme.typography.bodySmall, color = Amber)
            if (message.isNotEmpty()) {
                Text(message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
        // the host comes back by itself; the service is asked again
        if (banner !is SupportBanner.Host) {
            TextButton(onClick = retry) {
                Text(stringResource(id = R.string.try_again))
            }
        }
    }
}

/** The host's words in place of the conversation. */
@Composable
private fun SupportLines(words: SidecarStateWords) {
    SupportCentered {
        Text(
            stringResource(id = words.lineId),
            style = MaterialTheme.typography.bodyLarge,
            color = TextMuted,
            textAlign = TextAlign.Center,
        )
        if (words.message.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            SupportSdkMessage(words.message)
        }
    }
}

@Composable
private fun SupportFailed(message: String, retry: () -> Unit) {
    SupportCentered {
        SectionLoadError(onRetry = retry)
        if (message.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            SupportSdkMessage(message)
        }
    }
}

/**
 * The service is off, or no policy names it: what the sdk said, and the form
 * that reaches support meanwhile.
 */
@Composable
private fun SupportNotOpen(message: String, retry: () -> Unit, openFeedback: () -> Unit) {
    SupportCentered {
        Text(
            stringResource(id = R.string.support_not_open),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        if (message.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            SupportSdkMessage(message)
        }
        Spacer(modifier = Modifier.height(24.dp))
        URButton(onClick = openFeedback) { style ->
            Text(stringResource(id = R.string.settings_rate_urnetwork), style = style)
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = retry) {
            Text(stringResource(id = R.string.try_again))
        }
    }
}

@Composable
private fun SupportEmpty() {
    SupportCentered {
        Icon(
            Icons.Outlined.ChatBubbleOutline,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            stringResource(id = R.string.support_empty_line),
            style = MaterialTheme.typography.bodyLarge,
            color = TextMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** The sdk's own message for a person, as it wrote it. */
@Composable
private fun SupportSdkMessage(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun SupportCentered(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        content()
    }
}

/** Bars where the conversation will be, its bubbles' size. */
@Composable
private fun SupportLoading() {
    SkeletonGroup(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
            SkeletonBar(width = 220.dp, height = 44.dp, modifier = Modifier.align(Alignment.End), cornerRadius = 18.dp)
            Spacer(modifier = Modifier.height(12.dp))
            SkeletonBar(width = 260.dp, height = 64.dp, cornerRadius = 18.dp)
            Spacer(modifier = Modifier.height(12.dp))
            SkeletonBar(width = 180.dp, height = 44.dp, modifier = Modifier.align(Alignment.End), cornerRadius = 18.dp)
        }
    }
}

/** The conversation, its newest at the bottom, where it opens. */
@Composable
private fun SupportThread(
    rows: List<SupportRow>,
    deleting: Set<String>,
    canReply: Boolean,
    canDelete: Boolean,
    actions: SupportActions,
) {
    val newestFirst = remember(rows) { rows.asReversed() }
    val listState = rememberLazyListState()
    // rows come in under the newest one: where it was in view, the new newest
    // is brought into view, and a person reading further up is left there,
    // unless it is the message they just sent
    val newest = newestFirst.firstOrNull()
    val newestKey = newest?.key
    val shownNewest = remember { arrayOf(newestKey) }
    SideEffect {
        if (shownNewest[0] != newestKey) {
            shownNewest[0] = newestKey
            if (newest is SupportRow.Outbox || listState.firstVisibleItemIndex == 0) {
                listState.requestScrollToItem(0)
            }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        reverseLayout = true,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        items(newestFirst, key = { it.key }, contentType = { it::class }) { row ->
            when (row) {
                is SupportRow.Day -> SupportDay(epochDay = row.epochDay)
                is SupportRow.Message -> SupportMessageRow(row)
                is SupportRow.Item -> SupportItemRow(
                    row = row,
                    deleting = row.entry in deleting,
                    canReply = canReply,
                    canDelete = canDelete,
                    actions = actions,
                )
                is SupportRow.Outbox -> SupportOutboxRow(row)
            }
        }
    }
}

@Composable
private fun SupportDay(epochDay: Long) {
    val context = LocalContext.current
    // named again when the language changes
    val locale = LocalConfiguration.current.locales[0]
    val text = remember(epochDay, locale) { supportDayText(context, epochDay) }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = TextMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
    )
}

// the platform's own words: Today and Yesterday, else the date, with its year when it is not this one
private fun supportDayText(context: Context, epochDay: Long): String {
    val zone = ZoneId.systemDefault()
    val day = LocalDate.ofEpochDay(epochDay)
    val noonMillis = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    val today = LocalDate.now(zone)
    return if (day == today || day == today.minusDays(1)) {
        DateUtils.getRelativeTimeSpanString(noonMillis, today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), DateUtils.DAY_IN_MILLIS).toString()
    } else {
        DateUtils.formatDateTime(context, noonMillis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
}

private val MyBubble: Color get() = Pink.copy(alpha = 0.12f).compositeOver(MainTintedBackgroundBase)
private val AgentBubble: Color get() = BlueMedium.copy(alpha = 0.10f).compositeOver(MainTintedBackgroundBase)

@Composable
private fun SupportMessageRow(row: SupportRow.Message) {
    val mine = row.sender !is SupportSender.Support
    Column(
        // who wrote it and what they wrote are read as one
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        if (row.showSender) {
            SupportSenderLine(row.sender)
        }
        SupportBubble(
            text = row.text,
            color = when (row.sender) {
                SupportSender.Support -> MainTintedBackgroundBase
                SupportSender.Me -> MyBubble
                is SupportSender.Agent, is SupportSender.Automatic -> AgentBubble
            },
            mine = mine,
        )
    }
}

@Composable
private fun SupportSenderLine(sender: SupportSender) {
    when (sender) {
        SupportSender.Me -> Unit
        SupportSender.Support -> Text(
            stringResource(id = R.string.support_urnetwork),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp),
        )
        is SupportSender.Agent -> SupportSentBy(name = sender.name, lineId = sender.lineId)
        is SupportSender.Automatic -> SupportSentBy(name = "", lineId = sender.lineId)
    }
}

/** An agent's name, and how its message was sent. */
@Composable
private fun SupportSentBy(name: String, @StringRes lineId: Int) {
    Row(
        modifier = Modifier.padding(end = 6.dp, top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (name.isNotEmpty()) {
            Text(
                name,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Text(
            stringResource(id = lineId),
            style = MaterialTheme.typography.labelSmall,
            color = BlueMedium,
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(BlueMedium.copy(alpha = 0.16f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/**
 * One message as plain text: it can be selected and copied, and nothing in it
 * is made a link or a button, support's above all.
 */
@Composable
private fun SupportBubble(text: String, color: Color, mine: Boolean, faint: Boolean = false) {
    SelectionContainer {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (faint) TextMuted else TextOnBackground,
            modifier = Modifier
                .widthIn(max = 480.dp)
                .padding(start = if (mine) 40.dp else 0.dp, end = if (mine) 0.dp else 40.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (mine) 18.dp else 6.dp,
                        bottomEnd = if (mine) 6.dp else 18.dp,
                    )
                )
                .background(color)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** An item's number, its status, and what the person may do with it. */
@Composable
private fun SupportItemRow(
    row: SupportRow.Item,
    deleting: Boolean,
    canReply: Boolean,
    canDelete: Boolean,
    actions: SupportActions,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            supportNumber(row.entry),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
        )
        row.chip?.let { SupportChipLabel(it) }
        if (deleting) {
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = TextMuted, strokeWidth = 2.dp)
            }
        } else if (row.held && (canReply || canDelete)) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(id = R.string.support_item_actions, row.entry),
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = MainTintedBackgroundBase,
                    // the light theme's floating hairline
                    border = FloatingEdgeBorder,
                ) {
                    if (canReply) {
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.support_reply_on, row.entry)) },
                            onClick = {
                                menuOpen = false
                                actions.replyTo(row.entry)
                            },
                        )
                    }
                    if (canDelete) {
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(id = R.string.delete), color = Red)
                            },
                            onClick = {
                                menuOpen = false
                                actions.requestDelete(row.entry)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportChipLabel(chip: SupportChip) {
    val color = when (chip.color) {
        SupportChipColor.GREEN -> Green
        SupportChipColor.AMBER -> Amber
        SupportChipColor.BLUE -> BlueMedium
        SupportChipColor.GRAY -> TextMuted
        SupportChipColor.RED -> Red
    }
    Text(
        if (chip.version == null) {
            stringResource(id = chip.textId)
        } else {
            stringResource(id = chip.textId, chip.version)
        },
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** A message this device still holds. */
@Composable
private fun SupportOutboxRow(row: SupportRow.Outbox) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.End,
    ) {
        SupportBubble(
            text = row.text ?: stringResource(id = R.string.support_outbox_message),
            color = MyBubble,
            mine = true,
            // a line of the app's own, not the person's words
            faint = row.text == null,
        )
        Spacer(modifier = Modifier.height(4.dp))
        SupportChipLabel(row.chip)
    }
}

/** Actions that do nothing, for the previews. */
internal object PreviewSupportActions : SupportActions {
    override fun retry() = Unit
    override fun editDraft(text: String) = Unit
    override fun send() = Unit
    override fun openFirstNotice() = Unit
    override fun readNotice() = Unit
    override fun acknowledge() = Unit
    override fun dismissSheet() = Unit
    override fun openAttach() = Unit
    override fun chooseImages(uris: List<String>) = Unit
    override fun setImagesChecked(checked: Boolean) = Unit
    override fun removeSelectedImage(index: Int) = Unit
    override fun setBundleChecked(checked: Boolean) = Unit
    override fun previewBundle() = Unit
    override fun closePreview() = Unit
    override fun addSelection() = Unit
    override fun removeImages() = Unit
    override fun removeBundle() = Unit
    override fun replyTo(entry: String) = Unit
    override fun clearReply() = Unit
    override fun requestDelete(entry: String) = Unit
    override fun confirmDelete() = Unit
    override fun requestRecordErase(entry: String) = Unit
    override fun confirmRecordErase() = Unit
    override fun dismissRecord(entry: String) = Unit
    override fun sendAnyway() = Unit
    override fun dismissConfirm() = Unit
    override fun openAgents() = Unit
    override fun setAgents(moved: SupportAgentSwitch, on: Boolean) = Unit
    override fun setAutomatic(on: Boolean) = Unit
}

/** A notice in a few words, for the previews. */
internal val previewDisclosure = SupportDisclosure(
    id = SUPPORT_DISCLOSURE_ID,
    version = 1,
    revision = 0,
    locale = "en",
    summary = "Not end-to-end encrypted: URnetwork reads everything you and your agents send to support.",
    exposedLines = listOf("Each message is kept readable on the support service."),
    privateLines = listOf("Support reads no other data of yours."),
    acknowledged = 1,
    changed = false,
)

@Composable
private fun SupportPreview(ui: SupportUi, draft: String = "") {
    URNetworkTheme {
        SupportConversation(
            ui = ui,
            draft = draft,
            composerFocus = 0,
            settings = SupportScreenSettings.default(),
            actions = PreviewSupportActions,
            openFeedback = {},
        )
    }
}

@Preview
@Composable
private fun SupportThreadPreview() {
    SupportPreview(
        ui = SupportUi(
            open = true,
            body = SupportBody.Thread(
                supportRows(
                    items = listOf(
                        SupportItem(
                            entry = "100172", status = "received", fixedIn = "", updatedMillis = 1_796_083_300_000,
                            messages = listOf(
                                SupportMessage(1, "release-bot", "released", "The stream drops after 10 minutes idle.", 1_796_083_300_000, reply = false),
                            ),
                            waiting = listOf(), notSent = listOf(), approvalPending = listOf(),
                        ),
                        SupportItem(
                            entry = "100171", status = "fixed", fixedIn = "2.31", updatedMillis = 1_796_000_000_000,
                            messages = listOf(
                                SupportMessage(1, "you", "human", "The VPN drops after sleep.", 1_795_990_000_000, reply = false),
                                SupportMessage(2, "support", "", "Thanks: 2.31 fixes it.", 1_796_000_000_000, reply = true),
                            ),
                            waiting = listOf(), notSent = listOf(), approvalPending = listOf(),
                        ),
                    ),
                    sentTexts = mapOf(),
                    zone = ZoneId.of("UTC"),
                    settings = SupportScreenSettings.default(),
                ),
            ),
            composer = SupportComposer.Open(previewDisclosure, ready = true),
        ),
        draft = "It drops again",
    )
}

@Preview
@Composable
private fun SupportRecordPreview() {
    val erasure = SupportErasure(
        erasureId = "1", state = SupportErasureState.Waiting, entryCount = 4, erasedCount = 1, unreadCount = 0,
        teamKeepsRow = true, error = "",
    )
    SupportPreview(
        ui = SupportUi(
            open = true,
            body = SupportBody.Empty,
            composer = SupportComposer.Open(previewDisclosure, ready = true),
            records = listOf(
                SupportRecordCard("100172", SupportRecordStep.Offered()),
                SupportRecordCard("100171", SupportRecordStep.Answered(erasure)),
            ),
        ),
    )
}

@Preview
@Composable
private fun SupportEmptyPreview() {
    SupportPreview(
        ui = SupportUi(
            open = true,
            body = SupportBody.Empty,
            composer = SupportComposer.AsksFirst(previewDisclosure.copy(acknowledged = 0)),
        ),
    )
}

@Preview
@Composable
private fun SupportNotOpenPreview() {
    SupportPreview(
        ui = SupportUi(
            body = SupportBody.NotOpen("support is not available in this release: reach support through the app's form"),
        ),
    )
}

@Preview
@Composable
private fun SupportHostPreview() {
    SupportPreview(ui = SupportUi(body = SupportBody.Host(sidecarStateWords(SidecarHostState.Starting))))
}

@Preview
@Composable
private fun SupportLoadingPreview() {
    SupportPreview(ui = SupportUi(body = SupportBody.Loading))
}
