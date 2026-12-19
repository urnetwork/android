package com.bringyour.network.sidecar

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sdk host as wired into the app, read from the sources where it calls
 * the sdk, which a JVM test cannot load: the Sidecar it opens (its
 * components, host class, directories and signer), where the application
 * starts it, what it follows, and the Developer screen's sidecar line. The
 * rules are SidecarLifecycleTest's.
 */
class SidecarHostWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        private const val SOURCE_DIR = "src/main/java/com/bringyour/network"

        private fun source(path: String) = moduleFile("$SOURCE_DIR/$path").readText()

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }

    @Test
    fun theAppsSidecarRunsEvsMailSocketsAndTlsNeverBridge() {
        // forwarding is the VPN component's (§18.4, owner decision 197)
        assertEquals(listOf("evs", "mail", "sockets", "tls"), SIDECAR_APP_COMPONENTS)
        assertEquals(SIDECAR_APP_COMPONENTS, sidecarComponents(SidecarSessionKind.APP))
        // a search window runs search and the mail it reads, and nothing
        // listens or is served in the background (§18.7)
        assertEquals(listOf("evs", "mail"), SIDECAR_WINDOW_COMPONENTS)
        assertEquals(SIDECAR_WINDOW_COMPONENTS, sidecarComponents(SidecarSessionKind.SEARCH_WINDOW))
        // a vendor wake's window runs the core alone: Support's read needs no component
        assertEquals(listOf<String>(), SIDECAR_WAKE_COMPONENTS)
        assertEquals(SIDECAR_WAKE_COMPONENTS, sidecarComponents(SidecarSessionKind.WAKE_WINDOW))
        val host = source("sidecar/SdkSidecarHost.kt")
        assertFalse(host.contains("SidecarComponentBridge"))
        assertTrue(host.contains("this.components = Sdk.newStringList().also { list -> sidecarComponents(kind).forEach(list::add) }"))
    }

    @Test
    fun theSidecarOpensAsTheAndroidClassInTheNoBackupDirectoryWithTheSourcesPresenceSigner() {
        val open = between(source("sidecar/SdkSidecarHost.kt"), "private fun openNow(", "\n    }\n")
        // each instance's StateDir under noBackupFilesDir/sidecar, which Auto Backup leaves out
        assertTrue(open.contains("File(File(context.noBackupFilesDir, SIDECAR_STATE_DIRECTORY_NAME), instance)"))
        assertTrue(open.contains("this.instance = instance"))
        assertTrue(open.contains("this.hostClass = Sdk.SidecarHostClassAndroid"))
        // the app's own Sidecar takes the source's signer for its instance; a
        // search window, in the background, none
        assertTrue(open.contains("val presence = if (kind == SidecarSessionKind.APP) presenceSigner(instance) else null"))
        assertTrue(open.contains("Sdk.newSidecarLocal(networkSpace, keyStore(), presence, sidecarSettings)"))
        assertFalse(open.contains("keyStore(), null,"))
        assertTrue(open.contains("account.device.networkSpace"))
        val host = source("sidecar/SdkSidecarHost.kt")
        assertTrue(host.contains("File(context.noBackupFilesDir, AndroidSidecarKeyStore.DIRECTORY_NAME)"))
        assertTrue(host.contains("AndroidKeyStoreSecretCipher(AndroidSidecarKeyStore.KEY_ALIAS)"))
        assertTrue(host.contains("userUnlocked = { context.isCredentialStorageUnlocked() }"))
    }

    @Test
    fun theHostFollowsTheGateTheDeviceTheForegroundAndTheUnlock() {
        val start = between(source("sidecar/SdkSidecarHost.kt"), "    fun start() {", "\n    }\n")
        assertTrue(start.contains("followUserUnlock()"))
        assertTrue(start.contains("ProcessLifecycleOwner.get().lifecycle.addObserver("))
        assertTrue(start.contains("lifecycle.setForeground(true)"))
        assertTrue(start.contains("lifecycle.setForeground(false)"))
        assertTrue(start.contains("deviceManager.addDeviceChangeListener"))
        assertTrue(start.contains("deviceManager.jwtFlow.collect"))
        assertTrue(start.contains("teamSignIns.changes.collect { updateAccount() }"))
        assertTrue(start.contains("gate.open.collect { open -> lifecycle.setGateOpen(open) }"))
    }

    @Test
    fun theHostReadsTheCurrentNetworksAvailabilityBeforeHandingOverAnAccount() {
        val host = source("sidecar/SdkSidecarHost.kt")
        val update = between(host, "    private fun updateAccount() {", "\n    }\n")
        val binding = between(host, "    private fun bindAccount(", "\n    }\n")
        assertTrue(binding.contains("teamSignIns.bind("))
        assertTrue(binding.contains("generation == deviceManager.deviceGeneration"))
        assertTrue(binding.contains("current?.device === account.device && account.isSameSignIn(current)"))
        assertTrue(update.contains("if (gate.testChannel)"))
        assertTrue(update.contains("val signIn = account?.let(::bindAccount)"))
        assertTrue(update.contains("api.getSidecarAvailability { result, error ->"))
        assertTrue(update.contains("error == null && runCatching { result?.available == true }.getOrDefault(false)"))
        assertTrue(update.contains("mainHandler.post { answer(available) }"))
        assertFalse(update.contains("enroll", ignoreCase = true))
        val read = update.indexOf("gate.refreshAvailability(signIn)")
        val gate = update.indexOf("lifecycle.setGateOpen(gate.open.value)")
        val handover = update.indexOf("lifecycle.setAccount(account)")
        assertTrue(0 <= read && read < gate && gate < handover)
    }

    @Test
    fun aSessionHearsTheClockOnlyWhileItIsOpen() {
        val session = between(source("sidecar/SdkSidecarHost.kt"), "internal class SdkSidecarSession(", "\n}\n")
        assertTrue(session.contains("IntentFilter(Intent.ACTION_TIME_CHANGED)"))
        val close = between(session, "override fun close(closed: () -> Unit) {", "\n    }")
        assertTrue(close.contains("context.unregisterReceiver(clockReceiver)"))
        assertTrue(close.contains("eventSub.close()"))
        assertTrue(close.contains("sidecar.close()"))
        assertTrue(close.contains("settleClose(closed)"))
    }

    @Test
    fun aClosedInstanceOpensAgainOnlyAfterTheSettingsSettle() {
        // Close does not wait for the core's teardown and no bound call says
        // when it ends (AN-33): the settle is the settings' delay
        val host = source("sidecar/SdkSidecarHost.kt")
        assertTrue(host.contains("settleClose = { settled -> mainHandler.postDelayed(settled, settings.closeSettleMillis) },"))
        assertEquals(3_000L, SidecarHostSettings.default().closeSettleMillis)
    }

    @Test
    fun theApplicationStartsTheHostWithItsState() {
        val application = source("MainApplication.kt")
        assertTrue(application.contains("lateinit var sidecarHost: com.bringyour.network.sidecar.SdkSidecarHost"))
        val initialize = between(application, "private fun initializeApplicationState(initialized: () -> Unit) {", "\n    }\n")
        assertTrue(initialize.contains("sidecarHost.start()"))
    }

    @Test
    fun theDevelopersSidecarLineIsADebugBuildsBesideTheSwitch() {
        val developer = source("ui/settings/DeveloperScreen.kt")
        val channel = source("ui/account/beta/BetaAccess.kt")
        assertTrue(channel.contains("get() = BuildConfig.DEBUG && !testChannel"))
        val debug = between(developer, "if (BetaChannel.developerShellAllowed) {\n        SidecarShellSetting(", "\n    }\n")
        assertTrue(debug.contains("SidecarHostLine("))
        assertTrue(debug.contains("state = developerViewModel.sidecarHostState.collectAsState().value,"))
        assertTrue(debug.contains("detail = developerViewModel.sidecarHostDetail.collectAsState().value,"))
        // its labels are the store's, not English literals
        assertFalse(developer.contains("\"Sidecar (debug)\""))
        assertTrue(developer.contains("R.string.dev_sidecar_debug"))
    }

    @Test
    fun thePushTokenGoesToTheSdkAloneAndThePushHostStartsAfterTheSearchHost() {
        val session = between(source("sidecar/SdkSidecarHost.kt"), "internal class SdkSidecarSession(", "\n}\n")
        val push = between(session, "override fun setPushToken(", "\n    }")
        assertTrue(push.contains("sidecar.setPushToken(platform, token) { result, error -> answer(sidecarAnswerOf(result, error)) }"))
        // no log line in the push files, the host's or the session's, can name a token (I-7)
        assertFalse(push.contains("Log."))
        val pushHost = source("sidecar/SidecarPushHost.kt")
        assertTrue(pushHost.contains("Log.i(TAG, \"[push]token: \${status.javaClass.simpleName}\")"))
        assertFalse(pushHost.contains("value"))
        val initialize = between(source("MainApplication.kt"), "private fun initializeApplicationState(initialized: () -> Unit) {", "\n    }\n")
        val search = initialize.indexOf("sidecarSearchHost.start()")
        assertTrue(0 <= search)
        assertTrue(search < initialize.indexOf("sidecarPushHost.start()"))
    }
}
