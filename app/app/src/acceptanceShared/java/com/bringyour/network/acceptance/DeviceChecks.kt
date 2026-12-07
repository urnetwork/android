package com.bringyour.network.acceptance

import java.net.InetAddress
import java.util.regex.Pattern

/*
 * The device checks: the owner's Monday phone checks, run as acceptance cases
 * on the devices android/test-main.sh drives (DeviceChecksAcceptanceTest), one
 * instrumentation per case. This file holds their pure parts, shared with the
 * JVM tests:
 * - the case names the runner passes (`-e deviceCheck <case>`), but the
 *   first: launch is the runner's own, judged from outside the app's process
 *   (android/test-main-lib.sh android_acceptance_device_check_launch), since a
 *   crash as the app starts ends any instrumentation in that process with it;
 * - the private one-line result record each case leaves for the runner
 *   (files/acceptance/device-checks/<case>.result: case, PASS|FAIL|SKIP,
 *   detail);
 * - the findings a case collects, where a step the device cannot do (an API
 *   level, an OEM restriction, a harness with no lan peer for it) is a skip
 *   with its reason, never a silent pass;
 * - the readers of the answers the cases assert on: the shell's interface
 *   listing and settings, the tunnel's routes, the lan peer's banner, the
 *   reach probe's answer and the app's network country reports in logcat.
 * Every timing value lives in DeviceCheckSettings.
 */

internal enum class DeviceCheckCase(val wireValue: String) {
    LAUNCH("launch"),
    SIGN_IN_DEVICE("sign-in-device"),
    RAPID_RECONNECT("rapid-reconnect"),
    STATS_OPEN("stats-open"),
    AIRPLANE_MODE("airplane-mode"),
    NETWORK_COUNTRY("network-country"),
    LOCAL_ROUTES("local-routes"),
    SHARED_ADDRESS_SPACE("shared-address-space"),
    VPN_CONSENT("vpn-consent"),
    QUICK_CONNECT_CONSENT("quick-connect-consent"),
    ALWAYS_ON("always-on"),
    ALWAYS_ON_LOCKDOWN("always-on-lockdown"),
    ;

    companion object {
        fun fromWireValue(value: String?): DeviceCheckCase? = entries.firstOrNull { it.wireValue == value }
    }
}

internal enum class DeviceCheckStatus {
    PASS,
    FAIL,
    SKIP,
}

internal data class DeviceCheckRecord(
    val case: DeviceCheckCase,
    val status: DeviceCheckStatus,
    val detail: String,
)

/** The runner's result rows bound a detail to one line; a format bound, not a tunable. */
internal const val DEVICE_CHECK_DETAIL_MAX_LENGTH = 600

private val detailControlCharacters = Regex("[\\u0000-\\u001f\\u007f]")
private val detailRepeatedSpaces = Regex(" {2,}")

/** One printable line: tabs, newlines and other control characters become spaces. */
internal fun deviceCheckDetail(value: String): String =
    value.replace(detailControlCharacters, " ")
        .replace(detailRepeatedSpaces, " ")
        .trim()
        .take(DEVICE_CHECK_DETAIL_MAX_LENGTH)
        .trim()

/** `case<TAB>STATUS<TAB>detail` and a newline: the record the runner reads back. */
internal fun deviceCheckRecordText(record: DeviceCheckRecord): String {
    val detail = deviceCheckDetail(record.detail).ifEmpty { "no detail" }
    return "${record.case.wireValue}\t${record.status.name}\t$detail\n"
}

/** Strict: exactly one record line, a known case and status, a nonempty sanitized detail. */
internal fun parseDeviceCheckRecord(text: String): DeviceCheckRecord {
    val line = text.removeSuffix("\n")
    require(!line.contains('\n') && !line.contains('\r')) { "a device check record is one line" }
    val fields = line.split('\t')
    require(fields.size == 3) { "a device check record has three fields" }
    val case = requireNotNull(DeviceCheckCase.fromWireValue(fields[0])) { "unknown device check" }
    val status = requireNotNull(DeviceCheckStatus.entries.firstOrNull { it.name == fields[1] }) {
        "unknown device check status"
    }
    require(fields[2].isNotEmpty() && deviceCheckDetail(fields[2]) == fields[2]) { "invalid device check detail" }
    return DeviceCheckRecord(case = case, status = status, detail = fields[2])
}

/**
 * What one run of a case found. A failure is a product defect or a broken
 * expectation; a skip is a step this device or harness cannot do, with the
 * reason; a pass is evidence. Failures decide over skips, skips over passes,
 * and a case that recorded nothing failed. Not thread safe.
 */
internal class DeviceCheckFindings {
    private val passes = mutableListOf<String>()
    private val skips = mutableListOf<String>()
    private val failures = mutableListOf<String>()

    fun pass(evidence: String) {
        passes.add(evidence)
    }

    fun skip(reason: String) {
        skips.add(reason)
    }

    fun fail(reason: String) {
        failures.add(reason)
    }

    val failed: Boolean get() = failures.isNotEmpty()

    val skipped: Boolean get() = skips.isNotEmpty()

    fun record(case: DeviceCheckCase): DeviceCheckRecord {
        if (failures.isEmpty() && skips.isEmpty() && passes.isEmpty()) {
            return DeviceCheckRecord(
                case = case,
                status = DeviceCheckStatus.FAIL,
                detail = "failed: the case recorded no finding",
            )
        }
        val parts = mutableListOf<String>()
        if (failures.isNotEmpty()) parts.add("failed: " + failures.joinToString("; "))
        if (skips.isNotEmpty()) parts.add("skipped: " + skips.joinToString("; "))
        if (passes.isNotEmpty()) parts.add("passed: " + passes.joinToString("; "))
        val status = when {
            failures.isNotEmpty() -> DeviceCheckStatus.FAIL
            skips.isNotEmpty() -> DeviceCheckStatus.SKIP
            else -> DeviceCheckStatus.PASS
        }
        return DeviceCheckRecord(case = case, status = status, detail = parts.joinToString(" | "))
    }
}

/**
 * The case's verdict over its repetitions, in order: the first failing one
 * decides, then the first skipping one (a capability does not change between
 * repetitions, so the runner stops at it); otherwise every requested
 * repetition passed. Fewer records than requested is a failure.
 */
internal fun combineDeviceCheckRepetitions(
    case: DeviceCheckCase,
    records: List<DeviceCheckRecord>,
    requestedRepetitions: Int,
): DeviceCheckRecord {
    require(requestedRepetitions > 0) { "repetitions must be positive" }
    records.forEachIndexed { index, record ->
        if (record.status != DeviceCheckStatus.PASS) {
            return record.copy(detail = "repetition ${index + 1}/$requestedRepetitions: ${record.detail}")
        }
    }
    if (records.size != requestedRepetitions || records.isEmpty()) {
        return DeviceCheckRecord(
            case = case,
            status = DeviceCheckStatus.FAIL,
            detail = "failed: ${records.size} of $requestedRepetitions repetitions reported",
        )
    }
    return DeviceCheckRecord(
        case = case,
        status = DeviceCheckStatus.PASS,
        detail = "$requestedRepetitions/$requestedRepetitions repetitions: ${records.last().detail}",
    )
}

/** How adb reaches the device; the runner decides it from the serial. */
internal enum class AdbTransport(val wireValue: String) {
    USB("usb"),
    NETWORK("network"),
    EMULATOR("emulator"),
    ;

    companion object {
        fun fromWireValue(value: String?): AdbTransport? = entries.firstOrNull { it.wireValue == value }
    }
}

/** The capability prefix every skip reason carries, so a reader can tell a skip from a defect. */
internal const val DEVICE_CHECK_CAPABILITY_PREFIX = "capability: "

/** Null when airplane mode can be driven from the shell on this device without cutting adb off. */
internal fun airplaneModeSkipReason(apiLevel: Int, adbTransport: AdbTransport?): String? = when {
    apiLevel < 30 ->
        "${DEVICE_CHECK_CAPABILITY_PREFIX}android API $apiLevel has no shell command for airplane mode " +
            "(cmd connectivity airplane-mode came with API 30)"
    adbTransport == null ->
        "${DEVICE_CHECK_CAPABILITY_PREFIX}the runner did not say how adb reaches this device"
    adbTransport == AdbTransport.NETWORK ->
        "${DEVICE_CHECK_CAPABILITY_PREFIX}adb reaches this device over the network, which airplane mode would cut"
    else -> null
}

/** Null when the app can know it runs as Always-on (VpnService.isAlwaysOn, API 29). */
internal fun alwaysOnSkipReason(apiLevel: Int): String? =
    if (apiLevel < 29) {
        "${DEVICE_CHECK_CAPABILITY_PREFIX}android API $apiLevel cannot tell an app it runs as Always-on " +
            "(VpnService.isAlwaysOn came with API 29)"
    } else {
        null
    }

/**
 * always-on-lockdown's signed-out lan step: with Block connections without VPN
 * on, Android blocks traffic outside the VPN's routes, the guard's lan
 * exclusions included, by design. The public site staying blocked is still
 * required.
 */
internal const val ANDROID_LOCKDOWN_LAN_SKIP_REASON =
    "${DEVICE_CHECK_CAPABILITY_PREFIX}Android lockdown blocks excluded routes"

/** The runner's reason code when it has no lan peer for a device, in words. */
internal fun lanPeerUnavailableReason(code: String?): String = DEVICE_CHECK_CAPABILITY_PREFIX + when (code) {
    "no-device-address" -> "the device has no IPv4 address on a local network"
    "no-shared-subnet" -> "the device and the harness host share no IPv4 subnet, so the harness has no lan peer for it"
    "no-lan-peer" -> "the harness could not start its lan peer"
    else -> "the harness gave no lan peer for this device"
}

/** The runner's reason code when it has no 100.64.0.0/10 destination for a device, in words. */
internal fun sharedAddressUnavailableReason(code: String?): String = DEVICE_CHECK_CAPABILITY_PREFIX + when (code) {
    "no-host-shared-address" ->
        "the harness host has no 100.64.0.0/10 address the emulator could reach, so no such destination answers"
    "physical-device" ->
        "a phone reaches the harness host only over its own subnet, so no 100.64.0.0/10 destination is reachable from it"
    "no-lan-peer" -> "the harness could not start its lan peer"
    else -> "the harness gave no 100.64.0.0/10 destination for this device"
}

/** An IPv4 literal and a port, as the runner passes the lan peer and the shared address peer. */
internal data class PeerEndpoint(val address: String, val port: Int)

private val peerEndpointPattern = Regex("([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3}):([0-9]{1,5})")

/** Null for anything but `a.b.c.d:port` with octets 0-255 and a port 1-65535. */
internal fun parsePeerEndpoint(value: String?): PeerEndpoint? {
    val match = peerEndpointPattern.matchEntire(value?.trim().orEmpty()) ?: return null
    val octets = match.groupValues.subList(1, 5).map(String::toInt)
    val port = match.groupValues[5].toInt()
    if (octets.any { it > 255 } || port < 1 || port > 65535) return null
    return PeerEndpoint(address = octets.joinToString("."), port = port)
}

/** The lan peer's banner prefix (android/test-main-lan-peer.mjs); a protocol value. */
internal const val LAN_PEER_BANNER_PREFIX = "URNETWORK-LAN-PEER "

/** The banner names this run's nonce exactly: the connection reached the harness host. */
internal fun lanPeerBannerMatches(banner: String?, nonce: String): Boolean =
    nonce.isNotBlank() && banner?.trim() == LAN_PEER_BANNER_PREFIX + nonce

/** The reach probe's answer (EgressProbeActivity, ReachProbeClient). */
internal sealed interface ReachOutcome {
    /** A connection opened; the first line the destination sent, possibly empty. */
    data class Open(val banner: String) : ReachOutcome

    /** No connection: blocked, refused, unreachable or timed out. */
    data class Failed(val error: String) : ReachOutcome
}

/** Anything but the two reach answers is a probe failure, never an open connection. */
internal fun parseReachMessage(message: String): ReachOutcome = when {
    message.startsWith(ReachProbeClient.RESULT_PREFIX) ->
        ReachOutcome.Open(message.removePrefix(ReachProbeClient.RESULT_PREFIX))
    message.startsWith(ReachProbeClient.ERROR_PREFIX) ->
        ReachOutcome.Failed(message.removePrefix(ReachProbeClient.ERROR_PREFIX))
    else -> ReachOutcome.Failed("unexpected probe answer: ${message.take(120)}")
}

private val interfaceListingSeparators = Regex("[\\s:@]+")
private val tunInterfacePattern = Regex("tun[0-9]+")

/**
 * A listing the shell produced: `ls /sys/class/net` or `ip -o link show`.
 * Every device has a loopback interface, so a listing without one is an
 * answer the shell could not give.
 */
internal fun interfaceListingAvailable(listing: String): Boolean =
    listing.split(interfaceListingSeparators).contains("lo")

/** The tun interfaces in a listing, sorted and without duplicates. */
internal fun tunInterfaceNames(listing: String): List<String> =
    listing.split(interfaceListingSeparators)
        .filter { tunInterfacePattern.matches(it) }
        .distinct()
        .sorted()

/** A 0/1 setting as `settings get` prints it; a missing one reads as off; anything else is unknown. */
internal fun parseSettingsFlag(output: String): Boolean? = when (output.trim()) {
    "1" -> true
    "0", "null", "" -> false
    else -> null
}

/** One network country report the app logged: when, the thread that made it, and the country. */
internal data class NetworkCountryReportLine(val wallMillis: Long, val threadId: Int, val countryCode: String)

// logcat's threadtime format with epoch times: seconds.millis, pid, tid,
// level, tag, then MainApplication's report line (networkCountryReporter)
private val networkCountryReportPattern =
    Regex("""^\s*(\d+)\.(\d{3})\d*\s+(\d+)\s+(\d+)\s+[VDIWEF]\s+.*?: network country = "([a-z]*)"\s*$""")

/**
 * The network country reports in `logcat -v threadtime -v epoch` output made
 * by process [pid] at or after [sinceWallMillis], in order; every other line
 * is skipped.
 */
internal fun parseNetworkCountryReports(logcat: String, pid: Int, sinceWallMillis: Long): List<NetworkCountryReportLine> =
    logcat.lineSequence().mapNotNull { line ->
        val match = networkCountryReportPattern.matchEntire(line) ?: return@mapNotNull null
        val (seconds, millis, linePid, threadId, countryCode) = match.destructured
        val wallMillis = seconds.toLong() * 1000 + millis.toLong()
        if (linePid.toInt() != pid || wallMillis < sinceWallMillis) return@mapNotNull null
        NetworkCountryReportLine(wallMillis = wallMillis, threadId = threadId.toInt(), countryCode = countryCode)
    }.toList()

/** The system's Always-on VPN setting: the app it names, if any, and lockdown. */
internal data class AlwaysOnSetting(val packageName: String?, val lockdown: Boolean)

private val packageNamePattern = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")

/** `settings get secure always_on_vpn_app` and `... always_on_vpn_lockdown`; null when unreadable. */
internal fun parseAlwaysOnSetting(packageOutput: String, lockdownOutput: String): AlwaysOnSetting? {
    val packageName = packageOutput.trim().takeUnless { it.isEmpty() || it == "null" }
    if (packageName != null && !packageNamePattern.matches(packageName)) return null
    val lockdown = parseSettingsFlag(lockdownOutput) ?: return null
    return AlwaysOnSetting(packageName = packageName, lockdown = lockdown)
}

/** One route of the tunnel's network; `excluded` is a throw route (API 33 excludeRoute). */
internal data class TunnelRoute(val destination: InetAddress, val prefixLength: Int, val excluded: Boolean)

/** Whether `address` lies in `prefix`/`prefixLength`; families never match each other. */
internal fun prefixContains(prefix: InetAddress, prefixLength: Int, address: InetAddress): Boolean {
    val prefixBytes = prefix.address
    val addressBytes = address.address
    if (prefixBytes.size != addressBytes.size || prefixLength < 0 || prefixBytes.size * 8 < prefixLength) {
        return false
    }
    for (bit in 0 until prefixLength) {
        val mask = 0x80 ushr (bit % 8)
        if ((prefixBytes[bit / 8].toInt() and mask) != (addressBytes[bit / 8].toInt() and mask)) return false
    }
    return true
}

/**
 * Whether the tunnel's routes send `address` into the tunnel, by the longest
 * matching prefix as the kernel looks it up: no matching route, or a throw
 * route as the longest match, leaves it to the device's own network. When two
 * routes of the same length match, a capturing one wins, so an ambiguous table
 * never reads as a bypass.
 */
internal fun tunnelCaptures(routes: List<TunnelRoute>, address: InetAddress): Boolean {
    var longest = -1
    var captured = false
    for (route in routes) {
        if (!prefixContains(route.destination, route.prefixLength, address)) continue
        if (longest < route.prefixLength) {
            longest = route.prefixLength
            captured = !route.excluded
        } else if (longest == route.prefixLength && !route.excluded) {
            captured = true
        }
    }
    return captured
}

/** Addresses at both ends of the shared address space, 100.64.0.0/10 (RFC 6598). */
internal val SHARED_ADDRESS_SPACE_SAMPLES: List<InetAddress> = listOf(
    InetAddress.getByAddress(byteArrayOf(100, 64, 0, 1)),
    InetAddress.getByAddress(byteArrayOf(100, 127, 255.toByte(), 254.toByte())),
)

/** The AOSP Settings titles of the app's Always-on switches, English, with OEM spellings. */
internal val ALWAYS_ON_VPN_TITLE: Pattern = Pattern.compile("(?i)\\s*always[- ]?on vpn\\s*")
internal val LOCKDOWN_VPN_TITLE: Pattern = Pattern.compile("(?i)\\s*block connections without vpn\\s*")

/** The timing of the device checks: every wait the cases make, in one place. */
internal data class DeviceCheckSettings(
    /** a ui tag, status or screen to appear (ms) */
    val uiTimeoutMillis: Long,
    /** password sign-in through the post-login surfaces (ms) */
    val authTimeoutMillis: Long,
    /** a connect reaching the connected status (ms) */
    val connectTimeoutMillis: Long,
    /** one tap's answer: the connect button turning into disconnect, or back (ms) */
    val toggleTimeoutMillis: Long,
    /** the rapid reconnect's toggles (the crash agent's phone step: three within 20 s) */
    val rapidToggles: Int,
    /** the rapid reconnect's budget for all its toggles (ms) */
    val rapidToggleBudgetMillis: Long,
    /** how many times the stats open closes the app's screen and opens it again */
    val statsReopens: Int,
    /** the tunnel's vpn network and tun interface appearing or going away (ms) */
    val vpnSettleTimeoutMillis: Long,
    /** one public address probe; the probe's own 40 s bound answers inside it (ms) */
    val egressTimeoutMillis: Long,
    /** one reach probe's connect, and then its banner read (ms) */
    val reachConnectTimeoutMillis: Int,
    /** the binder wait for one reach probe, over its connect and read (ms) */
    val reachTimeoutMillis: Long,
    /** the system's consent prompt appearing after a connect (ms) */
    val consentPromptTimeoutMillis: Long,
    /** after a declined prompt or a disconnect, the window it must hold in (ms) */
    val holdWindowMillis: Long,
    /** airplane mode on (the crash agent's phone step: 10 s) */
    val airplaneHoldMillis: Long,
    /** connected again after airplane mode is off (the crash agent's phone step: 30 s) */
    val airplaneReconnectTimeoutMillis: Long,
    /** a settings change the shell reads back (ms) */
    val settingsTimeoutMillis: Long,
    /** the Always-on guard after a sign-out (ms) */
    val guardTimeoutMillis: Long,
    /** the interval of every poll (ms) */
    val pollMillis: Long,
)

/** A new instance on every call. */
internal fun defaultDeviceCheckSettings(): DeviceCheckSettings = DeviceCheckSettings(
    uiTimeoutMillis = 30_000L,
    authTimeoutMillis = 90_000L,
    connectTimeoutMillis = 120_000L,
    toggleTimeoutMillis = 5_000L,
    rapidToggles = 3,
    rapidToggleBudgetMillis = 20_000L,
    statsReopens = 3,
    vpnSettleTimeoutMillis = 20_000L,
    egressTimeoutMillis = 45_000L,
    reachConnectTimeoutMillis = 8_000,
    reachTimeoutMillis = 30_000L,
    consentPromptTimeoutMillis = 15_000L,
    holdWindowMillis = 10_000L,
    airplaneHoldMillis = 10_000L,
    airplaneReconnectTimeoutMillis = 30_000L,
    settingsTimeoutMillis = 15_000L,
    guardTimeoutMillis = 30_000L,
    pollMillis = 250L,
)
