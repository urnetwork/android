package com.bringyour.network.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import com.bringyour.network.R
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.LocalTakeout
import com.bringyour.network.ui.settings.DeleteAccountTeam
import com.bringyour.network.ui.settings.DeleteAccountWarning
import com.bringyour.network.ui.settings.SettingsScreenDeleteAccountDialogPreview
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** What deleting the account takes for good, under the dialog's question (owner decision 1167). */
class DeleteAccountScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactHosted() = capture("delete-account-hosted-compact", DeleteAccountWarning(checking = false, storage = Sdk.AccountDeletionStorageHosted))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactOwnDevices() = capture("delete-account-own-devices-compact", ownDevices)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactNotKnown() = capture("delete-account-not-known-compact", DeleteAccountWarning(checking = false, storage = Sdk.AccountDeletionStorageEither))

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactOwnDevicesLargeTextRtl() = capture("delete-account-own-devices-large-rtl", ownDevices)

    // from a Team it takes the personal network, where the copy has to be made
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactFromATeam() = capture(
        "delete-account-from-team-compact",
        DeleteAccountWarning(checking = false, storage = Sdk.AccountDeletionStorageEither, otherNetwork = true),
        takeOut = {},
    )

    // the dialog as every network without the sidecar has it
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactWithoutSidecar() = capture("delete-account-compact", DeleteAccountWarning(checking = false))

    /** The Teams that still need the person's signature, each with what to do first (owner decision 1446). */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTeams() = capture("delete-account-teams-compact", teams)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactTeamsLargeTextRtl() = capture("delete-account-teams-large-rtl", teams)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactTeamsUnread() = capture("delete-account-teams-unread-compact", DeleteAccountWarning(checking = false, teamsUnread = true))

    @Test
    fun aReasonFromALaterServerStillNamesTheTeam() {
        assertEquals(R.string.delete_account_team_unsigned, DeleteAccountTeam("a", "Acme", Sdk.SidecarTeamErrorAdminsUnsigned).lineRes)
        assertEquals(R.string.delete_account_team_too_few, DeleteAccountTeam("a", "Acme", Sdk.SidecarTeamErrorTooFewAdmins).lineRes)
        for (id in listOf(Sdk.SidecarTeamErrorLogUnread, "something new", "")) {
            assertEquals(id, R.string.delete_account_team_unread, DeleteAccountTeam("a", "Acme", id).lineRes)
        }
    }

    private val teams = DeleteAccountWarning(
        checking = false,
        teams = listOf(
            DeleteAccountTeam("a", "Acme", Sdk.SidecarTeamErrorAdminsUnsigned),
            DeleteAccountTeam("b", "Studio North", Sdk.SidecarTeamErrorTooFewAdmins),
        ),
    )

    // an id this app doesn't know says what holds everywhere, never nothing
    @Test
    fun eachPlaceHasItsSentence() {
        val said = listOf("", "hosted", "own_devices", "either", "somewhere new").associateWith { DeleteAccountWarning(checking = false, storage = it).storageRes }
        assertEquals(
            mapOf(
                "" to null,
                "hosted" to R.string.delete_account_storage_hosted,
                "own_devices" to R.string.delete_account_storage_own_devices,
                "either" to R.string.delete_account_storage_either,
                "somewhere new" to R.string.delete_account_storage_either,
            ),
            said,
        )
        assertEquals(null, DeleteAccountWarning(checking = true, storage = "hosted").storageRes)
    }

    private val ownDevices = DeleteAccountWarning(checking = false, storage = Sdk.AccountDeletionStorageOwnDevices)

    private fun capture(name: String, warning: DeleteAccountWarning, takeOut: (() -> Unit)? = null) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                // without the name to type back: a dialog's window that holds a text field never comes to rest here, as it does on a phone
                CompositionLocalProvider(LocalTakeout provides takeOut) { SettingsScreenDeleteAccountDialogPreview(warning, networkName = null) }
            }
        }
        compose.captureWindow(name)
    }
}
