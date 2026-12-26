package com.bringyour.network.ui.burner.deletions

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Deletions to check", over made-up state: nothing is deleted without its question, and the answer names what was shown. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class RemovedDeletionsTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()

    private val phone = RemovedDeletion("k1", "r1", "Old phone", loginCount = 5, messageCount = 12, loginNames = listOf("shop.example", "post.example"), loginMoreCount = 3)
    private val page = RemovedDeletionsUi(PageRead(KitShown(KitBody.Content)), listOf(phone))
    private var ui by mutableStateOf(page)
    private val deleted = mutableListOf<Pair<String, String>>()
    private val kept = mutableListOf<Pair<String, String>>()
    private var left = 0

    private fun words(id: Int) = application.getString(id)
    private fun line(id: Int) = compose.onNodeWithText(words(id))
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and !hasAnyAncestor(isDialog()))
    private fun inQuestion(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun show() = compose.setContent {
        URNetworkTheme {
            RemovedDeletionsFrame(
                ui, SidecarHostState.Online,
                object : RemovedDeletionsActions {
                    override fun delete(shown: RemovedDeletion) {
                        deleted += shown.key to shown.review
                    }

                    override fun keep(shown: RemovedDeletion) {
                        kept += shown.key to shown.review
                    }
                },
                onBack = { left += 1 },
            )
        }
    }

    @Test
    fun aDeviceIsNamedWithWhatItHadDeleted() {
        show()
        for (text in listOf("Old phone", "5", "12")) compose.onNodeWithText(text, substring = true).assertExists()
        val more = application.resources.getQuantityString(R.plurals.bridge_holds_more, 3, 3)
        compose.onNodeWithText("shop.example\npost.example\n$more", substring = true).assertExists()
        // a line that would say none is left out, and a device without a name is told by its id
        compose.runOnIdle { ui = page.copy(rows = listOf(phone.copy(deviceName = "", shortId = "1a2b3c4d", messageCount = 0))) }
        line(R.string.programs_count_messages).assertDoesNotExist()
        compose.onNodeWithText("1a2b3c4d", substring = true).assertExists()
        assertFalse("shop.example" in ui.toString() + ui.rows)
    }

    @Test
    fun itDeletesOnlyAfterTheQuestionAndByWhatWasShownThen() {
        show()
        button(R.string.removed_deletions_delete).performClick()
        line(R.string.removed_deletions_delete_body).assertExists()
        inQuestion(R.string.cancel).performClick()
        assertEquals(emptyList<Pair<String, String>>(), deleted)
        button(R.string.removed_deletions_delete).performClick()
        // it came to more while the person read
        compose.runOnIdle { ui = page.copy(rows = listOf(phone.copy(review = "r2", messageCount = 13))) }
        inQuestion(R.string.removed_deletions_delete).performClick()
        assertEquals(listOf("k1" to "r1"), deleted)
        assertEquals(emptyList<Pair<String, String>>(), kept)
    }

    @Test
    fun aQuestionOfADeviceThatIsAnsweredCloses() {
        show()
        button(R.string.removed_deletions_delete).performClick()
        compose.runOnIdle { ui = page.copy(rows = listOf(phone.copy(key = "k2", deviceName = "Old laptop"))) }
        line(R.string.removed_deletions_delete_title).assertDoesNotExist()
        compose.runOnIdle { ui = page }
        line(R.string.removed_deletions_delete_title).assertDoesNotExist()
    }

    @Test
    fun toKeepThemAsksNothing() {
        show()
        button(R.string.removed_deletions_keep).performClick()
        assertEquals(listOf("k1" to "r1"), kept)
        assertEquals(emptyList<Pair<String, String>>(), deleted)
    }

    @Test
    fun whileOneIsAnsweredNoOtherCanBe() {
        ui = page.copy(rows = listOf(phone, phone.copy(key = "k2", deviceName = "Old laptop")), actId = Sdk.SidecarRemovedDeletionsActKeep, actKey = "k1")
        show()
        for (id in listOf(R.string.removed_deletions_delete, R.string.removed_deletions_keep)) {
            for (at in 0..1) compose.onAllNodes(hasText(words(id)))[at].assertIsNotEnabled()
        }
    }

    @Test
    fun itLeavesOnceNothingIsLeftAndItsLastWordIsRead() {
        val empty = PageRead(KitShown(KitBody.Empty))
        ui = RemovedDeletionsUi(empty, noticeId = Sdk.SidecarRemovedDeletionsNoticeDeleted)
        show()
        line(R.string.removed_deletions_deleted).assertExists()
        compose.runOnIdle { assertEquals(0, left) }
        compose.runOnIdle { ui = RemovedDeletionsUi(empty) }
        compose.runOnIdle { assertEquals(1, left) }
    }

    @Test
    fun aLeftUnlockIsNotTold() {
        ui = page.copy(noticeId = Sdk.SidecarRemovedDeletionsNoticeRefused, noticeErrorId = Sdk.SidecarUnlockDeclined)
        show()
        line(R.string.connections_refused).assertDoesNotExist()
        compose.runOnIdle { ui = page.copy(noticeId = Sdk.SidecarRemovedDeletionsNoticeRefused) }
        line(R.string.connections_refused).assertExists()
    }

    @Test
    fun theWayThereStandsOnlyWhereThereIsSomethingToCheck() {
        var shown by mutableStateOf<RemovedDeletionsUi?>(null)
        var tellsFailed by mutableStateOf(false)
        compose.setContent { URNetworkTheme { KitColumn { removedDeletionsRow(shown, tellsFailed) {} } } }
        for (body in listOf(KitBody.Skeleton, KitBody.Empty, KitBody.Failed, KitBody.Unavailable, KitBody.Locked)) {
            compose.runOnIdle { shown = RemovedDeletionsUi(PageRead(KitShown(body))) }
            line(R.string.removed_deletions_title).assertDoesNotExist()
        }
        compose.runOnIdle { shown = page }
        line(R.string.removed_deletions_title).assertExists()
        compose.runOnIdle {
            shown = RemovedDeletionsUi(PageRead(KitShown(KitBody.Failed)))
            tellsFailed = true
        }
        line(R.string.removed_deletions_failed).assertExists()
    }
}
