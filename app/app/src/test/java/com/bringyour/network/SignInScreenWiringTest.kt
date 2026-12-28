package com.bringyour.network

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sign-in screen's starts as wired into the app, read from the sources:
 * the application and the activities need a device, which these JVM tests do
 * not have; the behavior is SignInScreenTest's. The application starts the
 * sign-in screen only through SignInScreen.start, which takes the system's
 * refusal for an answer (Play Android vitals, 2026-12-02: the sdk's
 * sign-out started it bare, and ActivityNotFoundException crashed the
 * process), and the main screen of every flavor hands over to the sign-in
 * screen when it shows with no signed-in device, so a start the system
 * dropped or refused still leaves the user at the sign-in screen when they
 * open the app.
 */
class SignInScreenWiringTest {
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

        private fun application() =
            moduleFile("src/main/java/com/bringyour/network/MainApplication.kt").readText()

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }

        // the main screen of every flavor (play, github, solana_dapp, ethos_dapp)
        private val MAIN_ACTIVITIES = listOf("google", "ungoogle", "solana_dapp", "ethos_dapp")
            .map { "src/$it/java/com/bringyour/network/MainActivity.kt" }

        private const val HAND_OVER = "        if (app.leaveMainScreenIfSignedOut(this)) {\n            return\n        }\n"
    }

    @Test
    fun theApplicationStartsTheSignInScreenOnlyThroughTheGuard() {
        val application = application()
        // the sdk's sign-out, after its notice, and a network space change
        val signOut = between(application, "deviceManager.onAuthLogout = { signedOutDevice, cause ->", "\n        }\n")
        assertTrue(signOut, signOut.contains("openSignInScreen()"))
        val spaceChange = between(application, "addActiveNetworkSpaceChangeListener { networkSpace ->", "\n        }\n")
        assertTrue(spaceChange, spaceChange.contains("openSignInScreen()"))

        val open = between(application, "    private fun openSignInScreen() {", "\n    }\n")
        assertTrue(open, open.contains("SignInScreen.start(applicationContext, intent, ::signInScreenRefused)"))
        // the root of the app's task, cleared of the signed-out main screen
        for (flag in listOf(
            "Intent.FLAG_ACTIVITY_NEW_TASK",
            "Intent.FLAG_ACTIVITY_CLEAR_TASK",
            "Intent.FLAG_ACTIVITY_TASK_ON_HOME",
        )) {
            assertTrue(flag, open.contains(flag))
        }
        // and no start of an activity in the application escapes the guard
        assertFalse(application.contains("startActivity("))
    }

    @Test
    fun everyFlavorsMainScreenHandsOverToTheSignInScreenWhenSignedOut() {
        val leave = between(application(), "    fun leaveMainScreenIfSignedOut(activity: ComponentActivity): Boolean {", "\n    }\n")
        // LoginActivity's own rule: the main screen with a device, else the sign-in screen
        assertTrue(leave, leave.contains("signedIn = device != null"))
        assertTrue(leave, leave.contains("signInIntent = { Intent(activity, LoginActivity::class.java) }"))

        // nor may it show once another person is signed in (MainScreens)
        assertTrue(leave, leave.contains("|| MainScreens.leaveAnotherPersons("))
        assertTrue(leave, leave.contains("person = signedInPerson(deviceManager.jwtFlow.value)"))

        for (path in MAIN_ACTIVITIES) {
            val activity = moduleFile(path).readText()
            // created, as in a task the system restores in a new process: once
            // the saved session is restored, before any of the screen is built
            val create = between(activity, "    override fun onCreate(savedInstanceState: Bundle?) {", "\n    }\n")
            assertTrue("$path onCreate", create.contains("app.whenApplicationStateReady(this) {\n            createWithApplicationState(app)\n"))
            val ready = between(activity, "    private fun createWithApplicationState(app: MainApplication) {", "\n    }\n")
            val created = ready.indexOf(HAND_OVER)
            val content = ready.indexOf("setContent {")
            assertTrue("$path creation", 0 <= created && created < content)
            val watched = ready.indexOf("app.finishMainScreenWhenAnotherSignsIn(this)")
            assertTrue("$path away", created < watched && watched < content)
            // started again after a sign-out in the background: before the
            // VPN start the screen would ask for; and only once the saved
            // session is restored, which a screen started before then waits for
            val start = between(activity, "    override fun onStart() {", "\n    }\n")
            assertTrue("$path onStart", start.contains("if (createdWithApplicationState) {\n            startWithApplicationState("))
            val started = between(activity, "    private fun startWithApplicationState(app: MainApplication) {", "\n    }\n")
            val handedOver = started.indexOf(HAND_OVER)
            val vpnStart = started.indexOf("app.vpnRequestStart")
            assertTrue("$path start", 0 <= handedOver && handedOver < vpnStart)
        }
    }

    @Test
    fun everyFlavorsSignInClearsTheMainScreenItWasOpenedOver() {
        for (path in MAIN_ACTIVITIES.map { it.replace("MainActivity", "LoginActivity") }) {
            val finish = between(moduleFile(path).readText(), "    private fun finishAuthenticatedLogin() {", "\n    }\n")
            assertTrue(path, finish.contains("Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK"))
        }
    }

    // a payment sheet waits for no application state, as a main screen does: it is watched from the process's start
    @Test
    fun paymentSheetsAreWatchedBeforeAnyScreenIsMade() {
        val create = between(application(), "    override fun onCreate() {", "\n    }\n")
        val watched = create.indexOf("registerActivityLifecycleCallbacks(PaymentScreens(deviceManager.jwtFlow.map(::signedInPerson)))")
        assertTrue(create, create.indexOf("super.onCreate()") in 0 until watched)
        assertTrue(create, watched < create.indexOf("return\n"))
    }
}
