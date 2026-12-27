package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.goapps.GoAppActions
import com.bringyour.network.ui.bot.goapps.GoAppBuildFrame
import com.bringyour.network.ui.bot.goapps.GoAppFrame
import com.bringyour.network.ui.bot.goapps.GoAppLinks
import com.bringyour.network.ui.bot.goapps.GoAppLogActions
import com.bringyour.network.ui.bot.goapps.GoAppLogFrame
import com.bringyour.network.ui.bot.goapps.GoAppMake
import com.bringyour.network.ui.bot.goapps.GoAppNewFields
import com.bringyour.network.ui.bot.goapps.GoAppNewFoot
import com.bringyour.network.ui.bot.goapps.GoAppUi
import com.bringyour.network.ui.bot.goapps.GoAppsActions
import com.bringyour.network.ui.bot.goapps.GoAppsFrame
import com.bringyour.network.ui.bot.goapps.PlacesFoot
import com.bringyour.network.ui.bot.goapps.PlacesWords
import com.bringyour.network.ui.bot.goapps.PublishFoot
import com.bringyour.network.ui.bot.goapps.PublishWords
import com.bringyour.network.ui.bot.goapps.ReviewFoot
import com.bringyour.network.ui.bot.goapps.ReviewWords
import com.bringyour.network.ui.bot.goapps.ToolsQuestion
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT
private const val LARGEST_FONT_SCALE = 2.0f

/**
 * Go apps over sample state: the source and its build (T73), what a person
 * reads before a run (T74), before an address is published (T75) and before
 * one goes on on another device (T77), and the page of one with its log
 * (T76). What each may do is the sdk controllers' tests' to cover.
 */
class BotGoAppsScreenshotTest : ScreenshotTest() {
    private val sample = BotGoAppsSample
    private val actions = object : GoAppActions {}
    private val links = object : GoAppLinks {}

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = page("bot-go-apps-compact") { GoAppsFrame(sample.list, SidecarHostState.Online, object : GoAppsActions {}, onBack = {}) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun new() = page("bot-go-app-new-compact") { New(GoAppMake("notes-api", errorId = Sdk.SidecarGoAppErrorExists)) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun newRightToLeft() = page("bot-go-app-new-rtl-compact") { New(GoAppMake("notes-api", errorId = Sdk.SidecarGoAppErrorTeamNotReady)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun running() = page("bot-go-app-compact") { GoApp(sample.running) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun runningLight() = page("bot-go-app-compact-light", light = true) { GoApp(sample.running) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun runningLargestFont() = page("bot-go-app-large-font-compact") { GoApp(sample.running) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun runningRightToLeft() = page("bot-go-app-rtl-compact") { GoApp(sample.running) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun asking() = page("bot-go-app-asks-compact") { GoApp(sample.asking) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun elsewhere() = page("bot-go-app-elsewhere-compact") { GoApp(sample.elsewhere) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun slowElsewhere() = page("bot-go-app-slow-compact") { GoApp(sample.slow) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun log() = page("bot-go-app-log-compact") { GoAppLogFrame(sample.log, "", SidecarHostState.Online, object : GoAppLogActions {}, onBack = {}) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun built() = page("bot-go-app-build-compact") { Build(sample.running) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun errors() = page("bot-go-app-errors-compact") { Build(sample.faulty) }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun errorsRightToLeft() = page("bot-go-app-errors-rtl-compact") { Build(sample.faulty) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun manyErrors() = page("bot-go-app-errors-many-compact") { Build(sample.manyFaults) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun building() = page("bot-go-app-building-compact") { Build(sample.building) }

    // the sheets' insides in place, since a window of its own is not in the capture
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun review() = page("bot-go-app-run-compact") {
        Sheet(stringResource(R.string.go_app_run_title, sample.running.name)) {
            ReviewWords(sample.running, sample.rebuilt, actions)
            Column(Modifier.padding(top = KitSpace.l)) { ReviewFoot(sample.running, sample.rebuilt, read = true, actions) }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun publish() = page("bot-go-app-publish-compact") {
        Sheet(stringResource(R.string.go_app_publish_title, sample.publishes.host)) {
            PublishWords(sample.asking, sample.publishes, actions, onDismiss = {})
            Column(Modifier.padding(top = KitSpace.l)) { PublishFoot(sample.asking, sample.publishes, read = true, actions, onDismiss = {}) }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun places() = page("bot-go-app-places-compact") {
        Sheet(stringResource(R.string.go_app_run_on)) {
            PlacesWords(sample.running, sample.places, actions, links)
            Column(Modifier.padding(top = KitSpace.l)) { PlacesFoot(sample.running, sample.places, read = true, actions) }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun placesOfOneThatHasNeverRun() = page("bot-go-app-run-elsewhere-compact") {
        Sheet(stringResource(R.string.go_app_run_on_other)) {
            PlacesWords(sample.notHere, sample.placesElsewhere, actions, links)
            Column(Modifier.padding(top = KitSpace.l)) { PlacesFoot(sample.notHere, sample.placesElsewhere, read = true, actions) }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun logOfADeviceThatIsOff() = page("bot-go-app-log-as-of-compact") {
        GoAppLogFrame(sample.oldLog, "nas", SidecarHostState.Online, object : GoAppLogActions {}, onBack = {})
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun downloadsTheCompiler() = page("bot-go-app-tools-compact") { Build(sample.gettingTools) }

    // the dialog's inside in place, for the same reason
    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun asksForTheCompiler() = page("bot-go-app-tools-question-compact") {
        Column(Modifier.fillMaxSize().padding(KitSpace.l)) { ToolsQuestion(sample.asksTools.build, actions) }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun asksForTheCompilerLargestFont() = page("bot-go-app-tools-question-large-font-compact") {
        Column(Modifier.fillMaxSize().padding(KitSpace.l)) { ToolsQuestion(sample.asksTools.build, actions) }
    }

    @Composable
    private fun New(make: GoAppMake) = Sheet(stringResource(R.string.go_app_new)) {
        GoAppNewFields(make, TextFieldValue(make.name)) {}
        Column(Modifier.padding(top = KitSpace.l)) { GoAppNewFoot(make, make.name, object : GoAppsActions {}, onClose = {}) }
    }

    @Composable
    private fun GoApp(ui: GoAppUi) = GoAppFrame(ui, sample.log, SidecarHostState.Online, actions, links, onBack = {})

    @Composable
    private fun Build(ui: GoAppUi) = GoAppBuildFrame(ui, SidecarHostState.Online, actions, links, onBack = {})

    @Composable
    private fun Sheet(title: String, content: @Composable () -> Unit) =
        Column(Modifier.fillMaxSize().background(SheetBackground).padding(vertical = KitSpace.l)) { KitSheetContent(title = title) { content() } }

    private fun page(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { content() }
        }
        compose.captureWindow(name)
    }

    // a time of day shows in local time: the samples are drawn in UTC on every machine
    private var zone: TimeZone? = null

    @Before
    fun drawInUtc() {
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restore() {
        zone?.let(TimeZone::setDefault)
        URTheme.colors = DarkURColors
    }
}
