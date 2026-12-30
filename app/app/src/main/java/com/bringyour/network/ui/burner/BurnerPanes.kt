package com.bringyour.network.ui.burner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.HiltViewModelFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph
import androidx.navigation.toRoute
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.burner.mail.MailListScreen
import com.bringyour.network.ui.burner.mail.MailPlace
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextFaint

/*
 * Burner in panes (DESIGN-UI.md "What this changes": inboxes, list and
 * message). From medium width Burner's home stays at the start, as Account's
 * list does, and the screen it opens stands beside it; where all three fit,
 * the list of mail stands between the home and the message. With room for
 * two, a message keeps its list beside it in the home's place.
 *
 * The back stack is the same in every window, so a fold, a rotation or a
 * resize only changes what is drawn. The panes at the start are outside the
 * NavHost, so choosing moves only what is chosen.
 */

/** A pane at the start, beside the screen the NavHost shows. */
internal enum class BurnerPane { HOME, LIST }

/** How many of Burner's panes fit side by side. A fold takes two, meeting on it. */
internal fun burnerPaneCount(window: WindowLayout, settings: BurnerPaneSettings): Int = when {
    !window.isMediumWidthOrWider -> 1
    window.hinge?.vertical == true -> 2
    settings.threePaneMinWidthDp <= window.widthDp -> 3
    else -> 2
}

/** The panes at the start, for the back stack's list of mail. */
internal fun burnerStartPanes(count: Int, hasList: Boolean, listOnTop: Boolean): List<BurnerPane> = when {
    count < 2 -> listOf()
    count == 2 -> listOf(if (hasList && !listOnTop) BurnerPane.LIST else BurnerPane.HOME)
    hasList -> listOf(BurnerPane.HOME, BurnerPane.LIST)
    else -> listOf(BurnerPane.HOME)
}

/** A pane's width. Two panes split as Account's do, at [sideWidth]. */
internal fun burnerPaneWidth(
    pane: BurnerPane,
    count: Int,
    rowWidthDp: Float,
    sideWidth: Dp,
    settings: BurnerPaneSettings,
): Dp = when {
    count < 3 -> sideWidth
    pane == BurnerPane.HOME -> settings.homeWidthDp.dp
    else -> ((rowWidthDp - settings.homeWidthDp) * settings.listFraction)
        .coerceIn(settings.listMinWidthDp, settings.listMaxWidthDp).dp
}

/** Burner's panes now. */
internal class BurnerPanes(
    val count: Int,
    val start: List<BurnerPane>,
    // the home's and the list's places in the back stack, which hold what they show
    val home: NavBackStackEntry?,
    val list: NavBackStackEntry?,
    // what the home opened, null for nothing
    val chosen: BurnerRoute?,
    // the message that is open, "" for none
    val message: String,
)

private val noPanes = BurnerPanes(count = 1, start = listOf(), home = null, list = null, chosen = null, message = "")

/** Burner's panes for the window and the back stack. None outside Burner. */
@Composable
internal fun rememberBurnerPanes(navController: NavController): BurnerPanes {
    val window = LocalWindowLayout.current
    val entries by navController.currentBackStack.collectAsState()
    return remember(window, entries) {
        val burner = entries.lastOrNull()?.destination?.hierarchy?.any { it.hasRoute<Route.BurnerContainer>() } == true
        if (!burner) {
            noPanes
        } else {
            val screens = entries.filter { entry ->
                entry.destination !is NavGraph && entry.destination.hierarchy.any { it.hasRoute<Route.BurnerContainer>() }
            }
            val homeIndex = screens.indexOfFirst { it.destination.hasRoute<Route.BurnerHome>() }
            val listIndex = screens.indexOfLast { it.mailPlace() != null }
            val count = burnerPaneCount(window, BurnerPaneSettings.default())
            BurnerPanes(
                count = count,
                start = burnerStartPanes(count, hasList = 0 <= listIndex, listOnTop = listIndex == screens.lastIndex),
                home = screens.getOrNull(homeIndex),
                list = screens.getOrNull(listIndex),
                chosen = if (homeIndex < 0) null else screens.getOrNull(homeIndex + 1)?.burnerRoute(),
                message = screens.lastOrNull { it.destination.hasRoute<BurnerRoute.Message>() }
                    ?.toRoute<BurnerRoute.Message>()?.id.orEmpty(),
            )
        }
    }
}

/** The list of mail a place in the back stack shows, null for any other screen. */
internal fun NavBackStackEntry.mailPlace(): MailPlace? = when {
    destination.hasRoute<BurnerRoute.AllInboxes>() -> MailPlace.AllInboxes
    destination.hasRoute<BurnerRoute.Inbox>() -> toRoute<BurnerRoute.Inbox>().let { MailPlace.Inbox(it.address, it.groupRepoId) }
    destination.hasRoute<BurnerRoute.CategoryInbox>() -> MailPlace.Category(toRoute<BurnerRoute.CategoryInbox>().label)
    else -> null
}

/** The list was opened from its group or its category, which Back returns to. */
private val NavBackStackEntry.hasParent: Boolean
    get() = destination.hasRoute<BurnerRoute.CategoryInbox>() ||
        destination.hasRoute<BurnerRoute.Inbox>() && toRoute<BurnerRoute.Inbox>().fromGroup

// what a row of the home opened, null for a screen no row does
private fun NavBackStackEntry.burnerRoute(): BurnerRoute? = when {
    destination.hasRoute<BurnerRoute.AllInboxes>() -> BurnerRoute.AllInboxes
    destination.hasRoute<BurnerRoute.Inbox>() ->
        toRoute<BurnerRoute.Inbox>().let { if (it.fromGroup) BurnerRoute.Group(it.address) else it }
    destination.hasRoute<BurnerRoute.Group>() -> toRoute<BurnerRoute.Group>()
    destination.hasRoute<BurnerRoute.Category>() -> BurnerRoute.Category(toRoute<BurnerRoute.Category>().label)
    destination.hasRoute<BurnerRoute.CategoryInbox>() -> BurnerRoute.Category(toRoute<BurnerRoute.CategoryInbox>().label)
    destination.hasRoute<BurnerRoute.Outbox>() -> BurnerRoute.Outbox
    else -> null
}

/**
 * What a place in the back stack holds, for a pane outside the NavHost. Kept
 * for as long as the place is the same, since a place that was left holds
 * nothing any more.
 */
@Composable
internal inline fun <reified T : ViewModel> rememberEntryViewModel(entry: NavBackStackEntry): T {
    val context = LocalContext.current
    return remember(entry) {
        ViewModelProvider(entry, HiltViewModelFactory(context, entry.defaultViewModelProviderFactory))[T::class.java]
    }
}

/**
 * Burner's home, and the list of mail where it fits, at the start of the row
 * the NavHost stands in. Nothing outside Burner, or in a compact window.
 */
@Composable
internal fun RowScope.BurnerStartPanes(
    navController: NavController,
    rowWidthDp: Float,
    // the side pane's width where two panes split the row
    sideWidth: Dp,
) {
    val panes = rememberBurnerPanes(navController)
    val settings = remember { BurnerPaneSettings.default() }
    for (pane in panes.start) {
        val entry = when (pane) {
            BurnerPane.HOME -> panes.home
            BurnerPane.LIST -> panes.list
        } ?: continue
        key(entry.id) {
            Box(
                modifier = Modifier
                    .width(burnerPaneWidth(pane, panes.count, rowWidthDp, sideWidth, settings).coerceAtLeast(0.dp))
                    .fillMaxHeight(),
            ) {
                when (pane) {
                    BurnerPane.HOME -> BurnerHomeScreen(
                        open = { route -> navController.openFromBurnerHome(route) },
                        viewModel = rememberEntryViewModel(entry),
                        chosen = panes.chosen,
                        onPair = rememberPair(),
                    )
                    BurnerPane.LIST -> MailListScreen(
                        place = entry.mailPlace() ?: MailPlace.AllInboxes,
                        viewModel = rememberEntryViewModel(entry),
                        chosen = panes.message,
                        onBack = if (BurnerPane.HOME in panes.start && !entry.hasParent) null else ({ navController.closeBurnerList() }),
                        besideHome = BurnerPane.HOME in panes.start,
                        open = { route -> navController.openFromBurnerList(route) },
                        openApproval = navController::openApproval,
                    )
                }
            }
            VerticalDivider(
                modifier = Modifier
                    .width(KitSpace.hairline)
                    .fillMaxHeight(),
                color = MainBorderBase,
            )
        }
    }
}

/**
 * What the home beside a screen opens: a choice replaces that screen instead
 * of stacking on it, but a new message, which returns to it.
 */
internal fun NavController.openFromBurnerHome(route: BurnerRoute) {
    navigate(route) {
        if (route !is BurnerRoute.Compose) {
            popUpTo(Route.BurnerHome) { inclusive = false }
        }
        launchSingleTop = true
    }
}

/** What a list of mail opens. A message takes the place of the one that is open. */
internal fun NavController.openFromBurnerList(route: BurnerRoute) {
    navigate(route) {
        if (route is BurnerRoute.Message) {
            popUpTo<BurnerRoute.Message> { inclusive = true }
        }
        launchSingleTop = true
    }
}

/** Back from the list of mail that shows, whether it is a pane or a destination of its own, to its group, its category or the home. */
internal fun NavController.closeBurnerList() {
    val list = currentBackStack.value.lastOrNull { it.mailPlace() != null }
    when {
        list == null || !list.hasParent -> popBackStack(Route.BurnerHome, inclusive = false)
        list.destination.hasRoute<BurnerRoute.CategoryInbox>() -> popBackStack<BurnerRoute.CategoryInbox>(inclusive = true)
        else -> popBackStack<BurnerRoute.Inbox>(inclusive = true)
    }
}

/** Where a screen will stand beside the panes at the start, before one is chosen. */
@Composable
internal fun BurnerPanePlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBackground),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.MailOutline,
            contentDescription = null,
            tint = TextFaint,
            modifier = Modifier.size(48.dp),
        )
    }
}

/**
 * How Burner splits a wide window. Its defaults are
 * [default]'s alone; the widths two panes keep are the app's own
 * (AdaptiveLayout.kt).
 */
data class BurnerPaneSettings(
    // the narrowest window that shows all three: 1,040 dp, the rail beside a
    // home and a list of 300 dp each and a message of 360 dp
    val threePaneMinWidthDp: Float,
    // the home's width in three panes
    val homeWidthDp: Float,
    // the list's share of what the home leaves, and its bounds
    val listFraction: Float,
    val listMinWidthDp: Float,
    val listMaxWidthDp: Float,
) {
    companion object {
        fun default() = BurnerPaneSettings(
            threePaneMinWidthDp = 1_040f,
            homeWidthDp = 300f,
            listFraction = 0.4f,
            listMinWidthDp = 300f,
            listMaxWidthDp = 400f,
        )
    }
}
