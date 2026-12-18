package com.bringyour.network

import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.bringyour.network.ui.connect.SdkConnectDevice
import com.bringyour.network.ui.connect.connectRequested
import com.bringyour.network.ui.connect.runOnDevice

/**
 * The one connect/disconnect path behind every quick connect surface: the
 * Quick Settings tile, the launcher shortcuts, the widgets' button and the
 * notification action. It mirrors what the connect screen does — a
 * short-lived ConnectViewController connecting to the saved location (else
 * the best available provider) or disconnecting — and flipping
 * `connectEnabled` is what starts or stops the VPN service through the app's
 * own connect-change listener.
 *
 * Everything runs in the app process next to the SDK, so there is no IPC and
 * no shared intent record to keep: the SDK local state the connect screen
 * reads is the same one these surfaces write. The connect or disconnect runs
 * on the connect command queue with the connect screen's, off the main thread
 * and in tap order (ConnectCommands), and until it has run the surfaces show
 * what it asks for.
 *
 * A connect goes through the same start connect gate as the connect screen,
 * the sdk's (StartConnect): out of balance it does not start the tunnel and
 * the surface opens the upgrade screen, also after the user disconnected a
 * held connection. The sdk may first read a fresh balance, so the result is
 * delivered to a callback (main thread), and the surfaces show connecting
 * meanwhile: a tap on the connecting tile or widget button ends the wait. A
 * connection already requested is left as is and never waits on the gate.
 *
 * A connect's result also waits for Android's answer to whether the app's VPN
 * still needs the user's consent (VpnService.prepare, a binder call), asked
 * off the main thread on the VPN start queue in order with the app's own
 * starts (askQuickConnectConsent).
 */
object QuickConnect {

    enum class Result {
        /** The request was applied. */
        APPLIED,
        /**
         * The request was applied, but the first-ever connect needs the system
         * VPN consent dialog, which only an activity can show: open the app so
         * it finishes starting the tunnel (`vpnRequestStart`).
         */
        NEEDS_CONSENT,
        /** Logged out, or the device is not initialized yet: only the app can help. */
        NEEDS_APP,
        /**
         * Out of balance: the connect was not started. The upgrade screen is
         * requested; the surface opens the app to show it.
         */
        NEEDS_UPGRADE,
    }

    /** The app has a signed-in device to drive. */
    fun isConfigured(app: MainApplication): Boolean = app.device != null

    /**
     * The tile's notion of "on": the user asked for a connection, also by a
     * command the queue has not run yet.
     */
    fun isConnected(app: MainApplication): Boolean =
        app.device?.let { app.connectCommands.connectRequested(SdkConnectDevice(it)) } == true

    /**
     * What the tile's subtitle and the dashboard widget's title say about the
     * connection: connected only once the window holds its providers and the
     * tunnel is up, else connecting, couldn't connect or the tunnel down, as
     * the connect screen says it (quickConnectStatus). Reads the device: any
     * thread.
     */
    internal fun status(app: MainApplication): com.bringyour.network.ui.connect.QuickConnectStatus {
        val device = app.device ?: return com.bringyour.network.ui.connect.QuickConnectStatus.NOT_SIGNED_IN
        val pending = app.connectCommands.pending(device)
        val windowStatus = device.windowStatus
        return com.bringyour.network.ui.connect.quickConnectStatus(
            configured = true,
            requested = pending ?: device.connectEnabled,
            startWaiting = app.startConnect.waiting,
            connectQueued = pending == true,
            minSatisfied = windowStatus?.minSatisfied == true,
            failed = windowStatus?.failed == true,
            addedProviderCount = (windowStatus?.providerStateAdded ?: 0L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            locationProviderCount = device.connectLocation?.providerCount ?: 0,
            tunnelStarted = device.tunnelStarted,
        )
    }

    /**
     * The selected location's name while the sdk says it has no
     * post-quantum exits right now (Device.getPostQuantumUnavailable) and
     * `status` is connecting or couldn't connect, whose line the notice
     * takes (postQuantumUnavailableShows); null otherwise. The tile's
     * subtitle and the dashboard widget's title then say "No post-quantum
     * exits in <location> right now", the location named as the connect
     * screen names it. Reads the device: any thread.
     */
    internal fun postQuantumUnavailable(
        app: MainApplication,
        status: com.bringyour.network.ui.connect.QuickConnectStatus,
    ): String? {
        if (!com.bringyour.network.ui.connect.postQuantumUnavailableShows(status)) return null
        return app.device?.postQuantumUnavailable?.let { it.location?.name ?: "" }
    }

    /** What the surfaces show: on, connecting while a start waits on its balance, or off. */
    internal fun shown(app: MainApplication): com.bringyour.network.ui.connect.QuickConnectShown =
        com.bringyour.network.ui.connect.quickConnectShown(
            connectEnabled = isConnected(app),
            startWaiting = app.startConnect.waiting,
        )

    /** Connecting shows as on: a tap on it is the user's disconnect, which ends the wait. */
    fun toggle(app: MainApplication, source: String, onResult: (Result) -> Unit) =
        setConnected(
            app,
            connect = shown(app) == com.bringyour.network.ui.connect.QuickConnectShown.OFF,
            source = source,
            onResult = onResult,
        )

    fun setConnected(app: MainApplication, connect: Boolean, source: String, onResult: (Result) -> Unit) {
        val device = app.device ?: return onResult(Result.NEEDS_APP)
        app.startConnect.request(
            connectEnabled = app.connectCommands.connectRequested(SdkConnectDevice(device)),
            connect = connect,
            gesture = com.bringyour.network.ui.connect.StartGateValues.GESTURE_TRAY,
            apply = { blocked -> apply(app, connect, blocked, source) },
            // a newer connect, a disconnect or a sign out ended this start:
            // nothing to open
            ended = { now(Result.APPLIED) },
            onResult = { answer -> answer.deliver(onResult) },
        )
    }

    /**
     * A request's result for its surface, handed to it once on the main
     * thread: at once ([now]), or for a connect once Android has answered the
     * consent check ([afterConsentCheck]).
     */
    private fun interface Answer {
        fun deliver(onResult: (Result) -> Unit)
    }

    /** A result known at once. */
    private fun now(result: Result) = Answer { onResult -> onResult(result) }

    /**
     * A connect's result: NEEDS_CONSENT while the app's VPN still needs the
     * user's consent, else APPLIED, asked off the main thread on the VPN
     * start queue (askQuickConnectConsent).
     */
    private fun afterConsentCheck(app: MainApplication) = Answer { onResult ->
        askQuickConnectConsent(
            queue = app.vpnStartQueue,
            prepare = { VpnService.prepare(app) },
            onFailure = { e -> android.util.Log.e("QuickConnect", "VPN consent check failed: ${e.message}", e) },
            onResult = onResult,
        )
    }

    private fun apply(app: MainApplication, connect: Boolean, startConnectBlocked: Boolean, source: String): Answer {
        val device = app.device ?: return now(Result.NEEDS_APP)
        val connectDevice = SdkConnectDevice(device)
        val step = com.bringyour.network.ui.connect.quickConnectStep(
            connectEnabled = app.connectCommands.connectRequested(connectDevice),
            connect = connect,
            startConnectBlocked = startConnectBlocked,
        )
        if (com.bringyour.network.ui.connect.quickConnectClearsBalanceRecovery(connect, step)) {
            // the user's own connect or disconnect replaces any wait, also a
            // disconnect with nothing connected (a tap on the connecting tile)
            app.clearBalanceRecovery()
        }
        when (step) {
            com.bringyour.network.ui.connect.QuickConnectStep.NONE ->
                return if (connect) afterConsentCheck(app) else now(Result.APPLIED)
            com.bringyour.network.ui.connect.QuickConnectStep.UPGRADE -> {
                android.util.Log.i("QuickConnect", "connect from $source blocked: insufficient balance")
                // the connect waits on the balance and is retried once it is back
                app.startConnectBlocked(device.connectLocation)
                return now(Result.NEEDS_UPGRADE)
            }
            com.bringyour.network.ui.connect.QuickConnectStep.CONNECT,
            com.bringyour.network.ui.connect.QuickConnectStep.DISCONNECT -> {}
        }
        // to the saved location, else the best available provider, read with
        // the command on the queue
        app.connectCommands.runOnDevice(connectDevice, connect)
        android.util.Log.i("QuickConnect", "${if (connect) "connect" else "disconnect"} from $source")
        return if (connect) afterConsentCheck(app) else now(Result.APPLIED)
    }

    /** The app's launcher intent, for the surfaces that must hand off to it. */
    fun launchAppIntent(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
