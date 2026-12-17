package com.bringyour.network.acceptance

import android.content.Intent
import android.graphics.Bitmap
import android.net.VpnService
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.UiDevice
import com.bringyour.network.BuildConfig
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginStartupState
import com.bringyour.network.MainActivity
import com.bringyour.network.MainApplication
import com.bringyour.network.NETWORK_COUNTRY_THREAD_NAME
import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.network.ui.POST_LOGIN_INTRO_CLOSE_TAG
import com.bringyour.network.ui.POST_LOGIN_MAIN_READY_TAG
import com.bringyour.network.ui.POST_LOGIN_OVERLAY_CLOSE_TAG
import com.bringyour.network.ui.POST_LOGIN_WELCOME_ENTER_TAG
import com.bringyour.network.ui.PostLoginUiAction
import com.bringyour.network.ui.nextPostLoginUiAction
import com.bringyour.network.ui.performTransientUiActionIfPresent
import com.bringyour.sdk.Sdk
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The owner's Monday phone checks, and the phone steps of the VPN start
 * threading change (android 09f974baf), as acceptance cases on the devices
 * android/test-main.sh drives. One case per instrumentation:
 * `-e deviceCheck <case>` (DeviceCheckCase) with the runner's lan peer, its
 * nonce and how adb reaches the device. Each case signs in with the
 * data-plane account through the real UI, records every client it is
 * allocated in the active-client ledger the runner releases, and leaves its
 * verdict in files/acceptance/device-checks/<case>.result:
 * - launch, the first, is not one of these: the runner judges it from outside
 *   the app's process (test-main-lib.sh android_acceptance_device_check_launch),
 *   because a crash as the app starts would end this instrumentation with it.
 *   The cell's fresh install, started from its launcher entry, shows its first
 *   screen within 60 s and its process lives on, with no FATAL EXCEPTION,
 *   Fatal signal or Go panic of the app in logcat.
 * - sign-in-device: a password sign-in through the UI, whose device is built
 *   off the main thread and published before the sign-in is ready: ready with
 *   its device published, the connect screen follows, and no
 *   app-not-responding record. Every case's sign-in checks the first two.
 * - rapid-reconnect: Connect, Connected, then Disconnect and Connect at once,
 *   three times within 20 s; it ends Connected with one VPN (one VPN network,
 *   one tun interface) and pages load through the tunnel; after a Disconnect
 *   no tun interface or VPN is left and traffic leaves directly.
 * - stats-open: connected with pages loading, the app's screen closed and
 *   opened again three times while the process stays with its VPN, so each
 *   time the connect screen's view model is new and asks its first reading
 *   as it is created: the connect screen comes back with its stats tiles
 *   each time, the request held, and the app has no app-not-responding
 *   record.
 * - airplane-mode: connected, airplane mode on for 10 s from the shell
 *   (cmd connectivity airplane-mode), then off: the request is never dropped,
 *   Connected again within 30 s, pages load through the tunnel, and the app
 *   has no app-not-responding record.
 * - network-country: disconnected, airplane mode on and off, so the default
 *   network is lost and back: every network country report the app makes
 *   meanwhile comes from the network country's thread, never the main thread,
 *   a cellular network that is back has its country reported, and the app has
 *   no app-not-responding record.
 * - local-routes: connected, the harness's lan peer answers with this run's
 *   nonce (outside the tunnel; the tunnel's routes leave it alone) while a
 *   public site goes through the tunnel.
 * - shared-address-space: connected, the tunnel's routes leave 100.64.0.0/10
 *   alone, and a destination there answers when the harness has one.
 * - vpn-consent: the app's consent withdrawn as on a fresh install
 *   (ACTIVATE_VPN to default), sign in, Connect: Android's connection request
 *   appears and OK connects with pages loading; withdrawn again, Cancel leaves
 *   the app disconnected with Connect available, no request again, no VPN, and
 *   traffic leaving directly.
 * - quick-connect-consent: the same fresh consent, from the launcher
 *   shortcuts (QuickConnectActivity, whose request goes through QuickConnect
 *   as the Quick Settings tile's and the widgets' do): the shortcut's Connect
 *   opens the app with Android's connection request and OK connects with
 *   pages loading; consented, the shortcut's Disconnect and Connect act with
 *   no request; no app-not-responding record.
 * - always-on, always-on-lockdown (Block connections without VPN): Always-on
 *   on in Settings and the app connects; signed out, the guard holds (the lan
 *   peer answers, a public site does not; with lockdown Android blocks the
 *   guard's lan exclusions by design, so that step is a capability skip);
 *   signed in, it connects; Always-on off, the connection stays as it was and
 *   Disconnect works.
 * A step this device cannot do (API level, OEM Settings, no lan peer for it)
 * is a skip with its reason (DeviceCheckFindings). Whatever a case changed on
 * the device (airplane mode, Always-on, the consent) is restored on every
 * path, and a restore that fails fails the case. Every wait is bounded by
 * DeviceCheckSettings and polls, so the checks hold whether the app asks
 * VpnService.prepare and establishes on the main thread or on its start queue.
 */
@RunWith(AndroidJUnit4::class)
class DeviceChecksAcceptanceTest {
    @get:Rule(order = 0)
    val logFlush = AcceptanceLogFlushRule(Sdk::flushGlog)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val uiDevice = UiDevice.getInstance(instrumentation)
    private val settings = defaultDeviceCheckSettings()
    private val system = DeviceCheckSystem(instrumentation, settings)
    private val acceptanceDir = File(context.filesDir, "acceptance")
    private val credentialsFile = File(acceptanceDir, "credentials")
    private val resultsDir = File(acceptanceDir, "device-checks")
    private val screenshotsDir = File(resultsDir, "screenshots")
    private val activeClientLedger = ActiveClientLedger(File(acceptanceDir, "active-client-ids"))
    private val application get() = context.applicationContext as MainApplication
    private val appLabel get() = context.applicationInfo.loadLabel(context.packageManager).toString()

    // what this run changed on the device; restoreDevice undoes each on every path
    private var airplaneModeChanged = false
    private var consentAppOpOriginal: String? = null
    private var alwaysOnChanged = false

    private data class DeviceCheckInputs(
        val lanPeer: PeerEndpoint?,
        val lanPeerReason: String?,
        val lanPeerNonce: String,
        val sharedAddressPeer: PeerEndpoint?,
        val sharedAddressReason: String?,
        val adbTransport: AdbTransport?,
    )

    private data class VpnSnapshot(val vpnNetworks: Int, val tunInterfaces: List<String>?) {
        fun describe(): String =
            "$vpnNetworks VPN network(s), tun interfaces " +
                (tunInterfaces?.joinToString(",")?.ifEmpty { "none" } ?: "not listable")
    }

    private fun log(message: String) {
        Log.i(TAG, message)
        println("$TAG: $message")
    }

    private fun seconds(millis: Long): String = String.format(java.util.Locale.ROOT, "%.1f s", millis / 1000.0)

    @Test(timeout = 3_600_000)
    fun deviceCheck() {
        val arguments = InstrumentationRegistry.getArguments()
        val expectedBuildId = arguments.getString("acceptanceBuildId").orEmpty()
        assertTrue("acceptanceBuildId argument is required", expectedBuildId.isNotBlank())
        assertEquals(
            "installed app is not the APK built for this acceptance run",
            expectedBuildId,
            BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID,
        )
        assertEquals("main", BuildConfig.BRINGYOUR_BUNDLE_ENV_NAME)
        assertEquals("bringyour.com", BuildConfig.BRINGYOUR_BUNDLE_HOST_NAME)
        val case = DeviceCheckCase.fromWireValue(arguments.getString("deviceCheck"))
            ?: throw AssertionError("deviceCheck must name one device check")
        val repetitions = arguments.getString("repeat")?.toIntOrNull() ?: 1
        assertTrue("repeat must be positive", repetitions > 0)
        val inputs = DeviceCheckInputs(
            lanPeer = parsePeerEndpoint(arguments.getString("lanPeer")),
            lanPeerReason = arguments.getString("lanPeerReason"),
            lanPeerNonce = arguments.getString("lanPeerNonce").orEmpty(),
            sharedAddressPeer = parsePeerEndpoint(arguments.getString("sharedAddressPeer")),
            sharedAddressReason = arguments.getString("sharedAddressReason"),
            adbTransport = AdbTransport.fromWireValue(arguments.getString("adbTransport")),
        )
        resultsDir.mkdirs()
        val recordFile = File(resultsDir, "${case.wireValue}.result")
        recordFile.delete()

        val ledgerFailure = AtomicReference<Throwable?>()
        val removeAllocationListener = application.addLoginClientAllocationListener { allocation ->
            runCatching { activeClientLedger.retain(allocation.clientId) }
                .onFailure { ledgerFailure.compareAndSet(null, it) }
        }
        val records = mutableListOf<DeviceCheckRecord>()
        val cleanupFailures = mutableListOf<String>()
        try {
            for (iteration in 1..repetitions) {
                log("BEGIN ${case.wireValue} repetition $iteration/$repetitions; flavor=${BuildConfig.FLAVOR}")
                val findings = DeviceCheckFindings()
                try {
                    runCase(case, inputs, findings)
                } catch (error: Throwable) {
                    log("${case.wireValue} stopped: ${error.message}")
                    findings.fail(describe(error))
                    runCatching { capture("${case.wireValue}-$iteration-failure") }
                }
                val record = findings.record(case)
                log("${case.wireValue} repetition $iteration: ${record.status} ${record.detail}")
                records.add(record)
                if (record.status != DeviceCheckStatus.PASS) break
            }
        } finally {
            runCatching { restoreDevice() }
                .onSuccess { cleanupFailures.addAll(it) }
                .onFailure { cleanupFailures.add("the restore stopped: ${describe(it)}") }
            removeAllocationListener()
        }
        ledgerFailure.get()?.let {
            cleanupFailures.add("the client ledger could not record a sign-in: ${it.message}")
        }
        var record = combineDeviceCheckRepetitions(case, records, repetitions)
        if (cleanupFailures.isNotEmpty()) {
            record = DeviceCheckRecord(
                case = case,
                status = DeviceCheckStatus.FAIL,
                detail = "restore failed: ${cleanupFailures.joinToString("; ")} | " +
                    "${record.status.name.lowercase()}: ${record.detail}",
            )
        }
        writeRecord(recordFile, record)
        when (record.status) {
            DeviceCheckStatus.FAIL -> throw AssertionError("${case.wireValue}: ${record.detail}")
            DeviceCheckStatus.SKIP -> assumeTrue("${case.wireValue}: ${record.detail}", false)
            DeviceCheckStatus.PASS -> log("PASS ${case.wireValue}: ${record.detail}")
        }
    }

    private fun runCase(case: DeviceCheckCase, inputs: DeviceCheckInputs, findings: DeviceCheckFindings) {
        when (case) {
            // the runner's own, from outside this process (see the class comment)
            DeviceCheckCase.LAUNCH -> findings.fail(
                "launch is judged by the runner from outside the app's process, never by an instrumentation",
            )
            DeviceCheckCase.SIGN_IN_DEVICE -> signInDevice(findings)
            DeviceCheckCase.RAPID_RECONNECT -> rapidReconnect(findings)
            DeviceCheckCase.STATS_OPEN -> statsOpen(findings)
            DeviceCheckCase.AIRPLANE_MODE -> airplaneMode(inputs, findings)
            DeviceCheckCase.NETWORK_COUNTRY -> networkCountry(inputs, findings)
            DeviceCheckCase.LOCAL_ROUTES -> localRoutes(inputs, findings)
            DeviceCheckCase.SHARED_ADDRESS_SPACE -> sharedAddressSpace(inputs, findings)
            DeviceCheckCase.VPN_CONSENT -> vpnConsent(findings)
            DeviceCheckCase.QUICK_CONNECT_CONSENT -> quickConnectConsent(findings)
            DeviceCheckCase.ALWAYS_ON -> alwaysOn(inputs, findings, lockdown = false)
            DeviceCheckCase.ALWAYS_ON_LOCKDOWN -> alwaysOn(inputs, findings, lockdown = true)
        }
    }

    // ---- the cases ----

    /**
     * A password sign-in through the UI (signIn): its device is built on the
     * device thread and published on the main thread before the sign-in is
     * ready (MainApplication.initDevice), so the sign-in is ready with its
     * device, the connect screen follows, and the main thread never stalled:
     * no app-not-responding record.
     */
    private fun signInDevice(findings: DeviceCheckFindings) {
        val startedWallMillis = System.currentTimeMillis()
        signIn()
        findings.pass("the sign-in was ready with its device published, and the connect screen followed")
        val anr = system.anrEvidence(appLabel, startedWallMillis)
        if (anr == null) findings.pass("no app-not-responding") else findings.fail(anr)
    }

    /**
     * The stats' opening reading off the main thread (ThroughputViewModel's
     * openLiveUpdates; factury crash/android A12): connected with pages
     * loading, the app's screen is closed and opened again
     * (DeviceCheckSettings.statsReopens times) while the process stays with
     * its VPN, as when a person swipes the app away and opens it, so each
     * time the connect screen's view model is new and asks its first reading
     * as it is created, on the default dispatcher, and its charts take it in
     * place. Each time the connect screen comes back with its stats tiles,
     * the request holds, and the app has no app-not-responding record.
     */
    private fun statsOpen(findings: DeviceCheckFindings) {
        val startedWallMillis = System.currentTimeMillis()
        signIn()
        ensureDisconnected()
        val direct = directEgress()
        tapConnect(settings.uiTimeoutMillis)
        check(waitConnected(settings.connectTimeoutMillis)) {
            "Connect did not reach Connected within ${seconds(settings.connectTimeoutMillis)}"
        }
        checkTunnelEgress(direct, findings, "connected and pages load through the tunnel before the reopens")
        val remoteTitle = context.getString(R.string.remote)
        var reopened = 0
        while (reopened < settings.statsReopens) {
            closeMainActivity()
            instrumentation.runOnMainSync {
                context.startActivity(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            waitFor("the connect screen after the reopen", settings.uiTimeoutMillis) {
                tagExists(CONNECT_TAG) || tagExists(DISCONNECT_TAG)
            }
            if (!textExists(remoteTitle)) {
                findings.fail("the connect screen came back without its stats tiles after reopen ${reopened + 1}")
                break
            }
            reopened += 1
        }
        if (reopened == settings.statsReopens) {
            findings.pass("the connect screen came back with its stats tiles after each of $reopened reopens")
        }
        if (connectRequested()) {
            findings.pass("the connection request held through the reopens")
        } else {
            findings.fail("the app dropped its requested connection while its screen was reopened")
        }
        val anr = system.anrEvidence(appLabel, startedWallMillis)
        if (anr == null) findings.pass("no app-not-responding") else findings.fail(anr)
        tapDisconnect(settings.uiTimeoutMillis)
        waitDisconnected(settings.uiTimeoutMillis)
    }

    /**
     * Closes the app's main screen as a swipe from the recent apps does: the
     * activity finishes, its view models with it, and the process stays with
     * the VPN service.
     */
    private fun closeMainActivity() {
        val registry = ActivityLifecycleMonitorRegistry.getInstance()
        instrumentation.runOnMainSync {
            Stage.entries.filter { it != Stage.DESTROYED }
                .flatMap { registry.getActivitiesInStage(it) }
                .filterIsInstance<MainActivity>()
                .forEach { it.finish() }
        }
        waitFor("the main screen to close", settings.uiTimeoutMillis) {
            var open = false
            instrumentation.runOnMainSync {
                open = Stage.entries.filter { it != Stage.DESTROYED }
                    .any { stage -> registry.getActivitiesInStage(stage).any { it is MainActivity } }
            }
            !open
        }
    }

    /** 3x Disconnect, Connect at once within 20 s; ends Connected, one VPN, pages load; nothing left after. */
    private fun rapidReconnect(findings: DeviceCheckFindings) {
        signIn()
        ensureDisconnected()
        val baseline = vpnSnapshot()
        val direct = directEgress()
        tapConnect(settings.uiTimeoutMillis)
        check(waitConnected(settings.connectTimeoutMillis)) {
            "the first Connect did not reach Connected within ${seconds(settings.connectTimeoutMillis)}"
        }
        val togglesStarted = SystemClock.elapsedRealtime()
        repeat(settings.rapidToggles) {
            tapDisconnect(settings.toggleTimeoutMillis)
            tapConnect(settings.toggleTimeoutMillis)
        }
        val toggleMillis = SystemClock.elapsedRealtime() - togglesStarted
        if (toggleMillis <= settings.rapidToggleBudgetMillis) {
            findings.pass("${settings.rapidToggles} Disconnect/Connect toggles in ${seconds(toggleMillis)}")
        } else {
            findings.fail(
                "the ${settings.rapidToggles} Disconnect/Connect toggles took ${seconds(toggleMillis)}, " +
                    "over ${seconds(settings.rapidToggleBudgetMillis)}: the app answered taps slowly",
            )
        }
        if (!waitConnected(settings.connectTimeoutMillis)) {
            findings.fail("after the toggles the app did not reach Connected within ${seconds(settings.connectTimeoutMillis)}")
            return
        }
        if (connectRequested()) findings.pass("ends Connected") else findings.fail("ends without a requested connection")
        checkOneVpn(findings)
        checkTunnelEgress(direct, findings, "pages load through the tunnel")

        tapDisconnect(settings.uiTimeoutMillis)
        if (!waitDisconnected(settings.uiTimeoutMillis)) findings.fail("Disconnect did not end the connection")
        checkVpnBack(baseline, findings, "after the final Disconnect")
        checkDirectEgress(direct, findings, "traffic leaves directly after the final Disconnect")
    }

    /** Connected, airplane mode on for 10 s, off: Connected again within 30 s, pages load, no ANR. */
    private fun airplaneMode(inputs: DeviceCheckInputs, findings: DeviceCheckFindings) {
        airplaneModeSkipReason(Build.VERSION.SDK_INT, inputs.adbTransport)?.let {
            findings.skip(it)
            return
        }
        val original = system.airplaneModeOn() ?: throw AssertionError("the shell could not read airplane mode")
        if (original) {
            findings.skip("${DEVICE_CHECK_CAPABILITY_PREFIX}the device was already in airplane mode")
            return
        }
        signIn()
        ensureDisconnected()
        val direct = directEgress()
        tapConnect(settings.uiTimeoutMillis)
        check(waitConnected(settings.connectTimeoutMillis)) {
            "Connect did not reach Connected within ${seconds(settings.connectTimeoutMillis)}"
        }
        checkTunnelEgress(direct, findings, "connected through the tunnel before airplane mode")

        val startedWallMillis = System.currentTimeMillis()
        airplaneModeChanged = true
        system.setAirplaneMode(true)
        if (!system.waitUntil(settings.settingsTimeoutMillis) { system.airplaneModeOn() == true }) {
            // an OEM that refuses the shell's airplane mode: nothing changed, nothing to judge
            findings.skip("${DEVICE_CHECK_CAPABILITY_PREFIX}the shell's cmd connectivity airplane-mode did not turn airplane mode on")
            tapDisconnect(settings.uiTimeoutMillis)
            waitDisconnected(settings.uiTimeoutMillis)
            return
        }
        val enabledAt = SystemClock.elapsedRealtime()
        var networkLost = false
        var requestHeld = true
        while (SystemClock.elapsedRealtime() - enabledAt < settings.airplaneHoldMillis) {
            if (system.underlyingInternetNetworkCount() == 0) networkLost = true
            if (!connectRequested()) requestHeld = false
            SystemClock.sleep(settings.pollMillis)
        }
        system.setAirplaneMode(false)
        check(system.waitUntil(settings.settingsTimeoutMillis) { system.airplaneModeOn() == false }) {
            "airplane mode did not turn off from the shell"
        }
        airplaneModeChanged = false
        val disabledAt = SystemClock.elapsedRealtime()
        if (requestHeld) {
            findings.pass("the connection request held through ${seconds(settings.airplaneHoldMillis)} of airplane mode")
        } else {
            findings.fail("the app dropped its requested connection in airplane mode")
        }
        if (!waitConnected(settings.airplaneReconnectTimeoutMillis)) {
            findings.fail("not Connected again within ${seconds(settings.airplaneReconnectTimeoutMillis)} of airplane mode off")
        } else {
            val reconnectedMillis = SystemClock.elapsedRealtime() - disabledAt
            // Connected can be the status from before airplane mode: pages loading is the proof
            val egress = tunnelEgressWithin(direct, disabledAt + settings.airplaneReconnectTimeoutMillis)
            if (egress) {
                findings.pass("Connected again in ${seconds(reconnectedMillis)} and pages load through the tunnel")
            } else {
                findings.fail(
                    "Connected ${seconds(reconnectedMillis)} after airplane mode off, but pages did not load " +
                        "through the tunnel within ${seconds(settings.airplaneReconnectTimeoutMillis)}",
                )
            }
        }
        val anr = system.anrEvidence(appLabel, startedWallMillis)
        if (anr == null) findings.pass("no app-not-responding") else findings.fail(anr)
        if (networkLost) {
            findings.pass("the network went away in airplane mode")
        } else {
            findings.skip(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}the device kept a network in airplane mode " +
                    "(Wi-Fi stays on in airplane mode here), so no reconnect after a network loss was exercised",
            )
        }
        tapDisconnect(settings.uiTimeoutMillis)
        waitDisconnected(settings.uiTimeoutMillis)
    }

    /**
     * The network country followed off the main thread (MainApplication's
     * networkCountry; factury crash/android A18): signed in and disconnected,
     * airplane mode on and off, so the default network is lost and comes back
     * and the default network callback delivers. Every network country report
     * the app made meanwhile (its `network country = "<code>"` log line) came
     * from the network country's thread, never the main thread; a cellular
     * network that is back has its country reported; and the app has no
     * app-not-responding record. A device whose network comes back on Wi-Fi,
     * whose country is not reported, has nothing new to report: that step is
     * a skip.
     */
    private fun networkCountry(inputs: DeviceCheckInputs, findings: DeviceCheckFindings) {
        airplaneModeSkipReason(Build.VERSION.SDK_INT, inputs.adbTransport)?.let {
            findings.skip(it)
            return
        }
        val original = system.airplaneModeOn() ?: throw AssertionError("the shell could not read airplane mode")
        if (original) {
            findings.skip("${DEVICE_CHECK_CAPABILITY_PREFIX}the device was already in airplane mode")
            return
        }
        signIn()
        ensureDisconnected()

        val startedWallMillis = System.currentTimeMillis()
        airplaneModeChanged = true
        system.setAirplaneMode(true)
        if (!system.waitUntil(settings.settingsTimeoutMillis) { system.airplaneModeOn() == true }) {
            findings.skip("${DEVICE_CHECK_CAPABILITY_PREFIX}the shell's cmd connectivity airplane-mode did not turn airplane mode on")
            return
        }
        val networkLost = system.waitUntil(settings.airplaneHoldMillis) { system.underlyingInternetNetworkCount() == 0 }
        system.setAirplaneMode(false)
        check(system.waitUntil(settings.settingsTimeoutMillis) { system.airplaneModeOn() == false }) {
            "airplane mode did not turn off from the shell"
        }
        airplaneModeChanged = false
        if (!system.waitUntil(settings.airplaneReconnectTimeoutMillis) { 0 < system.underlyingInternetNetworkCount() }) {
            findings.fail("no network came back within ${seconds(settings.airplaneReconnectTimeoutMillis)} of airplane mode off")
        }
        if (!networkLost) {
            findings.skip(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}the device kept a network in airplane mode " +
                    "(Wi-Fi stays on in airplane mode here), so no network loss was delivered",
            )
        }

        // a cellular network that is back: its country, once telephony has
        // registered it, reported by the callback's deliveries
        val expectedCountryCode = system.cellularNetworkCountryCode()
        if (expectedCountryCode == null) {
            findings.skip(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}the default network came back on a network that is not " +
                    "cellular (or not registered), whose country the app does not report",
            )
        } else if (
            system.waitUntil(settings.uiTimeoutMillis) {
                system.networkCountryReports(startedWallMillis).any { it.countryCode == expectedCountryCode }
            }
        ) {
            findings.pass("the cellular network that came back had its country reported (\"$expectedCountryCode\")")
        } else {
            findings.fail(
                "the cellular network's country \"$expectedCountryCode\" was not reported within " +
                    seconds(settings.uiTimeoutMillis),
            )
        }

        // every report since, by the thread that made it
        val reports = system.networkCountryReports(startedWallMillis)
        val onMain = reports.filter { it.threadId == Process.myPid() }
        val elsewhere = reports.filter {
            it.threadId != Process.myPid() && system.threadName(it.threadId) != NETWORK_COUNTRY_THREAD_NAME
        }
        when {
            onMain.isNotEmpty() -> findings.fail(
                "${onMain.size} network country reports were made on the main thread " +
                    "(${onMain.joinToString { "\"${it.countryCode}\"" }})",
            )
            elsewhere.isNotEmpty() -> findings.fail(
                "network country reports were made off the network country's thread: " +
                    elsewhere.joinToString { "\"${it.countryCode}\" on ${system.threadName(it.threadId) ?: "an ended thread"}" },
            )
            reports.isEmpty() -> findings.skip(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}the network country did not change while the network " +
                    "went and came back, so the app made no report to place",
            )
            else -> findings.pass("${reports.size} network country reports, each on the network country's thread")
        }
        val anr = system.anrEvidence(appLabel, startedWallMillis)
        if (anr == null) findings.pass("no app-not-responding") else findings.fail(anr)
    }

    /** Connected: the lan peer answers outside the tunnel, a public site goes through it. */
    private fun localRoutes(inputs: DeviceCheckInputs, findings: DeviceCheckFindings) {
        signIn()
        ensureDisconnected()
        val direct = directEgress()
        val lanPeer = usableLanPeer(inputs, findings)
        tapConnect(settings.uiTimeoutMillis)
        check(waitConnected(settings.connectTimeoutMillis)) {
            "Connect did not reach Connected within ${seconds(settings.connectTimeoutMillis)}"
        }
        checkTunnelEgress(direct, findings, "a public site goes through the tunnel")
        if (lanPeer != null) {
            checkPeerAnswers(lanPeer, inputs.lanPeerNonce, findings, "while connected, the lan peer ${lanPeer.address}")
            checkRoutesLeave(InetAddress.getByName(lanPeer.address), findings, "the lan peer ${lanPeer.address}")
        }
        tapDisconnect(settings.uiTimeoutMillis)
        waitDisconnected(settings.uiTimeoutMillis)
    }

    /** Connected: 100.64.0.0/10 stays off the tunnel, by its routes and, when the harness has one, by a destination. */
    private fun sharedAddressSpace(inputs: DeviceCheckInputs, findings: DeviceCheckFindings) {
        signIn()
        ensureDisconnected()
        val peer = inputs.sharedAddressPeer
        val usablePeer = if (peer == null || inputs.lanPeerNonce.isBlank()) {
            findings.skip(sharedAddressUnavailableReason(inputs.sharedAddressReason))
            null
        } else {
            baselinePeer(peer, inputs.lanPeerNonce, findings, "the 100.64.0.0/10 destination ${peer.address}")
        }
        tapConnect(settings.uiTimeoutMillis)
        check(waitConnected(settings.connectTimeoutMillis)) {
            "Connect did not reach Connected within ${seconds(settings.connectTimeoutMillis)}"
        }
        for (sample in SHARED_ADDRESS_SPACE_SAMPLES) {
            checkRoutesLeave(sample, findings, "${sample.hostAddress} (100.64.0.0/10)")
        }
        if (usablePeer != null) {
            checkPeerAnswers(
                usablePeer, inputs.lanPeerNonce, findings,
                "while connected, the 100.64.0.0/10 destination ${usablePeer.address}",
            )
        }
        tapDisconnect(settings.uiTimeoutMillis)
        waitDisconnected(settings.uiTimeoutMillis)
    }

    /** A fresh install's consent: the request appears and OK connects; Cancel leaves a clear disconnected state. */
    private fun vpnConsent(findings: DeviceCheckFindings) {
        // no VPN of the app up while the consent is withdrawn
        instrumentation.runOnMainSync { application.logout() }
        system.waitUntil(settings.vpnSettleTimeoutMillis) { system.appVpnNetworks().isEmpty() }
        if (consentAppOpOriginal == null) consentAppOpOriginal = system.activateVpnAppOpMode()
        if (!withdrawConsent()) {
            findings.skip(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}setting ACTIVATE_VPN to default did not withdraw " +
                    "the app's VPN consent on this device",
            )
            return
        }
        signIn()
        ensureDisconnected(acceptPrompt = false)
        val baseline = vpnSnapshot()
        val direct = directEgress()

        tapConnect(settings.uiTimeoutMillis)
        if (!awaitVerifiedPrompt(findings, "after Connect on a fresh consent")) return
        findings.pass("Android's connection request appeared")
        runCatching { capture("vpn-consent-request") }
        uiDevice.clickVerifiedVpnConsentIfPresent()
        if (!waitConnected(settings.connectTimeoutMillis, acceptPrompt = false)) {
            findings.fail("OK on the connection request did not reach Connected within ${seconds(settings.connectTimeoutMillis)}")
            return
        }
        checkTunnelEgress(direct, findings, "OK connected and pages load through the tunnel")

        tapDisconnect(settings.uiTimeoutMillis)
        check(waitDisconnected(settings.uiTimeoutMillis)) { "Disconnect did not end the connection before the Cancel check" }
        system.waitUntil(settings.vpnSettleTimeoutMillis) { system.appVpnNetworks().isEmpty() }
        if (!withdrawConsent()) {
            findings.skip(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}withdrawing the consent a second time did not take on this device",
            )
            return
        }
        tapConnect(settings.uiTimeoutMillis)
        if (!awaitVerifiedPrompt(findings, "after Connect for the Cancel check")) return
        val decline = uiDevice.declineVerifiedVpnConsent()
        if (decline != VpnConsentStackAction.DECLINE_VPN) {
            findings.skip("${DEVICE_CHECK_CAPABILITY_PREFIX}the request's Cancel is not one the harness verifies ($decline)")
            return
        }
        // the hold window: no request again, and the app settles disconnected
        var askedAgain = false
        val holdEnd = SystemClock.elapsedRealtime() + settings.holdWindowMillis
        while (SystemClock.elapsedRealtime() < holdEnd) {
            if (uiDevice.vpnConsentPrompt() != VpnConsentPrompt.ABSENT) askedAgain = true
            SystemClock.sleep(settings.pollMillis)
        }
        returnToConnectScreen()
        val stillRequested = connectRequested()
        val disconnectedShown = statusDisconnected() && tagExists(CONNECT_TAG)
        val vpnLeft = vpnSnapshot().vpnNetworks != baseline.vpnNetworks
        if (askedAgain) findings.fail("the connection request appeared again after Cancel")
        if (stillRequested) findings.fail("after Cancel the app still requests a connection, with no VPN (status: ${statusText()})")
        if (!disconnectedShown) findings.fail("after Cancel the connect screen does not show Disconnected with Connect (status: ${statusText()})")
        if (vpnLeft) findings.fail("after Cancel a VPN is up: ${vpnSnapshot().describe()}")
        if (!askedAgain && !stillRequested && disconnectedShown && !vpnLeft) {
            findings.pass("Cancel left the app disconnected with Connect available")
        }
        checkDirectEgress(direct, findings, "traffic leaves directly after Cancel")
        // leave nothing of the declined start
        if (uiDevice.vpnConsentPrompt() == VpnConsentPrompt.VERIFIED) uiDevice.declineVerifiedVpnConsent()
        if (connectRequested()) runCatching { tapDisconnect(settings.toggleTimeoutMillis) }
    }

    /**
     * The launcher shortcuts' requests, which QuickConnect answers as it does
     * the tile's and the widgets' button's: on a fresh consent the shortcut's
     * Connect opens the app with Android's connection request (its result
     * NEEDS_CONSENT, asked of Android on the VPN start queue), and OK
     * connects; consented, its Disconnect and Connect act with no request
     * (APPLIED); no app-not-responding record.
     */
    private fun quickConnectConsent(findings: DeviceCheckFindings) {
        val startedWallMillis = System.currentTimeMillis()
        // no VPN of the app up while the consent is withdrawn
        instrumentation.runOnMainSync { application.logout() }
        system.waitUntil(settings.vpnSettleTimeoutMillis) { system.appVpnNetworks().isEmpty() }
        if (consentAppOpOriginal == null) consentAppOpOriginal = system.activateVpnAppOpMode()
        if (!withdrawConsent()) {
            findings.skip(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}setting ACTIVATE_VPN to default did not withdraw " +
                    "the app's VPN consent on this device",
            )
            return
        }
        signIn()
        ensureDisconnected(acceptPrompt = false)
        val baseline = vpnSnapshot()
        val direct = directEgress()

        startShortcut(QuickConnectActivity.ACTION_CONNECT)
        if (!awaitVerifiedPrompt(findings, "after the shortcut's Connect on a fresh consent")) return
        findings.pass("the shortcut's Connect opened Android's connection request")
        runCatching { capture("quick-connect-consent-request") }
        uiDevice.clickVerifiedVpnConsentIfPresent()
        if (!waitConnected(settings.connectTimeoutMillis, acceptPrompt = false)) {
            findings.fail(
                "OK on the shortcut's connection request did not reach Connected within " +
                    seconds(settings.connectTimeoutMillis),
            )
            return
        }
        checkTunnelEgress(direct, findings, "OK connected and pages load through the tunnel")

        // consented: the shortcuts act with no request
        startShortcut(QuickConnectActivity.ACTION_DISCONNECT)
        if (holdsDisconnected()) {
            findings.pass("the shortcut's Disconnect disconnected")
        } else {
            findings.fail("the shortcut's Disconnect did not leave the app disconnected (status: ${statusText()})")
        }
        checkVpnBack(baseline, findings, "after the shortcut's Disconnect")
        startShortcut(QuickConnectActivity.ACTION_CONNECT)
        var askedAgain = false
        val connected = system.waitUntil(settings.connectTimeoutMillis) {
            if (uiDevice.vpnConsentPrompt() != VpnConsentPrompt.ABSENT) askedAgain = true
            returnToConnectScreenQuietly()
            statusConnected() && connectRequested()
        }
        if (askedAgain) findings.fail("the shortcut's Connect showed a connection request though the app has the consent")
        if (connected) {
            checkTunnelEgress(direct, findings, "the shortcut's Connect connected and pages load through the tunnel")
        } else {
            findings.fail("the shortcut's Connect did not reach Connected within ${seconds(settings.connectTimeoutMillis)}")
        }
        val anr = system.anrEvidence(appLabel, startedWallMillis)
        if (anr == null) findings.pass("no app-not-responding") else findings.fail(anr)
        tapDisconnect(settings.uiTimeoutMillis)
        waitDisconnected(settings.uiTimeoutMillis)
    }

    /**
     * Always-on on: the app connects; signed out: the guard holds (the lan
     * peer answers, a public site does not); signed in: it connects; off: the
     * connection stays as it was, and Disconnect works. With lockdown, Android
     * blocks traffic outside the VPN's routes, the guard's lan exclusions
     * included, by design: the lan step is a capability skip and the public
     * site staying blocked remains required.
     */
    private fun alwaysOn(inputs: DeviceCheckInputs, findings: DeviceCheckFindings, lockdown: Boolean) {
        alwaysOnSkipReason(Build.VERSION.SDK_INT)?.let {
            findings.skip(it)
            return
        }
        val mode = if (lockdown) "Always-on with Block connections without VPN" else "Always-on"
        val original = system.alwaysOnSetting() ?: throw AssertionError("the shell could not read the Always-on VPN setting")
        if (original.packageName != null && original.packageName != context.packageName) {
            findings.skip("${DEVICE_CHECK_CAPABILITY_PREFIX}another app (${original.packageName}) is this device's Always-on VPN")
            return
        }
        signIn()
        ensureDisconnected()
        val baseline = vpnSnapshot()
        val direct = directEgress()
        // lockdown blocks every route outside the VPN's, the guard's lan exclusions
        // included (Android's design): its lan step is a capability skip
        val lanPeer = if (lockdown) null else usableLanPeer(inputs, findings)
        val publicAddress = system.publicProbeAddress()
            ?: throw AssertionError("the app could not resolve the public probe host")
        val publicUsable = when (val answer = reach(publicAddress, PUBLIC_PROBE_PORT)) {
            is ReachOutcome.Open -> true
            is ReachOutcome.Failed -> {
                findings.skip(
                    "${DEVICE_CHECK_CAPABILITY_PREFIX}the public probe address does not answer even without " +
                        "the VPN (${answer.error}), so a blocked public site could not be told apart",
                )
                false
            }
        }

        // on: the app connects
        alwaysOnChanged = true
        when (val result = system.applyAlwaysOn(appLabel, on = true, lockdown = lockdown)) {
            AlwaysOnSettingsResult.Applied -> findings.pass("$mode turned on in Settings")
            is AlwaysOnSettingsResult.Unavailable -> {
                findings.skip(result.reason)
                return
            }
            is AlwaysOnSettingsResult.Refused -> {
                findings.fail(result.reason)
                return
            }
        }
        returnToConnectScreen()
        if (waitConnected(settings.connectTimeoutMillis)) {
            checkTunnelEgress(direct, findings, "$mode on: the app connected and pages load through the tunnel")
        } else {
            findings.fail("$mode on: the app did not connect within ${seconds(settings.connectTimeoutMillis)}")
        }

        // signed out: the guard holds
        signOutThroughUi()
        val guardUp = system.waitUntil(settings.guardTimeoutMillis) {
            system.appVpnNetworks().any { tunnelCaptures(it.routes, InetAddress.getByName(publicAddress)) }
        }
        if (guardUp) {
            findings.pass("signed out under $mode, the guard captures public traffic")
        } else {
            findings.fail("signed out under $mode, no VPN of the app captures public traffic (no guard)")
        }
        if (publicUsable) {
            when (reach(publicAddress, PUBLIC_PROBE_PORT)) {
                is ReachOutcome.Open -> findings.fail("signed out under $mode, a public site answered")
                is ReachOutcome.Failed -> findings.pass("signed out, a public site is blocked")
            }
        }
        val signedOutPages = runCatching { EgressProbeRequest.queryPublicIp(instrumentation, settings.egressTimeoutMillis) }
        if (signedOutPages.isSuccess) {
            findings.fail("signed out under $mode, pages loaded")
        } else {
            findings.pass("signed out, pages do not load")
        }
        if (lockdown) {
            findings.skip(ANDROID_LOCKDOWN_LAN_SKIP_REASON)
        } else if (lanPeer != null) {
            checkPeerAnswers(lanPeer, inputs.lanPeerNonce, findings, "signed out under $mode, the lan peer ${lanPeer.address}")
        }

        // signed in: it connects normally
        signIn()
        if (waitConnected(settings.connectTimeoutMillis)) {
            checkTunnelEgress(direct, findings, "signed in under $mode, the app connected and pages load through the tunnel")
        } else {
            findings.fail("signed in under $mode, the app did not connect within ${seconds(settings.connectTimeoutMillis)}")
        }

        // off: the connection stays as it was, and Disconnect works
        val connectedBeforeOff = statusConnected() && connectRequested()
        when (val result = system.applyAlwaysOn(appLabel, on = false, lockdown = false)) {
            AlwaysOnSettingsResult.Applied -> {
                alwaysOnChanged = false
                findings.pass("$mode turned off in Settings")
            }
            is AlwaysOnSettingsResult.Unavailable -> {
                findings.fail("$mode could not be turned off again: ${result.reason}")
                return
            }
            is AlwaysOnSettingsResult.Refused -> {
                findings.fail(result.reason)
                return
            }
        }
        returnToConnectScreen()
        if (connectedBeforeOff) {
            if (statusConnected() && connectRequested()) {
                checkTunnelEgress(direct, findings, "$mode off: the connection stays as the app set it")
            } else {
                findings.fail("turning $mode off changed the connection (status: ${statusText()})")
            }
        }
        tapDisconnect(settings.uiTimeoutMillis)
        if (holdsDisconnected()) {
            findings.pass("with $mode off, Disconnect works and holds")
        } else {
            findings.fail(
                "with $mode off, Disconnect did not hold: the app is connected or connecting again " +
                    "(status: ${statusText()})",
            )
        }
        checkVpnBack(baseline, findings, "after Disconnect with $mode off")
        checkDirectEgress(direct, findings, "traffic leaves directly after Disconnect with $mode off")
    }

    // ---- checks shared by the cases ----

    private fun vpnSnapshot(): VpnSnapshot =
        VpnSnapshot(vpnNetworks = system.appVpnNetworks().size, tunInterfaces = system.tunInterfaces())

    /** One VPN of the app, the status bar's one key: one VPN network and one tun interface. */
    private fun checkOneVpn(findings: DeviceCheckFindings) {
        val one = system.waitUntil(settings.vpnSettleTimeoutMillis) {
            val snapshot = vpnSnapshot()
            snapshot.vpnNetworks == 1 && (snapshot.tunInterfaces == null || snapshot.tunInterfaces.size == 1)
        }
        val snapshot = vpnSnapshot()
        if (one) findings.pass("one VPN (${snapshot.describe()})") else findings.fail("not exactly one VPN: ${snapshot.describe()}")
        if (snapshot.tunInterfaces == null) findings.skip(TUN_LISTING_UNAVAILABLE)
    }

    /** Back to what the device had before the case: no tun interface or VPN left behind. */
    private fun checkVpnBack(baseline: VpnSnapshot, findings: DeviceCheckFindings, moment: String) {
        val back = system.waitUntil(settings.vpnSettleTimeoutMillis) {
            val snapshot = vpnSnapshot()
            snapshot.vpnNetworks == baseline.vpnNetworks &&
                (snapshot.tunInterfaces == null || snapshot.tunInterfaces.size == (baseline.tunInterfaces?.size ?: 0))
        }
        val snapshot = vpnSnapshot()
        if (back) {
            findings.pass("$moment no tun interface or VPN is left (${snapshot.describe()})")
        } else {
            findings.fail("$moment left behind: ${snapshot.describe()}, before the case ${baseline.describe()}")
        }
        if (snapshot.tunInterfaces == null) findings.skip(TUN_LISTING_UNAVAILABLE)
    }

    /** Pages load through the tunnel: the second uid's public address is not the direct one. */
    private fun checkTunnelEgress(direct: String, findings: DeviceCheckFindings, evidence: String) {
        val tunnel = runCatching { egress() }
        when {
            tunnel.isFailure -> findings.fail("$evidence: no page loaded (${tunnel.exceptionOrNull()?.message})")
            tunnel.getOrNull() == direct -> findings.fail("$evidence: traffic left directly, not through the tunnel")
            else -> findings.pass(evidence)
        }
    }

    /** Pages load directly again: the second uid's public address is the direct one. */
    private fun checkDirectEgress(direct: String, findings: DeviceCheckFindings, evidence: String) {
        val address = runCatching { egress() }
        when {
            address.isFailure -> findings.fail("$evidence: no page loaded (${address.exceptionOrNull()?.message})")
            address.getOrNull() != direct -> findings.fail("$evidence: traffic did not leave directly")
            else -> findings.pass(evidence)
        }
    }

    /** Tunnel egress, tried until the deadline: a reconnect may need a moment before pages load. */
    private fun tunnelEgressWithin(direct: String, deadlineElapsedMillis: Long): Boolean {
        while (true) {
            val address = runCatching { egress() }.getOrNull()
            if (address != null && address != direct) return true
            if (deadlineElapsedMillis <= SystemClock.elapsedRealtime()) return false
            SystemClock.sleep(settings.pollMillis)
        }
    }

    private fun checkPeerAnswers(peer: PeerEndpoint, nonce: String, findings: DeviceCheckFindings, label: String) {
        when (val answer = reach(peer.address, peer.port)) {
            is ReachOutcome.Open -> if (lanPeerBannerMatches(answer.banner, nonce)) {
                findings.pass("$label answered outside the tunnel")
            } else {
                findings.fail("$label answered without this run's nonce: another host took the connection")
            }
            is ReachOutcome.Failed -> findings.fail("$label did not answer: ${answer.error}")
        }
    }

    /** The app's one VPN network leaves `address` to the device's own network. */
    private fun checkRoutesLeave(address: InetAddress, findings: DeviceCheckFindings, label: String) {
        val networks = system.appVpnNetworks()
        if (networks.size != 1) {
            findings.fail("expected one VPN network of the app while connected, found ${networks.size}")
            return
        }
        if (tunnelCaptures(networks.single().routes, address)) {
            findings.fail("the tunnel's routes capture $label")
        } else {
            findings.pass("the tunnel's routes leave $label to the device's network")
        }
    }

    /** The harness's lan peer, when this device reaches it without the VPN; otherwise a skip and null. */
    private fun usableLanPeer(inputs: DeviceCheckInputs, findings: DeviceCheckFindings): PeerEndpoint? {
        val lanPeer = inputs.lanPeer
        if (lanPeer == null || inputs.lanPeerNonce.isBlank()) {
            findings.skip(lanPeerUnavailableReason(inputs.lanPeerReason))
            return null
        }
        return baselinePeer(lanPeer, inputs.lanPeerNonce, findings, "the lan peer ${lanPeer.address}")
    }

    private fun baselinePeer(peer: PeerEndpoint, nonce: String, findings: DeviceCheckFindings, label: String): PeerEndpoint? =
        when (val answer = reach(peer.address, peer.port)) {
            is ReachOutcome.Open -> if (lanPeerBannerMatches(answer.banner, nonce)) {
                peer
            } else {
                findings.skip("$DEVICE_CHECK_CAPABILITY_PREFIX$label answers without this run's nonce even without the VPN")
                null
            }
            is ReachOutcome.Failed -> {
                findings.skip("$DEVICE_CHECK_CAPABILITY_PREFIX$label does not answer this device even without the VPN (${answer.error})")
                null
            }
        }

    // ---- consent ----

    /** Withdraws the app's consent as a fresh install has none; true when the system agrees. */
    private fun withdrawConsent(): Boolean {
        system.setActivateVpnAppOp("default")
        return system.waitUntil(settings.settingsTimeoutMillis) { VpnService.prepare(context) != null }
    }

    private fun awaitVerifiedPrompt(findings: DeviceCheckFindings, moment: String): Boolean {
        var prompt = VpnConsentPrompt.ABSENT
        system.waitUntil(settings.consentPromptTimeoutMillis) {
            prompt = uiDevice.vpnConsentPrompt()
            prompt != VpnConsentPrompt.ABSENT
        }
        return when (prompt) {
            VpnConsentPrompt.VERIFIED -> true
            VpnConsentPrompt.FOREIGN -> {
                findings.skip(
                    "${DEVICE_CHECK_CAPABILITY_PREFIX}the connection request here is a dialog of " +
                        "${uiDevice.vpnConsentPromptPackages().joinToString(",")}, which the harness does not click",
                )
                false
            }
            VpnConsentPrompt.ABSENT -> {
                returnToConnectScreen()
                if (statusConnected()) {
                    findings.fail("$moment the app connected with no connection request though its consent was withdrawn")
                } else {
                    findings.fail("$moment Android's connection request did not appear within ${seconds(settings.consentPromptTimeoutMillis)}")
                }
                false
            }
        }
    }

    // ---- restore ----

    /** Undoes what the case changed; each failure is a reason the case failed. */
    private fun restoreDevice(): List<String> {
        val failures = mutableListOf<String>()
        // only what this run turned on: a person's own airplane mode stays
        if (airplaneModeChanged) {
            runCatching {
                system.setAirplaneMode(false)
                if (system.waitUntil(settings.settingsTimeoutMillis) { system.airplaneModeOn() == false }) {
                    airplaneModeChanged = false
                } else {
                    failures.add("airplane mode stayed on")
                }
            }.onFailure { failures.add("airplane mode could not be turned off: ${it.message}") }
        }
        // the system's setting decides: a case that could not reach the switch changed nothing
        val alwaysOnSetting = runCatching { system.alwaysOnSetting() }.getOrNull()
        val alwaysOnLeft = alwaysOnSetting?.packageName == context.packageName ||
            (alwaysOnSetting == null && alwaysOnChanged)
        if (!alwaysOnLeft) alwaysOnChanged = false
        if (alwaysOnLeft) {
            val result = runCatching { system.applyAlwaysOn(appLabel, on = false, lockdown = false) }
            if (result.getOrNull() == AlwaysOnSettingsResult.Applied) {
                alwaysOnChanged = false
            } else {
                failures.add(
                    "Always-on VPN still names the app (the runner's uninstall clears it): " +
                        (result.exceptionOrNull()?.message ?: result.getOrNull().toString()),
                )
            }
        }
        consentAppOpOriginal?.let { mode ->
            runCatching { system.setActivateVpnAppOp(mode) }
                .onFailure { failures.add("the VPN consent could not be restored: ${it.message}") }
        }
        runCatching {
            if (uiDevice.vpnConsentPrompt() == VpnConsentPrompt.VERIFIED) uiDevice.declineVerifiedVpnConsent()
        }
        runCatching {
            if (connectRequested()) {
                returnToConnectScreen()
                tapDisconnect(settings.toggleTimeoutMillis)
            }
        }
        runCatching { instrumentation.runOnMainSync { application.logout() } }
        return failures
    }

    // ---- the app's UI ----

    private fun textExists(text: String): Boolean =
        compose.onAllNodes(hasText(text), useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .isNotEmpty()

    private fun tagExists(tag: String): Boolean =
        compose.onAllNodesWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .isNotEmpty()

    private fun contentDescriptionExists(description: String): Boolean =
        compose.onAllNodesWithContentDescription(description, useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .isNotEmpty()

    private fun nodes(matcher: SemanticsMatcher): Int =
        compose.onAllNodes(matcher, useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .size

    private fun waitFor(description: String, timeoutMillis: Long, condition: () -> Boolean) {
        try {
            compose.waitUntil(timeoutMillis) { condition() }
        } catch (error: Throwable) {
            throw AssertionError("Timed out waiting for $description after ${timeoutMillis / 1_000}s", error)
        }
    }

    private fun clickableMatcher(target: SemanticsMatcher): SemanticsMatcher {
        val direct = target and hasClickAction()
        val clickableParent = hasClickAction() and hasAnyDescendant(target)
        return when {
            nodes(direct) > 0 -> direct
            nodes(clickableParent) > 0 -> clickableParent
            else -> target
        }
    }

    private fun clickTag(tag: String, timeoutMillis: Long) {
        waitFor("UI tag $tag", timeoutMillis) { tagExists(tag) }
        val node = compose.onAllNodes(clickableMatcher(hasTestTag(tag)), useUnmergedTree = true)[0]
        runCatching { node.performScrollTo() }
        node.assertExists().performClick()
    }

    private fun tapConnect(timeoutMillis: Long) {
        returnToConnectScreen()
        clickTag(CONNECT_TAG, timeoutMillis)
    }

    private fun tapDisconnect(timeoutMillis: Long) {
        returnToConnectScreen()
        clickTag(DISCONNECT_TAG, timeoutMillis)
    }

    /** A launcher shortcut's request (res/xml/shortcuts.xml), started as the launcher starts it. */
    private fun startShortcut(action: String) {
        instrumentation.runOnMainSync {
            context.startActivity(
                Intent(action)
                    .setClassName(context.packageName, QuickConnectActivity::class.java.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun connectRequested(): Boolean = application.device?.connectEnabled == true

    private fun statusConnected(): Boolean = contentDescriptionExists(context.getString(R.string.connected))

    private fun statusDisconnected(): Boolean = contentDescriptionExists(context.getString(R.string.disconnected))

    private fun statusText(): String = listOf(
        R.string.connected to "Connected",
        R.string.connecting_status_indicator to "Connecting",
        R.string.conn_failed to "Connect failed",
        R.string.reconnect to "Reconnect",
        R.string.disconnected to "Disconnected",
    ).firstOrNull { contentDescriptionExists(context.getString(it.first)) }?.second ?: "none shown"

    /**
     * Connected, from the connect screen. A verified connection request that
     * comes up meanwhile is accepted as a user would, unless the case drives
     * the request itself.
     */
    private fun waitConnected(timeoutMillis: Long, acceptPrompt: Boolean = true): Boolean =
        system.waitUntil(timeoutMillis) {
            if (acceptPrompt && uiDevice.vpnConsentPrompt() == VpnConsentPrompt.VERIFIED) {
                uiDevice.clickVerifiedVpnConsentIfPresent()
            }
            returnToConnectScreenQuietly()
            statusConnected() && connectRequested()
        }

    private fun waitDisconnected(timeoutMillis: Long): Boolean =
        system.waitUntil(timeoutMillis) {
            returnToConnectScreenQuietly()
            !connectRequested() && statusDisconnected()
        }

    /** Disconnected within the ui timeout, then still disconnected over the hold window. */
    private fun holdsDisconnected(): Boolean {
        if (!waitDisconnected(settings.uiTimeoutMillis)) return false
        val holdEnd = SystemClock.elapsedRealtime() + settings.holdWindowMillis
        while (SystemClock.elapsedRealtime() < holdEnd) {
            if (connectRequested()) return false
            SystemClock.sleep(settings.pollMillis)
        }
        return true
    }

    /** Disconnected and settled before a case starts its own steps. */
    private fun ensureDisconnected(acceptPrompt: Boolean = true) {
        returnToConnectScreen()
        if (connectRequested()) {
            if (acceptPrompt && uiDevice.vpnConsentPrompt() == VpnConsentPrompt.VERIFIED) {
                uiDevice.clickVerifiedVpnConsentIfPresent()
            }
            tapDisconnect(settings.uiTimeoutMillis)
        }
        check(waitDisconnected(settings.uiTimeoutMillis)) { "the app did not settle disconnected before the case" }
        system.waitUntil(settings.vpnSettleTimeoutMillis) { system.appVpnNetworks().isEmpty() }
    }

    private fun returnToConnectScreenQuietly() {
        runCatching { returnToConnectScreen() }
    }

    /**
     * The connect screen is hidden while a probe activity or Settings is in
     * front; bring it back. Signed out, the sign-in screen is the app's screen.
     */
    private fun returnToConnectScreen() {
        if (application.device == null) {
            returnToSignInScreen()
            return
        }
        if (tagExists(CONNECT_TAG) || tagExists(DISCONNECT_TAG)) return
        instrumentation.runOnMainSync {
            context.startActivity(
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                },
            )
        }
        runCatching {
            compose.waitUntil(settings.uiTimeoutMillis) {
                (tagExists(CONNECT_TAG) || tagExists(DISCONNECT_TAG)) || tagExists(NAV_CONNECT_TAG)
            }
        }
        if (!tagExists(CONNECT_TAG) && !tagExists(DISCONNECT_TAG) && tagExists(NAV_CONNECT_TAG)) {
            clickTag(NAV_CONNECT_TAG, settings.uiTimeoutMillis)
        }
    }

    private fun returnToSignInScreen() {
        if (tagExists(PASSWORD_LOGIN_USER_TAG)) return
        instrumentation.runOnMainSync {
            context.startActivity(
                Intent(context, LoginActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                },
            )
        }
        runCatching { compose.waitUntil(settings.uiTimeoutMillis) { tagExists(PASSWORD_LOGIN_USER_TAG) } }
    }

    // ---- probes in the test APK's uid ----

    private fun egress(): String {
        try {
            return EgressProbeRequest.queryPublicIp(instrumentation, settings.egressTimeoutMillis)
        } finally {
            returnToConnectScreenQuietly()
        }
    }

    /** The direct address, before any VPN of the case: the probe must answer. */
    private fun directEgress(): String {
        val address = runCatching { egress() }
        return address.getOrElse { throw AssertionError("pages do not load before the case connects: ${it.message}", it) }
    }

    private fun reach(address: String, port: Int): ReachOutcome {
        try {
            return EgressProbeRequest.reach(
                instrumentation, address, port, settings.reachConnectTimeoutMillis, settings.reachTimeoutMillis,
            )
        } finally {
            returnToConnectScreenQuietly()
        }
    }

    // ---- sign-in and sign-out ----

    /** The password tags may sit under an autofill save prompt, as in MainAcceptanceTest. */
    private inner class PasswordLoginUiWithAutofill : PasswordLoginUi {
        private val composeUi = ComposePasswordLoginUi(this@DeviceChecksAcceptanceTest.compose)

        override fun waitForTag(tag: String, timeoutMillis: Long) =
            uiDevice.withVerifiedAutofillSaveDismissed { composeUi.waitForTag(tag, timeoutMillis) }

        override fun replaceTagText(tag: String, value: String) =
            uiDevice.withVerifiedAutofillSaveDismissed { composeUi.replaceTagText(tag, value) }

        override fun performEnabledTagClick(tag: String, timeoutMillis: Long) =
            uiDevice.withVerifiedAutofillSaveDismissed { composeUi.performEnabledTagClick(tag, timeoutMillis) }
    }

    private fun postLoginUiAction(): PostLoginUiAction? = nextPostLoginUiAction(
        welcomeEnterPresent = tagExists(POST_LOGIN_WELCOME_ENTER_TAG),
        introClosePresent = tagExists(POST_LOGIN_INTRO_CLOSE_TAG),
        closePresent = contentDescriptionExists("close"),
        closeOverlayPresent = tagExists(POST_LOGIN_OVERLAY_CLOSE_TAG),
    )

    private fun dismissPostLoginUiAction(action: PostLoginUiAction) {
        val target = when (action) {
            PostLoginUiAction.WelcomeEnter -> hasTestTag(POST_LOGIN_WELCOME_ENTER_TAG)
            PostLoginUiAction.IntroClose -> hasTestTag(POST_LOGIN_INTRO_CLOSE_TAG)
            PostLoginUiAction.Close -> hasContentDescription("close")
            PostLoginUiAction.CloseOverlay -> hasTestTag(POST_LOGIN_OVERLAY_CLOSE_TAG)
        }
        val matcher = clickableMatcher(target)
        performTransientUiActionIfPresent(
            isPresent = { nodes(matcher) > 0 },
            action = { compose.onAllNodes(matcher, useUnmergedTree = true)[0].performClick() },
        )
    }

    /** MainAcceptanceTest's post-login wait, ending on the connect screen. */
    private fun waitForConnectScreen() {
        waitForMainUi(object : MainUiWaitDriver {
            override fun nowNanos(): Long = System.nanoTime()

            override fun observe(): MainUiWaitEvidence {
                val action = postLoginUiAction()
                return MainUiWaitEvidence(
                    action = action,
                    mainNavigationPresent = action == null && tagExists(NAV_CONNECT_TAG),
                    signupFormErrorPresent = false,
                    mainNavigationReady = tagExists(POST_LOGIN_MAIN_READY_TAG),
                )
            }

            override fun dismiss(action: PostLoginUiAction) = dismissPostLoginUiAction(action)
            override fun waitForIdle() = compose.waitForIdle()
            override fun waitUntil(timeoutMillis: Long, condition: () -> Boolean) {
                try {
                    compose.waitUntil(timeoutMillis, condition)
                } catch (_: ComposeTimeoutException) {
                    // the shared wait owns the overall deadline
                }
            }

            override fun timeout(): Nothing {
                val state = application.loginStartupState.value
                throw AssertionError("Timed out reaching the connect screen; login state=${state.javaClass.simpleName}")
            }
        }, settings.authTimeoutMillis)
        clickTag(NAV_CONNECT_TAG, settings.uiTimeoutMillis)
        waitFor("connect screen", settings.authTimeoutMillis) { tagExists(CONNECT_TAG) || tagExists(DISCONNECT_TAG) }
    }

    /** Signs out, then in with the data-plane account through the real UI, onto the connect screen. */
    private fun signIn() {
        val lines = credentialsFile.readLines()
        check(lines.size == 2 && lines.all { it.isNotBlank() }) { "device check credentials were not installed" }
        instrumentation.runOnMainSync {
            application.logout()
            context.startActivity(
                Intent(context, LoginActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                },
            )
        }
        performPasswordLogin(
            ui = PasswordLoginUiWithAutofill(),
            user = lines[0],
            password = lines[1],
            uiTimeoutMillis = settings.uiTimeoutMillis,
            authTimeoutMillis = settings.authTimeoutMillis,
        )
        val ready = system.waitUntil(settings.authTimeoutMillis) {
            when (val state = application.loginStartupState.value) {
                is LoginStartupState.Failed ->
                    throw AssertionError("login startup failed at ${state.stage.wireValue}: ${state.failure.wireValue}")
                is LoginStartupState.Ready -> true
                else -> false
            }
        }
        check(ready) { "login did not reach an authenticated device" }
        // the device is published before the sign-in is ready (MainApplication.initDevice)
        check(application.device != null) { "the sign-in was ready before its device was published" }
        waitForConnectScreen()
    }

    /** The account page's sign-out, as a user does it; ends on the sign-in screen. */
    private fun signOutThroughUi() {
        returnToConnectScreen()
        clickTag(NAV_ACCOUNT_TAG, settings.uiTimeoutMillis)
        clickTag(ACCOUNT_AVATAR_TAG, settings.uiTimeoutMillis)
        clickTag(ACCOUNT_LOGOUT_TAG, settings.uiTimeoutMillis)
        waitFor("the sign-in screen", settings.authTimeoutMillis) { tagExists(PASSWORD_LOGIN_USER_TAG) }
        check(application.api?.byJwt.isNullOrEmpty()) { "sign-out kept the account's session" }
    }

    // ---- evidence ----

    private fun writeRecord(file: File, record: DeviceCheckRecord) {
        resultsDir.mkdirs()
        val temporary = File(resultsDir, "${file.name}.tmp")
        temporary.writeText(deviceCheckRecordText(record))
        temporary.setReadable(false, false)
        temporary.setReadable(true, true)
        check(temporary.renameTo(file)) { "could not publish ${file.name}" }
    }

    private fun capture(name: String) {
        screenshotsDir.mkdirs()
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        try {
            FileOutputStream(File(screenshotsDir, "$name.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun describe(error: Throwable): String = when (error) {
        is AssertionError, is IllegalStateException -> error.message ?: error.javaClass.simpleName
        else -> "${error.javaClass.simpleName}: ${error.message}"
    }

    private companion object {
        const val TAG = "URDeviceChecks"
        // the app's acceptance tags (MainAcceptanceTest, ConnectActions, ConnectStatusIndicator)
        const val CONNECT_TAG = "acceptance.connect"
        const val DISCONNECT_TAG = "acceptance.disconnect"
        const val NAV_CONNECT_TAG = "acceptance.nav.connect"
        const val NAV_ACCOUNT_TAG = "acceptance.nav.account"
        const val ACCOUNT_AVATAR_TAG = "acceptance.account.avatar"
        const val ACCOUNT_LOGOUT_TAG = "acceptance.account.logout"
        // https on the public probe endpoint: a protocol port
        const val PUBLIC_PROBE_PORT = 443
        const val TUN_LISTING_UNAVAILABLE =
            "${DEVICE_CHECK_CAPABILITY_PREFIX}this device's shell cannot list network interfaces, so tun interfaces were not counted"
    }
}
