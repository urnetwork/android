package com.bringyour.network.ui.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    }

    private fun deletionSuccess(screen: String): String? {
        val lines = screen.lines().map { it.trim() }
        val start = lines.indices.singleOrNull { lines[it] == "deleteAccount(" } ?: return null
        val end = lines.indices.singleOrNull { it > start && lines[it] == "{ failed ->" } ?: return null
        if (lines[start + 1] != "{ signedOutDevice, committedNetworkId ->" || lines[end - 1] != "},") return null
        return lines.subList(start + 1, end).joinToString("\n")
    }

    @Test
    fun onlyOneConfirmedDeletionCanSupplyTheSuccessCallback() {
        val sample = """
            deleteAccount(
                { signedOutDevice, committedNetworkId ->
                    success()
                },
                { failed ->
                    failure()
                }
            )
        """.trimIndent()
        val expected = "{ signedOutDevice, committedNetworkId ->\nsuccess()\n},"
        assertEquals(expected, deletionSuccess(sample))
        assertEquals(expected, deletionSuccess(sample.prependIndent("\t  ")))
        assertNull(deletionSuccess("// " + sample))
        assertNull(deletionSuccess(sample + "\n" + sample))
        assertNull(deletionSuccess(sample.replace("committedNetworkId", "anotherId")))
        assertNull(deletionSuccess(sample.substringBefore("{ failed ->")))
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

    @Test
    fun teamDeletionHasItsOwnSignedRoleAndExactTuple() {
        val screen = source("ui/account/team/TeamPeopleScreen.kt")
        val controller = source("ui/account/team/TeamPeopleViewModel.kt")
        assertTrue(screen.contains("TeamDeletionDialog(deletion)"))
        assertTrue(controller.contains("sidecar.team().isOwnerForMemberWithApi(api, networkId, member)"))
        assertTrue(controller.contains("api.teamDelete(target.networkId, target.networkName, target.memberId)"))
        assertTrue(controller.contains("application.deletedTeam(device, target.networkId, keyReview)"))
        assertFalse(controller.contains("networkDelete("))
        assertFalse(controller.contains(".setApi("))
        val application = source("MainApplication.kt")
        assertTrue(application.contains("if (logout(signedOutDevice)) openSignInScreen()"))
    }
}
