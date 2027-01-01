package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The startups of a process the system starts, for the VPN service, a boot
 * broadcast or the user's unlock, do not hold the main thread for the sdk's
 * part (Play Android vitals, 60 days to 12-02: "Executing service" ANRs under
 * MainService.onStartCommand, BOOT_COMPLETED ones under StartReceiver, and ANRs
 * under completeDirectBootRestore), nor for the saved session's device or
 * WorkManager's start (60 days to 12-04, A3c: ANRs under the device's creation
 * and configuration, and WorkManager's, in the completion on the main thread).
 * They are Android components, so the wiring is read from the source;
 * ApplicationStartupTest and DeviceRestoreTest run the order itself.
 */
class ApplicationStartupWiringTest {

    private fun source(path: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/" + path) }
            .firstOrNull { it.isFile }
        assertNotNull(path, file)
        return file!!.readText()
    }

    private fun function(path: String, signature: String): String =
        functionIn(source("main/java/com/bringyour/network/$path"), signature)

    private fun functionIn(source: String, signature: String): String {
        val from = source.indexOf(signature)
        assertTrue(signature, 0 <= from)
        return source.substring(from, source.indexOf("\n    }\n", from))
    }

    private val waits = listOf("ensureApplicationStateInitialized()", "awaitApplicationStateReady()", "awaitPrepared()")

    @Test
    fun theVpnServicesStartCommandWaitsWithoutTheMainThread() {
        val command = function("MainService.kt", "    override fun onStartCommand(")
        for (wait in waits) {
            assertFalse(wait, command.contains(wait))
        }
        assertTrue(command, command.contains("if (app.isApplicationStateReady) {\n            return startCommand(app, command)"))
        val deferred = command.substring(command.indexOf("app.whenApplicationStateReady(null) {"))
        // a service that ended meanwhile starts nothing, and a process that
        // dies first has the command delivered again
        assertTrue(deferred, deferred.contains("if (!stopping) startCommand(app, command)"))
        assertTrue(deferred, deferred.contains("return START_REDELIVER_INTENT"))
        // the service begins the startup itself, once it has promoted
        val create = function("MainService.kt", "    override fun onCreate() {")
        assertTrue(create, create.indexOf("promoteToForeground(") < create.indexOf("app.startApplicationState()"))
    }

    @Test
    fun noBootBroadcastWaitsOnTheMainThread() {
        val locked = function("MainApplication.kt", "    fun handleLockedBootCompleted(")
        assertTrue(locked, locked.contains("restoreVpnServiceFromSystemEventWhenReady(source) {}"))
        assertFalse(locked, locked.contains("restoreVpnServiceFromSystemEvent(source)"))
        val receive = function("StartReceiver.kt", "    override fun onReceive(")
        assertTrue(receive, receive.contains("app.restoreVpnServiceFromSystemEventWhenReady(intent.action) {"))
        assertFalse(receive, receive.contains("app.restoreVpnServiceFromSystemEvent("))
    }

    /**
     * Nor holds its broadcast for the whole startup: the release is bounded
     * (BroadcastHold, run by BroadcastHoldTest). Play Android vitals, 12-10 to
     * 12-16 (crash cause A20): BOOT_COMPLETED ANRs while the receiver's pending
     * result waited for the startup to end.
     */
    @Test
    fun noBroadcastIsHeldForTheWholeStartup() {
        val restore = function("MainApplication.kt", "    fun restoreVpnServiceFromSystemEventWhenReady(")
        assertTrue(restore, restore.contains("broadcastHold.start("))
        assertTrue(restore, restore.contains("release = release,"))
        assertTrue(restore, restore.contains("workTimeoutMillis = broadcastHoldSettings.systemEventRestoreTimeoutMillis,"))
        assertFalse(restore, restore.contains("whenApplicationStateReady("))
        val forBroadcast = function("MainApplication.kt", "    fun whenApplicationStateReadyForBroadcast(")
        assertTrue(forBroadcast, forBroadcast.contains("broadcastHold.start(work = work, release = release)"))
        val application = source("main/java/com/bringyour/network/MainApplication.kt")
        val wiring = application.substring(application.indexOf("private val broadcastHold by lazy"))
        assertTrue(wiring, wiring.contains("whenReady = { block -> whenApplicationStateReady(null, block) },"))

        // every receiver that holds its broadcast releases it through the hold
        val receivers = listOf("StartReceiver.kt", "NotificationDisconnectReceiver.kt")
        for (receiver in receivers) {
            val receive = function(receiver, "    override fun onReceive(")
            assertTrue(receive, receive.contains("goAsync()"))
            assertFalse(receive, receive.contains("whenApplicationStateReady("))
        }
        val disconnect = function("NotificationDisconnectReceiver.kt", "    override fun onReceive(")
        assertTrue(disconnect, disconnect.contains("app.whenApplicationStateReadyForBroadcast(release = { pending.finish() }) {"))
    }

    @Test
    fun theUnlockRestoreWaitsWithoutTheMainThread() {
        val restore = function("MainApplication.kt", "    private fun completeDirectBootRestore(")
        for (wait in waits) {
            assertFalse(wait, restore.contains(wait))
        }
        val deferred = restore.substring(restore.indexOf("whenApplicationStateReady(null) {"))
        assertTrue(deferred, deferred.contains("restoreVpnServiceFromSystemEvent(source)"))
        assertTrue(deferred, deferred.contains("service?.get()?.onDeviceAvailable()"))
    }

    /**
     * A preference written with commit waits until the disk has the file. The
     * locked boot, the unlock and the startup's end run on the main thread,
     * right after a boot when the disk is busiest, so nothing of theirs is
     * written that way; the files named here each say why theirs is.
     */
    @Test
    fun onlyTheNamedStoresWaitForTheDiskToWriteAPreference() {
        val root = listOf("", "app/", "app/app/").map { File(it + "src") }.first { File(it, "main/java").isDirectory }
        val sourceSets = root.listFiles { file -> file.isDirectory }!!
            .filterNot { it.name.startsWith("test") || it.name.startsWith("androidTest") }
        val synchronousWrite = Regex("""commit\s*=\s*true|\.commit\(\)""")
        val stores = sourceSets.flatMap { it.walkTopDown().toList() }
            .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
            .filter { synchronousWrite.containsMatchIn(it.readText()) }
            .map { it.name }
            .sorted()
        assertEquals(listOf("AndroidBittensorLocalKeyStore.kt", "VpnSystemStopState.kt"), stores)
    }

    /**
     * The first read of a preference file waits for the disk. What the
     * published device asks for on the main thread is read on the startup
     * thread, whose end comes before the rest of the startup
     * (ApplicationStartupTest).
     */
    @Test
    fun theStartupThreadReadsThePreferencesThePublishedDeviceAsksFor() {
        val prepare = function("MainApplication.kt", "    private fun prepareSdkStartup() {")
        assertTrue(prepare, prepare.contains("\n        readStartupPreferences()\n"))
        // gomobile is loaded by then: the system stop is an sdk object
        assertTrue(prepare, prepare.indexOf("Sdk.setLogDirForProcess(") < prepare.indexOf("readStartupPreferences()"))
        val read = function("MainApplication.kt", "    private fun readStartupPreferences() {")
        for (value in listOf("providePauseState.powerMode.value", "vpnSystemStop.stopped", "QuickConnectTileService.isAdded(this)")) {
            assertTrue(value, read.contains(value))
        }
    }

    @Test
    fun theSavedSessionsDeviceIsBuiltOffTheMainThread() {
        val application = source("main/java/com/bringyour/network/MainApplication.kt")
        // the active space, on the main thread: no device is created there,
        // its restore is handed to the device thread
        val update = functionIn(application, "    private fun updateActiveNetworkSpace(")
        assertFalse("the device is created on the main thread", update.contains("initDevice("))
        assertTrue(update, update.contains("restoreSavedSession(networkSpace, restored)"))
        val restore = functionIn(application, "    private fun restoreSavedSession(")
        val build = restore.substring(restore.indexOf("build = {"), restore.indexOf("isCurrent = {"))
        assertTrue(build, build.contains("deviceManager.buildDevice("))
        assertTrue(build, build.contains("savedSessionClientJwt(networkSpace)"))
        val publish = restore.substring(restore.indexOf("publish = publish@{"), restore.indexOf("discard = {"))
        assertTrue(publish, publish.contains("deviceManager.publishDevice(build)"))
        assertTrue(publish, publish.contains("DeviceInitResult.Ready -> deviceInitialized()"))
        // the device thread is a thread of its own, one restore at a time
        assertTrue(application.contains("runOnDeviceThread = { work -> deviceRestoreExecutor.execute(work) },"))
        assertTrue(application.contains("Executors.newSingleThreadExecutor { Thread(it, \"device-restore\") }"))
        // and the startup is ready once the restore has ended
        val initialize = functionIn(application, "    private fun initializeApplicationState(")
        assertTrue(initialize, initialize.contains("applySelectedNetworkSpace(activeNetworkSpace) {\n            deviceRestore.whenIdle(initialized)\n        }"))
        val complete = functionIn(application, "    private fun completeApplicationState() {")
        assertTrue(complete, complete.indexOf("initializeApplicationState {") < complete.indexOf("applicationStartup.markReady()"))
    }

    @Test
    fun workManagerStartsOffTheMainThread() {
        val application = source("main/java/com/bringyour/network/MainApplication.kt")
        // its first getInstance opens its database: on a thread of its own
        // once the state is ready, as it followed the state before, never
        // posted to the main thread
        assertEquals(1, Regex(Regex.escape("WorkManager.getInstance(")).findAll(application).count())
        assertTrue(function("MainApplication.kt", "    private fun startWorkManager() {").contains("WorkManager.getInstance(this)"))
        val complete = functionIn(application, "    private fun completeApplicationState() {")
        val ready = complete.indexOf("applicationStartup.markReady()")
        val start = complete.indexOf("thread(name = \"work-start\") { startWorkManager() }")
        assertTrue(complete, 0 <= ready && ready < start)
        // and from nowhere else
        assertEquals(1, Regex(Regex.escape("{ startWorkManager() }")).findAll(application).count())
        assertEquals(2, Regex(Regex.escape("startWorkManager()")).findAll(application).count())
        val initialize = functionIn(application, "    private fun initializeApplicationState(")
        assertFalse(initialize, initialize.contains("WorkManager"))
    }

    @Test
    fun noMainThreadCallerWaitsForTheStartup() {
        val application = source("main/java/com/bringyour/network/MainApplication.kt")
        // nothing finishes the startup on the caller's main thread any more
        for (wait in listOf("ensureApplicationStateInitialized(", "awaitPrepared(")) {
            assertFalse(wait, application.contains(wait))
        }
        val await = function("MainApplication.kt", "    fun awaitApplicationStateReady(): Boolean {")
        val main = await.substring(await.indexOf("if (Looper.myLooper() == mainLooper) {"))
        assertTrue(main, main.startsWith("if (Looper.myLooper() == mainLooper) {\n            return applicationStartup.isReady\n"))
        // the screens a process can start at, and the device's own entries,
        // continue once the state is ready
        for (flavor in listOf("google", "ungoogle", "solana_dapp")) {
            val activity = source("$flavor/java/com/bringyour/network/MainActivity.kt")
            val create = functionIn(activity, "    override fun onCreate(savedInstanceState: Bundle?) {")
            for (wait in waits) {
                assertFalse("$flavor $wait", create.contains(wait))
            }
            assertTrue(create, create.contains("app.whenApplicationStateReady(this) {\n            createWithApplicationState(app)\n        }"))
            assertFalse(create, create.contains("setContent {"))
        }
        val shortcut = function("QuickConnectActivity.kt", "    override fun onCreate(savedInstanceState: Bundle?) {")
        assertTrue(shortcut, shortcut.contains("app.whenApplicationStateReady(null) {"))
        val tap = function("QuickConnectTileService.kt", "    override fun onClick() {")
        assertTrue(tap, tap.contains("app.whenApplicationStateReady(null) {\n            toggle()\n        }"))
        val disconnect = function("NotificationDisconnectReceiver.kt", "    override fun onReceive(")
        assertTrue(disconnect, disconnect.contains("val pending = goAsync()"))
        assertTrue(disconnect, disconnect.contains("app.whenApplicationStateReadyForBroadcast(release = { pending.finish() }) {"))
        for (wait in waits) {
            for ((name, body) in listOf("shortcut" to shortcut, "tile" to tap, "notification" to disconnect)) {
                assertFalse("$name $wait", body.contains(wait))
            }
        }
        // a widget's session waits for the state before it composes its entry
        for (widget in listOf("DashboardWidget", "ContractsWidget", "ProviderGlobeWidget", "OverviewWidget")) {
            val provide = function("widgets/$widget.kt", "    override suspend fun provideGlance(")
            assertTrue(provide, provide.indexOf("WidgetEntry.awaitApplicationState(context)") in 0 until provide.indexOf("provideContent {"))
        }
    }
}
