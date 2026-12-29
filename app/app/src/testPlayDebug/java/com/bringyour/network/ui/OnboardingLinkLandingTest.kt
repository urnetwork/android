package com.bringyour.network.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.analytics.OnboardingLink
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A campaign email's link while the app is open: which main screen takes its
 * step, and what stays of the page that was open. The graph has MainNavHost's
 * routes and tabs, with a text field for a page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, instrumentedPackages = ["go.", "com.bringyour.sdk."])
class OnboardingLinkLandingTest {

    @get:Rule
    val compose = createComposeRule()

    /** A main screen of the task, as its activity's state has it. */
    private class Screen(state: Lifecycle.State) : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = state }
        val taken = mutableListOf<String>()
    }

    private val asked = MutableStateFlow<String?>(null)
    private val widgets = OnboardingLink(OnboardingLink.STEP_WIDGETS).route

    /** Takes a step as MainNavHost does. */
    @Composable
    private fun Takes(screen: Screen) {
        CompositionLocalProvider(LocalLifecycleOwner provides screen) {
            val route = askedInFront(asked)
            LaunchedEffect(route) {
                val step = route ?: return@LaunchedEffect
                asked.value = null
                screen.taken += step
            }
        }
    }

    private var content: (@Composable () -> Unit)? by mutableStateOf(null)

    private fun show(screens: @Composable () -> Unit) {
        val first = content == null
        content = screens
        if (first) compose.setContent { content?.invoke() }
        compose.waitForIdle()
    }

    private fun set(screen: Screen, state: Lifecycle.State) =
        compose.runOnIdle { screen.lifecycle.currentState = state }

    @Test
    fun ofTwoMainScreensTheOneInFrontTakesTheStep() {
        // stopped under the other one, and only paused, as while the link's screen comes up
        for (hidden in listOf(Lifecycle.State.CREATED, Lifecycle.State.STARTED)) {
            val behind = Screen(hidden)
            val front = Screen(Lifecycle.State.RESUMED)
            show { Takes(behind); Takes(front) }
            compose.runOnIdle { asked.value = widgets }
            compose.waitForIdle()
            assertEquals(listOf(widgets), front.taken)
            assertEquals(listOf<String>(), behind.taken)
            assertNull(asked.value)
            // uncovered, the other one finds nothing left to open
            set(front, Lifecycle.State.CREATED)
            set(behind, Lifecycle.State.RESUMED)
            compose.waitForIdle()
            assertEquals(listOf<String>(), behind.taken)
        }
    }

    @Test
    fun aStepWaitsForAScreenInFront() {
        // the app in the background, or the sign-in screen over it
        val main = Screen(Lifecycle.State.CREATED)
        show { Takes(main) }
        compose.runOnIdle { asked.value = widgets }
        compose.waitForIdle()
        assertEquals(listOf<String>(), main.taken)
        assertEquals(widgets, asked.value)
        set(main, Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(listOf(widgets), main.taken)
        // the same link again
        compose.runOnIdle { asked.value = widgets }
        compose.waitForIdle()
        assertEquals(listOf(widgets, widgets), main.taken)
        assertNull(asked.value)
    }

    private lateinit var nav: NavHostController
    private var tab = TopLevelScaffoldRoutes.CONNECT_CONTAINER

    /** What a tap on a tab does (MainNavHost's selectTopLevelRoute). */
    private fun tap(to: TopLevelScaffoldRoutes) {
        if (tab == to && to == TopLevelScaffoldRoutes.ACCOUNT_CONTAINER) {
            nav.popBackStack(Route.Account, inclusive = false)
        } else {
            nav.navigate(to.route) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        tab = to
    }

    /** Opens a link's step as MainNavHost does. */
    private fun open(step: String) = compose.runOnIdle {
        nav.openOnboardingStep(step, onAccount = tab == TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, select = ::tap)
    }

    /** A page to type something in. */
    @Composable
    private fun Page(name: String) {
        var text by rememberSaveable { mutableStateOf("") }
        val named = "page $name"
        val asked = "write in $name"
        Column {
            Text(named)
            TextField(text, { text = it }, placeholder = { Text(asked) })
        }
    }

    private fun app() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Route.ConnectContainer) {
                navigation<Route.ConnectContainer>(startDestination = Route.Connect) {
                    composable<Route.Connect> { Page("connect") }
                }
                composable<Route.Support> { Page("support") }
                composable<Route.Upgrade> { Page("upgrade") }
                navigation<Route.AccountContainer>(startDestination = Route.Account) {
                    composable<Route.Account> { Page("account") }
                    composable<Route.Settings> { Page("settings") }
                    composable<Route.Widgets> { Page("widgets") }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun type(name: String, text: String) {
        compose.onNodeWithText("write in $name").performTextInput(text)
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun shows(name: String) = compose.onNodeWithText("page $name").assertIsDisplayed()

    private inline fun <reified T : Any> count(): Int =
        nav.currentBackStack.value.count { it.destination.hasRoute<T>() }

    @Test
    fun eachStepOpensItsPageOverAnotherTab() {
        app()
        for ((step, page) in listOf(
            OnboardingLink.STEP_WIDGETS to "widgets",
            OnboardingLink.STEP_OFFER to "upgrade",
            OnboardingLink.STEP_FEEDBACK to "support",
        )) {
            compose.runOnIdle { tap(TopLevelScaffoldRoutes.CONNECT_CONTAINER) }
            shows("connect")
            open(step)
            shows(page)
        }
    }

    @Test
    fun whatWasTypedOnAccountStaysUnderTheWidgetsPageAndTheOffer() {
        app()
        compose.runOnIdle {
            tap(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
            nav.navigate(Route.Settings)
        }
        type("settings", "half a sentence")
        for ((step, page) in listOf(OnboardingLink.STEP_WIDGETS to "widgets", OnboardingLink.STEP_OFFER to "upgrade")) {
            open(step)
            shows(page)
            compose.runOnIdle { nav.popBackStack() }
            shows("settings")
            compose.onNodeWithText("half a sentence").assertIsDisplayed()
        }
    }

    @Test
    fun whatWasTypedOnAnotherTabIsThereWhenThePersonGoesBackToIt() {
        app()
        type("connect", "half a sentence")
        open(OnboardingLink.STEP_WIDGETS)
        shows("widgets")
        compose.runOnIdle { tap(TopLevelScaffoldRoutes.CONNECT_CONTAINER) }
        compose.onNodeWithText("half a sentence").assertIsDisplayed()
    }

    @Test
    fun aLinkThatArrivesTwiceOpensOnePage() {
        app()
        repeat(2) { open(OnboardingLink.STEP_WIDGETS) }
        shows("widgets")
        assertEquals(1, count<Route.Widgets>())
        repeat(2) { open(OnboardingLink.STEP_OFFER) }
        shows("upgrade")
        assertEquals(1, count<Route.Upgrade>())
        repeat(2) { open(OnboardingLink.STEP_FEEDBACK) }
        shows("support")
        assertEquals(1, count<Route.Support>())
    }

    @Test
    fun theFeedbackStepShowsThePageThatTheSupportTabKept() {
        app()
        compose.runOnIdle { tap(TopLevelScaffoldRoutes.SUPPORT) }
        type("support", "half a sentence")
        val kept = compose.runOnIdle { nav.currentBackStackEntry!!.id }
        // open, and left for another tab: the page's view model lives on and takes the email's rating
        open(OnboardingLink.STEP_FEEDBACK)
        assertEquals(kept, compose.runOnIdle { nav.currentBackStackEntry!!.id })
        compose.runOnIdle { tap(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER) }
        shows("account")
        open(OnboardingLink.STEP_FEEDBACK)
        assertEquals(kept, compose.runOnIdle { nav.currentBackStackEntry!!.id })
        compose.onNodeWithText("half a sentence").assertIsDisplayed()
        assertEquals(1, count<Route.Support>())
    }
}
