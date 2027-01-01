package com.bringyour.network.sidecar

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sdk's host as wired into the app, read from the sources where it calls
 * the sdk, which a JVM test cannot load: where its files and keys are, what
 * it is told and when, where the application starts it, and the Developer
 * screen's sidecar line. The rules are the sdk's (sidecar_app_host_test.go).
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
    fun theHostsFilesAreInTheNoBackupDirectoryAndItsSignerIsTheSources() {
        val open = between(source("sidecar/SdkSidecarHost.kt"), "private fun openHost()", "\n    )\n")
        // each network's state is under noBackupFilesDir/sidecar, which Auto Backup leaves out
        assertTrue(open.contains("stateRoot = File(context.noBackupFilesDir, SIDECAR_STATE_DIRECTORY_NAME).absolutePath"))
        assertTrue(open.contains("hostClass = Sdk.SidecarHostClassAndroid"))
        assertTrue(open.contains("File(context.noBackupFilesDir, AndroidSidecarKeyStore.DIRECTORY_NAME)"))
        assertTrue(open.contains("AndroidKeyStoreSecretCipher(AndroidSidecarKeyStore.KEY_ALIAS)"))
        assertTrue(open.contains("userUnlocked = { context.isCredentialStorageUnlocked() }"))
        assertTrue(open.contains("presenceSigners.signingFor(instance.orEmpty())?.let(::PlayPresenceSigner)"))
    }

    // SidecarLocalEngine.kt: with it a person has a model without an account; a build of F-Droid's has none
    @Test
    fun theHostIsGivenTheEngineThatTheAppCarries() {
        val start = between(source("sidecar/SdkSidecarHost.kt"), "    fun start() {", "\n    }\n")
        assertTrue(start.contains("sidecarLocalEngine(context)?.let(it::setLocalInferenceHost)"))
        val build = moduleFile("build.gradle").readText()
        val none = build.indexOf("ext.localEngineLibrary = ''")
        assertTrue(0 <= none && none < build.indexOf("/*build:google*/apply from: 'local-engine.gradle'"))
        val engine = moduleFile("local-engine.gradle").readText()
        assertTrue(engine.contains("ext.localEngineLibrary = 'liblitert-lm.so'"))
        // the chip proves itself to this very library, and again to another
        assertTrue(engine.contains("ext.localEngineLibrarySha256 = localEngineParts['arm64-v8a'].sha256"))
        assertTrue(source("sidecar/SidecarLocalEngine.kt").contains("it.librarySha256 = BuildConfig.LOCAL_ENGINE_SHA256"))
        // our own build, held to its pin before it goes into the app, and nobody else's in its place
        assertFalse(engine.contains("google-ai-edge"))
        val check = engine.lastIndexOf("refuseOther(source)")
        assertTrue(0 <= check && check < engine.indexOf("into localEngineOutput.get().dir(abi)"))
        val address = Regex("(?m)^def localEngineAddress = '(.*)'$").find(engine)!!.groupValues[1]
        assertTrue(address.isEmpty() || address.startsWith("https://github.com/urnetwork/litert-lm/releases/download/"))
        // from Android 12 on the engine finds the graphics chip's libraries only when the manifest names them, and a phone
        // without them still gets the app
        val application = between(moduleFile("src/main/AndroidManifest.xml").readText(), "    <application\n", "    </application>")
        for (library in listOf("libvndksupport.so", "libOpenCL.so")) {
            assertTrue(
                application.contains(
                    "        <uses-native-library\n" +
                        "            android:name=\"$library\"\n" +
                        "            android:required=\"false\" />\n"
                )
            )
        }
    }

    // SidecarSafetyCheck.kt: without it no request is approved by the check here, and the page says so
    @Test
    fun theHostIsGivenTheCheckThatTheAppCarries() {
        val start = between(source("sidecar/SdkSidecarHost.kt"), "    fun start() {", "\n    }\n")
        assertTrue(start.contains("sidecarSafetyChecker(context)?.let(it::setSafetyClassifierHost)"))
        assertTrue(moduleFile("build.gradle").readText().contains("\napply from: 'check-engine.gradle'"))
        val engine = moduleFile("check-engine.gradle").readText()
        // the library alone: its publisher's classes and manifest stay out of the app
        assertTrue(engine.contains("    checkEngine 'com.microsoft.onnxruntime:onnxruntime-android:"))
        assertTrue(engine.contains("include \"jni/${'$'}{abi}/${'$'}{checkEngineLibrary}\""))
    }

    // the snapshot's own version moves with every request that waits behind: it would empty a password half typed
    @Test
    fun whatIsTypedForAQuestionStaysWhenAnotherOneComes() {
        assertTrue(source("ui/settings/privacy/PrivatePrompt.kt").contains("return PrivatePrompt(\n        requestVersion, "))
        assertTrue(source("ui/settings/privacy/SecurePrompt.kt").contains("    key(prompt.version) {"))
        val screens = source("ui/settings/privacy/PrivateScreens.kt")
        for (answer in listOf("submit", "decline")) assertTrue(answer, screens.contains("it.input?.$answer(displayed.prompt!!.version"))
    }

    @Test
    fun theHostIsToldOfTheShellTheDeviceTheForegroundTheUnlockTheClockAndTheMemory() {
        val host = source("sidecar/SdkSidecarHost.kt")
        val start = between(host, "    fun start() {", "\n    }\n")
        assertTrue(start.contains("gate.handShells { shell -> tell { setShell((shell as? SdkSidecarShell)?.controller) } }"))
        for (follow in listOf("followUserUnlock()", "followClock()", "followResources()")) {
            assertTrue(follow, start.contains(follow))
        }
        assertTrue(start.contains("ProcessLifecycleOwner.get().lifecycle.addObserver("))
        // the shell hears it beside the host: its moving icons ask for nothing while the app is behind
        assertTrue(start.contains("gate.setForeground(true)\n                tell { setForeground(true) }"))
        val left = listOf(
            "gate.setForeground(false)", "tellPower(sidecarPowerNow(context))", "tell { asksTime = leaveForeground() }",
        ).map { start.indexOf(it) }
        assertTrue("$left", left.all { 0 <= it } && left == left.sorted())
        assertTrue(start.contains("deviceManager.addDeviceChangeListener"))
        assertTrue(start.contains("deviceManager.jwtFlow.collect"))
        assertTrue(start.contains("teamSignIns.changes.collect { updateAccount() }"))
        // what a report ended is gone from the screens as it returns, not a post later
        assertTrue(between(host, "    private fun tell(", "\n    }\n").contains("host?.report()\n        follow()"))
    }

    @Test
    fun theHostReadsTheCurrentNetworksAvailabilityBeforeHandingOverTheDevice() {
        val host = source("sidecar/SdkSidecarHost.kt")
        val update = between(host, "    private fun updateAccount() {", "\n    }\n")
        assertFalse(update.contains("enroll", ignoreCase = true))
        val read = update.indexOf("gate.follow()")
        val handover = update.indexOf("tell { setDevice(device?.takeIf { deviceManager.device === it }) }")
        assertTrue(0 <= read && read < handover)
    }

    @Test
    fun theClockIsCheckedAsThePhoneWakesAndAsItIsSetForAsLongAsTheProcess() {
        val host = source("sidecar/SdkSidecarHost.kt")
        val clock = between(host, "    private fun followClock() {", "\n    }\n")
        for (change in listOf(
            "Intent.ACTION_TIME_CHANGED", "Intent.ACTION_TIMEZONE_CHANGED", "Intent.ACTION_SCREEN_ON",
            "PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED",
        )) {
            assertTrue(change, clock.contains(change))
        }
        assertTrue(clock.contains("if (!intoIdle) tell { checkClock() }"))
        assertTrue(clock.contains("tell { setPhoneTimeZone() }"))
        assertFalse(host.contains("unregisterReceiver(clock"))
    }

    @Test
    fun onlyAShortageOfMemoryEndsThePause() {
        val memory = between(source("sidecar/SdkSidecarHost.kt"), "    private fun followResources() {", "\n    }\n")
        // UI_HIDDEN and BACKGROUND come each time the person leaves
        assertTrue(memory.contains("if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || ComponentCallbacks2.TRIM_MEMORY_MODERATE <= level) onLowMemory()"))
        assertTrue(memory.contains("override fun onLowMemory() = tell { lowMemory() }"))
    }

    @Test
    fun aSessionNeverClosesTheHostsSidecar() {
        val session = between(source("sidecar/SdkSidecarHost.kt"), "internal class SdkSidecarSession(", "\n}\n")
        assertTrue(session.contains("fun close() {\n        eventSub?.close()\n    }"))
        assertFalse(session.contains("sidecar.close"))
    }

    @Test
    fun theApplicationStartsTheHostWithItsState() {
        val application = source("MainApplication.kt")
        assertTrue(application.contains("lateinit var sidecarHost: com.bringyour.network.sidecar.SdkSidecarHost"))
        val initialize = between(application, "private fun initializeApplicationState(initialized: () -> Unit) {", "\n    }\n")
        assertTrue(initialize.contains("sidecarHost.start()"))
    }

    @Test
    fun aSignOutDropsThePhonesTokenBeforeTheAccountsDataGoes() {
        val application = source("MainApplication.kt")
        // each sign-out, a deleted account's too, ends here
        val signOut = between(application, "    private fun logoutInternal() {", "\n    }\n")
        val drop = signOut.indexOf("sidecarPushHost.signedOut()")
        assertTrue(0 <= drop && drop < signOut.indexOf("localState?.logout()"))
        val push = between(source("sidecar/SidecarPushHost.kt"), "    internal fun signedOut() {", "\n    }\n")
        for (step in listOf("tokens.drop()", "SidecarLookWorker.cancel(context)", "notices.leave()", "registration.leave()")) {
            assertTrue(step, push.contains(step))
        }
    }

    // a wake can be what started the app, so no screen has told the sdk what may be shown
    @Test
    fun aWakeTellsTheHostWhatMayBeShownFirst() {
        val wake = between(source("sidecar/SdkSidecarHost.kt"), "        override fun wake(", "\n        }\n")
        val told = wake.indexOf("opener.setNotificationsAllowed(")
        assertTrue(0 <= told && told < wake.indexOf("opener.wake("))
        // and the hour, for the quiet hours
        val zone = wake.indexOf("opener.setPhoneTimeZone()")
        assertTrue(0 <= zone && zone < wake.indexOf("opener.wake("))
    }

    @Test
    fun theDevelopersSidecarLineIsADebugBuildsBesideTheSwitch() {
        val developer = source("ui/settings/DeveloperScreen.kt")
        val channel = source("sidecar/BetaChannel.kt")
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
        assertEquals(
            listOf("Log.i(TAG, \"[push]token: \${status.javaClass.simpleName}\")", "Log.i(TAG, \"[push]wake ended: \$end\")"),
            Regex("""Log\.\w+\(.*?"\)""").findAll(pushHost).map { it.value }.toList(),
        )
        val initialize = between(source("MainApplication.kt"), "private fun initializeApplicationState(initialized: () -> Unit) {", "\n    }\n")
        val search = initialize.indexOf("sidecarSearchHost.start()")
        assertTrue(0 <= search)
        assertTrue(search < initialize.indexOf("sidecarPushHost.start()"))
    }
}
