package com.bringyour.network

// Whether the VPN service runs at all is the sdk's one rule for every app,
// Sdk.vpnServiceRequired (vpn_system_stop.go): provide, a connect or the kill
// switch, and none of them after a system stop until the user connects again
// (owner decision 2026-12-17). MainApplication asks it with the stop it keeps
// (VpnSystemStopState).

internal data class VpnServiceStartFacts(
    val stopRequested: Boolean,
    val startRequested: Boolean,
    val appMarkedActive: Boolean,
    val deviceRequiresVpn: Boolean,
    val redelivered: Boolean,
    val systemStart: Boolean,
    val commandCompatible: Boolean = true,
)

internal enum class VpnServiceStartDecision {
    RUN,
    STOP,
}

internal enum class VpnServiceLaunchDecision {
    ALREADY_RUNNING,
    REQUEST_VPN_PERMISSION,
    START_FOREGROUND,
}

/**
 * Whether the app runs the VPN service, at each reconcile: system Always-on,
 * the user's connect the tunnel captures for from the tap, before the device
 * has its destination (MainApplication.connectCaptureRequested: a start
 * waiting on the sdk's start gate while it reads a stale balance, or a connect
 * queued and not yet run), or the sdk's rule for the device
 * (`deviceRequiresVpn`, Sdk.vpnServiceRequired). The connect from the tap
 * counts over a system stop: the user pressed Connect. A refused start ends
 * the capture, and the stop, which only the device's own connect clears,
 * holds again.
 */
internal fun vpnServiceWanted(
    systemAlwaysOn: Boolean,
    connectCaptureRequested: Boolean,
    deviceRequiresVpn: Boolean,
): Boolean = systemAlwaysOn || connectCaptureRequested || deviceRequiresVpn

/**
 * Whether a start that needs the user's VPN consent is only for a start
 * waiting on the sdk's start gate: no connect is requested and nothing else
 * wants the VPN. Such a start does not show Android's VPN request: the gate
 * may still refuse the connect, which then opens the upgrade screen, and
 * with no consent there is nothing to capture into. The request is shown for
 * the connect the gate admits, as it was before the hold.
 */
internal fun vpnStartHoldOnly(
    startWaiting: Boolean,
    connectRequested: Boolean,
    systemAlwaysOn: Boolean,
    deviceRequiresVpn: Boolean,
): Boolean = startWaiting && !connectRequested && !systemAlwaysOn && !deviceRequiresVpn

internal const val VPN_SERVICE_START_ADOPTION_TIMEOUT_MILLIS = 10_000L
internal const val VPN_SERVICE_CLASS_NAME = "com.bringyour.network.MainService"

/**
 * Whether this cold process was brought up specifically for the VPN service.
 * Application startup can then defer SDK/device restoration until immediately
 * after MainService has met Android's foreground-promotion deadline.
 */
internal fun vpnServiceOwnsColdProcessStart(
    startIntentClassName: String?,
    runningServiceClassNames: Set<String>,
    vpnServiceClassName: String,
): Boolean =
    startIntentClassName == vpnServiceClassName ||
        vpnServiceClassName in runningServiceClassNames

/**
 * A successful startForegroundService() call is only a request to Android. If
 * no service lifecycle callback follows, optimistic app state must eventually
 * be released so a later foreground/network event can try again.
 */
internal fun vpnServiceStartAttemptTimedOut(
    expectedGeneration: Long,
    currentGeneration: Long,
    serviceActive: Boolean,
    serviceAdopted: Boolean,
): Boolean =
    expectedGeneration == currentGeneration && serviceActive && !serviceAdopted

/**
 * Retry only while a started Activity can supply Android's user-visible FGS
 * start exemption. Background retries would just repeat
 * ForegroundServiceStartNotAllowedException and can become an OEM-specific
 * crash loop.
 */
internal fun vpnServiceStartRetryEligible(
    retryRequested: Boolean,
    vpnRequired: Boolean,
    serviceActive: Boolean,
    startPending: Boolean,
    foregroundActivityAvailable: Boolean,
): Boolean =
    retryRequested &&
        vpnRequired &&
        !serviceActive &&
        !startPending &&
        foregroundActivityAvailable

/** Notification permission is intentionally absent: Android does not require it to run an FGS. */
internal fun decideVpnServiceLaunch(
    serviceActive: Boolean,
    startPending: Boolean,
    vpnPermissionRequired: Boolean,
): VpnServiceLaunchDecision = when {
    serviceActive || startPending -> VpnServiceLaunchDecision.ALREADY_RUNNING
    vpnPermissionRequired -> VpnServiceLaunchDecision.REQUEST_VPN_PERMISSION
    else -> VpnServiceLaunchDecision.START_FOREGROUND
}

/**
 * The Reconnect the user taps in the drawer's lost-tunnel state (the connect is
 * requested and the tunnel is not started; support inbox 7814). A plain launch
 * decides ALREADY_RUNNING while the service runs, before it looks at the VPN
 * permission, so when Android no longer counts this app as the prepared VPN
 * every rebuild's establish() fails and Reconnect can never bring the tunnel
 * back; only Disconnect, then Connect, asked again. The user's Reconnect asks
 * for the permission first, running service or not, and otherwise a running
 * service rebuilds its tunnel at once (MainService.rebuildTunnelNow).
 */
internal fun decideVpnServiceReconnect(
    serviceActive: Boolean,
    startPending: Boolean,
    vpnPermissionRequired: Boolean,
): VpnServiceLaunchDecision = when {
    vpnPermissionRequired -> VpnServiceLaunchDecision.REQUEST_VPN_PERMISSION
    serviceActive || startPending -> VpnServiceLaunchDecision.ALREADY_RUNNING
    else -> VpnServiceLaunchDecision.START_FOREGROUND
}

/**
 * Timing for keeping the VPN interface up. The defaults are the shipped
 * behavior; tests and callers pass their own instance to change any of them.
 */
internal data class VpnTunnelTimingSettings(
    /**
     * The Always-on guard's establish retry delay by consecutive failure; the
     * last entry repeats. Only the guard: it also holds the VPN before first
     * unlock, where no sdk object may load, and a guard that is up stays up
     * (it has no packet flow to end), so resetting on its success is sound.
     * The tunnel's own restarts follow the app's TunnelStartBackoff (sdk)
     * instead (MainApplication.tunnelStartDelayMillis). A 0 entry retries at
     * once; a 0 last entry would retry a persistent failure in a loop.
     */
    val alwaysOnGuardRetryDelaysMillis: List<Long> = listOf(250L, 1_000L, 2_000L, 5_000L, 10_000L, 30_000L),
    /**
     * How long an Always-on start waits for its connect request to take before
     * asking again. The guard holds while that connect is outstanding; 0 asks
     * again at once.
     */
    val alwaysOnConnectRetryMillis: Long = 30_000L,
    /**
     * The least time between two posts of the VPN notification
     * (VpnNotificationPosts). The system drops an app's posts past five a
     * second; 0 posts every change.
     */
    val notificationMinIntervalMillis: Long = 500L,
) {
    init {
        require(alwaysOnGuardRetryDelaysMillis.isNotEmpty()) { "alwaysOnGuardRetryDelaysMillis must not be empty" }
        require(0 <= notificationMinIntervalMillis) { "notificationMinIntervalMillis must not be negative" }
    }
}

/** Infinite retry with a bounded delay: a transient guard failure must not leave Always-on without a VPN. */
internal fun alwaysOnGuardRetryDelayMillis(settings: VpnTunnelTimingSettings, failureCount: Int): Long {
    val delays = settings.alwaysOnGuardRetryDelaysMillis
    return delays[failureCount.coerceIn(0, delays.lastIndex)]
}

/**
 * A new process starts with MainApplication.serviceActive=false even when
 * Android is redelivering the start intent for a VPN it killed. In that case
 * the restored SDK device state, plus Android's redelivery/system-start flag,
 * is the authority. An ordinary stale app intent still cannot resurrect a VPN.
 */
internal fun decideVpnServiceStart(facts: VpnServiceStartFacts): VpnServiceStartDecision {
    if (!facts.commandCompatible || facts.stopRequested || !facts.startRequested) {
        return VpnServiceStartDecision.STOP
    }
    // Android's Settings > Always-on VPN selection is an explicit system
    // policy. It remains authoritative even when the app's restored
    // connect/provide/kill-switch state would not ordinarily need a TUN.
    if (facts.systemStart) {
        return VpnServiceStartDecision.RUN
    }
    if (facts.appMarkedActive) {
        return VpnServiceStartDecision.RUN
    }
    return if (facts.redelivered && facts.deviceRequiresVpn) {
        VpnServiceStartDecision.RUN
    } else {
        VpnServiceStartDecision.STOP
    }
}

internal const val VPN_SERVICE_COMMAND_VERSION = 1

/**
 * Explicit app commands are versioned because Android can redeliver an Intent
 * across an APK replacement (or a downgrade). Legacy v0 commands remain
 * accepted; a future command is rejected instead of being misinterpreted.
 * Framework Always-on starts do not use the private app protocol.
 */
internal fun vpnServiceCommandCompatible(source: String?, version: Int): Boolean {
    return source != "app" || version in 0..VPN_SERVICE_COMMAND_VERSION
}

/**
 * Android's documented always-on detection contract is app-owned commands are
 * explicitly tagged; an untagged start is system-owned. isAlwaysOn() is an
 * additional level check on Android 10+, not the only signal, so Android 7-9
 * cold-boot starts follow the same path.
 */
internal fun vpnServiceSystemStart(source: String?, frameworkAlwaysOn: Boolean): Boolean {
    return source != "app" || frameworkAlwaysOn
}

/**
 * Hold a fail-closed interface while an always-on service has no device, or
 * while the tunnel the device wants would escape (before the always-on connect
 * is requested). Once connect is requested the capture tunnel already fails
 * closed through a provider dip and with no network; swapping in the guard
 * then would close the packet flow, blackhole the excluded apps and, when the
 * allow/deny lists differ, make Android replace the VPN network twice.
 */
internal fun vpnAlwaysOnGuardRequired(
    systemAlwaysOn: Boolean,
    deviceAvailable: Boolean,
    wouldEscape: Boolean,
): Boolean = systemAlwaysOn && (!deviceAvailable || wouldEscape)
