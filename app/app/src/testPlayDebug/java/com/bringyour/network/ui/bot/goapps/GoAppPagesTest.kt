package com.bringyour.network.ui.bot.goapps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.bringyour.network.screenshots.BotGoAppsSample
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.files.goSource
import com.bringyour.network.ui.bot.programs.ProgramsActions
import com.bringyour.network.ui.bot.programs.ProgramsFrame
import com.bringyour.network.ui.bot.programs.ProgramsLinks
import com.bringyour.network.ui.bot.programs.ProgramsUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the pages of Go apps lead to and ask for (T13, T73 to T77). When each
 * thing may be pressed is the sdk controllers' to say, and their tests'.
 */
class GoAppPagesTest : ScreenshotTest() {
    private val sample = BotGoAppsSample
    private val asked = mutableListOf<String>()
    private val actions = object : GoAppActions {
        override fun addModules() { asked += "add modules" }
        override fun answer(question: GoAppQuestion, accessId: String) { asked += "answer ${question.digest} $accessId" }
        override fun publish(question: GoAppQuestion) { asked += "publish ${question.digest} ${question.audienceId}" }
        override fun run() { asked += "run" }
        override fun stop(deviceId: String) { asked += "stop $deviceId" }
        override fun withdraw(key: String) { asked += "withdraw $key" }
    }
    private val links = object : GoAppLinks {
        override fun edit(address: String, line: Int) { asked += "edit $address:$line" }
        override fun approvals() { asked += "approvals" }
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        URNetworkTheme { Box(Modifier.size(400.dp, 800.dp)) { content() } }
    }

    private fun page(ui: GoAppUi) = show { GoAppFrame(ui, sample.log, SidecarHostState.Online, actions, links, onBack = {}) }

    private fun build(ui: GoAppUi) = show { GoAppBuildFrame(ui, SidecarHostState.Online, actions, links, onBack = {}) }

    private fun sheet(content: @Composable () -> Unit) = show { Column(Modifier.verticalScroll(rememberScrollState())) { content() } }

    private fun programs(goApps: GoAppsUi?, programs: ProgramsUi) = show {
        ProgramsFrame(
            programs, SidecarHostState.Online, object : ProgramsActions {}, object : ProgramsLinks {}, onBack = {},
            goApps = goApps, goActions = listActions,
        )
    }

    private val listActions = object : GoAppsActions {
        override fun open(key: String) { asked += "open $key" }
        override fun make(name: String) { asked += "make $name" }
        override fun dismissMake() { asked += "dismiss" }
    }

    private val none = GoAppsUi(PageRead(KitShown(KitBody.Empty)), canMake = true)

    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    private fun inDialog(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    private val noPrograms = ProgramsUi(
        read = PageRead(KitShown(KitBody.Empty)), count = 0, large = false, groups = emptyList(), canSearch = false, search = "", activityId = "",
        kindId = "", placeId = "", found = 0, rows = KitWindow(emptyList(), KitNewest.First), external = emptyList(), partial = false, statusFailed = false,
    )

    @Test
    fun theyStandUnderTheProgramsWithTheirOwnHeading() {
        programs(sample.list, noPrograms)
        scrollTo("Go apps")
        compose.onNodeWithText("Go apps").assertIsDisplayed()
        scrollTo("status-page")
        tap("status-page")
        assertEquals(listOf("open repo:status"), asked)
    }

    @Test
    fun whoHasNoneOrCanHaveNoneSeesNoHeading() {
        for (body in listOf(KitBody.Empty, KitBody.Unavailable, KitBody.Skeleton)) assertEquals(false, GoAppsUi(PageRead(KitShown(body))).shows)
        programs(GoAppsUi(PageRead(KitShown(KitBody.Empty))), noPrograms)
        compose.onAllNodesWithText("Go apps").assertCountEquals(0)
    }

    // it is how a person gets their first one
    @Test
    fun whoHasNoneIsOfferedANewOneAndWhoCanHaveNoneIsNot() {
        var ui by mutableStateOf(none.copy(canMake = false))
        show { ProgramsFrame(noPrograms, SidecarHostState.Online, object : ProgramsActions {}, object : ProgramsLinks {}, onBack = {}, goApps = ui, goActions = listActions) }
        val menu = compose.onNodeWithContentDescription("More options")
        menu.performClick()
        compose.onAllNodesWithText("New Go app").assertCountEquals(0)
        ui = none
        tap("New Go app")
        compose.onNodeWithText("You get a folder with a main.go and a go.mod, ready to build.").assertExists()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aNewOneOpensOnceItIsMadeAndOnlyForWhoWaitsForIt() {
        var make by mutableStateOf<GoAppMake?>(null)
        var open by mutableStateOf(true)
        // the controller forgets an answer that was dismissed
        val forgets = object : GoAppsActions by listActions {
            override fun dismissMake() {
                listActions.dismissMake()
                make = null
            }
        }
        show { GoAppNew(make, open, forgets) { open = false } }
        make = GoAppMake("board", making = true)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), asked)
        make = GoAppMake("board", key = "repo:board")
        compose.waitForIdle()
        assertEquals(listOf("open repo:board", "dismiss"), asked)
        assertEquals(false, open)
        assertEquals(null, make)

        asked.clear()
        // closed while it was being made
        make = GoAppMake("notes", making = true)
        compose.waitForIdle()
        make = GoAppMake("notes", key = "repo:notes")
        compose.waitForIdle()
        assertEquals(listOf("dismiss"), asked)
    }

    @Test
    fun aNameThatWasRefusedIsSaidUnderItUntilItIsChanged() {
        val make = GoAppMake("notes", errorId = Sdk.SidecarGoAppErrorExists)
        var name by mutableStateOf(TextFieldValue("notes"))
        sheet {
            GoAppNewFields(make, name) { name = it }
            GoAppNewFoot(make, name.text, listActions, onClose = {})
        }
        val refused = "There is already a folder with this name."
        compose.onNodeWithText(refused, useUnmergedTree = true).assertExists()
        name = TextFieldValue("notes-2")
        compose.onAllNodesWithText(refused, useUnmergedTree = true).assertCountEquals(0)
        tap("Create")
        assertEquals(listOf("make notes-2"), asked)
    }

    @Test
    fun whyNoneWasMadeIsSaidWithTheCoresWords() {
        var make by mutableStateOf(GoAppMake("notes", errorId = Sdk.SidecarGoAppErrorFull))
        sheet { GoAppNewFields(make, TextFieldValue("notes")) {} }
        compose.onNodeWithText("Your network’s storage is full.").assertExists()
        make = make.copy(errorId = Sdk.SidecarGoAppErrorFailed, errorText = "evs: closed")
        compose.onNodeWithText("That didn’t work.", substring = true).assertExists()
        compose.onNodeWithText("evs: closed", substring = true).assertExists()
    }

    @Test
    fun anErrorOpensItsLineAndAnImportCanAddItsModuleOnceThePersonSaysSo() {
        build(sample.faulty)
        tap("main.go:14")
        assertEquals(listOf("edit home/notes-api/main.go:14"), asked)
        asked.clear()
        tap("Add module")
        compose.onNode(hasText("mod.example/router", substring = true) and hasAnyAncestor(isDialog()), useUnmergedTree = true).assertExists()
        assertEquals(emptyList<String>(), asked)
        inDialog("Add module").performClick()
        assertEquals(listOf("add modules"), asked)
    }

    // one yes adds a module for each of them, so the question names them all
    @Test
    fun severalMissingPackagesAreAllNamedBeforeTheyAreAdded() {
        build(sample.faulty.copy(build = GoAppBuild(faulty = true, missingImports = listOf("mod.example/router", "mod.example/markdown"))))
        tap("Add module")
        compose.onNode(hasText("mod.example/markdown", substring = true) and hasAnyAncestor(isDialog()), useUnmergedTree = true).assertExists()
        inDialog("Add module").performClick()
        assertEquals(listOf("add modules"), asked)
    }

    // no dead button: the reason stands where Build would, and what another device built still runs
    @Test
    fun aPhoneThatCannotBuildSaysWhyAndStillRunsWhatItHas() {
        val held = sample.elsewhere.copy(
            canBuild = false, canRun = true, primaryId = Sdk.SidecarGoAppDoRun, build = GoAppBuild(cannotBuildId = Sdk.SidecarGoAppCannotBuildTools),
            file = GoAppFile(byteCount = 6_400_000, goVersion = "go1.27.5", builtAtMillis = 1, hasHole = true),
        )
        page(held)
        scrollTo("Built with a Go version that has a known security hole.")
        compose.onNodeWithText("Rebuild").assertDoesNotExist()
        scrollTo("This app came without the Go compiler. You can build this in URnetwork on another device of yours.")
        tap("Run")
        assertEquals(listOf("run"), asked)
    }

    // the app that F-Droid builds has no compiler, and says where there is one
    @Test
    fun anAppFromFDroidSaysWhichOneCanBuild() {
        val build = GoAppBuild(cannotBuildId = Sdk.SidecarGoAppCannotBuildTools)
        sheet { Text(goAppCannotBuild(build, flavor = "github").orEmpty()) }
        compose.onNodeWithText("This version of the app can’t build Go apps. The version from Google Play can, and so can URnetwork on a computer.").assertIsDisplayed()
    }

    // what it may do is a sentence of its own on the card, and has no full stop in the middle of a line
    @Test
    fun aPermissionIsOneLineOfFacts() {
        val publishes = GoAppPermission("p1", GoAppArea(Sdk.SidecarGoAppAreaTls), "api.home.ur.network", Sdk.SidecarGoAppAccessAllow, deviceName = "nas")
        sheet { Text(goAppPermission(publishes).second.orEmpty()) }
        compose.onNodeWithText("Publishes web addresses · nas").assertIsDisplayed()
    }

    // under the devices, once for each that is slow
    @Test
    fun aRunThatIsInterpretedSaysWhyItIsSlow() {
        page(sample.elsewhere.copy(runs = listOf(
            GoAppRun("nas", "nas", stateId = Sdk.SidecarGoAppStateRunning),
            GoAppRun("mac", "studio", stateId = Sdk.SidecarGoAppStateRunning, slow = true),
        )))
        scrollTo("It runs slowly on studio, where ur interprets Go apps and doesn’t compile them.")
        compose.onAllNodesWithText("It runs slowly", substring = true).assertCountEquals(1)
    }

    @Test
    fun aPhoneThatIsTooOldHasNoButtonAtAll() {
        build(sample.faulty.copy(canBuild = false, canRun = false, buildPrimaryId = "", build = GoAppBuild(cannotBuildId = Sdk.SidecarGoAppCannotBuildEngine)))
        scrollTo("This device’s software is too old for Go apps. Update it, or use another device.")
        for (button in listOf("Build", "Build again", "Run")) compose.onNodeWithText(button).assertDoesNotExist()
    }

    // a file whose folder has no address is named and opens nothing
    @Test
    fun aFileWithNoAddressOpensNothing() {
        build(sample.faulty.copy(sources = listOf(GoAppSource("main.go", "", 640), GoAppSource("go.mod", "", 80)), faults = GoAppFaults()))
        scrollTo("go.mod")
        tap("go.mod")
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aQuestionNamesWhoAsksForWhatAndEachAnswerIsForWhatWasShown() {
        page(sample.asking)
        compose.onNodeWithText("notes-api wants to read and write the folder notes.").assertIsDisplayed()
        tap("Read only")
        assertEquals(listOf("answer d1 ${Sdk.SidecarGoAppAccessRead}"), asked)
    }

    @Test
    fun aPublishWaitsForTheEndOfItsWords() {
        sheet { PublishFoot(sample.asking, sample.publishes, read = false, actions, onDismiss = {}) }
        compose.onNodeWithText("Publish").assertIsNotEnabled()
        // a no needs no reading
        compose.onNodeWithText("Don’t publish").assertIsEnabled()
    }

    @Test
    fun aPublishSaysWhoCanReachItOverItsYes() {
        sheet {
            PublishWords(sample.asking, sample.publishes, actions, onDismiss = {})
            PublishFoot(sample.asking, sample.publishes, read = true, actions, onDismiss = {})
        }
        compose.onNodeWithText("Strangers can reach it, so whatever it sends or spends waits for you.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Publish").performScrollTo().performClick()
        assertEquals(listOf("publish d2 ${Sdk.SidecarBridgeAudiencePublic}"), asked)
    }

    @Test
    fun aSentPublishLeadsToItsRequest() {
        page(sample.asking.copy(questions = listOf(sample.publishes.copy(approvalId = "a1"))))
        tap("Review")
        assertEquals(listOf("approvals"), asked)
    }

    @Test
    fun stopAsksNothingFirst() {
        page(sample.running)
        tap("Stop")
        assertEquals(listOf("stop "), asked)
    }

    @Test
    fun aWithdrawalSaysThatItStopsAndAsksFirst() {
        page(sample.running)
        scrollTo("What it may do")
        scrollTo("notes")
        compose.onAllNodesWithText("Withdraw").onFirst().performClick()
        compose.onNodeWithText("notes-api stops now. It asks again the next time it needs this.", substring = true, useUnmergedTree = true).assertExists()
        assertEquals(emptyList<String>(), asked)
        inDialog("Withdraw").performClick()
        assertEquals(listOf("withdraw p1"), asked)
    }

    @Test
    fun whatNoCoreHasYetSaysSo() {
        page(GoAppUi(PageRead(KitShown(KitBody.Unavailable), errorId = Sdk.SidecarViewNotBuilt)))
        compose.onNodeWithText("This isn’t available yet.").assertIsDisplayed()
    }

    @Test
    fun onlyAFileOfGoLeadsToABuild() {
        for (path in listOf("home/api/main.go", "home/api/go.mod", "go.mod")) assertEquals(path, true, goSource(path))
        for (path in listOf("home/api/notes.md", "home/api/go.sum", "home/logo.png", "home/ergo.mod", "")) assertEquals(path, false, goSource(path))
    }
}
