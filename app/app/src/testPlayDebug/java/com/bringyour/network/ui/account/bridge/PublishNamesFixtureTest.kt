package com.bringyour.network.ui.account.bridge

import android.app.Application
import android.content.ClipDescription
import android.content.ClipboardManager
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The public names of a computer's ports over what the page asked its controller for. What may be published, and every check, are the sdk's and that computer's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class PublishNamesFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val up = PublishedNameUi(
        "n1", "wiki.example.ur.network", "https://wiki.example.ur.network", 8080, "Example Wiki", Sdk.SidecarBridgeAudiencePublic,
        strangers = true, stateId = Sdk.SidecarPublishNameStateOpen, canStop = true,
    )
    private val linked = up.copy(
        url = "https://wiki.example.ur.network/?key=a-secret", urlSecret = true, canNewLink = true, audienceId = Sdk.SidecarBridgeAudienceLink, strangers = false,
    )
    private val asking = up.copy(key = "n2", host = "shop.example.ur.network", url = "", stateId = Sdk.SidecarPublishNameStateAsking, approvalId = "a1")
    private val ended = up.copy(
        key = "n3", host = "old.example.ur.network", url = "", stateId = Sdk.SidecarPublishNameStateEnded, endedId = Sdk.SidecarPublishNameEndedTime,
        canStop = false, canAgain = true, canForget = true,
    )
    private val form = PublishNameFormUi(
        portText = "8080", portFixed = true, service = "Example Wiki", name = "wiki", host = "wiki.example.ur.network",
        audienceIds = listOf(Sdk.SidecarBridgeAudienceMembers, Sdk.SidecarBridgeAudiencePublic), audienceId = Sdk.SidecarBridgeAudienceMembers,
        durationsMillis = listOf(3_600_000, 86_400_000), durationMillis = 86_400_000, canPublish = true, digest = "d1",
    )
    private var ui by mutableStateOf<PublishNamesUi?>(PublishNamesUi(content, deviceName = "Build server", names = listOf(asking, up, ended)))
    private val asked = mutableListOf<String>()

    private val actions = object : PublishNamesActions {
        override fun openForm(port: Long) = say("form $port")
        override fun openAgain(key: String) = say("again $key")
        override fun setPort(text: String) = say("port $text")
        override fun setName(text: String) = say("name $text")
        override fun setChoice(audienceId: String, durationMillis: Long) = say("choice $audienceId $durationMillis")
        override fun publish(digest: String) = say("publish $digest")
        override fun closeForm() = say("close")
        override fun newLink(key: String) = say("new link $key")
        override fun stop(key: String) = say("stop $key")
        override fun forget(key: String) = say("forget $key")
    }

    private fun say(what: String) {
        asked += what
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int, vararg values: String) = application.getString(id, *values)

    private fun open() = compose.setContent {
        URNetworkTheme { PublishNamesFrame(ui, SidecarHostState.Online, actions, openApprovals = { say("approvals") }, onBack = { say("leave") }) }
    }

    // a sheet's inside, without the window it stands in
    private fun openSheet(first: PublishNameFormUi, read: Boolean = true): (PublishNameFormUi) -> Unit {
        var shown by mutableStateOf(first)
        compose.setContent {
            URNetworkTheme {
                Column {
                    PublishNameContent(shown, actions)
                    PublishNameFoot(shown, read, actions)
                }
            }
        }
        return { next ->
            compose.runOnIdle { shown = next }
            compose.waitForIdle()
        }
    }

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun menuOf(host: String) = compose.onNodeWithContentDescription(host, substring = true)

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    @Test
    fun aNameThatWaitsIsReadWhereApprovalsAre() {
        open()
        compose.onNodeWithText(words(R.string.publish_name_asking), substring = true).assertExists()
        button(words(R.string.bot_thr_review)).performClick()
        assertAsked("approvals")
        // nothing says that it is up, and there is no address of it to open or to copy
        ui = ui!!.copy(names = listOf(asking))
        compose.waitForIdle()
        compose.onNodeWithText(words(R.string.widget_open)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.copy)).assertDoesNotExist()
    }

    @Test
    fun anOpenNameIsCopiedAndStoppedAfterTheQuestion() {
        open()
        ui = ui!!.copy(names = listOf(up))
        menuOf(up.host).performClick()
        button(words(R.string.copy)).performClick()
        compose.runOnIdle {
            val clip = application.getSystemService(ClipboardManager::class.java).primaryClip
            assertEquals(up.url, clip?.getItemAt(0)?.text?.toString())
            // for whoever has the link it is what lets them in
            assertTrue(clip?.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
        }
        menuOf(up.host).performClick()
        button(words(R.string.publish_name_stop)).performClick()
        assertAsked()
        compose.onNodeWithText(words(R.string.publish_name_stop_line)).assertExists()
        button(words(R.string.publish_name_stop)).performClick()
        assertAsked("stop n1")
    }

    @Test
    fun theLinkOfAnOpenNameStandsNowhere() {
        open()
        ui = ui!!.copy(names = listOf(linked))
        compose.waitForIdle()
        compose.onNodeWithText(up.host, substring = true).assertExists()
        menuOf(up.host).performClick()
        for (all in compose.onAllNodes(isRoot()).fetchSemanticsNodes()) assertFalse(all.said().contains("a-secret"))
        assertFalse(ui.toString().contains("a-secret"))
    }

    @Test
    fun aNewLinkIsMadeAfterTheQuestionAlone() {
        open()
        ui = ui!!.copy(names = listOf(linked))
        compose.onNodeWithText(words(R.string.publish_name_link_secret), substring = true).assertExists()
        menuOf(up.host).performClick()
        // it is no address of a page, and isn't called one
        compose.onNodeWithText(words(R.string.copy)).assertDoesNotExist()
        button(words(R.string.vless_copy_link)).performClick()
        compose.runOnIdle {
            val clip = application.getSystemService(ClipboardManager::class.java).primaryClip
            assertEquals(linked.url, clip?.getItemAt(0)?.text?.toString())
            assertTrue(clip?.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
        }
        menuOf(up.host).performClick()
        button(words(R.string.publish_name_new_link)).performClick()
        compose.onNodeWithText(words(R.string.publish_name_new_link_line)).assertExists()
        assertAsked()
        button(words(R.string.cancel)).performClick()
        assertAsked()
        menuOf(up.host).performClick()
        button(words(R.string.publish_name_new_link)).performClick()
        button(words(R.string.publish_name_new_link)).performClick()
        assertAsked("new link n1")
    }

    @Test
    fun aNameWithoutALinkSaysSoAndOffersOne() {
        open()
        ui = ui!!.copy(names = listOf(linked.copy(url = "", urlSecret = false)))
        compose.onNodeWithText(words(R.string.publish_name_no_link), substring = true).assertExists()
        menuOf(up.host).performClick()
        for (none in listOf(R.string.widget_open, R.string.copy, R.string.vless_copy_link)) compose.onNodeWithText(words(none)).assertDoesNotExist()
        button(words(R.string.publish_name_new_link)).assertIsEnabled()
    }

    private fun SemanticsNode.said(): String = config.joinToString { it.value.toString() } + children.joinToString { it.said() }

    @Test
    fun aStopThatDidNotComeThroughSaysSoAndStaysToAskAgain() {
        open()
        ui = ui!!.copy(names = listOf(up.copy(errorId = Sdk.SidecarPublishNameErrorNotReached)))
        compose.onNodeWithText(words(R.string.publish_name_error_not_reached), substring = true).assertExists()
        menuOf(up.host).performClick()
        button(words(R.string.publish_name_stop)).assertIsEnabled()
    }

    @Test
    fun anEndedNameSaysWhyAndIsPublishedAgain() {
        open()
        ui = ui!!.copy(names = listOf(ended))
        compose.onNodeWithText(words(R.string.publish_name_ended_time), substring = true).assertExists()
        menuOf(ended.host).performClick()
        compose.onNodeWithText(words(R.string.copy)).assertDoesNotExist()
        button(words(R.string.publish_name_again)).performClick()
        menuOf(ended.host).performClick()
        button(words(R.string.publish_name_forget)).performClick()
        assertAsked("again n3", "forget n3")
        ui = ui!!.copy(names = listOf(ended.copy(endedId = "a reason of next year")))
        compose.onNodeWithText(words(R.string.publish_name_ended_failed), substring = true).assertExists()
    }

    @Test
    fun aComputerThatGivesNoneSaysOnlyWhy() {
        open()
        for ((id, reason) in listOf(
            Sdk.SidecarPublishNameUnavailableOldDevice to R.string.publish_name_old_device,
            Sdk.SidecarPublishNameUnavailableNone to R.string.publish_name_none,
            Sdk.SidecarPublishNameUnavailableEnclave to R.string.publish_name_no_enclave,
        )) {
            ui = PublishNamesUi(content, unavailableId = id, names = listOf(up))
            compose.waitForIdle()
            compose.onNodeWithText(words(reason)).assertExists()
            compose.onNodeWithText(up.host, substring = true).assertDoesNotExist()
            compose.onNodeWithText(words(R.string.publish_name_new)).assertDoesNotExist()
        }
        assertNull(publishNameUnavailable(""))
    }

    @Test
    fun theSheetPublishesWhatWasRead() {
        val show = openSheet(form)
        // the port it came from is a fact, and the name stands whole
        compose.onNode(hasText("8080") and hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("wiki.example.ur.network", substring = true).assertExists()
        compose.onNodeWithText(words(R.string.publish_name_strangers)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.bridge_visitor_public)).performClick()
        show(form.copy(audienceId = Sdk.SidecarBridgeAudiencePublic, strangers = true, showsNetwork = true, networkHost = "example.ur.network", digest = "d2"))
        compose.onNodeWithText(words(R.string.publish_name_strangers)).assertExists()
        compose.onNodeWithText(words(R.string.publish_name_next)).assertExists()
        button(words(R.string.go_app_publish)).performClick()
        show(form.copy(stepId = Sdk.SidecarPublishNameStepChanged, digest = "d3"))
        compose.onNodeWithText(words(R.string.team_error_changed)).assertExists()
        button(words(R.string.go_app_publish)).performClick()
        show(form.copy(stepId = Sdk.SidecarPublishNameStepWorking))
        assertAsked("choice ${Sdk.SidecarBridgeAudiencePublic} 86400000", "publish d2", "publish d3")
    }

    @Test
    fun nothingIsPublishedUnread() {
        openSheet(form, read = false)
        button(words(R.string.go_app_publish)).assertIsNotEnabled()
        button(words(R.string.cancel)).assertIsEnabled().performClick()
        assertAsked("close")
    }

    @Test
    fun aTypedPortAndNameSayWhatIsWrong() {
        val show = openSheet(form.copy(portText = "", portFixed = false, service = "", name = "", host = "", canPublish = false))
        compose.onNode(hasText(words(R.string.publish_name_port), substring = true) and hasSetTextAction()).performTextInput("22")
        compose.onNode(hasText(words(R.string.publish_name_field), substring = true) and hasSetTextAction()).performTextInput("wiki")
        assertAsked("port 22", "name wiki")
        show(form.copy(portText = "22", portFixed = false, portErrorId = Sdk.SidecarPublishNameErrorPortOwn, nameErrorId = Sdk.SidecarPublishNameErrorTaken, canPublish = false))
        compose.onNodeWithText(words(R.string.publish_name_error_port_own), substring = true).assertExists()
        compose.onNodeWithText(words(R.string.publish_name_error_taken), substring = true).assertExists()
        button(words(R.string.go_app_publish)).assertIsNotEnabled()
        show(form.copy(portText = "x", portFixed = false, portErrorId = Sdk.SidecarPublishNameErrorInvalid, canPublish = false))
        compose.onNodeWithText(words(R.string.publish_name_error_port_number), substring = true).assertExists()
        show(form.copy(portText = "22", portFixed = false, stepId = Sdk.SidecarPublishNameStepFailed, errorId = Sdk.SidecarPublishNameErrorNotReached))
        compose.onNodeWithText(words(R.string.publish_name_error_not_reached)).assertExists()
    }
}
