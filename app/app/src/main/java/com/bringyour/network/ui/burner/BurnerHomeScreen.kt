package com.bringyour.network.ui.burner

import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.AllInbox
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.ui.burner.actions.Announcement
import com.bringyour.network.ui.burner.actions.Gear
import com.bringyour.network.ui.burner.actions.RecordMenu
import com.bringyour.network.ui.burner.actions.rememberRecordMenu
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarStateWords
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.burner.compose.BurnerOutboxHomeRow
import com.bringyour.network.ui.burner.compose.BurnerOutboxLine
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.SkeletonBar
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.expandableRow
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import kotlinx.coroutines.delay

/**
 * The Burner tab's first screen: B1, the person's inboxes, groups and
 * categories over the SDK's Mail Book() and Inbox(), with the mail indexer
 * setup status at the top, and B2, the same screen before they have an
 * address, which asks them to make one. Each row opens its screen
 * (BurnerNavGraph.kt).
 *
 * Whether Burner fills passwords is Android's own selection, which its row
 * offers to make and reads again at each return (BurnerFillPasswordsRow).
 * What the sdk does not offer yet is a row that says Coming soon, with no
 * control: mail another device receives and the sync status (AN-16).
 */
@Composable
internal fun BurnerHomeScreen(
    // the profile's name, "" while it is not known
    profileName: String,
    open: (BurnerRoute) -> Unit,
    viewModel: BurnerHomeViewModel = hiltViewModel(),
    // what is open beside the home in a wide window, null for nothing
    chosen: BurnerRoute? = null,
) {
    // the sdk is read, and codes are held, only while the home shows
    LifecycleStartEffect(viewModel) {
        viewModel.setVisible(true)
        onStopOrDispose { viewModel.setVisible(false) }
    }
    LaunchedEffect(viewModel, profileName) { viewModel.setProfileName(profileName) }
    BurnerHomeContent(
        ui = viewModel.ui,
        settings = viewModel.settings,
        actions = viewModel.actions,
        open = open,
        chosen = chosen,
        outbox = viewModel.outbox,
        records = rememberRecordMenu(viewModel.ui.open) { open(BurnerRoute.Indexer) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerHomeContent(
    ui: BurnerHomeUi,
    settings: BurnerHomeSettings,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute? = null,
    // what the person wrote and is not done with, null for nothing
    outbox: BurnerOutboxLine? = null,
    records: RecordMenu? = null,
) {
    val home = (ui.body as? BurnerBody.Home)?.home
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.tab_burner),
                        style = TopBarTitleTextStyle,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                actions = {
                    records?.Gear()
                    if (home != null && home.canWrite) {
                        IconButton(onClick = { open(BurnerRoute.Compose()) }) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = stringResource(id = R.string.burner_new_message),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .tabletReadableColumn(),
        ) {
            records?.Announcement()
            ui.banner?.let { BurnerBannerLine(banner = it, retry = actions::retry) }
            when (val body = ui.body) {
                is BurnerBody.Host -> BurnerHostLines(words = body.words)
                BurnerBody.Loading, is BurnerBody.Home -> BurnerHomeList(
                    home = home,
                    indexerWhileLoading = ui.indexerWhileLoading,
                    ready = ui.open,
                    settings = settings,
                    actions = actions,
                    open = open,
                    chosen = chosen,
                    outbox = outbox,
                )
                BurnerBody.NotReady -> BurnerCentered {
                    BurnerCenteredLine(stringResource(id = R.string.burner_not_ready))
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(onClick = actions::retry) {
                        Text(stringResource(id = R.string.try_again))
                    }
                }
                is BurnerBody.Failed -> BurnerCentered {
                    SectionLoadError(onRetry = actions::retry)
                    BurnerSdkMessage(body.message)
                }
                is BurnerBody.MailOff -> BurnerMailOff(message = body.message)
            }
        }
    }

    ui.newInbox?.let { form ->
        BurnerNewInboxSheet(form = form, open = ui.open, actions = actions)
    }
}

/** Why the home below is not current, in one line. */
@Composable
internal fun BurnerBannerLine(banner: BurnerBanner, retry: () -> Unit) {
    val line = when (banner) {
        is BurnerBanner.Host -> stringResource(id = banner.words.lineId)
        is BurnerBanner.Stale -> stringResource(id = R.string.load_failed)
    }
    val message = when (banner) {
        is BurnerBanner.Host -> banner.words.message
        is BurnerBanner.Stale -> banner.message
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
                Text(message, style = MaterialTheme.typography.bodySmall.merge(contentDirection), color = TextMuted)
            }
        }
        // the host comes back by itself
        if (banner is BurnerBanner.Stale) {
            TextButton(onClick = retry) {
                Text(stringResource(id = R.string.try_again))
            }
        }
    }
}

/** The host's words in place of the home. */
@Composable
internal fun BurnerHostLines(words: SidecarStateWords) {
    BurnerCentered {
        BurnerCenteredLine(stringResource(id = words.lineId))
        BurnerSdkMessage(words.message)
    }
}

/** The network has no mail: what the sdk said, and that the app cannot turn it on yet (AN-52). */
@Composable
internal fun BurnerMailOff(message: String) {
    BurnerCentered {
        Text(
            stringResource(id = R.string.burner_mail_off),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(8.dp))
        BurnerCenteredLine(stringResource(id = R.string.burner_mail_off_line))
        BurnerSdkMessage(message)
    }
}

@Composable
internal fun BurnerCenteredLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = TextMuted,
        textAlign = TextAlign.Center,
    )
}

/** The sdk's own message for a person, as it wrote it. */
@Composable
internal fun BurnerSdkMessage(message: String) {
    if (message.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall.merge(contentDirection),
            color = TextMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun BurnerCentered(content: @Composable () -> Unit) {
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

/** Placeholders below the indexer while the home waits for the book. */
@Composable
private fun BurnerHomeRowsLoading() {
    SkeletonGroup {
        Spacer(modifier = Modifier.height(12.dp))
        SkeletonLine(height = 44.dp, cornerRadius = 12.dp)
        Spacer(modifier = Modifier.height(24.dp))
        SkeletonBar(width = 72.dp, height = 12.dp)
        Spacer(modifier = Modifier.height(12.dp))
        SkeletonLine(height = 180.dp, cornerRadius = 16.dp)
        Spacer(modifier = Modifier.height(24.dp))
        SkeletonBar(width = 96.dp, height = 12.dp)
        Spacer(modifier = Modifier.height(12.dp))
        SkeletonLine(height = 120.dp, cornerRadius = 16.dp)
    }
}

/** B1 and B2 keep the indexer row in the same scrollable slot as the book loads. */
@Composable
private fun BurnerHomeList(
    home: BurnerHome?,
    indexerWhileLoading: BurnerIndexerLine?,
    // a controller is open: creates can run
    ready: Boolean,
    settings: BurnerHomeSettings,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
    outbox: BurnerOutboxLine?,
) {
    val firstAddress = remember { BringIntoViewRequester() }
    val scroll = rememberCoroutineScope()
    val categories = home?.categories
    val anyCode = categories is BurnerSection.Rows && categories.rows.any { it.codes.isNotEmpty() }
    // the codes' countdown; it stands still while there is none
    val codeClock = rememberClock(everyMillis = settings.codeTickMillis, runs = anyCode)
    var burnedShown by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
    ) {
        item(key = "indexer") {
            BurnerIndexerCard(line = home?.indexer ?: indexerWhileLoading, open = open)
        }
        if (home == null) {
            item(key = "home-loading") { BurnerHomeRowsLoading() }
            return@LazyColumn
        }
        item(key = "suggestions") {
            com.bringyour.network.ui.bot.balance.ComputeFirstSuggestion(burner = true, used = home.create == null) {
                scroll.launch { firstAddress.bringIntoView() }
            }
        }
        if (home.storageFull) {
            item(key = "storage-full") {
                BurnerNoteLine(stringResource(id = R.string.burner_storage_full), color = Amber)
            }
        }
        if (home.indexerNotice.isNotEmpty()) {
            item(key = "indexer-notice") {
                BurnerNoteLine(home.indexerNotice, color = TextMuted)
            }
        }
        // before the first address there is nothing to search
        if (home.create == null) {
            item(key = "search") {
                BurnerSearchRow(
                    hint = stringResource(id = R.string.burner_search_hint),
                    onClick = { open(BurnerRoute.Search()) },
                )
            }
        }

        // a message that waits for the person comes before their mail
        if (outbox != null) {
            item(key = "outbox") {
                BurnerOutboxHomeRow(
                    line = outbox,
                    chosen = chosen == BurnerRoute.Outbox,
                    onClick = { open(BurnerRoute.Outbox) },
                )
            }
        }

        item(key = "inboxes-title") {
            BurnerSectionTitle(
                titleId = R.string.burner_inboxes,
                actionId = R.string.burner_add_inbox.takeIf { home.canAddInbox },
                onAction = actions::openNewInbox,
            )
        }
        section(home.inboxes, "inboxes", retry = actions::retry, keyOf = { "inbox:${it.kind}:${it.address}" }) { row ->
            BurnerInboxRowItem(row = row, open = open, chosen = chosen)
        }
        home.create?.let { form ->
            item(key = "create") {
                Spacer(modifier = Modifier.height(if (home.inboxes is BurnerSection.Rows && home.inboxes.rows.isEmpty()) 0.dp else 10.dp))
                Column(Modifier.bringIntoViewRequester(firstAddress)) {
                    BurnerCreateCard(form = form, adminStays = home.showsAdmin, open = ready, actions = actions)
                }
            }
        }

        // before the first address there is nobody to share one with yet
        val noGroups = home.groups is BurnerSection.Rows && home.groups.rows.isEmpty()
        if (home.create == null || !noGroups) {
            item(key = "groups-title") {
                BurnerSectionTitle(
                    titleId = R.string.burner_groups,
                    actionId = R.string.burner_new_group.takeIf { home.create == null },
                    onAction = { open(BurnerRoute.NewGroup) },
                )
            }
            if (noGroups) {
                item(key = "groups-empty") {
                    BurnerNoteLine(stringResource(id = R.string.burner_groups_empty), color = TextMuted)
                }
            }
            section(home.groups, "groups", retry = actions::retry, keyOf = { "group:${it.address}" }) { row ->
                BurnerGroupRowItem(row = row, open = open, chosen = chosen)
            }
        }

        val noCategories = home.categories is BurnerSection.Rows && home.categories.rows.isEmpty()
        item(key = "categories-title") {
            BurnerSectionTitle(
                titleId = R.string.burner_categories,
                // the empty card has the button
                actionId = R.string.burner_new_category.takeIf { !noCategories },
                onAction = { open(BurnerRoute.NewCategory) },
            )
        }
        home.logins?.let { logins ->
            item(key = "logins") {
                BurnerNoteLine(stringResource(id = logins.lineId), color = Amber, message = logins.message)
            }
        }
        if (noCategories) {
            item(key = "categories-empty") {
                BurnerCategoriesEmpty(onNew = { open(BurnerRoute.NewCategory) })
            }
        }
        section(home.categories, "categories", retry = actions::retry, keyOf = { "category:${it.label}" }) { row ->
            BurnerCategoryRowItem(row = row, settings = settings, clock = codeClock, open = open, chosen = chosen)
        }
        if (home.burned.isNotEmpty()) {
            item(key = "burned-title") {
                BurnerBurnedToggle(
                    count = home.burned.size,
                    shown = burnedShown,
                    onToggle = { burnedShown = !burnedShown },
                )
            }
            if (burnedShown) {
                section(
                    BurnerSection.Rows(home.burned),
                    "burned",
                    retry = actions::retry,
                    keyOf = { "burned:${it.label}" },
                ) { row ->
                    BurnerCategoryRowItem(row = row, settings = settings, clock = codeClock, open = open, chosen = chosen)
                }
            }
        }

        item(key = "fill") {
            // whether Android fills with Burner: Android's selection, read again at each return
            Spacer(modifier = Modifier.height(20.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MainTintedBackgroundBase),
            ) {
                BurnerFillPasswordsRow()
            }
        }

        item(key = "coming") {
            // coming: what the sdk does not offer yet, with nothing to press
            Spacer(modifier = Modifier.height(20.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MainTintedBackgroundBase),
            ) {
                BurnerComingRow(titleId = R.string.burner_other_devices)
                HorizontalDivider()
                BurnerComingRow(titleId = R.string.burner_sync_status)
            }
        }
    }
}

/** A list's rows as one card, or the line that says it could not be read. */
private fun <T> LazyListScope.section(
    section: BurnerSection<T>,
    name: String,
    retry: () -> Unit,
    keyOf: (T) -> String,
    row: @Composable (T) -> Unit,
) {
    when (section) {
        is BurnerSection.Failed -> item(key = "$name-failed") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MainTintedBackgroundBase)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                SectionLoadError(onRetry = retry)
                if (section.message.isNotEmpty()) {
                    Text(section.message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
        is BurnerSection.Rows -> {
            // a list with one key twice ends the screen
            val rows = section.rows.distinctBy(keyOf)
            itemsIndexed(rows, key = { _, value -> keyOf(value) }, contentType = { _, _ -> name }) { index, value ->
                val top = if (index == 0) 16.dp else 0.dp
                val bottom = if (index == rows.lastIndex) 16.dp else 0.dp
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                        .background(MainTintedBackgroundBase),
                ) {
                    if (0 < index) {
                        HorizontalDivider(modifier = Modifier.padding(start = 62.dp))
                    }
                    row(value)
                }
            }
        }
    }
}

@Composable
private fun BurnerSectionTitle(
    @StringRes titleId: Int,
    // null for a section with nothing to add
    @StringRes actionId: Int?,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(id = titleId),
            style = MaterialTheme.typography.labelLarge,
            color = TextMuted,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
                .semantics { heading() },
        )
        if (actionId != null) {
            TextButton(onClick = onAction) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text(stringResource(id = actionId))
            }
        }
    }
}

/** A line between the sections, in the sdk's words too where it has some. */
@Composable
internal fun BurnerNoteLine(text: String, color: Color, message: String = "") {
    Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
        if (message.isNotEmpty()) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
    }
}

private val BurnerIndexerShape = RoundedCornerShape(14.dp)

/** Whether the network has a mail indexer set up. */
@Composable
private fun BurnerIndexerCard(
    line: BurnerIndexerLine?,
    open: (BurnerRoute) -> Unit,
) {
    val standing = stringResource(R.string.burner_indexer_standing)
    val absent = stringResource(R.string.burner_indexer_not_set_up)
    val unknown = stringResource(R.string.burner_indexer_unknown)
    val setUp = stringResource(R.string.burner_indexer_set_up)
    val ask = stringResource(R.string.burner_indexer_ask)

    Box(Modifier.fillMaxWidth()) {
        // Reserve the tallest actual row at this width and font scale.
        Box(Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics {}) {
            BurnerIndexerBox(title = standing, color = TextMuted)
            BurnerIndexerBox(title = absent, color = Amber, action = setUp)
            BurnerIndexerBox(title = absent, color = Amber, detail = ask)
            BurnerIndexerBox(title = unknown, color = TextMuted)
        }

        if (line == null || line == BurnerIndexerLine.Loading) {
            val semantics = if (line == BurnerIndexerLine.Loading) {
                val label = stringResource(R.string.burner_indexer)
                Modifier.clearAndSetSemantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                }
            } else {
                Modifier
            }
            Box(
                Modifier
                    .matchParentSize()
                    .clip(BurnerIndexerShape)
                    .background(MainBorderBase)
                    .skeletonShimmer()
                    .then(semantics),
            )
        } else {
            val title = when (line) {
                BurnerIndexerLine.Standing -> standing
                is BurnerIndexerLine.Absent -> absent
                BurnerIndexerLine.Unknown, BurnerIndexerLine.Loading -> unknown
            }
            val offer = (line as? BurnerIndexerLine.Absent)?.ask
            BurnerIndexerBox(
                title = title,
                color = if (line is BurnerIndexerLine.Absent) Amber else TextMuted,
                modifier = Modifier
                    .matchParentSize()
                    .focusRing(shape = BurnerIndexerShape)
                    .clip(BurnerIndexerShape)
                    .clickable(role = Role.Button) { open(BurnerRoute.Indexer) },
                action = setUp.takeIf { offer == BurnerIndexerAsk.SET_UP },
                detail = ask.takeIf { offer == BurnerIndexerAsk.ASK_AN_ADMIN },
            )
        }
    }
}

@Composable
private fun BurnerIndexerBox(
    title: String,
    color: Color,
    modifier: Modifier = Modifier,
    action: String? = null,
    detail: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.08f), BurnerIndexerShape)
            .border(1.dp, color.copy(alpha = 0.24f), BurnerIndexerShape)
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            if (action != null) {
                Text(
                    action,
                    style = MaterialTheme.typography.labelLarge,
                    color = color,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextFaint,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Opens search (B5). Nothing is typed here. */
@Composable
internal fun BurnerSearchRow(hint: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MainTintedBackgroundBase)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
        Text(
            hint,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BurnerInboxRowItem(row: BurnerInboxRow, open: (BurnerRoute) -> Unit, chosen: BurnerRoute?) {
    val route = if (row.kind == BurnerInboxKind.ALL) BurnerRoute.AllInboxes else BurnerRoute.Inbox(row.address)
    val icon = when (row.kind) {
        BurnerInboxKind.ALL -> Icons.Outlined.AllInbox
        BurnerInboxKind.MAIN -> Icons.Outlined.MailOutline
        BurnerInboxKind.INBOX -> Icons.Outlined.Inbox
        BurnerInboxKind.AGENT -> Icons.Outlined.SmartToy
        BurnerInboxKind.ADMIN -> Icons.Outlined.Shield
    }
    val lineId = when {
        !row.receives -> R.string.burner_not_receiving
        else -> when (row.kind) {
            BurnerInboxKind.ALL -> R.string.burner_all_inboxes_line
            BurnerInboxKind.MAIN -> R.string.burner_inbox_main
            BurnerInboxKind.INBOX -> null
            BurnerInboxKind.AGENT -> R.string.burner_inbox_agent
            BurnerInboxKind.ADMIN -> R.string.burner_inbox_admin
        }
    }
    BurnerRow(
        icon = icon,
        onClick = { open(route) },
        count = row.unread,
        selected = chosen == route,
    ) {
        if (row.kind == BurnerInboxKind.ALL) {
            Text(stringResource(id = R.string.burner_all_inboxes), style = MaterialTheme.typography.bodyLarge)
        } else {
            BurnerAddressText(row.address)
        }
        lineId?.let {
            Text(
                if (it == R.string.burner_inbox_admin) {
                    stringResource(id = it, leftToRight("postmaster@"), leftToRight("abuse@"))
                } else {
                    stringResource(id = it)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (row.receives) TextMuted else Amber,
            )
        }
    }
}

@Composable
private fun BurnerGroupRowItem(row: BurnerGroupRow, open: (BurnerRoute) -> Unit, chosen: BurnerRoute?) {
    BurnerRow(
        icon = Icons.Outlined.Group,
        onClick = { open(BurnerRoute.Group(row.address)) },
        count = row.unread,
        selected = chosen == BurnerRoute.Group(row.address),
    ) {
        BurnerAddressText(row.address)
        Text(
            if (row.receives) burnerPeopleText(row) else stringResource(id = R.string.burner_not_receiving),
            style = MaterialTheme.typography.bodySmall,
            color = if (row.receives) TextMuted else Amber,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A group's people: "you, dana, 2 others". */
@Composable
private fun burnerPeopleText(row: BurnerGroupRow): String {
    val parts = mutableListOf<String>()
    if (row.you) {
        parts.add(stringResource(id = R.string.burner_group_you))
    }
    parts.addAll(row.names)
    if (parts.isEmpty()) {
        return if (row.others == 0) {
            stringResource(id = R.string.burner_group_nobody)
        } else {
            pluralStringResource(id = R.plurals.burner_group_people, count = row.others, row.others)
        }
    }
    if (0 < row.others) {
        parts.add(pluralStringResource(id = R.plurals.burner_group_others, count = row.others, row.others))
    }
    return parts.joinToString(", ")
}

@Composable
private fun BurnerCategoryRowItem(
    row: BurnerCategoryRow,
    settings: BurnerHomeSettings,
    clock: State<Long>,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
) {
    BurnerRow(
        icon = Icons.Outlined.Key,
        onClick = { open(BurnerRoute.Category(row.label)) },
        // a category with nothing unread says so by having no count
        count = row.unread?.takeIf { it.some },
        alignment = Alignment.Top,
        selected = chosen == BurnerRoute.Category(row.label),
    ) {
        if (row.sites.isEmpty()) {
            BurnerAddressText(row.label)
        } else {
            Text(
                row.sites.joinToString(", ") + if (0 < row.moreSites) ", +${row.moreSites}" else "",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.address.isNotEmpty() && row.address != row.label) {
            Text(
                row.address,
                style = MaterialTheme.typography.bodySmall.merge(
                    TextStyle(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                ),
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BurnerChipRow(row = row, settings = settings, clock = clock)
    }
}

/** What a category holds and the codes live now; no room for one with nothing to say. */
@Composable
private fun BurnerChipRow(row: BurnerCategoryRow, settings: BurnerHomeSettings, clock: State<Long>) {
    if (!row.paused && row.siteCount < 2 && !row.hasPassword && !row.hasCode && !row.hasNotes && row.codes.isEmpty()) {
        return
    }
    FlowRow(
        modifier = Modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (row.paused) {
            BurnerChip(text = stringResource(id = R.string.burner_paused), color = Amber)
        }
        if (1 < row.siteCount) {
            BurnerChip(text = pluralStringResource(id = R.plurals.burner_sites, count = row.siteCount, row.siteCount))
        }
        if (row.hasPassword) {
            BurnerChip(text = stringResource(id = R.string.password_label))
        }
        // the live code says it
        if (row.hasCode && row.codes.isEmpty()) {
            BurnerChip(text = stringResource(id = R.string.burner_code))
        }
        if (row.hasNotes) {
            BurnerChip(text = stringResource(id = R.string.burner_notes))
        }
        row.codes.forEach { chip ->
            BurnerCodeChipItem(chip = chip, settings = settings, clock = clock)
        }
    }
}

@Composable
private fun BurnerChip(text: String, color: Color = TextOnBackground) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/**
 * One live code, with how much of its time is left. A tap copies it, marked
 * sensitive. Past its end it is not drawn, whatever the next read says.
 */
@Composable
private fun BurnerCodeChipItem(chip: BurnerCodeChip, settings: BurnerHomeSettings, clock: State<Long>) {
    val now by clock
    if (0 < chip.endMillis && chip.endMillis <= now) {
        return
    }
    BurnerCopyChip(
        text = chip.text,
        code = chip.code,
        shownMillis = settings.copiedShownMillis,
        site = chip.site,
        lead = {
            if (chip.startMillis in 1 until chip.endMillis) {
                CircularProgressIndicator(
                    progress = {
                        ((chip.endMillis - now).toFloat() / (chip.endMillis - chip.startMillis)).coerceIn(0f, 1f)
                    },
                    modifier = Modifier.size(13.dp),
                    color = BlueMedium,
                    trackColor = FaintMark,
                    strokeWidth = 2.dp,
                )
            } else {
                BurnerCodeClock()
            }
        },
    )
}

/** No category yet: what one is, and the way to make the first. */
@Composable
private fun BurnerCategoriesEmpty(onNew: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MainTintedBackgroundBase)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.Key, contentDescription = null, tint = Pink, modifier = Modifier.size(32.dp))
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            stringResource(id = R.string.burner_categories_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(12.dp))
        // the screen's one primary button is Create address
        URButton(onClick = onNew, style = ButtonStyle.OUTLINE) { style ->
            Text(stringResource(id = R.string.burner_new_category), style = style)
        }
    }
}

/** The burned categories, folded away until asked for. */
@Composable
private fun BurnerBurnedToggle(count: Int, shown: Boolean, onToggle: () -> Unit) {
    TextButton(
        onClick = onToggle,
        modifier = Modifier
            .padding(top = 4.dp)
            .expandableRow(expanded = shown, onToggle = onToggle),
    ) {
        Text(
            pluralStringResource(id = R.plurals.burner_burned, count = count, count),
            color = TextMuted,
        )
        Icon(
            if (shown) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = TextFaint,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** [text] kept left to right inside a line of any direction, as an address reads. */
@Composable
internal fun leftToRight(text: String): String =
    BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl)
        .unicodeWrap(text, TextDirectionHeuristics.LTR)

/** An address as a row's first line: left to right in every language. */
@Composable
internal fun BurnerAddressText(address: String) {
    Text(
        address,
        style = MaterialTheme.typography.bodyLarge.merge(TextStyle(textDirection = TextDirection.Ltr)),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** One row of a list: its icon, its lines and its unread count. */
@Composable
private fun BurnerRow(
    icon: ImageVector,
    onClick: () -> Unit,
    count: BurnerCount?,
    alignment: Alignment.Vertical = Alignment.CenterVertically,
    // its screen is open beside the list, in a wide window
    selected: Boolean = false,
    lines: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.background(Pink.copy(alpha = 0.12f)).semantics { this.selected = true } else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = alignment,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MainBorderBase),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            lines()
        }
        count?.let { BurnerCountPill(it) }
    }
}

@Composable
internal fun BurnerCountPill(count: BurnerCount) {
    val description = pluralStringResource(id = R.plurals.burner_unread, count = count.number, count.number)
    Text(
        burnerCountText(count, LocalConfiguration.current.locales[0]),
        style = MaterialTheme.typography.labelMedium,
        color = if (count.some) OnHueFill else TextMuted,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (count.some) Pink else TextFaint.copy(alpha = 0.4f))
            .defaultMinSize(minWidth = 24.dp)
            .padding(horizontal = 7.dp, vertical = 3.dp)
            .semantics { contentDescription = description },
    )
}

/** The time now, told again every [everyMillis] while [runs]. */
@Composable
internal fun rememberClock(everyMillis: Long, runs: Boolean): State<Long> =
    produceState(initialValue = System.currentTimeMillis(), everyMillis, runs) {
        value = System.currentTimeMillis()
        while (runs) {
            delay(everyMillis)
            value = System.currentTimeMillis()
        }
    }

private fun previewInbox(kind: BurnerInboxKind, address: String, unread: Int) = BurnerInboxRow(
    kind = kind,
    address = address,
    unread = burnerCount(unread, complete = true, BurnerHomeSettings.default()),
    receives = true,
)

// synthetic, as the sdk's own tests have it
private val previewHome = BurnerHome(
    indexer = BurnerIndexerLine.Standing,
    storageFull = false,
    indexerNotice = "",
    inboxes = BurnerSection.Rows(
        listOf(
            previewInbox(BurnerInboxKind.ALL, "", 8),
            previewInbox(BurnerInboxKind.MAIN, "sam@net.example", 5),
            previewInbox(BurnerInboxKind.ADMIN, "admin@net.example", 0),
        ),
    ),
    create = null,
    canAddInbox = true,
    groups = BurnerSection.Rows(
        listOf(
            BurnerGroupRow(
                address = "family@net.example", you = true, names = listOf("dana"), others = 2,
                unread = burnerCount(2, complete = true, BurnerHomeSettings.default()), receives = true,
            ),
        ),
    ),
    categories = BurnerSection.Rows(
        listOf(
            BurnerCategoryRow(
                label = "otter-4821", sites = listOf("shop.example"), moreSites = 0,
                address = "shop@otter-4821.net.example", siteCount = 1, hasPassword = true, hasCode = true,
                hasNotes = true, paused = false,
                codes = listOf(BurnerCodeChip(text = "418 207", code = "418207", site = "", startMillis = 0, endMillis = 0)),
                unread = burnerCount(2, complete = true, BurnerHomeSettings.default()),
            ),
        ),
    ),
    burned = listOf(),
    logins = null,
)

@Composable
private fun BurnerHomePreviewOf(ui: BurnerHomeUi) {
    URNetworkTheme {
        BurnerHomeContent(
            ui = ui,
            settings = BurnerHomeSettings.default(),
            actions = PreviewBurnerHomeActions,
            open = {},
        )
    }
}

@Preview
@Composable
private fun BurnerHomePreview() {
    BurnerHomePreviewOf(BurnerHomeUi(open = true, body = BurnerBody.Home(previewHome)))
}

@Preview
@Composable
private fun BurnerFirstRunPreview() {
    BurnerHomePreviewOf(
        BurnerHomeUi(
            open = true,
            body = BurnerBody.Home(
                previewHome.copy(
                    indexer = BurnerIndexerLine.Absent(BurnerIndexerAsk.SET_UP),
                    inboxes = BurnerSection.Rows(listOf(previewInbox(BurnerInboxKind.ADMIN, "admin@net.example", 1))),
                    create = BurnerAddressForm(text = "sam", suffix = "@net.example", check = BurnerCheck.Available),
                    canAddInbox = false,
                    groups = BurnerSection.Rows(listOf()),
                    categories = BurnerSection.Rows(listOf()),
                ),
            ),
        ),
    )
}

@Preview
@Composable
private fun BurnerMailOffPreview() {
    BurnerHomePreviewOf(BurnerHomeUi(open = true, body = BurnerBody.MailOff("mail: the network has no mailcfg")))
}

@Preview
@Composable
private fun BurnerHostPreview() {
    BurnerHomePreviewOf(BurnerHomeUi(body = BurnerBody.Host(sidecarStateWords(SidecarHostState.Starting))))
}

@Preview
@Composable
private fun BurnerLoadingPreview() {
    BurnerHomePreviewOf(BurnerHomeUi(body = BurnerBody.Loading))
}
