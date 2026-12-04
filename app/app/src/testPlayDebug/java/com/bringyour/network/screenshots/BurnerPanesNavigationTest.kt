package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.burner.BurnerMailPlace
import com.bringyour.network.ui.burner.BurnerPane
import com.bringyour.network.ui.burner.BurnerPanes
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.burnerPlace
import com.bringyour.network.ui.burner.openFromBurnerHome
import com.bringyour.network.ui.burner.openFromBurnerList
import com.bringyour.network.ui.burner.rememberBurnerPanes
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * Burner's panes over a real back stack: which stand at the start as screens
 * open and close, what the home and the list show as chosen, and that a
 * choice replaces the screen beside it. The screens themselves are stubs: the
 * graph's shape and its routes are what the panes read.
 */
class BurnerPanesNavigationTest : ScreenshotTest() {
    private lateinit var nav: NavHostController
    private lateinit var panes: BurnerPanes

    private val first = "202611/4d010000-0000-0000-0000-000000000000"
    private val second = "202611/4d020000-0000-0000-0000-000000000000"

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalWindowLayout provides rememberWindowLayout()) {
                nav = rememberNavController()
                Row {
                    panes = rememberBurnerPanes(nav)
                    NavHost(nav, startDestination = Route.ConnectContainer, modifier = Modifier.weight(1f)) {
                        navigation<Route.ConnectContainer>(startDestination = Route.Connect) {
                            composable<Route.Connect> { Box {} }
                        }
                        navigation<Route.BurnerContainer>(startDestination = Route.BurnerHome) {
                            composable<Route.BurnerHome> { Box {} }
                            composable<BurnerRoute.AllInboxes> { Box {} }
                            composable<BurnerRoute.Inbox> { Box {} }
                            composable<BurnerRoute.Message> { Box {} }
                            composable<BurnerRoute.Category> { Box {} }
                            composable<BurnerRoute.Compose> { Box {} }
                            composable<BurnerRoute.Outbox> { Box {} }
                            composable<BurnerRoute.Reply> { Box {} }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun go(move: NavHostController.() -> Unit) {
        compose.runOnIdle { nav.move() }
        compose.waitForIdle()
    }

    // the routes over the home, from the first to the one on top
    private fun stack(): List<String> = compose.runOnIdle {
        nav.currentBackStack.value.mapNotNull { it.destination.route }
            .map { route -> route.substringAfterLast("BurnerRoute.").substringAfterLast("Route.").substringBefore('/').substringBefore('?') }
            .dropWhile { it != "BurnerHome" }
    }

    private fun assertPanes(start: List<BurnerPane>, chosen: BurnerRoute?, message: String, list: BurnerMailPlace?) {
        compose.waitForIdle()
        assertEquals(start, panes.start)
        assertEquals(chosen, panes.chosen)
        assertEquals(message, panes.message)
        assertEquals(list, panes.list?.burnerPlace())
        // a pane that stands has the place in the back stack it draws from
        assertNotNull(panes.home)
    }

    private fun openAll() {
        val all = BurnerRoute.AllInboxes
        val sam = BurnerRoute.Inbox("sam@net.example")
        go { navigate(Route.BurnerContainer) }
        assertPanes(listOf(BurnerPane.HOME), null, "", null)

        go { openFromBurnerHome(all) }
        go { openFromBurnerHome(sam) }
        // a choice replaced the one before it
        assertEquals(listOf("BurnerHome", "Inbox"), stack())

        go { openFromBurnerList(BurnerRoute.Message(first)) }
        go { openFromBurnerList(BurnerRoute.Message(second)) }
        // and a message the one that was open
        assertEquals(listOf("BurnerHome", "Inbox", "Message"), stack())
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun threePanesKeepTheHomeAndTheListBesideTheMessage() {
        show()
        // outside Burner there are none
        assertEquals(listOf<BurnerPane>(), panes.start)
        openAll()
        val sam = BurnerMailPlace.Inbox("sam@net.example")
        val both = listOf(BurnerPane.HOME, BurnerPane.LIST)
        assertPanes(both, BurnerRoute.Inbox("sam@net.example"), second, sam)
        // what a message opens stands in its place, the list still beside it
        go { navigate(BurnerRoute.Category("otter-4821")) { launchSingleTop = true } }
        assertEquals(both, panes.start)
        go { popBackStack() }
        go { popBackStack<BurnerRoute.Message>(inclusive = true) }
        assertPanes(both, BurnerRoute.Inbox("sam@net.example"), "", sam)
        // a second way back takes no other screen with it
        go { popBackStack<BurnerRoute.Message>(inclusive = true) }
        assertEquals(listOf("BurnerHome", "Inbox"), stack())
        // a new message from the home returns to what was open
        go { openFromBurnerHome(BurnerRoute.Compose("sam@net.example")) }
        assertEquals(listOf("BurnerHome", "Inbox", "Compose"), stack())
        go { popBackStack<BurnerRoute.Compose>(inclusive = true) }
        assertPanes(both, BurnerRoute.Inbox("sam@net.example"), "", sam)
        // the Outbox is a choice like any other row of the home's
        go { openFromBurnerHome(BurnerRoute.Outbox) }
        assertEquals(listOf("BurnerHome", "Outbox"), stack())
        assertPanes(listOf(BurnerPane.HOME), BurnerRoute.Outbox, "", null)
        go { openFromBurnerHome(BurnerRoute.Category("otter-4821")) }
        assertPanes(listOf(BurnerPane.HOME), BurnerRoute.Category("otter-4821"), "", null)
        go { popBackStack(Route.BurnerHome, inclusive = false) }
        assertPanes(listOf(BurnerPane.HOME), null, "", null)
        go { popBackStack(Route.ConnectContainer, inclusive = false) }
        assertEquals(listOf<BurnerPane>(), panes.start)
        assertNull(panes.home)
    }

    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun twoPanesKeepTheListBesideTheMessageAndTheHomeBesideTheList() {
        show()
        openAll()
        val sam = BurnerMailPlace.Inbox("sam@net.example")
        assertPanes(listOf(BurnerPane.LIST), BurnerRoute.Inbox("sam@net.example"), second, sam)
        go { popBackStack<BurnerRoute.Message>(inclusive = true) }
        assertPanes(listOf(BurnerPane.HOME), BurnerRoute.Inbox("sam@net.example"), "", sam)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPhoneShowsOneScreenAtATime() {
        show()
        go { navigate(Route.BurnerContainer) }
        go { navigate(BurnerRoute.AllInboxes) { launchSingleTop = true } }
        go { openFromBurnerList(BurnerRoute.Message(first)) }
        assertEquals(listOf<BurnerPane>(), panes.start)
        assertEquals(listOf("BurnerHome", "AllInboxes", "Message"), stack())
        assertEquals(first, panes.message)
        // the tab's own way back to its root
        go { popBackStack(Route.BurnerHome, inclusive = false) }
        assertEquals(listOf("BurnerHome"), stack())
    }
}
