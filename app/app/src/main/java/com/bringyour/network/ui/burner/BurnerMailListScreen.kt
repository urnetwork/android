package com.bringyour.network.ui.burner

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.ui.burner.actions.CleanupEntryPoints
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.burner.tools.BurnerMailToolsOffer
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.SkeletonBar
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import java.math.BigDecimal

/**
 * A list of mail: B3, every inbox and group together with chips to narrow it
 * to one, and B4, one inbox with its folders, Spam among them (B20). A tap
 * opens the message (B12).
 *
 * What the sdk does not offer yet is a row that says Coming soon, with no
 * control: in Spam, the model's verdict and the reports (AN-13).
 */
@Composable
internal fun BurnerMailListScreen(
    place: BurnerMailPlace,
    viewModel: BurnerMailListViewModel,
    // the message open beside the list, "" for none
    chosen: String,
    // null where the home is beside the list
    onBack: (() -> Unit)?,
    open: (BurnerRoute) -> Unit,
    mailToolsAction: ((BurnerMailToolsOffer) -> (() -> Unit)?)? = null,
) {
    // the sdk is read only while the list shows
    LifecycleStartEffect(viewModel, place) {
        viewModel.show(place)
        onStopOrDispose { viewModel.hide() }
    }
    // a list that starts over is shown from its top
    val starts = viewModel.model.starts
    LaunchedEffect(viewModel, starts) { viewModel.scrollToStart(starts) }
    BurnerMailListContent(
        ui = viewModel.model.ui,
        notice = viewModel.changes.ui.notice,
        settings = viewModel.settings,
        scroll = viewModel.scroll,
        chosen = chosen,
        actions = viewModel.actions,
        onBack = onBack,
        open = open,
        mailToolsOffer = viewModel.mailToolsOffer,
        mailToolsAction = mailToolsAction,
    )
}

/** What a list of mail lets the person do. */
internal interface BurnerMailActions {
    fun retry()
    fun setFolder(folder: BurnerFolder)
    fun setChip(address: String)
    fun loadMore()
    fun retryMore()
    fun notSpam(id: String)
    fun undo()
    fun dismiss(notice: BurnerNotice)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerMailListContent(
    ui: BurnerMailUi,
    notice: BurnerNotice?,
    settings: BurnerMailSettings,
    scroll: LazyListState,
    chosen: String,
    actions: BurnerMailActions,
    onBack: (() -> Unit)?,
    open: (BurnerRoute) -> Unit,
    mailToolsOffer: BurnerMailToolsOffer? = null,
    mailToolsAction: ((BurnerMailToolsOffer) -> (() -> Unit)?)? = null,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            TopAppBar(
                title = { BurnerMailTitleLines(ui = ui) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(id = R.string.back),
                            )
                        }
                    }
                },
                actions = {
                    if (ui.body is BurnerMailBody.Mail) {
                        if (ui.place != BurnerMailPlace.AllInboxes) {
                            BurnerMailMenu(
                                openTrash = { actions.setFolder(BurnerFolder.TRASH) },
                                offer = mailToolsOffer?.takeIf {
                                    ui.place is BurnerMailPlace.Inbox && it.origin == ui.mailTools && mailToolsAction != null
                                },
                                mailToolsAction = mailToolsAction,
                            )
                        }
                        // Category sending waits for the SDK's category reply path (AN-71).
                        if (ui.place !is BurnerMailPlace.Category) {
                            IconButton(
                                onClick = {
                                    open(BurnerRoute.Compose(from = (ui.place as? BurnerMailPlace.Inbox)?.address.orEmpty()))
                                },
                            ) {
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = stringResource(id = R.string.burner_new_message),
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
        snackbarHost = {
            BurnerNoticeBar(notice = notice, settings = settings, undo = actions::undo, dismiss = actions::dismiss)
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .tabletReadableColumn(),
        ) {
            ui.banner?.let { BurnerBannerLine(banner = it, retry = actions::retry) }
            when (val body = ui.body) {
                is BurnerMailBody.Host -> BurnerHostLines(words = body.words)
                BurnerMailBody.NotReady -> BurnerCentered {
                    BurnerCenteredLine(stringResource(id = R.string.burner_not_ready))
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(onClick = actions::retry) {
                        Text(stringResource(id = R.string.try_again))
                    }
                }
                BurnerMailBody.GroupUnavailable -> BurnerCentered {
                    BurnerCenteredLine(stringResource(id = R.string.burner_group_unavailable))
                    TextButton(onClick = actions::retry) { Text(stringResource(id = R.string.retry)) }
                }
                is BurnerMailBody.MailOff -> BurnerMailOff(message = body.message)
                is BurnerMailBody.Failed -> {
                    BurnerMailPicker(ui = ui, actions = actions)
                    BurnerCentered {
                        SectionLoadError(onRetry = actions::retry)
                        BurnerSdkMessage(body.message)
                    }
                }
                BurnerMailBody.Loading -> {
                    BurnerMailPicker(ui = ui, actions = actions)
                    BurnerMailLoading()
                }
                is BurnerMailBody.Mail -> {
                    BurnerMailPicker(ui = ui, actions = actions)
                    val offer = mailToolsOffer
                    if (ui.open && ui.folder == BurnerFolder.SPAM && offer != null &&
                        ui.place is BurnerMailPlace.Inbox && offer.origin == ui.mailTools && mailToolsAction != null
                    ) {
                        CleanupEntryPoints(ui.place, offer.origin.target.memberId, spam = true) {
                            offer.enrollment.current && offer.origin == ui.mailTools
                        }
                    }
                    BurnerMailRows(
                        ui = ui,
                        list = body.list,
                        settings = settings,
                        scroll = scroll,
                        chosen = chosen,
                        actions = actions,
                        open = open,
                    )
                }
            }
        }
    }
}

/** The list's name, what it is and how much of it is unread. */
@Composable
private fun BurnerMailTitleLines(ui: BurnerMailUi) {
    val title = ui.title
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                if (ui.place == BurnerMailPlace.AllInboxes) {
                    stringResource(id = R.string.burner_all_inboxes)
                } else {
                    title.name
                },
                style = if (ui.place == BurnerMailPlace.AllInboxes) {
                    TopBarTitleTextStyle
                } else {
                    TopBarTitleTextStyle.merge(TextStyle(textDirection = TextDirection.Ltr))
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            val line = when {
                !title.receives -> R.string.burner_not_receiving
                else -> when (title.kind) {
                    BurnerInboxKind.MAIN -> R.string.burner_inbox_main
                    BurnerInboxKind.AGENT -> R.string.burner_inbox_agent
                    BurnerInboxKind.ALL, BurnerInboxKind.INBOX, BurnerInboxKind.ADMIN, null -> null
                }
            }
            line?.let {
                Text(
                    stringResource(id = it),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (title.receives) TextMuted else Amber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        title.unread?.takeIf { it.some }?.let { BurnerCountPill(it) }
    }
}

/** What an inbox holds beside its four folders. */
private class BurnerMailMenuState(val offer: BurnerMailToolsOffer?, val openTools: (() -> Unit)?)

@Composable
private fun BurnerMailMenu(
    openTrash: () -> Unit,
    offer: BurnerMailToolsOffer?,
    mailToolsAction: ((BurnerMailToolsOffer) -> (() -> Unit)?)?,
) {
    var shown by remember { mutableStateOf<BurnerMailMenuState?>(null) }
    val displayed = shown
    val offered = displayed?.offer
    val openTools = displayed?.openTools
    LaunchedEffect(offer) {
        if (shown?.offer?.let { it !== offer } == true) shown = null
    }
    Box {
        IconButton(
            onClick = { shown = BurnerMailMenuState(offer, offer?.let { mailToolsAction?.invoke(it) }) },
            modifier = Modifier.focusRing(shape = CircleShape),
        ) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(id = R.string.burner_more))
        }
        DropdownMenu(
            expanded = displayed != null && (offered == null || offered === offer),
            onDismissRequest = { shown = null },
            containerColor = MainTintedBackgroundBase,
            border = FloatingEdgeBorder,
        ) {
            if (openTools != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(id = R.string.burner_mail_tools)) },
                    modifier = Modifier.heightIn(min = 48.dp).focusRing(),
                    onClick = {
                        shown = null
                        openTools()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.burner_folder_trash)) },
                onClick = {
                    shown = null
                    openTrash()
                },
            )
        }
    }
}

/** A folder's name. */
@StringRes
internal fun burnerFolderWord(folder: BurnerFolder): Int = when (folder) {
    BurnerFolder.INBOX -> R.string.burner_folder_inbox
    BurnerFolder.SENT -> R.string.burner_folder_sent
    BurnerFolder.SPAM -> R.string.burner_folder_spam
    BurnerFolder.ARCHIVE -> R.string.burner_folder_archive
    BurnerFolder.TRASH -> R.string.burner_folder_trash
}

/** The folders of one inbox (B4), or the addresses All inboxes can be narrowed to (B3). */
@Composable
private fun BurnerMailPicker(ui: BurnerMailUi, actions: BurnerMailActions) {
    if (ui.place != BurnerMailPlace.AllInboxes) {
        // the trash stands with them while it shows
        val folders = BurnerFolder.entries.filter { it != BurnerFolder.TRASH || ui.folder == BurnerFolder.TRASH }
        SecondaryScrollableTabRow(
            selectedTabIndex = folders.indexOf(ui.folder),
            containerColor = PageBackground,
            edgePadding = 4.dp,
        ) {
            for (folder in folders) {
                Tab(
                    selected = ui.folder == folder,
                    // the one that shows goes back to its top
                    onClick = { actions.setFolder(folder) },
                    text = { Text(stringResource(id = burnerFolderWord(folder)), maxLines = 1) },
                )
            }
        }
        return
    }
    if (ui.chips.isEmpty()) {
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = ui.chip.isEmpty(),
            onClick = { actions.setChip("") },
            label = { Text(stringResource(id = R.string.burner_all)) },
        )
        for (chip in ui.chips) {
            FilterChip(
                selected = ui.chip == chip.address,
                onClick = { actions.setChip(chip.address) },
                label = {
                    Text(
                        chip.name,
                        style = MaterialTheme.typography.labelLarge.merge(TextStyle(textDirection = TextDirection.Ltr)),
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

/** Bars where the mail will be, its rows' size. */
@Composable
private fun BurnerMailLoading() {
    SkeletonGroup(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(modifier = Modifier.height(12.dp))
        SkeletonLine(height = 48.dp, cornerRadius = 12.dp)
        Spacer(modifier = Modifier.height(20.dp))
        SkeletonBar(width = 72.dp, height = 12.dp)
        Spacer(modifier = Modifier.height(12.dp))
        SkeletonLine(height = 264.dp, cornerRadius = 16.dp)
    }
}

@Composable
private fun BurnerMailRows(
    ui: BurnerMailUi,
    list: BurnerMailList,
    settings: BurnerMailSettings,
    scroll: LazyListState,
    chosen: String,
    actions: BurnerMailActions,
    open: (BurnerRoute) -> Unit,
) {
    // older mail is read as the list nears its end
    val nearEnd by remember(scroll, settings) {
        derivedStateOf {
            val last = scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            scroll.layoutInfo.totalItemsCount - settings.loadAheadCount <= last
        }
    }
    LaunchedEffect(nearEnd, list.more, list.sections) {
        if (nearEnd && list.more == BurnerMore.Ready) {
            actions.loadMore()
        }
    }
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
    ) {
        item(key = "search") {
            val place = ui.place
            BurnerSearchRow(
                hint = if (place != BurnerMailPlace.AllInboxes) {
                    stringResource(id = R.string.burner_search_one, leftToRight(ui.title.name))
                } else {
                    stringResource(id = R.string.burner_search_all)
                },
                onClick = {
                    open(when (place) {
                        BurnerMailPlace.AllInboxes -> BurnerRoute.Search()
                        is BurnerMailPlace.Inbox -> BurnerRoute.Search(address = place.address, groupRepoId = place.groupRepoId)
                        is BurnerMailPlace.Category -> BurnerRoute.Search(category = place.label)
                    })
                },
            )
        }
        if (ui.place is BurnerMailPlace.Category) {
            item(key = "earlier-addresses") {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(id = R.string.burner_category_earlier_addresses),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    Text(stringResource(id = R.string.coming_soon), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        }
        if (list.empty) {
            item(key = "empty") {
                Text(
                    stringResource(id = R.string.burner_no_mail),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                )
            }
        }
        list.sections.forEachIndexed { index, section ->
            // by its place, so a day that stood twice would still be two
            item(key = "day:$index") {
                Text(
                    burnerDayText(section),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextMuted,
                    modifier = Modifier
                        .padding(start = 4.dp, top = 20.dp, bottom = 8.dp)
                        .semantics { heading() },
                )
            }
            sectionRows(section, ui, settings, chosen, actions, open)
        }
        more(list.more, actions)
        if (list.unreadable) {
            item(key = "unreadable") {
                BurnerNoteLine(stringResource(id = R.string.burner_unreadable), color = Amber)
            }
        }
        if (ui.folder == BurnerFolder.SPAM) {
            item(key = "coming") {
                // coming: what the sdk does not offer yet, with nothing to press
                Spacer(modifier = Modifier.height(20.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MainTintedBackgroundBase),
                ) {
                    BurnerComingRow(titleId = R.string.burner_spam_model)
                    HorizontalDivider()
                    BurnerComingRow(titleId = R.string.burner_spam_reports)
                }
            }
        }
    }
}

/** A day's mail, as one card. */
private fun LazyListScope.sectionRows(
    section: BurnerMailSection,
    ui: BurnerMailUi,
    settings: BurnerMailSettings,
    chosen: String,
    actions: BurnerMailActions,
    open: (BurnerRoute) -> Unit,
) {
    itemsIndexed(section.rows, key = { _, row -> row.id }, contentType = { _, _ -> "mail" }) { index, row ->
        val top = if (index == 0) 16.dp else 0.dp
        val bottom = if (index == section.rows.lastIndex) 16.dp else 0.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                .background(MainTintedBackgroundBase),
        ) {
            if (0 < index) {
                HorizontalDivider(modifier = Modifier.padding(start = 62.dp))
            }
            BurnerMailRowItem(
                row = row,
                settings = settings,
                selected = chosen == row.id,
                onClick = { open(BurnerRoute.Message(row.id)) },
                onNotSpam = if (row.spam != null && ui.open) {
                    { actions.notSpam(row.id) }
                } else {
                    null
                },
            )
        }
    }
}

/** What is past the list's end. */
private fun LazyListScope.more(more: BurnerMore, actions: BurnerMailActions) {
    when (more) {
        BurnerMore.End -> Unit
        BurnerMore.Ready, BurnerMore.Loading -> item(key = "more") {
            SkeletonGroup(modifier = Modifier.padding(top = 12.dp)) {
                SkeletonLine(height = 84.dp, cornerRadius = 16.dp)
            }
        }
        is BurnerMore.Failed -> item(key = "more-failed") {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(id = R.string.burner_more_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(onClick = actions::retryMore) {
                        Text(stringResource(id = R.string.try_again))
                    }
                }
                if (more.message.isNotEmpty()) {
                    Text(more.message, style = MaterialTheme.typography.bodySmall.merge(contentDirection), color = TextMuted)
                }
            }
        }
        BurnerMore.Paused -> item(key = "more-paused") {
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                TextButton(onClick = actions::retryMore) {
                    Text(stringResource(id = R.string.burner_look_further))
                }
            }
        }
    }
}

// synthetic, as the sdk's own tests have it
private fun previewRow(
    id: String,
    name: String,
    subject: String,
    unread: Boolean = false,
    tag: String = "",
    label: BurnerLabel = BurnerLabel.VALIDATED,
    code: String = "",
    spam: BurnerSpamLine? = null,
) = BurnerMailRow(
    id = id,
    sender = burnerSender("$name <$name@sender.example>", BurnerMailSettings.default()),
    subject = subject,
    snippet = "Still on for the market? I can bring the folding table.",
    timeMillis = 0,
    day = BurnerDay.Today,
    unread = unread,
    flagged = false,
    attachmentCount = 0,
    tag = tag,
    label = label,
    code = code,
    spam = spam,
)

private fun previewList(vararg rows: BurnerMailRow) = BurnerMailBody.Mail(
    BurnerMailList(listOf(BurnerMailSection(BurnerDay.Today, rows.toList())), BurnerMore.End, unreadable = false),
)

@Composable
private fun BurnerMailListPreviewOf(ui: BurnerMailUi) {
    URNetworkTheme {
        BurnerMailListContent(
            ui = ui,
            notice = null,
            settings = BurnerMailSettings.default(),
            scroll = rememberLazyListState(),
            chosen = "",
            actions = PreviewBurnerMailActions,
            onBack = {},
            open = {},
        )
    }
}

internal object PreviewBurnerMailActions : BurnerMailActions {
    override fun retry() = Unit
    override fun setFolder(folder: BurnerFolder) = Unit
    override fun setChip(address: String) = Unit
    override fun loadMore() = Unit
    override fun retryMore() = Unit
    override fun notSpam(id: String) = Unit
    override fun undo() = Unit
    override fun dismiss(notice: BurnerNotice) = Unit
}

@Preview
@Composable
private fun BurnerAllInboxesPreview() {
    BurnerMailListPreviewOf(
        BurnerMailUi(
            open = true,
            title = BurnerMailTitle("", null, burnerCount(10, complete = true, BurnerHomeSettings.default()), receives = true),
            chips = listOf(
                BurnerMailChip("sam@net.example", "sam@"),
                BurnerMailChip("family@net.example", "family@"),
            ),
            body = previewList(
                previewRow("1", "Dana", "Saturday plans", unread = true, tag = "sam@", code = "663194"),
                previewRow("2", "Alex", "Potluck list", tag = "family@", label = BurnerLabel.MEMBER),
                previewRow("3", "Lena", "Shift swap", tag = "sam@", label = BurnerLabel.OPPORTUNISTIC),
            ),
        ),
    )
}

@Preview
@Composable
private fun BurnerSpamPreview() {
    BurnerMailListPreviewOf(
        BurnerMailUi(
            open = true,
            place = BurnerMailPlace.Inbox("sam@net.example"),
            title = BurnerMailTitle("sam@", BurnerInboxKind.MAIN, null, receives = true),
            folder = BurnerFolder.SPAM,
            body = previewList(
                previewRow("1", "Parcel", "Your package", spam = BurnerSpamLine(BurnerSpamReason.FILTER, BigDecimal("0.99"))),
                previewRow("2", "Winner", "You have been selected", spam = BurnerSpamLine(BurnerSpamReason.SENDER_CHECK, null)),
                previewRow("3", "Coins", "Double it", spam = BurnerSpamLine(BurnerSpamReason.VERDICT, null)),
            ),
        ),
    )
}

@Preview
@Composable
private fun BurnerMailEmptyPreview() {
    BurnerMailListPreviewOf(
        BurnerMailUi(
            open = true,
            place = BurnerMailPlace.Inbox("receipts@net.example"),
            title = BurnerMailTitle("receipts@", BurnerInboxKind.INBOX, null, receives = false),
            body = BurnerMailBody.Mail(BurnerMailList(listOf(), BurnerMore.End, unreadable = true)),
        ),
    )
}

@Preview
@Composable
private fun BurnerMailLoadingPreview() {
    BurnerMailListPreviewOf(BurnerMailUi(body = BurnerMailBody.Loading))
}

@Preview
@Composable
private fun BurnerMailHostPreview() {
    BurnerMailListPreviewOf(BurnerMailUi(body = BurnerMailBody.Host(sidecarStateWords(SidecarHostState.Starting))))
}
