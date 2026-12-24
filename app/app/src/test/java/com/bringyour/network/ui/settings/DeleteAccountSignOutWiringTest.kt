package com.bringyour.network.ui.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The account deletion signs out only the account deleted (owner report
 * 2026-10-16), read from the source since the screen and its view model need
 * a device: the device is captured when the user asks, before the server is
 * asked, and the sign out once it answers goes through the device-checked
 * MainApplication.logout(signedOutDevice) (signOutApplies, SignOutTargetTest).
 */
class DeleteAccountSignOutWiringTest {

    private fun source(name: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/$name") }
            .firstOrNull { it.isFile }
        assertNotNull(name, file)
        return file!!.readText()
    }

    @Test
    fun theDeletionCapturesItsDeviceBeforeAskingTheServer() {
        val viewModel = source("ui/settings/SettingsViewModel.kt")
        val from = viewModel.indexOf("    val deleteAccount: (")
        assertTrue(0 <= from)
        val deleteAccount = viewModel.substring(from, viewModel.indexOf("\n    }\n", from))
        val capture = deleteAccount.indexOf("val signedOutDevice = deviceManager.device")
        val ask = deleteAccount.indexOf("signedOutDevice.api.networkDelete")
        assertTrue(deleteAccount, 0 <= capture && capture < ask)
        val check = deleteAccount.indexOf("!session.begin(signedOutDevice")
        assertTrue(check in (capture + 1) until ask)
        assertTrue(deleteAccount.contains("accountDeletionSession !== session"))
        assertTrue(deleteAccount.contains("onSuccess(signedOutDevice, deletedNetworkId)"))
        assertFalse(deleteAccount.contains("teamDelete("))
        // what this phone keeps of it goes before the sign-out, and only once the server has deleted it (owner decision 1170)
        val erase = deleteAccount.indexOf("eraseDeletedNetwork(signedOutDevice, deletedNetworkId)")
        val deleted = deleteAccount.indexOf("if (outcome is DeleteAccountOutcome.Deleted && !deletedNetworkId.isNullOrEmpty()) {")
        assertTrue(deleteAccount, ask < deleted && deleted < erase && erase < deleteAccount.indexOf("onSuccess(signedOutDevice, deletedNetworkId)"))
    }

    private fun deletionSuccess(screen: String): String? {
        val lines = screen.lines().map { it.trim() }
        val start = lines.indices.singleOrNull { lines[it] == "deleteAccount(" } ?: return null
        val end = lines.indices.singleOrNull { it > start && lines[it] == "{ failed ->" } ?: return null
        if (lines[start + 1] != "{ signedOutDevice, committedNetworkId ->" || lines[end - 1] != "},") return null
        return lines.subList(start + 1, end).joinToString("\n")
    }

    @Test
    fun theDeletionSignsOutOnlyItsDevice() {
        val screen = source("ui/settings/SettingsScreen.kt")
        val call = checkNotNull(deletionSuccess(screen)) { "Expected one confirmed account deletion callback" }
        assertTrue(call, call.contains("application?.logout(signedOutDevice)"))
        assertFalse(call, call.contains("application?.logout()"))
        val proof = call.indexOf("deletedPayoutKey(keyReview.networkId, committedNetworkId)")
        val cleanup = call.indexOf("BittensorKeySignOut.forgetNetwork(context, keyReview)")
        assertTrue(call, proof >= 0 && cleanup > proof)
        assertTrue(screen.contains("R.string.delete_account_last_owner, it.networkName, it.networkId"))
    }

    // the role, the exact name and the one send are the sdk's (sidecar_team_view_controller_test.go)
    @Test
    fun teamDeletionEndsOnlyTheSignInItWasConfirmedIn() {
        val screen = source("ui/account/team/TeamScreen.kt")
        val controller = source("ui/account/team/TeamViewModel.kt")
        assertTrue(screen.contains("onConfirm = { viewModel.confirmDeletion(deletion, it) }"))
        val confirm = controller.substring(controller.indexOf("fun confirmDeletion("))
        val same = confirm.indexOf(
            "devices.device === device && devices.deviceGeneration == generation && devices.jwtFlow.value === signIn",
        )
        val ended = confirm.indexOf("application.deletedTeam(device, networkId, keyReview)")
        assertTrue(confirm, 0 <= same && same < ended)
        assertFalse(controller.contains("teamDelete("))
        assertFalse(controller.contains("networkDelete("))
        val application = source("MainApplication.kt")
        // the team's data and keys on this phone go first (owner decision 1181)
        assertTrue(application.contains("eraseDeletedNetwork(signedOutDevice, networkId)\n        if (logout(signedOutDevice)) openSignInScreen()"))
        assertTrue(application.contains("if (signOutApplies(signedOutDevice, device)) sidecarHost.eraseDeletedNetwork(networkId)"))
        // and the key of the network's Top 200 spot, for an account's deletion too
        assertTrue(application.contains("BittensorKeySignOut.forgetSpot(this, networkId)"))
    }
}
