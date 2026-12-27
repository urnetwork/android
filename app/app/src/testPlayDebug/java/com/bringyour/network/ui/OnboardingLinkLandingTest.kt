package com.bringyour.network.ui

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.analytics.OnboardingLink
import com.bringyour.network.ui.bot.sessions.BotSessionListRoute
import com.bringyour.network.ui.bot.sessions.SHOWN_AGENT
import com.bringyour.network.ui.shell.ShellLanding
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A link while the app is open: which main screen takes its step, and what
 * stays of the page that was open. The graph has MainNavHost's routes and
 * tabs, with a text field for a page, and the landings are the ones that the
 * sdk's shell gives while the sidecar's tabs are open.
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

    private var shown: Route = Route.ConnectContainer

    /** Shows a tab as it was left (MainNavHost's showTopLevelRoute). */
    private fun tab(to: Route) {
        nav.navigate(to) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        shown = to
    }

    private val account = ShellLanding("account", tap = false, screenIds = emptyList(), once = true)
    private val toWidgets = account.copy(screenIds = listOf("widgets"))
    private val toOffer = account.copy(screenIds = listOf("upgrade_for_email"))
    private val toSurvey = account.copy(screenIds = listOf("settings", "survey"))

    /** Lands as MainNavHost does, on Account. */
    private fun land(landing: ShellLanding) = compose.runOnIdle {
        if (shown != Route.AccountContainer) tab(Route.AccountContainer)
        nav.openShellScreens(landing, shellOpen = true)
    }

    /** A page to type something in. */
    @Composable
    private fun Page(name: String) {
        var text by rememberSaveable { mutableStateOf("") }
        var sheet by remember { mutableStateOf(false) }
        // not words of the app's (LocalizedUiTextTest)
        val named = "page $name"
        val asked = "write in $name"
        val overIt = if (sheet) "sheet over $name" else "open a sheet"
        Column {
            Text(named)
            Text(overIt, Modifier.clickable { sheet = true })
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
                composable<Route.Upgrade> { Page("upgrade") }
                navigation<Route.AccountContainer>(startDestination = Route.Account) {
                    composable<Route.Account> { Page("account") }
                    composable<Route.Settings> { Page("settings") }
                    composable<Route.Widgets> { Page("widgets") }
                    composable<Route.RateUrnetwork> { Page("survey") }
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

    @Test
    fun eachStepOpensItsPageFromAnotherTab() {
        app()
        for ((landing, page) in listOf(toWidgets to "widgets", toOffer to "upgrade", toSurvey to "survey")) {
            compose.runOnIdle { tab(Route.ConnectContainer) }
            shows("connect")
            land(landing)
            shows(page)
        }
    }

    @Test
    fun whatWasTypedOnAccountStaysUnderTheLinksPage() {
        app()
        compose.runOnIdle {
            tab(Route.AccountContainer)
            nav.navigate(Route.Settings)
        }
        type("settings", "half a sentence")
        for ((landing, page) in listOf(toWidgets to "widgets", toOffer to "upgrade")) {
            land(landing)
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
        land(toWidgets)
        shows("widgets")
        compose.runOnIdle { tab(Route.ConnectContainer) }
        compose.onNodeWithText("half a sentence").assertIsDisplayed()
    }

    @Test
    fun aLinkThatArrivesTwiceOpensOnePageAndKeepsWhatIsOpenOnIt() {
        for ((landing, page) in listOf(toWidgets to "widgets", toOffer to "upgrade", toSurvey to "survey")) {
            if (page == "widgets") app()
            land(landing)
            type(page, "said on $page")
            compose.onNodeWithText("open a sheet").performClick()
            val pages = compose.runOnIdle { nav.currentBackStack.value.size }
            land(landing)
            shows(page)
            compose.onNodeWithText("said on $page").assertIsDisplayed()
            compose.onNodeWithText("sheet over $page").assertIsDisplayed()
            assertEquals(pages, compose.runOnIdle { nav.currentBackStack.value.size })
        }
    }

    /** A notice of many approvals leads to all of them. */
    @Test
    fun aNoticeOfManyOpensTheApprovals() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Route.Account) {
                composable<Route.Account> { Page("account") }
                composable<Route.PendingApprovals> { Page("approvals") }
            }
        }
        compose.waitForIdle()
        val many = ShellLanding("account", tap = false, screenIds = listOf(Sdk.SidecarShellScreenApprovals), once = true)
        compose.runOnIdle { nav.openShellScreens(many, shellOpen = true) }
        shows("approvals")
    }

    /** The notice of an agent that is done: its session on Bot's own page, which comes forward from under another. */
    @Test
    fun anAgentThatIsDoneOpensItsSessionInBot() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Route.BotHome) {
                composable<Route.BotHome> { Page("bot") }
                composable<BotSessionListRoute> { Page("sessions") }
            }
        }
        compose.waitForIdle()
        for (agentId in listOf("agent-1", "agent-2")) {
            val done = ShellLanding("bot", tap = false, screenIds = listOf(Sdk.SidecarShellScreenAgent), once = true, itemId = agentId)
            compose.runOnIdle { nav.openShellScreens(done, shellOpen = true) }
            shows("bot")
            compose.runOnIdle {
                assertEquals(agentId, checkNotNull(nav.currentBackStackEntry).savedStateHandle.get<String>(SHOWN_AGENT))
                // under it is nothing but where Bot began
                assertNull(nav.previousBackStackEntry)
                nav.navigate(BotSessionListRoute())
            }
            shows("sessions")
        }
    }

    /** The notice that a teammate answered: Team, told to go to its repositories, once more too while it is open already. */
    @Test
    fun anAnsweredRequestOpensTheTeamAtItsRepositories() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Route.Account) {
                composable<Route.Account> { Page("account") }
                composable<Route.Team> { Page("team") }
            }
        }
        compose.waitForIdle()
        val answered = ShellLanding("account", tap = true, screenIds = listOf("team_projects"), once = true, itemId = "request-1")
        for (landing in listOf(answered, answered.copy(itemId = "request-2"))) {
            compose.runOnIdle { nav.openShellScreens(landing, shellOpen = true) }
            shows("team")
            compose.runOnIdle {
                val wanted = checkNotNull(nav.currentBackStackEntry).savedStateHandle
                assertEquals(true, wanted.get<Boolean>(WANTED_TEAM_PROJECTS))
                // Team opens them, and says so
                wanted[WANTED_TEAM_PROJECTS] = false
            }
        }
        compose.runOnIdle { nav.popBackStack() }
        shows("account")
    }
}
