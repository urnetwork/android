package com.bringyour.network.acceptance

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Instrumentation
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.RouteInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.bringyour.network.networkCountryCodeFor
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.util.regex.Pattern

/** One VPN network as the system reports it to the app. */
internal data class VpnNetworkFacts(
    val interfaceName: String?,
    /** null before API 29, where the owner is not reported */
    val ownedByApp: Boolean?,
    val routes: List<TunnelRoute>,
)

/** What turning Always-on on or off through Settings came to. */
internal sealed interface AlwaysOnSettingsResult {
    /** the shell reads the setting back as asked */
    data object Applied : AlwaysOnSettingsResult

    /** this device's Settings is not one the harness can drive: a capability */
    data class Unavailable(val reason: String) : AlwaysOnSettingsResult

    /** Settings was driven and did not apply it */
    data class Refused(val reason: String) : AlwaysOnSettingsResult
}

/**
 * The device side of the device checks, as the instrumentation's shell
 * identity and the app see it: shell commands (UiAutomation.executeShellCommand:
 * settings, airplane mode, app ops, the kernel's interface listing), the
 * system's view of the VPN (ConnectivityManager), the Always-on switches in
 * Settings (UiAutomator, the AOSP layout and its English titles; anything else
 * is reported unavailable, never guessed) and the app-not-responding evidence
 * the system keeps for the app. Every wait is a poll bounded by
 * DeviceCheckSettings. Not thread safe; the test thread owns it.
 */
internal class DeviceCheckSystem(
    private val instrumentation: Instrumentation,
    private val settings: DeviceCheckSettings,
) {
    private val context get() = instrumentation.targetContext
    private val uiDevice: UiDevice = UiDevice.getInstance(instrumentation)
    private val connectivityManager: ConnectivityManager
        get() = context.getSystemService(ConnectivityManager::class.java)

    /** The stdout of one shell command, read to its end so the command never blocks; keeps 64 KiB. */
    fun shell(command: String): String {
        val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
            val kept = ByteArrayOutputStream()
            val buffer = ByteArray(4 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                val room = 64 * 1024 - kept.size()
                if (0 < room) kept.write(buffer, 0, minOf(count, room))
            }
            kept.toString(Charsets.UTF_8.name())
        }
    }

    /** Polls until the condition holds or the timeout passes; true when it held. */
    fun waitUntil(timeoutMillis: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (true) {
            if (condition()) return true
            if (deadline <= SystemClock.elapsedRealtime()) return false
            SystemClock.sleep(settings.pollMillis)
        }
    }

    /** The kernel's tun interfaces, or null when this device's shell cannot list interfaces. */
    fun tunInterfaces(): List<String>? {
        val listing = shell("ls /sys/class/net")
        if (interfaceListingAvailable(listing)) return tunInterfaceNames(listing)
        val links = shell("ip -o link show")
        if (interfaceListingAvailable(links)) return tunInterfaceNames(links)
        return null
    }

    @Suppress("DEPRECATION")
    fun vpnNetworks(): List<VpnNetworkFacts> {
        val manager = connectivityManager
        val appUid = context.applicationInfo.uid
        return manager.allNetworks.mapNotNull { network ->
            val capabilities = manager.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@mapNotNull null
            val linkProperties = manager.getLinkProperties(network)
            VpnNetworkFacts(
                interfaceName = linkProperties?.interfaceName,
                ownedByApp = if (Build.VERSION_CODES.Q <= Build.VERSION.SDK_INT) {
                    capabilities.ownerUid == appUid
                } else {
                    null
                },
                routes = linkProperties?.routes.orEmpty().mapNotNull(::tunnelRoute),
            )
        }
    }

    /** The app's own VPN networks; before API 29 every VPN network, the owner being unknown. */
    fun appVpnNetworks(): List<VpnNetworkFacts> = vpnNetworks().filter { it.ownedByApp != false }

    private fun tunnelRoute(route: RouteInfo): TunnelRoute? {
        val destination = route.destination ?: return null
        val excluded = Build.VERSION_CODES.TIRAMISU <= Build.VERSION.SDK_INT && route.type == RouteInfo.RTN_THROW
        return TunnelRoute(
            destination = destination.address,
            prefixLength = destination.prefixLength,
            excluded = excluded,
        )
    }

    /** Networks other than a VPN that carry internet: what airplane mode takes away. */
    @Suppress("DEPRECATION")
    fun underlyingInternetNetworkCount(): Int {
        val manager = connectivityManager
        return manager.allNetworks.count { network ->
            val capabilities = manager.getNetworkCapabilities(network) ?: return@count false
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
    }

    fun airplaneModeOn(): Boolean? = parseSettingsFlag(shell("settings get global airplane_mode_on"))

    /** cmd connectivity airplane-mode (API 30); the caller reads the setting back. */
    fun setAirplaneMode(on: Boolean) {
        shell("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}")
    }

    /**
     * The country the app reports for the default network now, as the app
     * selects it (networkCountryCodeFor): the network country while the
     * default network is cellular and telephony has registered it; null
     * otherwise.
     */
    fun cellularNetworkCountryCode(): String? {
        val manager = connectivityManager
        val capabilities = manager.activeNetwork?.let { manager.getNetworkCapabilities(it) } ?: return null
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return null
        val networkCountryIso = context.getSystemService(TelephonyManager::class.java)?.networkCountryIso
        return networkCountryCodeFor(isCellular = true, networkCountryIso = networkCountryIso).ifEmpty { null }
    }

    /**
     * The app's network country reports since `sinceWallMillis`, as logcat
     * holds them for this process (the instrumentation runs in the app's),
     * each with the id of the thread that made it.
     */
    fun networkCountryReports(sinceWallMillis: Long): List<NetworkCountryReportLine> {
        val pid = Process.myPid()
        // the shell splits a command on its spaces: the pattern has none
        val logcat = shell("logcat -d -v threadtime -v epoch --pid=$pid -e network.country.=")
        return parseNetworkCountryReports(logcat, pid, sinceWallMillis)
    }

    /** The name of this process's thread `threadId`; null once it has ended. */
    fun threadName(threadId: Int): String? =
        runCatching { File("/proc/self/task/$threadId/comm").readText().trim() }.getOrNull()

    /** The app's ACTIVATE_VPN app op mode (allow, ignore, deny, default), as appops prints it. */
    fun activateVpnAppOpMode(): String {
        val output = shell("appops get ${context.packageName} ACTIVATE_VPN").lowercase()
        return listOf("allow", "ignore", "deny", "foreground").firstOrNull { Regex("\\b$it\\b").containsMatchIn(output) }
            ?: "default"
    }

    /** `default` gives the app a fresh install's consent: none. */
    fun setActivateVpnAppOp(mode: String) {
        require(mode in setOf("allow", "ignore", "deny", "default", "foreground")) { "unknown app op mode" }
        shell("appops set ${context.packageName} ACTIVATE_VPN $mode")
    }

    fun alwaysOnSetting(): AlwaysOnSetting? = parseAlwaysOnSetting(
        shell("settings get secure always_on_vpn_app"),
        shell("settings get secure always_on_vpn_lockdown"),
    )

    /**
     * An IPv4 address of the suite's public egress endpoint, resolved from the
     * app's own uid (which no VPN of the app captures), or null.
     */
    fun publicProbeAddress(): String? = EgressProbeClient.endpointHosts().firstNotNullOfOrNull { host ->
        runCatching { InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }?.hostAddress }.getOrNull()
    }

    /**
     * Turns the app's Always-on VPN (and lockdown, "Block connections without
     * VPN") on or off as a user does: Settings, the VPN list, the app's gear,
     * the switches, and a confirmation Settings shows. Turning Always-on off
     * also turns lockdown off. The shell reads the setting back.
     */
    fun applyAlwaysOn(appLabel: String, on: Boolean, lockdown: Boolean): AlwaysOnSettingsResult {
        context.startActivity(
            Intent(Settings.ACTION_VPN_SETTINGS).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK,
            ),
        )
        try {
            val gear = findAppSettingsGear(appLabel) ?: return AlwaysOnSettingsResult.Unavailable(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}the VPN settings list shows no settings gear beside $appLabel",
            )
            gear.click()
            val alwaysOnSwitch = waitForSwitch(ALWAYS_ON_VPN_TITLE) ?: return AlwaysOnSettingsResult.Unavailable(
                "${DEVICE_CHECK_CAPABILITY_PREFIX}the app's VPN settings show no Always-on VPN switch " +
                    "(this device's Settings or language is not one the harness drives)",
            )
            if (!alwaysOnSwitch.enabled) {
                return AlwaysOnSettingsResult.Unavailable(
                    "${DEVICE_CHECK_CAPABILITY_PREFIX}the Always-on VPN switch is disabled on this device",
                )
            }
            val dialogs = mutableListOf<String>()
            if (alwaysOnSwitch.checked != on) {
                alwaysOnSwitch.row.click()
                confirmSettingsDialog()?.let(dialogs::add)
            }
            if (on) {
                val lockdownSwitch = waitForSwitch(LOCKDOWN_VPN_TITLE) ?: return AlwaysOnSettingsResult.Unavailable(
                    "${DEVICE_CHECK_CAPABILITY_PREFIX}the app's VPN settings show no Block connections without VPN switch",
                )
                if (lockdownSwitch.checked != lockdown) {
                    lockdownSwitch.row.click()
                    confirmSettingsDialog()?.let(dialogs::add)
                }
            }
            val expectedPackage = if (on) context.packageName else null
            val applied = waitUntil(settings.settingsTimeoutMillis) {
                val setting = alwaysOnSetting()
                setting != null && setting.packageName == expectedPackage && (!on || setting.lockdown == lockdown)
            }
            if (applied) return AlwaysOnSettingsResult.Applied
            val read = alwaysOnSetting()
            return AlwaysOnSettingsResult.Refused(
                "Settings did not turn Always-on ${if (on) "on" else "off"}" +
                    (if (on) " with lockdown ${if (lockdown) "on" else "off"}" else "") +
                    "; the system reads ${read?.packageName ?: "no app"} with lockdown ${read?.lockdown}" +
                    (if (dialogs.isEmpty()) "" else "; Settings said: ${dialogs.joinToString(" / ")}"),
            )
        } finally {
            uiDevice.pressBack()
            uiDevice.pressBack()
        }
    }

    /** The settings gear in the VPN list row whose title is the app's label. */
    private fun findAppSettingsGear(appLabel: String): UiObject2? {
        val deadline = SystemClock.elapsedRealtime() + settings.uiTimeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            for (title in uiDevice.findObjects(By.text(appLabel))) {
                var node: UiObject2? = title
                // the title's container, then its row: stop at the first level
                // holding a gear, so a longer list never yields another app's
                for (level in 0 until 4) {
                    node = node?.parent ?: break
                    val gear = node.findObject(By.res(SETTINGS_PACKAGE, "settings_button"))
                    if (gear != null) return gear
                }
            }
            SystemClock.sleep(settings.pollMillis)
        }
        return null
    }

    private data class SettingsSwitch(val row: UiObject2, val checked: Boolean, val enabled: Boolean)

    /** The preference row whose title matches, with its switch's state. */
    private fun waitForSwitch(title: Pattern): SettingsSwitch? {
        val deadline = SystemClock.elapsedRealtime() + settings.uiTimeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            val titleObject = uiDevice.findObject(By.text(title))
            if (titleObject != null) {
                var row: UiObject2? = titleObject
                for (level in 0 until 4) {
                    row = row?.parent ?: break
                    val toggle = row.findObject(By.checkable(true))
                    if (toggle != null) {
                        return SettingsSwitch(row = row, checked = toggle.isChecked, enabled = toggle.isEnabled)
                    }
                }
            }
            SystemClock.sleep(settings.pollMillis)
        }
        return null
    }

    /**
     * Settings' own confirmation (lockdown, or replacing another VPN) or its
     * cannot-connect notice: the text is kept, and only a positive button of
     * the Settings package is pressed.
     */
    private fun confirmSettingsDialog(): String? {
        val positive = uiDevice.wait(
            Until.findObject(By.res(DIALOG_POSITIVE_RESOURCE).pkg(SETTINGS_PACKAGE)),
            settings.toggleTimeoutMillis,
        ) ?: return null
        val text = listOfNotNull(
            uiDevice.findObject(By.res(DIALOG_TITLE_RESOURCE))?.text,
            uiDevice.findObject(By.res(DIALOG_MESSAGE_RESOURCE))?.text,
        ).joinToString(": ").ifEmpty { "a dialog" }
        positive.click()
        return text
    }

    /**
     * An app-not-responding record of the app since `sinceWallMillis`: the
     * system's error state for the app's processes, its recorded ANR exits
     * (API 30), or an ANR dialog naming the app on screen. Null when none.
     */
    fun anrEvidence(appLabel: String, sinceWallMillis: Long): String? {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        activityManager.processesInErrorState
            ?.firstOrNull { it.condition == ActivityManager.ProcessErrorStateInfo.NOT_RESPONDING }
            ?.let { return "the system lists ${it.processName} as not responding" }
        if (Build.VERSION_CODES.R <= Build.VERSION.SDK_INT) {
            activityManager.getHistoricalProcessExitReasons(context.packageName, 0, 16)
                .firstOrNull { it.reason == ApplicationExitInfo.REASON_ANR && sinceWallMillis <= it.timestamp }
                ?.let { return "the system recorded an ANR exit of ${it.processName}" }
        }
        val dialog = uiDevice.hasObject(By.res(ANR_WAIT_RESOURCE)) || uiDevice.hasObject(By.res(ANR_CLOSE_RESOURCE))
        if (dialog && uiDevice.hasObject(By.textContains(appLabel))) {
            return "an app-not-responding dialog for $appLabel is on screen"
        }
        return null
    }

    private companion object {
        // framework and AOSP Settings identifiers: facts of the platform, not tunables
        const val SETTINGS_PACKAGE = "com.android.settings"
        const val DIALOG_POSITIVE_RESOURCE = "android:id/button1"
        const val DIALOG_TITLE_RESOURCE = "android:id/alertTitle"
        const val DIALOG_MESSAGE_RESOURCE = "android:id/message"
        const val ANR_WAIT_RESOURCE = "android:id/aerr_wait"
        const val ANR_CLOSE_RESOURCE = "android:id/aerr_close"
    }
}
