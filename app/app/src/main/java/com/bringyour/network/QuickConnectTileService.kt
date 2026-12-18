package com.bringyour.network

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.bringyour.sdk.Sub
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Quick Settings tile that toggles the URnetwork connection on and off.
 *
 * The tile runs in the app process, so it reads and drives the SDK [com.bringyour.sdk.DeviceLocal]
 * directly (no IPC) through [QuickConnect], the same path as the launcher shortcuts, the widgets'
 * button and the notification action: tile state mirrors `device.connectEnabled`, and a tap opens
 * a short-lived ConnectViewController to connect/disconnect exactly as the connect screen does.
 * Flipping `connectEnabled` fires the app's own connect-change listener, which starts or stops the
 * VPN service. The first-ever connect needs the system VPN consent dialog, which only an activity
 * can present, so that case hands off to the app (which completes the start via `vpnRequestStart`).
 *
 * It is an active, toggleable tile, and accessibility reads it as a switch. The system binds an
 * active tile only when the app asks ([requestListeningState]) or on a tap, never when the shade
 * opens, so the app asks whenever what the tile says may have changed ([follow]). The icon is the
 * solid connector mark in both states, as on iOS; the system tints the active tile, which is what
 * carries the state (Android 16 QPR1 tiles snap to 1x1, icon only).
 *
 * It toggles from the lock screen without unlocking, like the system's own connectivity tiles
 * (product decision, 2026-09-01). Samsung's cover screen shows only its own fixed Quick Settings,
 * so the tile is not offered there.
 */
class QuickConnectTileService : TileService() {

    companion object {
        private const val PREFS = "quick_connect_tile"
        private const val KEY_ADDED = "added"

        /** Whether the user has the tile in their Quick Settings (tracked from onTileAdded/Removed). */
        fun isAdded(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ADDED, false)

        fun setAdded(context: Context, added: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ADDED, added).apply()
        }

        /**
         * The thread the status bar's listening requests are made on, one at a
         * time in order (requestUpdate). Replaced only by the JVM tests.
         */
        internal var listeningRequests: Executor = Executors.newSingleThreadExecutor { work ->
            Thread(work, "tile-listening").apply { isDaemon = true }
        }

        /**
         * Ask the system to bind the tile so it re-renders (an active tile is
         * not bound otherwise). The request is a binder call to the status
         * bar, which waited seconds on a busy system server on the main thread
         * (Play Android vitals, 60 days to 12-05: ANRs in
         * requestTileServiceListeningState under requestUpdate, factury
         * crash/android A17): it is made off the caller's thread, on
         * [listeningRequests]. Any thread.
         */
        fun requestUpdate(context: Context) {
            val target = context.applicationContext ?: context
            listeningRequests.execute {
                runCatching {
                    requestListeningState(target, ComponentName(target, QuickConnectTileService::class.java))
                }
            }
        }

        /** What the tile last said in this process, null before it said anything. Main thread. */
        var renderedStatus: com.bringyour.network.ui.connect.QuickConnectStatus? = null
            private set

        /**
         * The location the tile last named in the sdk's no post-quantum exits notice, in place
         * of its status's line; null while it named none. Main thread.
         */
        var renderedPostQuantumUnavailable: String? = null
            private set

        /**
         * Keeps the tile saying the current status for the life of the process: follows the
         * device, its window, its tunnel and its no post-quantum exits notice, and asks the
         * system to show the tile again when they change what it says (QuickConnectTileRefresh).
         * An active tile stops listening right after it answers a request, so its own listeners
         * miss them. Call once, main thread.
         */
        fun follow(app: MainApplication) {
            val mainHandler = Handler(Looper.getMainLooper())
            val refresh = QuickConnectTileRefresh(
                post = { mainHandler.post(it) },
                status = { QuickConnect.status(app) },
                rendered = { renderedStatus },
                placed = { isAdded(app) },
                requestUpdate = { requestUpdate(app) },
                postQuantumUnavailable = { QuickConnect.postQuantumUnavailable(app, it) },
                renderedPostQuantumUnavailable = { renderedPostQuantumUnavailable },
            )
            // main thread: each device's subscriptions replace the last one's
            var subs: List<Sub> = listOf()
            app.deviceManager.addDeviceChangeListener { device ->
                mainHandler.post {
                    subs.forEach { it.close() }
                    subs = listOfNotNull(
                        device?.addWindowStatusChangeListener { refresh.changed() },
                        device?.addTunnelChangeListener { refresh.changed() },
                        device?.addPostQuantumUnavailableChangeListener { refresh.changed() },
                    )
                    // a sign in or out, and the first device of the process
                    refresh.deviceChanged()
                }
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    // between onStartListening and onStopListening
    private var listening = false
    private var connectSub: Sub? = null
    // the window and the tunnel, which decide whether the subtitle says
    // connected, and the sdk's no post-quantum exits notice, which takes its
    // connecting or couldn't connect line
    private var statusSubs: List<Sub> = listOf()
    // re-rendered only when what the subtitle says changes, with one check
    // pending at a time: the window reports each provider's evaluation, a
    // burst of reports while the shade is open
    private val statusCheck = CoalescedPost(post = { mainHandler.post(it) }) {
        val status = QuickConnect.status(app)
        if (status != renderedStatus ||
            QuickConnect.postQuantumUnavailable(app, status) != renderedPostQuantumUnavailable
        ) {
            render()
        }
    }

    private val app: MainApplication
        get() = applicationContext as MainApplication

    override fun onTileAdded() {
        super.onTileAdded()
        setAdded(this, true)
        com.bringyour.network.analytics.ClientEvents.widgetAdded(com.bringyour.network.analytics.ClientEvents.WIDGET_QUICK_SETTINGS)
        // an active tile shows the manifest defaults until it is bound once
        requestUpdate(this)
    }

    override fun onTileRemoved() {
        setAdded(this, false)
        super.onTileRemoved()
    }

    override fun onStartListening() {
        super.onStartListening()
        listening = true
        // a process started for the tile restores the device after the sdk's
        // startup (MainApplication's applicationStartup): until then the tile
        // keeps what it showed, and it subscribes once the device is there
        app.whenApplicationStateReady(null) {
            if (listening) {
                listenToDevice()
            }
        }
    }

    // keep the tile live while it listens, mostly after a tap; an active tile
    // stops listening once it answers a request, and follow keeps it current
    // between
    private fun listenToDevice() {
        connectSub?.close()
        connectSub = app.device?.addConnectChangeListener {
            mainHandler.post { render() }
        }
        statusSubs.forEach { it.close() }
        statusSubs = listOfNotNull(
            app.device?.addWindowStatusChangeListener { statusCheck.request() },
            app.device?.addTunnelChangeListener { statusCheck.request() },
            app.device?.addPostQuantumUnavailableChangeListener { statusCheck.request() },
        )
        render()
        // the start gate decides a tap on a fresh balance: read it while the
        // shade is open so the tap rarely has to wait for the gate's own read
        if (!QuickConnect.isConnected(app)) {
            app.refreshAccountBalanceIfStale()
        }
    }

    override fun onStopListening() {
        listening = false
        connectSub?.close()
        connectSub = null
        statusSubs.forEach { it.close() }
        statusSubs = listOf()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        // a tap decides on the device: in a process just started for the tile
        // it toggles once the startup has restored the device, without holding
        // the main thread (MainApplication's applicationStartup). Locked too:
        // no unlock first (product decision, 2026-09-01)
        app.whenApplicationStateReady(null) {
            toggle()
        }
    }

    private fun toggle() {
        QuickConnect.toggle(app, source = "tile") { result ->
            // the decided state: also a refused start's off, before the upgrade screen
            render()
            when (result) {
                QuickConnect.Result.APPLIED -> {}
                QuickConnect.Result.NEEDS_CONSENT,
                QuickConnect.Result.NEEDS_APP,
                QuickConnect.Result.NEEDS_UPGRADE -> openApp()
            }
        }
        // a start waiting on its balance shows connecting from the tap
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val configured = QuickConnect.isConfigured(app)
        val shown = if (configured) QuickConnect.shown(app) else com.bringyour.network.ui.connect.QuickConnectShown.OFF
        tile.state = if (shown == com.bringyour.network.ui.connect.QuickConnectShown.OFF) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_quick_on)
        tile.label = getString(R.string.app_name)
        // connected only once it is, with the tunnel up; else the connect
        // screen's connecting, couldn't connect or tunnel down line, the
        // first two taken by the sdk's no post-quantum exits notice while it
        // holds, as on the connect screen
        val status = QuickConnect.status(app)
        val postQuantumUnavailable = QuickConnect.postQuantumUnavailable(app, status)
        renderedStatus = status
        renderedPostQuantumUnavailable = postQuantumUnavailable
        val subtitle = if (postQuantumUnavailable != null) {
            getString(R.string.post_quantum_no_exits, postQuantumUnavailable)
        } else {
            getString(com.bringyour.network.ui.connect.quickConnectStatusText(status))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.stateDescription = subtitle
        }
        tile.updateTile()
    }

    /**
     * Hands the user to the app from a tap's result, which comes after the
     * wait for the startup and a connect's wait for its balance. Before API
     * 34 the tile starts the app itself, a start the system may refuse
     * (ActivityStart): the refusal is logged, and the tap's request has been
     * applied. From API 34 the system starts the pending intent.
     */
    private fun openApp() {
        val launch = QuickConnect.launchAppIntent(this) ?: return
        ActivityStart.start(launch, ActivityStart.logRefusal("the app's start from the tile")) { intent ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // startActivityAndCollapse(Intent) throws on API 34+; the PendingIntent overload is required
                val pending = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }
}
