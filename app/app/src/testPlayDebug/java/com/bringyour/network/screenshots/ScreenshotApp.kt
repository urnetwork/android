package com.bringyour.network.screenshots

import android.content.Context
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.StackedLineChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.DataPlanAlerts
import com.bringyour.network.DeviceManager
import com.bringyour.network.JwtManager
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.ProvidePauseState
import com.bringyour.network.R
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.AccountViewModel
import com.bringyour.network.ui.account.beta.BetaAccess
import com.bringyour.network.ui.account.beta.SdkBetaSdk
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.NavigationLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.connect.AdvancedSettingsViewModel
import com.bringyour.network.ui.connect.ConnectViewModel
import com.bringyour.network.ui.connect.LocationsListViewModel
import com.bringyour.network.ui.kit.kitMark
import com.bringyour.network.ui.leaderboard.LeaderboardViewModel
import com.bringyour.network.ui.leaderboard.PointsLeaderboardViewModel
import com.bringyour.network.ui.leaderboard.ProtocolLeaderboardViewModel
import com.bringyour.network.ui.shared.viewmodels.OverlayViewModel
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.PostQuantumIdentityViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.shell.ShellTabName
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.shell.shellNavigation
import com.bringyour.network.ui.stats.BlockActionsViewModel
import com.bringyour.network.ui.stats.BlockerViewModel
import com.bringyour.network.ui.stats.DnsSettingsViewModel
import com.bringyour.network.ui.stats.ExtenderStatusViewModel
import com.bringyour.network.ui.stats.NetworkPeersViewModel
import com.bringyour.network.ui.stats.ThroughputViewModel
import com.bringyour.network.ui.theme.BarBackground
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.NavSelected
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.upgrade.TrialReminders
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.TouchTargetSizeCheck
import kotlin.math.roundToInt
import org.hamcrest.Description
import org.hamcrest.TypeSafeMatcher
import org.junit.Assert.assertEquals

/**
 * The screens' view models as the app builds them, on a device manager that
 * has no device: a signed-in app before its first data arrives, the same on
 * every run. The sdk's classes are inert here (ScreenshotTestConfig), so no
 * native call happens and every sdk read comes back empty.
 *
 * It is also the screens' view model store: a screen that asks hiltViewModel()
 * for one of these gets it from here, since the store is not a Hilt owner.
 */
internal class ScreenshotViewModels(context: Context) : ViewModelStoreOwner {

    override val viewModelStore = ViewModelStore()

    private val jwtManager = JwtManager()
    private val networkSpaceManagerProvider = NetworkSpaceManagerProvider()
    private val deviceManager = DeviceManager(jwtManager, networkSpaceManagerProvider)
    private val sidecarGate = SidecarAppGate(context, deviceManager)
    private val sidecarHost = SdkSidecarHost(context.applicationContext, deviceManager, sidecarGate)

    val connect = keep(ConnectViewModel(deviceManager, context))
    val overlay = keep(OverlayViewModel())
    val locations = keep(LocationsListViewModel(deviceManager))
    val subscriptionBalance = keep(
        SubscriptionBalanceViewModel(
            deviceManager, jwtManager, context, TrialReminders(context), DataPlanAlerts(context),
            BetaAccess(SdkBetaSdk(sidecarHost), sidecarGate),
        )
    )
    val plan = keep(PlanViewModel(context))
    val account = keep(AccountViewModel(deviceManager, networkSpaceManagerProvider))
    val throughput = keep(ThroughputViewModel(deviceManager, ProvidePauseState(context)))
    val blockActions = keep(BlockActionsViewModel(context, deviceManager))
    val dnsSettings = keep(DnsSettingsViewModel(deviceManager))
    val blocker = keep(BlockerViewModel(deviceManager))
    val networkPeers = keep(NetworkPeersViewModel(deviceManager))
    // the drawer's extender panel asks hiltViewModel() for its own (ConnectStatsSections)
    val extenderStatus = keep(ExtenderStatusViewModel(deviceManager))
    // the drawer's Advanced row asks hiltViewModel() for its own (AdvancedSettingsRow)
    val advancedSettings = keep(AdvancedSettingsViewModel(deviceManager))
    val postQuantumIdentity = keep(PostQuantumIdentityViewModel(deviceManager))
    val leaderboard = keep(LeaderboardViewModel(deviceManager, networkSpaceManagerProvider))
    val pointsLeaderboard = keep(PointsLeaderboardViewModel(deviceManager, context))
    // the default leaderboard tab; with no device it has no board until a test gives it one
    val protocolLeaderboard = keep(ProtocolLeaderboardViewModel(deviceManager))

    private fun <T : ViewModel> keep(viewModel: T): T {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <V : ViewModel> create(modelClass: Class<V>): V = viewModel as V
        }
        return ViewModelProvider(viewModelStore, factory)[viewModel.javaClass]
    }
}

/**
 * A screen in the app's window as MainNavHost frames it: the window's layout
 * read as MainNavHost reads it (rememberWindowLayout), the theme, and the
 * navigation suite, the bar or the rail by shellNavigation. The frame
 * mirrors MainNavHostContent's NavigationSuiteScaffold: keep them in step.
 */
@Composable
internal fun AppWindow(
    viewModels: ScreenshotViewModels,
    selected: TopLevelScaffoldRoutes,
    tabs: List<TopLevelScaffoldRoutes> = TopLevelTabs.closed,
    screen: @Composable () -> Unit,
) {
    val windowLayout = rememberWindowLayout()
    CompositionLocalProvider(
        LocalWindowLayout provides windowLayout,
        LocalViewModelStoreOwner provides viewModels,
        // a cursor that is always there: one that blinks gives a picture by chance, and a drawn field in a dialog may never come to rest
        LocalCursorBlinkEnabled provides false,
    ) {
        URNetworkTheme {
            val navigation = shellNavigation(windowLayout, TopLevelTabs.titled(tabs == TopLevelTabs.open), tabs.size)
            val navigationLayout = navigation.layout
            val titled = navigation.named
            val navItemColors = NavigationSuiteDefaults.itemColors(
                navigationBarItemColors = NavigationBarItemDefaults.colors(
                    indicatorColor = Color.Transparent,
                    selectedIconColor = NavSelected
                ),
                navigationRailItemColors = NavigationRailItemDefaults.colors(
                    indicatorColor = Color.Transparent,
                    selectedIconColor = NavSelected
                ),
                navigationDrawerItemColors = NavigationDrawerItemDefaults.colors()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PageBackground)
            ) {
                NavigationSuiteScaffold(
                    containerColor = PageBackground,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    navigationSuiteColors = NavigationSuiteDefaults.colors(
                        navigationRailContainerColor = BarBackground,
                        navigationBarContentColor = BarBackground,
                        navigationBarContainerColor = BarBackground,
                    ),
                    layoutType = when (navigationLayout) {
                        NavigationLayout.Rail -> NavigationSuiteType.NavigationRail
                        NavigationLayout.BottomBar -> NavigationSuiteType.NavigationBar
                    },
                    navigationSuiteItems = {
                        // today's four tabs, as the app draws them with the
                        // sidecar gate closed (TopLevelTabs)
                        tabs.forEach { route ->
                            item(
                                icon = {
                                    if (route.route == Route.Leaderboard) {
                                        Icon(
                                            imageVector = Icons.Filled.StackedLineChart,
                                            contentDescription = stringResource(id = R.string.leaderboard),
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(
                                                id = kitMark(if (route == selected) route.selectedIcon else route.unselectedIcon, navigation.icon)
                                            ),
                                            contentDescription = if (titled) null else stringResource(id = route.descriptionId),
                                            modifier = Modifier.size(navigation.icon),
                                        )
                                    }
                                },
                                label = if (titled) {
                                    @Composable { ShellTabName(stringResource(id = route.descriptionId)) }
                                } else null,
                                alwaysShowLabel = true,
                                selected = route == selected,
                                onClick = {},
                                colors = navItemColors,
                                modifier = navigation.tab,
                            )
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(
                            bottom = if (navigationLayout == NavigationLayout.BottomBar) 1.dp else 0.dp
                        )
                    ) {
                        if (navigationLayout == NavigationLayout.Rail) {
                            VerticalDivider(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight(),
                                color = MainBorderBase
                            )
                        }
                        screen()
                    }
                }
            }
        }
    }
}

/** Where the baselines live, relative to the module (Gradle's test working directory). */
private const val BASELINE_DIRECTORY = "src/testPlayDebug/screenshots"

/**
 * Captures the window once the screen has settled, as the baseline `name`.png:
 * recorded, compared or verified by the run's mode (app/build.gradle,
 * -Pscreenshots). First it checks that the test's qualifiers took, so a
 * recording never keeps a screen drawn in the wrong window; then it checks
 * the screen's touch targets (checkTouchTargets). A sheet or a dialog is a
 * window of its own over the screen: the picture has both.
 */
@OptIn(ExperimentalRoborazziApi::class)
internal fun ComposeContentTestRule.captureWindow(name: String, lines: SemanticsMatcher? = null) {
    waitForIdle()
    val roots = onAllNodes(isRoot())
    val root = roots[0]
    val configuration = ApplicationProvider.getApplicationContext<Context>().resources.configuration
    val size = root.fetchSemanticsNode().size
    assertEquals("window width in dp", configuration.screenWidthDp, (size.width / density.density).roundToInt())
    assertEquals("window height in dp", configuration.screenHeightDp, (size.height / density.density).roundToInt())
    val path = "$BASELINE_DIRECTORY/$name.png"
    if (roots.fetchSemanticsNodes().size == 1) root.captureRoboImage(filePath = path) else captureScreenRoboImage(filePath = path)
    checkTouchTargets(lines)
}

/**
 * Fails on every control the Accessibility Scanner would call too small to
 * touch: the Accessibility Test Framework's TouchTargetSizeCheck, the
 * scanner's own check, at the 48 × 48 dp of the adaptive app quality
 * guidelines (Touch_Targets). It reads the bounds Compose reports to
 * accessibility services, which grow a small clickable to 48 dp but give up
 * whatever a neighbor already covers. Only this check runs; contrast and
 * labels are not part of it. With a sheet open, its window is checked: what is
 * under it can't be touched.
 *
 * [lines] are the lines of a text that a person writes in, one under the other:
 * they and the links in them are as high as their letters, as in every text.
 * Everything else on the page is checked, a box to tick beside a line with it.
 */
@OptIn(ExperimentalRoborazziApi::class)
internal fun ComposeContentTestRule.checkTouchTargets(lines: SemanticsMatcher? = null) {
    waitForIdle()
    val text = lines?.let { onAllNodes(it).fetchSemanticsNodes().map { line -> line.boundsInRoot } }.orEmpty()
    onAllNodes(isRoot()).onLast().checkRoboAccessibility(
        roborazziATFAccessibilityCheckOptions = RoborazziATFAccessibilityCheckOptions(
            checker = RoborazziATFAccessibilityChecker(checks = setOf(TouchTargetSizeCheck()), suppressions = InText(text)),
            failureLevel = RoborazziATFAccessibilityChecker.CheckLevel.Error,
        ),
    )
}

/** A result about something whose middle lies in one of the lines of [text]. */
private class InText(private val text: List<Rect>) : TypeSafeMatcher<AccessibilityViewCheckResult>() {
    override fun matchesSafely(result: AccessibilityViewCheckResult): Boolean {
        val place = result.element?.boundsInScreen ?: return false
        val middle = Offset((place.left + place.right) / 2f, (place.top + place.bottom) / 2f)
        return text.any { middle in it }
    }

    override fun describeTo(description: Description) {
        description.appendText("in a line of text")
    }
}

/**
 * Gives the window of [view] a status bar and a camera's cut-out, as a phone
 * has: without them a page that draws under the clock looks right.
 */
internal fun setSystemBars(view: View, top: Int, cutOutAtTheStart: Int = 0) {
    fun px(dp: Int) = (dp * view.resources.displayMetrics.density).toInt()
    val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(top), 0, 0))
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, px(24)))
        .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(px(cutOutAtTheStart), if (cutOutAtTheStart == 0) px(top) else 0, 0, 0))
        .build()
    ViewCompat.dispatchApplyWindowInsets(view.rootView, insets)
}
