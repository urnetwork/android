package com.bringyour.network.ui.account.signout

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.R
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.settings.devices.InboxKeysLoss
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the question before a sign-out says and offers. When each step comes is its sdk controller's test's to cover. */
@Config(qualifiers = WindowSizes.COMPACT)
class SignOutTest : ScreenshotTest() {

    private val ask = SignOutUi(version = 7, stepId = Sdk.SidecarSignOutStepAsk, unsavedId = Sdk.SidecarSignOutUnsavedKnown)
    private var ui: SignOutUi by mutableStateOf(ask)
    private val did = mutableListOf<String>()

    private val actions = object : SignOutActions {
        override fun signOut(version: Long) = done("sign out $version")
        override fun deleteStorageAndSignOut(version: Long) = done("delete $version")
        override fun leaveStorageAndSignOut(version: Long) = done("leave the storage $version")
        override fun signOutAndLeave(version: Long) = done("leave $version")
        override fun tryAgain() = done("again")
        override fun cancel() = done("cancel")
    }

    private fun done(act: String) {
        did += act
    }

    private fun show() = compose.setContent {
        URNetworkTheme {
            CompositionLocalProvider(LocalSignOutLinks provides SignOutLinks(recoveryCode = { done("code") }, devices = { done("devices") }, unsavedWork = { done("work") })) {
                SignOutQuestion(ui, actions)
            }
        }
    }

    private fun set(next: SignOutUi) = compose.runOnIdle { ui = next }

    private fun words(id: Int, vararg values: Any) = RuntimeEnvironment.getApplication().getString(id, *values)

    private fun says(text: String) = compose.onNodeWithText(text, substring = true).assertExists()

    private fun saysNot(text: String) = compose.onNodeWithText(text, substring = true).assertDoesNotExist()

    private fun press(label: String) = compose.onNodeWithText(label).performClick()

    @Test
    fun itSaysWhatGoesBeforeTheYes() {
        show()
        says(words(R.string.sign_out_device_leaves))
        saysNot("saved")
        saysNot("Unsaved work")
        set(ask.copy(unsavedSessionCount = 2, unreadSessionCount = 1, storageDevice = "nas"))
        says("2 sessions have work that isn’t saved. Signing out deletes it.")
        says(words(R.string.sign_out_unsaved_unknown))
        says("Your network’s storage is on nas. It stays there.")
        set(ask.copy(unsavedId = Sdk.SidecarSignOutUnsavedUnknown, storageHosted = true))
        says(words(R.string.sign_out_unsaved_unknown))
        says(words(R.string.sign_out_storage_hosted))
        press("Cancel")
        press("Sign out")
        set(ask.copy(unreadSessionCount = 1))
        press("Unsaved work")
        compose.runOnIdle { assertEquals(listOf("cancel", "sign out 7", "cancel", "work"), did) }
    }

    /** Changes that no storage has go with the sign-in, and a count that may be too low says so beside it (owner decision 1480). */
    @Test
    fun itCountsTheChangesThatAreNowhereElse() {
        show()
        saysNot(words(R.string.sign_out_unsaved_changes_unknown))
        set(ask.copy(unsavedChangeCount = 3, changesUnread = true))
        says("3 changes aren’t in your storage. Signing out deletes them.")
        says(words(R.string.sign_out_unsaved_changes_unknown))
        saysNot(words(R.string.sign_out_unsaved_unknown))
    }

    /** What everyone loses with this phone is named, each with what to do first, and what can't be told is never called nothing. */
    @Test
    fun itNamesWhatEveryoneMayLoseWithThisPhone() {
        show()
        saysNot(words(R.string.other_device_lose))
        saysNot(words(R.string.sign_out_lost_unread))
        set(
            ask.copy(
                losses = listOf(
                    InboxKeysLoss(Sdk.SidecarInboxKindAdmin, Sdk.SidecarInboxKeysUnhanded),
                    InboxKeysLoss(Sdk.SidecarInboxKindMoved, Sdk.SidecarInboxKeysOthers, "Plans"),
                ),
            ),
        )
        for (id in listOf(R.string.other_device_lose, R.string.inbox_keys_admin, R.string.inbox_keys_unhanded, R.string.inbox_keys_moved_others)) says(words(id))
        says("Plans")
        set(ask.copy(lossesUnread = true))
        says(words(R.string.sign_out_lost_unread))
        press(words(R.string.sign_out))
    }

    // nobody could let the person in again, so the way to a recovery code is the page's own button
    @Test
    fun thePersonsOnlyDeviceOffersARecoveryCodeFirst() {
        ui = ask.copy(lastDevice = true)
        show()
        says(words(R.string.sign_out_last_device))
        saysNot(words(R.string.sign_out_device_leaves))
        press("Create a recovery code")
        press("Sign out")
        compose.runOnIdle { assertEquals(listOf("cancel", "code", "sign out 7"), did) }
    }

    // the storage's deletion has a question and a button of its own, which count what goes
    @Test
    fun theStorageIsAskedForAlone() {
        ui = ask.copy(stepId = Sdk.SidecarSignOutStepStorage, folderCount = 12, vaultCount = 1)
        show()
        says(words(R.string.sign_out_storage_own))
        says("12 folders, 1 vault of saved logins")
        saysNot("mailbox")
        compose.onNodeWithText("Sign out").assertDoesNotExist()
        press("Delete storage and sign out")
        compose.runOnIdle { assertEquals(listOf("delete 7"), did) }
    }

    @Test
    fun othersWhoUseTheStorageAreNamed() {
        ui = ask.copy(stepId = Sdk.SidecarSignOutStepShared, otherNames = listOf("nas", "sam-phone"), moreDeviceCount = 1)
        show()
        says("nas, sam-phone, and 1 more device")
        says(words(R.string.sign_out_storage_shared_reach))
        compose.onNodeWithText("Sign out").assertDoesNotExist()
        press("Devices")
        press("Sign out and leave it here")
        compose.runOnIdle { assertEquals(listOf("cancel", "devices", "leave 7"), did) }
    }

    // nobody is held in the app where the phone can't leave its network now
    @Test
    fun aPhoneThatCantLeaveSaysWhy() {
        val failed = ask.copy(stepId = Sdk.SidecarSignOutStepFailed)
        ui = failed.copy(errorId = Sdk.SidecarSignOutOffline)
        show()
        says(words(R.string.sign_out_offline))
        press("Sign out and leave it here")
        set(failed.copy(errorId = Sdk.SidecarSignOutLocked))
        says(words(R.string.sign_out_unlock_first))
        says(words(R.string.sign_out_found_again))
        press("Sign out and leave it here")
        for (now in listOf(Sdk.SidecarSignOutNotOpen, Sdk.SidecarSignOutStartOver)) {
            set(failed.copy(errorId = now))
            says(words(R.string.sign_out_device_stays))
            says(words(R.string.sign_out_found_again))
            compose.onNodeWithText("Try again").assertDoesNotExist()
        }
        set(ask.copy(stepId = Sdk.SidecarSignOutStepMoving))
        says(words(R.string.sign_out_storage_moving))
        says(words(R.string.sign_out_found_again))
        press("Sign out and leave it here")
        set(ask.copy(stepId = Sdk.SidecarSignOutStepUnreadable))
        says(words(R.string.sign_out_storage_unreadable))
        press("Try again")
        press("Sign out and leave it here")
        set(failed.copy(errorId = Sdk.SidecarSignOutFailed))
        says(words(R.string.sign_out_failed))
        press("Try again")
        press("Sign out and leave it here")
        compose.runOnIdle {
            assertEquals(listOf("leave 7", "leave 7", "leave 7", "again", "leave the storage 7", "again", "leave 7"), did)
        }
    }

    @Test
    fun nothingCanBePressedWhileItWorks() {
        ui = SignOutUi(version = 1, stepId = Sdk.SidecarSignOutStepReading)
        show()
        compose.onNodeWithText("Sign out").assertIsNotEnabled()
        press("Cancel")
        set(ask.copy(stepId = Sdk.SidecarSignOutStepSigningOut))
        compose.onNodeWithText("Cancel").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(listOf("cancel"), did) }
    }
}
