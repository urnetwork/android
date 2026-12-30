package com.bringyour.network.ui.leaderboard

import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.components.URSnackbarHost
import com.bringyour.network.ui.components.tabletReadableColumn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.sideBySideSplit
import com.bringyour.network.ui.components.sidePaneWidth
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.MainBorderBase
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.indexedLazyListKey
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.keyboardScrollable
import com.bringyour.network.ui.theme.GreenStrong
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.launch

/** the Data tab: the last-4-payments data leaderboard */
private const val LEADERBOARD_TAB_DATA = 0

/** the Points tab: the all-time points leaderboard */
private const val LEADERBOARD_TAB_POINTS = 1

/** the Protocol tab: the SN25-aligned Top 200 board (apple/LEADERTOP.md) */
private const val LEADERBOARD_TAB_PROTOCOL = 2

/**
 * The leaderboard: one title, a Protocol | Points | Data tab row, and the
 * tab's content (Q14). Protocol, the first tab and the default, is the board
 * of apple/LEADERTOP.md; Points is the all-time points leaderboard
 * (android/POINTSLEADERBOARD.md); Data is the last-4-payments leaderboard,
 * frozen since the 2026-10-06 cutoff. The points view model (and its sdk
 * view controller) is only created once that tab is opened.
 *
 * `onOpenEarnings` opens Earnings at its Top 200 tile: the Protocol card's
 * "Claim on Earnings". `protocolTabRequested` (Earnings' "See the Protocol
 * leaderboard") shows the Protocol tab at its top, once: `onProtocolTabShown`
 * consumes the request.
 *
 * As the Leaderboard tab it splits by the window. Pushed from Account in the
 * five-tab shell (AccountLeaderboardScreen), it sits in a pane beside
 * Account's list from medium width, so that screen passes [listDetail] for
 * its pane and [showTitle] false, its top bar holding the title.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardScreen(
    leaderboardViewModel: LeaderboardViewModel = hiltViewModel(),
    onOpenEarnings: () -> Unit = {},
    protocolTabRequested: Boolean = false,
    onProtocolTabShown: () -> Unit = {},
    // the list-detail layout: the ranking with "Your network" beside it
    // instead of above the list; the tab's from medium width
    listDetail: Boolean = LocalWindowLayout.current.isMediumWidthOrWider,
    // the board's title above its tabs, where no top bar holds it
    showTitle: Boolean = true,
) {

    val refreshState = rememberPullToRefreshState()
    val snackbarHostState = remember { SnackbarHostState() }
    val leaderboardEntries = leaderboardViewModel.leaderboardEntries.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(LEADERBOARD_TAB_PROTOCOL) }
    // a tab tap, including a re-tap of the selected tab, scrolls that tab's
    // list to the top (mmm/DESIGNSTYLE.md "Long ranked lists"). The Data list
    // keeps its state here so the tap can reach it; the Points tab counts the
    // taps and resets itself (it also reloads after a seek)
    val dataListState = rememberLazyListState()
    var pointsTabTaps by remember { mutableIntStateOf(0) }
    var protocolTabTaps by remember { mutableIntStateOf(0) }
    LaunchedEffect(protocolTabRequested) {
        if (protocolTabRequested) {
            selectedTab = LEADERBOARD_TAB_PROTOCOL
            protocolTabTaps += 1
            onProtocolTabShown()
        }
    }
    // the Points tab's emoji tag editor, opened from its own-stats header,
    // which sits beside the list at medium width and up
    var showEmojiSheet by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // the list-detail layout puts the ranking with its tabs at the start,
    // "Your network" beside it instead of above the list, split at a fold
    val windowLayout = LocalWindowLayout.current
    var paneRowInWindow by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    val listOnLeft = LocalLayoutDirection.current == LayoutDirection.Ltr
    val paneRowWidth = paneRowInWindow.width / density.density
    val listWidth = sidePaneWidth(
        split = sideBySideSplit(
            containerStart = paneRowInWindow.left / density.density,
            width = paneRowWidth,
            fold = windowLayout.hinge,
            sidePaneOnLeft = listOnLeft,
        ),
        width = paneRowWidth,
        sidePaneOnLeft = listOnLeft,
    ).dp

    val genericErrorMessage = stringResource(id = R.string.something_went_wrong)
    // the Data tab loads with the screen, behind the default Protocol tab: its
    // failure shows once the Data tab does, never over another tab
    LaunchedEffect(leaderboardViewModel.displayErrorMsg, selectedTab) {
        if (leaderboardViewModel.displayErrorMsg && selectedTab == LEADERBOARD_TAB_DATA) {
            snackbarHostState.showSnackbar(
                message = genericErrorMessage,
                withDismissAction = true,
            )
            leaderboardViewModel.setDisplayErrorMsg(false)
        }
    }

    Scaffold(
        snackbarHost = {
            URSnackbarHost(hostState = snackbarHostState)
        },
    ) { innerPadding ->

        Row(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .onGloballyPositioned { paneRowInWindow = it.boundsInWindow() }
        ) {

            Column(
                modifier = if (listDetail) {
                    Modifier
                        .width(listWidth.coerceAtLeast(0.dp))
                        .fillMaxHeight()
                } else {
                    Modifier
                        .tabletReadableColumn()
                        .fillMaxSize()
                }
            ) {

                LeaderboardTabs(
                    selectedTab = selectedTab,
                    showTitle = showTitle,
                    onTabTap = { tab ->
                        val changed = tab != selectedTab
                        selectedTab = tab
                        when (tab) {
                            LEADERBOARD_TAB_POINTS -> pointsTabTaps += 1
                            LEADERBOARD_TAB_PROTOCOL -> protocolTabTaps += 1
                            else -> scope.launch {
                                // the list is not composed yet right after a
                                // switch, so it is placed rather than animated
                                if (changed) {
                                    dataListState.scrollToItem(0)
                                } else {
                                    dataListState.animateScrollToItem(0)
                                }
                            }
                        }
                    },
                )

                when (selectedTab) {
                    LEADERBOARD_TAB_PROTOCOL -> {
                        ProtocolLeaderboardTab(
                            snackbarHostState = snackbarHostState,
                            onOpenEarnings = onOpenEarnings,
                            resetToTop = protocolTabTaps,
                            showHeader = !listDetail,
                        )
                    }
                    LEADERBOARD_TAB_POINTS -> {
                        PointsLeaderboardTab(
                            snackbarHostState = snackbarHostState,
                            resetToTop = pointsTabTaps,
                            showHeader = !listDetail,
                            showEmojiSheet = showEmojiSheet,
                            setShowEmojiSheet = { showEmojiSheet = it },
                        )
                    }
                    else -> {
                        // the list's load is the sdk's: a failed read with
                        // nothing shown is the failure with Try again, under
                        // the header, never an empty list
                        val listFailed = leaderboardViewModel.listLoad == Sdk.DataLeaderboardLoadFailed
                        val listLoading = leaderboardViewModel.listLoad == Sdk.DataLeaderboardLoadLoading
                        if (!listFailed && (leaderboardViewModel.isInitializing || listLoading)) {

                            Column(
                                modifier = Modifier
                                    .fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator()
                            }

                        } else {
                            /**
                             * Data initialized
                             */

                            PullToRefreshBox(
                                isRefreshing = leaderboardViewModel.isLoading || leaderboardViewModel.isRefreshingList,
                                state = refreshState,
                                onRefresh = {
                                    leaderboardViewModel.fetchLeaderboardData()
                                },
                            ) {

                                LazyColumn(
                                    state = dataListState,
                                    modifier = Modifier
                                        .tabletReadableColumn()
                                        .fillMaxSize()
                                        // its rows take no focus: the keyboard
                                        // scrolls the list itself
                                        .keyboardScrollable(
                                            state = dataListState,
                                            scope = scope,
                                            linePx = with(density) { LeaderboardKeyboardLine.toPx() },
                                        )
                                ) {

                                    item {
                                        // beside the list in the list-detail layout
                                        if (!listDetail) {
                                            LeaderboardHeader(
                                                networkRank = leaderboardViewModel.networkRank,
                                                netProvidedFormatted = leaderboardViewModel.netProvidedFormatted,
                                                networkRankingPublic = leaderboardViewModel.isNetworkRankingPublic,
                                                toggleNetworkRankingPublic = leaderboardViewModel::toggleNetworkRankingVisibility
                                            )
                                        }
                                    }

                                    if (listFailed) {
                                        item(key = "leaderboard-failed") {
                                            SectionLoadError(
                                                onRetry = leaderboardViewModel::retryList,
                                                modifier = Modifier.padding(horizontal = KitSpace.l),
                                            )
                                        }
                                    } else {
                                        itemsIndexed(
                                            leaderboardEntries.value,
                                            // the server blanks out network_id for networks that opted out
                                            // of the public leaderboard, so private rows all share the
                                            // same empty id; the indexed key keeps every row unique
                                            key = { index, entry ->
                                                indexedLazyListKey("leaderboard", index, entry.networkId)
                                            },
                                        ) { index, entry ->
                                            Column {
                                                HorizontalDivider()
                                                LeaderboardEntry(
                                                    entry,
                                                    rank = index + 1,
                                                    netProvidedFormatted = remember(entry.netMiBCount) {
                                                        leaderboardViewModel.formatDataProvided(entry.netMiBCount)
                                                    },
                                                    isNetworkRow = leaderboardViewModel.networkId == entry.networkId
                                                )
                                            }
                                        }
                                        item {
                                            HorizontalDivider()
                                        }
                                    }

                                }
                            }

                        }
                    }
                }
            }

            if (listDetail) {
                VerticalDivider(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight(),
                    color = MainBorderBase
                )

                YourNetworkPane(
                    leaderboardViewModel = leaderboardViewModel,
                    selectedTab = selectedTab,
                    onEditEmoji = { showEmojiSheet = true },
                    onOpenEarnings = onOpenEarnings,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }

        }

    }

}

/**
 * "Your network" beside the ranking in the list-detail layout: the network's
 * standing and its leaderboard settings, which sit above the list on a phone.
 * With Protocol chosen it is the Protocol tab's banners, own-status card and
 * explainer (LEADERTOP §3); with Data, the current ranking, data provided,
 * points, the longest streak and the visibility toggle; with Points, the
 * Points tab's own card with its sort ranks, emoji tag and opt-in.
 */
@Composable
private fun YourNetworkPane(
    leaderboardViewModel: LeaderboardViewModel,
    selectedTab: Int,
    onEditEmoji: () -> Unit,
    onOpenEarnings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selectedTab == LEADERBOARD_TAB_PROTOCOL) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(top = KitSpace.l)
        ) {
            ProtocolHeader(
                viewModel = hiltViewModel(),
                onOpenEarnings = onOpenEarnings,
            )
        }
        return
    }
    val pointsViewModel: PointsLeaderboardViewModel = hiltViewModel()
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(top = KitSpace.l)
    ) {
        Text(
            stringResource(id = R.string.your_network),
            style = MaterialTheme.typography.labelLarge,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = KitSpace.l),
        )

        Spacer(modifier = Modifier.height(KitSpace.m))

        when (selectedTab) {
            LEADERBOARD_TAB_POINTS -> {
                val jwtNetworkName by pointsViewModel.ownNetworkName.collectAsState()
                PointsHeader(
                    viewModel = pointsViewModel,
                    ownName = pointsViewModel.me?.row?.displayName?.takeIf { it.isNotEmpty() } ?: jwtNetworkName,
                    onEditEmoji = onEditEmoji,
                )
            }
            else -> {
                val ownRow = pointsViewModel.me?.row
                LeaderboardHeader(
                    networkRank = leaderboardViewModel.networkRank,
                    netProvidedFormatted = leaderboardViewModel.netProvidedFormatted,
                    networkRankingPublic = leaderboardViewModel.isNetworkRankingPublic,
                    toggleNetworkRankingPublic = leaderboardViewModel::toggleNetworkRankingVisibility,
                    pointsFormatted = ownRow?.totalPointsText ?: "-",
                    longestStreakFormatted = ownRow?.longestStreakText ?: "-",
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeaderboardTabs(
    selectedTab: Int,
    // the board's title above the tabs; a top bar may hold it instead
    showTitle: Boolean,
    onTabTap: (Int) -> Unit,
) {
    val tabs = listOf(
        LEADERBOARD_TAB_PROTOCOL to stringResource(id = R.string.leaderboard_tab_protocol),
        LEADERBOARD_TAB_POINTS to stringResource(id = R.string.points),
        LEADERBOARD_TAB_DATA to stringResource(id = R.string.data),
    )

    Column(
        modifier = Modifier.padding(start = KitSpace.l, top = KitSpace.l, end = KitSpace.l),
    ) {
        if (showTitle) {
            Text(
                stringResource(id = R.string.leaderboard),
                style = MaterialTheme.typography.headlineSmall,
            )

            Spacer(modifier = Modifier.height(KitSpace.l))
        }

        // the row scrolls where large text or a long language needs more than
        // the width, so no label is cut
        SecondaryScrollableTabRow(
            selectedTabIndex = tabs.indexOfFirst { (id, _) -> id == selectedTab }.coerceAtLeast(0),
            modifier = Modifier.fillMaxWidth(),
            containerColor = Color.Transparent,
            // the first tab starts where the screen's text does
            edgePadding = 0.dp,
        ) {
            tabs.forEach { (id, label) ->
                Tab(
                    // fires on a re-tap of the selected tab too: that is the
                    // scroll-to-top gesture
                    onClick = { onTabTap(id) },
                    selected = selectedTab == id,
                    unselectedContentColor = TextMuted,
                    text = {
                        Text(label, maxLines = 1)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(KitSpace.l))
    }
}

@Composable
private fun LeaderboardHeader(
    networkRank: Int,
    netProvidedFormatted: String,
    networkRankingPublic: Boolean,
    toggleNetworkRankingPublic: suspend () -> Unit,
    // "Your network" beside the list adds the network's points and longest
    // streak (the Points tab's); above the list on a phone they are left out
    pointsFormatted: String? = null,
    longestStreakFormatted: String? = null,
) {
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.padding(horizontal = KitSpace.l),
    ) {
        Box(
            modifier = Modifier
                .background(
                    color = MainTintedBackgroundBase,
                    shape = KitShape.group
                )
                .padding(
                    start = KitSpace.l,
                    top = KitSpace.l,
                    // hacky due to line-height issue; the last row's switch
                    // fills the rest with its 48 dp touch target
                    bottom = KitSpace.s,
                    end = KitSpace.l
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(id = R.string.current_ranking),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
                Row(
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        if (networkRank > 0) "#${networkRank}" else "-",
                        style = KitType.figure
                    )

                    Spacer(modifier = Modifier.width(KitSpace.xs))
                }

                HorizontalDivider()

                Spacer(modifier = Modifier.height(KitSpace.s))

                Text(
                    stringResource(id = R.string.net_provided),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )

                Row(
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        netProvidedFormatted,
                        style = KitType.figure,
                    )

                }

                HorizontalDivider()

                listOfNotNull(
                    pointsFormatted?.let { R.string.points to it },
                    longestStreakFormatted?.let { R.string.longest_streak to it },
                ).forEach { (labelId, value) ->
                    Spacer(modifier = Modifier.height(KitSpace.s))

                    Text(
                        stringResource(id = labelId),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )

                    Text(
                        value,
                        style = KitType.figure,
                    )

                    HorizontalDivider()
                }

                // the switch's 48 dp touch target fills the rest
                Spacer(modifier = Modifier.height(KitSpace.xs))

                Row(
                    modifier = Modifier
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(id = R.string.display_network_on_leaderboard),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )

                    URSwitch(
                        checked = networkRankingPublic,
                        toggle = {

                            scope.launch {
                                toggleNetworkRankingPublic()
                            }

                        },
                    )
                }

            }
        }

        Spacer(modifier = Modifier.height(KitSpace.l))

        Text(
            stringResource(id = R.string.leaderboard_description),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )

        Spacer(modifier = Modifier.height(KitSpace.xl))

    }
}

/**
 * Keeps the first and last character and stars out the middle, so
 * "badname" reads as "b*****e". Names shorter than three characters have no
 * middle to star out -- indexing into them threw (empty names on `first()`,
 * single characters on a negative `repeat()` count) -- so they are masked
 * whole rather than left legible.
 */
private fun maskNetworkName(name: String): String =
    if (name.length < 3)
        "*".repeat(name.length.coerceAtLeast(1))
    else
        "${name.first()}${"*".repeat(name.length - 2)}${name.last()}"

@Composable
private fun LeaderboardEntry(
    row: LeaderboardEarnerUi,
    rank: Int,
    netProvidedFormatted: String,
    isNetworkRow: Boolean
) {

    val isPrivate = !row.isPublic

    val networkName = if (isPrivate)
        stringResource(id = R.string.private_network)
    else
        if (row.containsProfanity)
            maskNetworkName(row.networkName)
        else
            row.networkName

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "#${rank}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isNetworkRow) FontWeight.Bold else FontWeight.Normal,
                color = if (isNetworkRow) GreenStrong else TextMuted,
                modifier = Modifier.width(42.dp),
                textAlign = TextAlign.Start
            )

            Spacer(modifier = Modifier.width(KitSpace.s))

            Text(
                text = networkName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isNetworkRow) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    isNetworkRow -> GreenStrong
                    isPrivate -> TextMuted
                    else -> TextPrimary
                }
            )
        }

        Text(
            netProvidedFormatted,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isNetworkRow) FontWeight.Bold else FontWeight.Normal,
            color = if (isNetworkRow) GreenStrong else TextPrimary
        )

    }

}

/** One arrow press over a leaderboard: about one of its rows. */
internal val LeaderboardKeyboardLine = 56.dp
