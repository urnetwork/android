package com.bringyour.network

import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bringyour.network.acceptance.DeviceCheckSystem
import com.bringyour.network.acceptance.NetworkTieProvider
import com.bringyour.network.acceptance.defaultDeviceCheckSettings
import com.bringyour.network.acceptance.installedPackageUid
import com.bringyour.network.ui.stats.loadRuleApps
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.BlockActionOverride
import com.bringyour.sdk.BlockActionOverrideList
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What Android lets another app do while our VPN is up: tie its connection to
 * the Wi-Fi. That is the step wireless Android Auto needs for the car's Wi-Fi,
 * and it stands in for the car here. Android refuses it to an app inside a VPN
 * (EPERM), so our rules decide it: an app they leave outside can, one inside
 * can't, and an interface that is up only to provide has no other app in it.
 *
 * The interface is the one MainService builds (VpnRuleCheckService), the rules
 * are the sdk's, and the other app is the test APK itself (NetworkTieProvider).
 * It needs a phone or an emulator with Wi-Fi connected, no account and no
 * server. While an interface that takes traffic is up, for some seconds in a
 * test, the device's other apps have no internet; adb over Wi-Fi may drop, USB
 * doesn't.
 */
@RunWith(AndroidJUnit4::class)
class AppsOutsideTheVpnTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val settings = defaultDeviceCheckSettings()
    private val system = DeviceCheckSystem(instrumentation, settings)
    private val otherApp = instrumentation.context.packageName
    private var consentBefore: String? = null

    private data class Tie(val socket: String?, val processTied: Boolean)

    private val tied = Tie(NetworkTieProvider.SOCKET_TIED, processTied = true)
    private val refused = Tie("EPERM", processTied = false)

    // the states MainService builds an interface in (vpnPacketFlowMode)
    private val provideOnly = state(connected = false, killSwitch = false, connectRequested = false)
    private val connected = state(connected = true, killSwitch = false, connectRequested = true)
    private val killSwitchWithNoExit = state(connected = false, killSwitch = true, connectRequested = false)

    private fun state(connected: Boolean, killSwitch: Boolean, connectRequested: Boolean) = VpnPacketFlowConfiguration(
        offline = false,
        connected = connected,
        killSwitch = killSwitch,
        connectRequested = connectRequested,
        includedAppIds = emptySet(),
        excludedAppIds = emptySet(),
        dnsIpv4s = listOf("192.0.2.53"),
        clientIpv4 = null,
        dnsIpv6s = listOf("2001:db8::53"),
        clientIpv6 = null,
    )

    @Before
    fun becomeTheVpn() {
        assertTrue("this app has a VPN up already: sign out first", system.appVpnNetworks().isEmpty())
        consentBefore = system.activateVpnAppOpMode()
        system.setActivateVpnAppOp("allow")
        assertNull("Android still asks for the VPN permission", VpnService.prepare(context))
        assertEquals("the other app can't tie to the Wi-Fi with no VPN up", tied, tie())
    }

    @After
    fun leaveNoVpn() {
        VpnRuleCheckService.running?.end()
        val gone = system.waitUntil(settings.vpnSettleTimeoutMillis) { system.appVpnNetworks().isEmpty() }
        consentBefore?.let(system::setActivateVpnAppOp)
        assertTrue("the test's VPN is still up", gone)
    }

    /** The other app's answer now. */
    private fun tie(): Tie {
        val result = context.contentResolver.call(
            Uri.parse("content://$otherApp.network_tie"),
            NetworkTieProvider.METHOD_TIE_TO_WIFI,
            null,
            Bundle().apply {
                putLong(NetworkTieProvider.ARGUMENT_WIFI_TIMEOUT_MILLIS, settings.vpnSettleTimeoutMillis)
            },
        )
        assertNotNull("the other app did not answer", result)
        assertEquals("not the other app's user id", instrumentation.context.installedPackageUid(), result!!.getInt(NetworkTieProvider.RESULT_UID))
        assertTrue("this device has no Wi-Fi connected, which the test needs", result.getBoolean(NetworkTieProvider.RESULT_HAS_WIFI))
        return Tie(
            socket = result.getString(NetworkTieProvider.RESULT_SOCKET),
            processTied = result.getBoolean(NetworkTieProvider.RESULT_PROCESS_TIED),
        )
    }

    private fun rule(packageName: String, mode: String): BlockActionOverride =
        Sdk.newSplitAppRule(packageName, Sdk.SplitAppIdKindAndroidPackage, mode)

    /** The interface's apps for [rules], by the sdk's plan and the installed apps, as MainService reads them. */
    private fun tunnelAppsWith(rules: List<BlockActionOverride>): TunnelApps {
        val overrides = BlockActionOverrideList()
        rules.forEach { overrides.add(it) }
        val sets = splitTunnelAppSetsOf(Sdk.newSplitTunnelPlan(overrides, androidSplitTunnelCapabilities(Build.VERSION.SDK_INT)))
        return tunnelAppsOf(
            ownerPackageName = context.packageName,
            sets = sets,
            denylistBypassAppIds = { emptySet() },
            installed = installedAppUids(context.packageManager, sets.appCount),
        )
    }

    private fun putUp(state: VpnPacketFlowConfiguration, vararg rules: BlockActionOverride) {
        val apps = tunnelAppsWith(rules.toList())
        context.startService(Intent(context, VpnRuleCheckService::class.java))
        assertTrue("the service did not start", system.waitUntil(settings.uiTimeoutMillis) { VpnRuleCheckService.running != null })
        VpnRuleCheckService.running!!.establish(
            state.copy(includedAppIds = apps.allowed, excludedAppIds = apps.disallowed, appUids = apps.appUids),
        )
        assertTrue("Android has no VPN of ours", system.waitUntil(settings.vpnSettleTimeoutMillis) { system.appVpnNetworks().size == 1 })
    }

    /** Tied at every ask for a while: Android may apply an interface's apps a moment after it reports the interface. */
    private fun assertStaysTied(what: String) {
        val until = SystemClock.elapsedRealtime() + 3_000L
        while (SystemClock.elapsedRealtime() < until) {
            assertEquals(what, tied, tie())
            SystemClock.sleep(settings.pollMillis)
        }
    }

    private fun assertRefused(what: String) {
        var last: Tie? = null
        system.waitUntil(settings.vpnSettleTimeoutMillis) { tie().also { last = it } == refused }
        assertEquals(what, refused, last)
    }

    @Test
    fun providingAloneLeavesEveryOtherAppItsWifi() {
        putUp(provideOnly)
        assertStaysTied("up only to provide")
    }

    /** What Android does to an app inside, or the tests beside this one would show nothing. */
    @Test
    fun anAppInsideTheVpnIsRefusedTheWifi() {
        putUp(connected)
        assertRefused("connected, no rule")
    }

    @Test
    fun anAppInsideTheKillSwitchIsRefusedTheWifi() {
        putUp(killSwitchWithNoExit)
        assertRefused("kill switch on with no exit, no rule")
    }

    @Test
    fun anAppWithABypassRuleHasItsWifiWhileConnected() {
        putUp(connected, rule(otherApp, Sdk.SplitModeBypass))
        assertStaysTied("connected, bypass rule")
    }

    @Test
    fun anAppWithABypassRuleHasItsWifiWithTheKillSwitch() {
        putUp(killSwitchWithNoExit, rule(otherApp, Sdk.SplitModeBypass))
        assertStaysTied("kill switch on with no exit, bypass rule")
    }

    @Test
    fun withOnlyChosenAppsInTheVpnTheOthersHaveTheirWifi() {
        val chosen = loadRuleApps(context).map { it.first }.first { it != otherApp }
        putUp(connected, rule(chosen, Sdk.SplitModeInclude))
        assertStaysTied("connected, only $chosen in the VPN")
    }

    /**
     * Android Auto has that bypass rule by default, and on a phone that has
     * the app the interface leaves it out: this app sees it (the manifest's
     * queries) and gives Android its name.
     */
    @Test
    fun androidAutoHasTheBypassRuleByDefault() {
        val defaults = sdkStringListToList(Sdk.splitTunnelDefaultBypassApps(Sdk.SplitAppIdKindAndroidPackage))
        for (packageName in APP_RULE_PACKAGES_WITHOUT_ICON) {
            assertTrue("$packageName has no default rule", packageName in defaults)
            val installed = system.shell("pm list packages $packageName").lines().any { it.trim() == "package:$packageName" }
            val disallowed = tunnelAppsWith(defaults.map { rule(it, Sdk.SplitModeBypass) }).disallowed
            assertEquals("$packageName, installed $installed", installed, packageName in disallowed)
        }
    }
}
