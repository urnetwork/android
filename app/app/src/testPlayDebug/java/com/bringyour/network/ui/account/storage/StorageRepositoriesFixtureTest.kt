package com.bringyour.network.ui.account.storage

import android.app.Application
import android.content.ClipboardManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The git repositories on Storage and the form for a new one. That one is made once, and what is refused, is the core's and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class StorageRepositoriesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val notes = Repository("1", "notes", "ur://sam-home/id:1")
    private var ui by mutableStateOf(RepositoriesUi(content, canMake = true))
    private val made = mutableListOf<Pair<String, Boolean>>()
    private var dismissed = 0

    private val actions = object : StorageActions {
        override fun makeRepository(name: String, forTeam: Boolean) {
            made += name to forTeam
        }

        override fun dismissRepositoryAnswer() {
            dismissed += 1
        }
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private var joinStateId by mutableStateOf("")
    private var joinHolderKindId by mutableStateOf(Sdk.SidecarStorageHolderDevice)
    private var notOpenId by mutableStateOf("")

    private fun page() = compose.setContent {
        URNetworkTheme {
            StorageFrame(
                StorageUi(content, StoragePlace(Sdk.SidecarStorageWhereHosted), repositories = ui, joinStateId = joinStateId, joinHolderKindId = joinHolderKindId, joinHolderName = "studio", notOpenId = notOpenId),
                SidecarHostState.Online, actions, StorageLinks(), onBack = {},
            )
        }
    }

    private fun form(begins: String = "") = compose.setContent {
        URNetworkTheme {
            Column {
                val form = rememberRepositoryForm(begins)
                RepositoryFormContent(ui, form, actions)
                RepositoryFormFoot(ui, form, actions, onClose = {})
            }
        }
    }

    private fun show(next: RepositoriesUi) {
        compose.runOnIdle { ui = next }
        compose.waitForIdle()
    }

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun type(name: String) = compose.onNode(hasSetTextAction()).performTextReplacement(name)

    private fun assertMade(vararg expected: Pair<String, Boolean>) = compose.runOnIdle { assertEquals(expected.toList(), made) }

    @Test
    fun aDeviceThatMayMakeNoneOffersNone() {
        ui = RepositoriesUi(content, listOf(notes))
        page()
        compose.onNodeWithText("Git repositories").assertIsDisplayed()
        compose.onNodeWithText("notes").assertIsDisplayed()
        button("New repository").assertDoesNotExist()
        show(ui.copy(canMake = true))
        button("New repository").assertIsEnabled()
        show(ui.copy(read = PageRead(KitShown(KitBody.Empty)), rows = emptyList()))
        compose.onNodeWithText("No repository yet").assertIsDisplayed()
        button("New repository").assertIsEnabled()
        // one is being made
        show(ui.copy(making = true))
        compose.onNodeWithText("Making the repository").assertIsDisplayed()
        button("New repository").assertIsNotEnabled()
    }

    @Test
    fun whereItsOwnFilesStandAndWhyItsStorageIsNotOpenAreSaid() {
        val join = listOf(R.string.storage_join_looking, R.string.storage_join_bringing, R.string.storage_join_declined, R.string.storage_join_done, R.string.storage_join_done_some)
        val notOpen = listOf(
            R.string.storage_not_open_unsupported, R.string.storage_not_open_held, R.string.storage_not_open_disk_full,
            R.string.storage_not_open_unreachable, R.string.storage_not_open_failed,
        )
        fun said(expected: Int?, among: List<Int>) {
            compose.waitForIdle()
            for (id in among) compose.onNodeWithText(application.getString(id)).let { if (id == expected) it.assertExists() else it.assertDoesNotExist() }
        }
        page()
        said(null, join + notOpen + R.string.storage_join_title)
        // each has the row, and the sdk says which one brought everything
        val joinIds = listOf(
            Sdk.SidecarStorageJoinLooking, Sdk.SidecarStorageJoinBringing, Sdk.SidecarStorageJoinDeclined, Sdk.SidecarStorageJoinDone, Sdk.SidecarStorageJoinDoneSome, "later",
        )
        joinIds.forEachIndexed { index, id ->
            compose.runOnIdle { joinStateId = id }
            said(join.getOrNull(index), join)
            said(R.string.storage_join_title, listOf(R.string.storage_join_title))
        }
        // the ones that wait for the person or for the storage name what holds it
        fun line(stateId: String, words: String) {
            compose.runOnIdle { joinStateId = stateId }
            compose.onNodeWithText(words).assertExists()
        }
        line(Sdk.SidecarStorageJoinAway, application.getString(R.string.storage_join_away, "studio"))
        line(Sdk.SidecarStorageJoinLetIn, application.getString(R.string.storage_join_let_in, "studio"))
        line(Sdk.SidecarStorageJoinAsk, application.getString(R.string.storage_join_about, "studio"))
        line(Sdk.SidecarStorageJoinCompare, application.getString(R.string.storage_join_about, "studio"))
        compose.runOnIdle { joinHolderKindId = Sdk.SidecarStorageHolderHosted }
        line(Sdk.SidecarStorageJoinAsk, application.getString(R.string.storage_join_about_hosted))
        // a later sdk's reason not to be open is a failure
        val notOpenIds = listOf(
            Sdk.SidecarStorageNotOpenUnsupported, Sdk.SidecarStorageNotOpenHeld, Sdk.SidecarStorageNotOpenDiskFull,
            Sdk.SidecarStorageNotOpenUnreachable, Sdk.SidecarStorageNotOpenFailed, "later",
        )
        notOpenIds.forEachIndexed { index, id ->
            compose.runOnIdle { notOpenId = id }
            said(notOpen.getOrElse(index) { R.string.storage_not_open_failed }, notOpen)
        }
    }

    @Test
    fun copyTakesTheAddressItself() {
        ui = RepositoriesUi(content, listOf(notes))
        page()
        // on the page of the one that the row leads to
        button("Copy").assertDoesNotExist()
        button("notes").performClick()
        button("Copy").performClick()
        compose.runOnIdle {
            val clip = application.getSystemService(ClipboardManager::class.java).primaryClip
            assertEquals("ur://sam-home/id:1", clip?.getItemAt(0)?.text?.toString())
        }
    }

    @Test
    fun oneThisDeviceBeganIsFinishedAndOneOfAnotherIsLeftToIt() {
        ui = RepositoriesUi(content, listOf(notes.copy(unfinished = true), Repository("2", "site", unfinished = true, deviceName = "Desk")), canMake = true)
        page()
        compose.onNodeWithText("Not finished yet", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Not finished on Desk. It may still be at it.", substring = true).assertIsDisplayed()
        button("Copy").assertDoesNotExist()
        // one button alone, on the row of this device's own
        button("Finish").performClick()
        assertMade("notes" to false)
    }

    private fun leading(wants: () -> Boolean, onOpened: () -> Unit) = compose.setContent {
        URNetworkTheme {
            StorageFrame(
                StorageUi(content, StoragePlace(Sdk.SidecarStorageWhereHosted), repositories = ui), SidecarHostState.Online, actions, StorageLinks(), onBack = {},
                wantsRepository = wants(), onRepositoryOpened = onOpened,
            ) { row, new, _ -> KitButton(KitAction("New beside ${row.name}", onClick = new), KitWeight.Text) }
        }
    }

    @Test
    fun anotherPageLeadsToTheFormOnceOneCanBeMade() {
        var wants by mutableStateOf(true)
        var opened = 0
        ui = RepositoriesUi(content, listOf(notes))
        leading({ wants }) {
            opened += 1
            wants = false
        }
        compose.runOnIdle { assertEquals(0, opened) }
        show(ui.copy(canMake = true))
        compose.runOnIdle { assertEquals(1, opened) }
    }

    private fun leadingTo(key: String) {
        var wanted by mutableStateOf(key)
        compose.setContent {
            URNetworkTheme {
                StorageFrame(
                    StorageUi(content, StoragePlace(Sdk.SidecarStorageWhereHosted), repositories = ui), SidecarHostState.Online, actions, StorageLinks(),
                    onBack = {}, wantedPage = wanted, onPageOpened = { wanted = "" },
                ) { row, _, close -> KitButton(KitAction("Close ${row.name}", onClick = close), KitWeight.Text) }
            }
        }
        compose.runOnIdle { assertEquals("", wanted) }
    }

    @Test
    fun anotherPageLeadsToOneRepositoryOnceItIsRead() {
        ui = RepositoriesUi(content)
        leadingTo("1")
        button("Close notes").assertDoesNotExist()
        show(RepositoriesUi(content, listOf(notes)))
        button("Close notes").performClick()
        button("Close notes").assertDoesNotExist()
        button("notes").assertIsDisplayed()
    }

    @Test
    fun aRepositoryThatIsGoneLeadsToTheList() {
        ui = RepositoriesUi(content, listOf(notes))
        leadingTo("2")
        button("Close notes").assertDoesNotExist()
        button("notes").assertIsDisplayed()
    }

    @Test
    fun theFormTakesThePlaceOfTheRepositorysPageThatLedToIt() {
        ui = RepositoriesUi(content, listOf(notes), canMake = true)
        leading({ false }) {}
        button("notes").performClick()
        button("New beside notes").performClick()
        button("New beside notes").assertDoesNotExist()
    }

    @Test
    fun inATeamFinishingAsksAgainWhoSeesIt() {
        ui = RepositoriesUi(content, listOf(notes.copy(unfinished = true)), canMake = true, hasTeam = true)
        form(begins = "notes")
        compose.onNode(isToggleable()).assertIsOff()
        button("Finish").performClick()
        assertMade("notes" to false)
    }

    @Test
    fun aNameIsNeededAndSentOnceWithoutItsSpaces() {
        form()
        compose.onNodeWithText("Show it to your team").assertDoesNotExist()
        button("Create").assertIsNotEnabled()
        type("   ")
        button("Create").assertIsNotEnabled()
        type(" notes ")
        button("Create").performClick()
        assertMade("notes" to false)
        show(ui.copy(making = true))
        // a field that takes nothing has no action to set its text
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).assertIsNotEnabled()
        assertMade("notes" to false)
    }

    @Test
    fun theTeamSeesItOnlyWhereThePersonSaysSo() {
        ui = RepositoriesUi(content, canMake = true, hasTeam = true)
        form()
        type("notes")
        compose.onNode(isToggleable()).assertIsOff()
        button("Create").performClick()
        compose.onNode(isToggleable()).performClick()
        button("Create").performClick()
        assertMade("notes" to false, "notes" to true)
    }

    @Test
    fun aNameThatIsTakenShowsWhoHasIt() {
        form()
        type("Notes")
        button("Create").performClick()
        show(ui.copy(answer = RepositoryAnswer("Notes", Sdk.SidecarRepositoryRefusedTaken, notes)))
        compose.onNodeWithText("You already have a repository with this name.").assertIsDisplayed()
        compose.onNodeWithText("ur://sam-home/id:1").assertIsDisplayed()
        button("Create").assertIsEnabled()
    }

    @Test
    fun aLostAnswerIsFinishedWithTheSameName() {
        form()
        type("notes")
        button("Create").performClick()
        show(ui.copy(answer = RepositoryAnswer("notes", Sdk.SidecarRepositoryRefusedUnfinished)))
        compose.onNodeWithText("It isn\u2019t finished yet. You can finish it now or later.").assertIsDisplayed()
        button("Finish").performClick()
        assertMade("notes" to false, "notes" to false)
        // another name is a new one
        type("other")
        button("Finish").assertDoesNotExist()
        button("Create").assertIsEnabled()
    }

    @Test
    fun thePageSaysHowItWentUntilThatWasSeen() {
        ui = RepositoriesUi(content, listOf(notes), canMake = true, answer = RepositoryAnswer("notes", repository = notes))
        page()
        compose.onNodeWithText("notes is ready.").assertIsDisplayed()
        button("Dismiss").performClick()
        compose.runOnIdle { assertEquals(1, dismissed) }
        show(ui.copy(answer = RepositoryAnswer("site", Sdk.SidecarRepositoryRefusedFull)))
        compose.onNodeWithText("Your network\u2019s storage has no room for another repository.").assertIsDisplayed()
    }

    @Test
    fun everyReasonHasItsOwnWords() {
        val reasons = listOf(
            "taken", "elsewhere", "unfinished", "name", "no_team", "directory", "full", "holder_offline", "unreachable", "max_count", "device",
            "cant_read", "not_enrolled", "unavailable", "failed",
        )
        assertEquals(reasons.size, reasons.map(::repositoryRefusal).distinct().size)
        assertEquals(R.string.storage_repository_error_failed, repositoryRefusal("made_up"))
    }
}
