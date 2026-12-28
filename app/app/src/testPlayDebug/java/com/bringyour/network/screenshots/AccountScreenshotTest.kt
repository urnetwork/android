package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.AccountDetailPlaceholder
import com.bringyour.network.ui.account.AccountPagesScreen
import com.bringyour.network.ui.account.AccountRow
import com.bringyour.network.ui.account.AccountScreen
import com.bringyour.network.ui.account.AccountSidecarRowsState
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.sideBySideSplit
import com.bringyour.network.ui.components.sidePaneWidth
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The Account tab at each window size: one column at compact width, and from
 * medium width the list-detail layout, the account list in the side pane
 * (sideBySideSplit) beside a detail pane with no screen chosen yet.
 */
class AccountScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWidth() = capture("account-compact")

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumWidth() = capture("account-medium")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedWidth() = capture("account-expanded")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun compactHeight() = capture("account-compact-height")

    // the whole list with the five tabs (UI-87), in a window as tall as it
    @Test
    @Config(qualifiers = "w411dp-h1400dp-port-xhdpi")
    fun wholeListWithTheFiveTabs() = capture("account-five-tabs-list", TopLevelTabs.open, shellAccountRows)

    // the points could not be read, for a person who reads the largest text
    @Test
    @Config(qualifiers = "w411dp-h1400dp-port-xhdpi", fontScale = 2f)
    fun pointsNotReadLargestText() = capture("account-points-failed-largest", pointsFailed = true)

    // the page behind the list's first row, beside it
    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun accountsOwnPages() {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                AccountListDetail(viewModels, chosenRoute = Route.AccountPages, sidecarRows = shellAccountRows) {
                    AccountPagesScreen(
                        rows = listOf(
                            Sdk.SidecarAccountRowProfile, Sdk.SidecarAccountRowSessions, Sdk.SidecarAccountRowApiKeys, Sdk.SidecarAccountRowDomains,
                            Sdk.SidecarAccountRowReferrals,
                        ).map { AccountRow(it, Sdk.SidecarAccountGroupAccount) },
                        guest = false,
                        navigate = {},
                        onBack = {},
                    )
                }
            }
        }
        compose.captureWindow("account-pages-expanded")
    }

    private fun capture(
        name: String,
        tabs: List<TopLevelScaffoldRoutes> = TopLevelTabs.closed,
        rows: AccountSidecarRowsState? = null,
        pointsFailed: Boolean = false,
    ) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = tabs) {
                AccountListDetail(viewModels, sidecarRows = rows, pointsFailed = pointsFailed)
            }
        }
        compose.captureWindow(name)
    }
}

/** Account's list with the five tabs, as the sdk gives a team's Android phone (sidecar_account_rows_view_controller_test.go). */
internal val shellAccountRows = AccountSidecarRowsState(
    rows = {
        listOf(
            AccountRow(Sdk.SidecarAccountRowAccount, Sdk.SidecarAccountGroupAccount),
            AccountRow(Sdk.SidecarAccountRowTeam, Sdk.SidecarAccountGroupAccount, valueId = Sdk.SidecarAccountValueTeamName, name = "Example Team"),
            AccountRow(Sdk.SidecarAccountRowBridge, Sdk.SidecarAccountGroupAccount, valueId = Sdk.SidecarAccountValueDevices, count = 5),
            AccountRow(Sdk.SidecarAccountRowLeaderboard, Sdk.SidecarAccountGroupAccount, valueId = Sdk.SidecarAccountValueProjected, count = 173),
        ) + listOf(
            Sdk.SidecarAccountRowComputeBalance, Sdk.SidecarAccountRowConnectedApps, Sdk.SidecarAccountRowPlans, Sdk.SidecarAccountRowStorage,
        ).map { AccountRow(it, Sdk.SidecarAccountGroupAccount) } + listOf(
            Sdk.SidecarAccountRowNetwork, Sdk.SidecarAccountRowEarnings, Sdk.SidecarAccountRowSettings, Sdk.SidecarAccountRowDeveloper,
        ).map { AccountRow(it, Sdk.SidecarAccountGroupApp) }
    },
)

/**
 * The Account destination as MainNavContent lays it out around the NavHost:
 * from medium width the account list at the start, as wide as the side pane,
 * a hairline, and the destination beside it, which is AccountDetailPlaceholder
 * until a row is chosen; at compact width the account screen alone. This
 * mirrors MainNavContent's pane row: keep the two in step.
 */
@Composable
internal fun AccountListDetail(
    viewModels: ScreenshotViewModels,
    chosenRoute: Route? = null,
    sidecarRows: AccountSidecarRowsState? = null,
    teamIdentity: @Composable (String) -> Unit = {},
    pointsFailed: Boolean = false,
    detail: (@Composable () -> Unit)? = null,
) {
    val navController = rememberNavController()
    val windowLayout = LocalWindowLayout.current
    val listDetail = windowLayout.isMediumWidthOrWider
    val accountScreen: @Composable () -> Unit = {
        AccountScreen(
            navController,
            viewModels.account,
            totalAccountPoints = 0.0,
            accountPointsLoaded = true,
            accountPointsFailed = pointsFailed,
            planViewModel = viewModels.plan,
            subscriptionBalanceViewModel = viewModels.subscriptionBalance,
            overlayViewModel = viewModels.overlay,
            totalReferrals = 0,
            meanReliabilityWeight = 0.0,
            isPro = false,
            navigate = {},
            chosenRoute = chosenRoute,
            sidecarRows = sidecarRows,
            teamIdentity = teamIdentity,
            isPresentingRedeemTransferBalanceSheet = false,
            setPresentingRedeemTransferBalanceSheet = {},
            postQuantumIdentityViewModel = viewModels.postQuantumIdentity,
        )
    }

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

    Row(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { paneRowInWindow = it.boundsInWindow() }
    ) {
        if (listDetail) {
            Box(modifier = Modifier.width(listWidth.coerceAtLeast(0.dp))) {
                accountScreen()
            }
            VerticalDivider(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(),
                color = MainBorderBase
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            when {
                detail != null -> detail()
                listDetail -> AccountDetailPlaceholder()
                else -> accountScreen()
            }
        }
    }
}
