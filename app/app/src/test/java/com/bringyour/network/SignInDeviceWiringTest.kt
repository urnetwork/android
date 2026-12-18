package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sign-in's device as the application brings it up, read from the
 * sources: the application and DeviceManager need the sdk and a device, which
 * these JVM tests do not have; the behavior is SignInDeviceTest's. The
 * sign-in's client session (startClientSession) answers its coordinator once
 * the device is published, and the device is built and configured on the
 * device thread as a restore's is (initDevice: DeviceRestore.startSignIn,
 * DeviceManager.buildDevice), never on the main thread. Before, the session's
 * start built and configured the device on the main thread
 * (DeviceManager.initDevice), reading the stored jwt with the rest of its
 * configuration (Play Android vitals: factury crash/android A3c, the main
 * thread in the device's creation and its preference setters).
 */
class SignInDeviceWiringTest {
    companion object {
        private const val MAIN_APPLICATION = "src/main/java/com/bringyour/network/MainApplication.kt"
        private const val DEVICE_MANAGER = "src/main/java/com/bringyour/network/DeviceManager.kt"
        private const val LOGIN_STARTUP_STATE = "src/main/java/com/bringyour/network/LoginStartupState.kt"

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start higher up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        /** Source text without comments, each whitespace run one space. */
        private fun normalized(path: String): String =
            moduleFile(path).readText()
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
                .lines()
                .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
                .replace(Regex("""\s+"""), " ")

        /** The brace-matched block that opens at `open`, braces in strings ignored. */
        private fun block(source: String, open: Int): String {
            assertTrue("no block", 0 <= open && source[open] == '{')
            var depth = 0
            var inString = false
            var i = open
            while (i < source.length) {
                val c = source[i]
                when {
                    inString && c == '\\' -> i += 1
                    c == '"' -> inString = !inString
                    !inString && c == '{' -> depth += 1
                    !inString && c == '}' -> {
                        depth -= 1
                        if (depth == 0) {
                            return source.substring(open, i + 1)
                        }
                    }
                }
                i += 1
            }
            throw AssertionError("unterminated block")
        }

        /** The body of the declaration that starts with `marker`. */
        private fun body(source: String, marker: String): String {
            val at = source.indexOf(marker)
            assertTrue("no `$marker`", 0 <= at)
            return block(source, source.indexOf('{', at + marker.length))
        }

        private fun count(source: String, text: String): Int =
            Regex(Regex.escape(text)).findAll(source).count()

        private fun assertInOrder(source: String, vararg parts: String) {
            var from = 0
            for (part in parts) {
                val at = source.indexOf(part, from)
                assertTrue("`$part` not after the parts before it in: $source", 0 <= at)
                from = at + part.length
            }
        }
    }

    /** The session's start answers once its device is up, and hands the device to initDevice. */
    @Test
    fun theSessionsStartAnswersOnceTheDeviceIsUp() {
        val application = normalized(MAIN_APPLICATION)
        assertTrue(application.contains("starter = ClientSessionStarter(::startClientSession),"))
        val start = body(application, "private fun startClientSession(byClientJwt: String, completion: (ClientSessionStartResult) -> Unit)")
        assertInOrder(
            start,
            "localState.byClientJwt = byClientJwt",
            "authSessionOwner = Any()",
            "loginStartupTracker.pending(attemptId, LoginStartupStage.DEVICE_LOCAL_INITIALIZATION)",
            "initDevice(byClientJwt, deviceStarted)",
        )
        assertTrue(start, start.contains("DeviceInitResult.Ready -> ClientSessionStartResult.Ready"))
        assertTrue(start, start.contains("null -> ClientSessionStartResult.Failed(LoginStartupFailure.STALE_ATTEMPT)"))
        // the sign-in's only path to a device: initDevice's declaration and this call
        assertEquals(2, count(application, "initDevice("))
    }

    /**
     * The device is built on the device thread as a restore's is, after the
     * device it replaces is gone and the sign-out handlers are bound, and
     * published on the main thread while the sign-in is current.
     */
    @Test
    fun theDeviceIsBuiltOnTheDeviceThreadAndPublishedOnTheMainThread() {
        val application = normalized(MAIN_APPLICATION)
        assertFalse("the sign-in still builds its device on the main thread", application.contains("deviceManager.initDevice("))
        val init = body(application, "private fun initDevice(byClientJwt: String, completion: (DeviceInitResult?) -> Unit)")
        assertInOrder(
            init,
            "bindDeviceSessionHandlers()",
            "val sessionOwner = authSessionOwner",
            "val deviceGeneration = deviceManager.beginSignInDevice()",
            "deviceRestore.startSignIn(",
            "build = { try { deviceManager.buildDevice( networkSpace, byClientJwt, deviceDescription, deviceSpec, deviceGeneration, )",
            "isCurrent = { authSessionOwner === sessionOwner },",
            "publish = { build -> try { deviceManager.publishDevice(build)?.also { published -> " +
                "if (published == DeviceInitResult.Ready) deviceInitialized() } }",
            "discard = { build -> deviceManager.discardDevice(build) },",
            "answered = completion,",
        )
        // the device thread is the restores': one at a time, in order
        assertTrue(application.contains("runOnDeviceThread = { work -> deviceRestoreExecutor.execute(work) },"))
    }

    /** DeviceManager builds every device off the main thread: no device is created where a sign-in is answered. */
    @Test
    fun noDeviceIsCreatedOnTheCallersThread() {
        val manager = normalized(DEVICE_MANAGER)
        assertFalse("DeviceManager still creates a device on its caller's thread", manager.contains("fun initDevice("))
        assertEquals(1, count(manager, "createConfiguredDevice<"))
        val begin = body(manager, "internal fun beginSignInDevice(): Long")
        assertInOrder(begin, "if (device != null) { clearDevice() } else {", "builtDevice = null", "deviceGeneration += 1", "return deviceGeneration")
    }

    /** The coordinator continues the sign-in with the session's answer, on the main thread, once. */
    @Test
    fun theCoordinatorContinuesWithTheSessionsAnswer() {
        val coordinator = normalized(LOGIN_STARTUP_STATE)
        assertTrue(coordinator.contains("fun start(byClientJwt: String, completion: (ClientSessionStartResult) -> Unit)"))
        val complete = body(body(coordinator, "internal class LoginClientCoordinator("), "private fun complete(")
        assertInOrder(
            complete,
            "if (!tracker.pending(attemptId, LoginStartupStage.CLIENT_JWT_PERSISTENCE)) {",
            "if (!started.compareAndSet(false, true)) return@sessionStarted",
            "if (tracker.ready(attemptId, serverId)) { completion(LoginClientCompletion.Ready(serverId)) }",
            "starter.start(jwt) { startResult -> dispatch { sessionStarted(startResult) } }",
        )
    }
}
