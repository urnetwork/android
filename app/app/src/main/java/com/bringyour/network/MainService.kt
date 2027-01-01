    package com.bringyour.network

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.IpPrefix
import android.net.ConnectivityManager
import android.net.Network
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.OsConstants.AF_INET
import android.system.OsConstants.AF_INET6
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.bringyour.network.ui.components.tunnelLevelDepths
import com.bringyour.network.ui.components.tunnelLevelIcon
import com.bringyour.network.ui.connect.transportDelayUi
import com.bringyour.network.ui.connection_region.CantReachPrompt
import com.bringyour.network.ui.device_clock.DeviceClockMessage
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SplitTunnelAdapter
import com.bringyour.sdk.SplitTunnelEnforcement
import com.bringyour.sdk.SplitTunnelPlan
import com.bringyour.sdk.Sub
import com.bringyour.sdk.WindowStatus
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.BridgeRouteList

    // see https://developer.android.com/develop/connectivity/vpn
    @SuppressLint("VpnServicePolicy")
    class MainService : VpnService() {
    companion object {
        const val NOTIFICATION_ID = 101
        const val NOTIFICATION_CHANNEL_ID = "urnetwork"
        // ALWAYS_ON_GUARD_MTU, ESCAPE_FALLBACK_ADDRESS and
        // ESCAPE_FALLBACK_ADDRESS_IPV6 live with the builder configuration
        // (VpnTunnelBuilder.kt). The apps Android once bypassed with no rule
        // are the sdk's default bypass rules now, which the app rules screen
        // shows (LocalState.MigrateSplitTunnelRules)
    }



    // clientIpv4 (the TUN interface address) is sourced at tunnel-build time from the
    // SDK device's tunnelLocalAddress() (reserved from connect's pool); see updatePfd.
    val clientIpv4PrefixLength = 32
    // static fallback for when the sdk device is unavailable; the builder dns
    // normally comes from the device (see `tunnelDnsServers`). matches the SDK
    // Fallback tunnel DNS identity for the unlikely interval where no SDK device
    // is available. This is not the upstream resolver: UpgradeMux claims plain
    // :53 and resolves over DoH. Normally tunnelDnsServers() returns the device's
    // configured DnsUpgradeMaskAddress. The fallback belongs to URnetwork's
    // 65.49.70.64/27 public subnet and stands in for the UpgradeMux; it is not
    // an upstream DNS resolver.
    val dnsIpv4s = listOf("65.49.70.65")
    // The IPv6 counterpart of dnsIpv4s: the SDK's IPv6 upgrade-mask stand-in
    // (Sdk.DefaultTunnelDnsAddressIpv6), which UpgradeMux claims on :53 exactly
    // like the IPv4 mask. Not an upstream resolver either.
    val dnsIpv6s = listOf("2001:db8::65:49:70:65")

    // Diagnostics that support needs from "send feedback with logs": logcat plus
    // the sdk log, which is what feedback uploads (see AppDiagnosticLog). The sdk
    // writer runs only when called, so holding it loads no SDK code.
    private val diagnosticLog = AppDiagnosticLog(
        logcat = { Log.i(TAG, it) },
        sdkLog = { tag, line -> Sdk.logAppInfo(tag, line) },
    )

    //    private var pfd: ParcelFileDescriptor? = null
    private var packetFlow: PacketFlow? = null

    // Called on the main thread at explicit diagnostic begin/end only.
    internal fun hasPacketFlowForDiagnostic(): Boolean = packetFlow != null

    // Cold main-thread fence after logout. Retained done-posts see packetFlow
    // null; canceled configuration retries and detached device cannot rebuild.
    internal fun requireNoIoLoopForDiagnostic() {
        check(Looper.myLooper() == mainLooper) { "native-loop fence off main thread" }
        check(packetFlow == null && boundDevice == null) { "native-loop construction still owned" }
        check(tunnelRetryKind != TunnelRetryKind.CONFIGURATION) { "native-loop retry still owned" }
    }
    private var alwaysOnGuardPfd: ParcelFileDescriptor? = null
    // The held interface (VpnPacketFlowConfiguration.held): established in
    // its capture mode for the user's connect before the device has its
    // destination, with no packet flow, so the traffic it captures waits in
    // it unread. Its packet flow starts on it once the device has its
    // destination (startHeldPacketFlow). Never set together with packetFlow.
    private var heldTunnelPfd: ParcelFileDescriptor? = null
    private var boundDevice: DeviceLocal? = null
    private var foregroundStarted: Boolean = false
    private var foregroundPromotionSucceeded: Boolean = false
    private var stopping: Boolean = false
    private val mainHandler by lazy(LazyThreadSafetyMode.NONE) { Handler(mainLooper) }

    private var deviceOfflineSub: Sub? = null
    private var windowStatusChangeSub: Sub? = null
    /** Rebuilds the TUN when the kill switch (routeLocal) toggles. */
    private var routeLocalSub: Sub? = null
    /** Rebuilds the TUN when a connect request starts or stops. */
    private var connectChangeSub: Sub? = null
    /** Refreshes the notification when the selected exit changes. */
    private var connectLocationSub: Sub? = null
    // the sdk's split tunnel enforcement for the bound device: it derives the
    // app sets from the rules and hands each changed plan to this adapter
    private var splitTunnelEnforcement: SplitTunnelEnforcement? = null
    // the plan's apps as the system has them, read off the main thread
    // (TunnelApps). Used only with MainApplication, as tunnelEstablish is
    private val tunnelApps by lazy(LazyThreadSafetyMode.NONE) {
        TunnelAppsReader(
            queue = (application as MainApplication).vpnStartQueue,
            read = ::readTunnelApps,
            onRead = ::applyTunnelApps,
            later = { retry -> Handler(mainLooper).postDelayed(retry, TUNNEL_APPS_RETRY_MILLIS) },
        )
    }
    // the rules, for a change that makes no new plan (TunnelAppsReader.rulesChanged)
    private var blockActionOverridesSub: Sub? = null
    private var dnsResolverSettingsSub: Sub? = null
    private var connected: Boolean = false
    private var providerCount: Long = 0
    // the window status the notification says, with providerCount
    private var windowMinSatisfied: Boolean = false
    private var windowFailed: Boolean = false
    // the window's last diagnosis (WindowStatus.stallReason), for the sdk's
    // can't-reach and device clock rules on a signed-in connect
    // (CantReachPrompt.reportStall, DeviceClockMessage.reportWindowStatus)
    private var windowStallReason: String = ""
    /** Refreshes the notification when the tunnel starts or stops. */
    private var tunnelChangeSub: Sub? = null
    /** Says in the notification when the connection is slow (apple/DELAY.md §7.2). */
    private var transportDelaySub: Sub? = null

    // the routes to the network's own devices, as the bound device last told them
    // null while a device's first ones are read on the start queue
    private var bridgeRoutes: List<String>? = emptyList()
    private var bridgeRoutesSub: Sub? = null
    /**
     * Refreshes the notification when the sdk's notice that the selected
     * location has no post-quantum exits comes, goes or names another
     * location.
     */
    private var postQuantumUnavailableSub: Sub? = null
    // the slow internet dwell (SlowInternetNoticePolicy), main thread only
    private var slowInternetNotice = SlowInternetNotice()
    // the phone's sleep between its observations, which is not slow time
    private val phoneSleep = PhoneSleep(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis())
    // observes the dwell again when it can change with no new report, or its
    // numbers are due a refresh
    private val slowInternetCheck = Runnable { updateSlowInternetNotice() }
    // the slow content's large icons by level, 0 for back to normal, made once
    private val tunnelLargeIcons = arrayOfNulls<Bitmap>(tunnelLevelDepths.size + 1)
    // what the notification last posted says, main thread only
    private val notificationPosts by lazy(LazyThreadSafetyMode.NONE) {
        // the platform's own Application in a restricted process (onCreate)
        val settings = (application as? MainApplication)?.vpnTunnelTimingSettings ?: VpnTunnelTimingSettings()
        VpnNotificationPosts(settings.notificationMinIntervalMillis)
    }
    // posts a content that waited its turn
    private val foregroundNotificationUpdate = Runnable { updateForegroundNotification() }
    // made once: making one is a call to the system too
    private val contentPendingIntent: PendingIntent by lazy(LazyThreadSafetyMode.NONE) {
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
    private val disconnectPendingIntent: PendingIntent by lazy(LazyThreadSafetyMode.NONE) {
        PendingIntent.getBroadcast(
            this,
            1,
            Intent(this, NotificationDisconnectReceiver::class.java)
                .setAction(NotificationDisconnectReceiver.ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    // Committed only after Builder.establish() succeeds. A failed seamless
    // handover must remain visibly unapplied so the next listener/recovery
    // callback retries it.
    private var appliedTunnelConfiguration: VpnPacketFlowConfiguration? = null

    // The tunnel's Builder.establish(), a binder call that can wait seconds on
    // a busy system server: it runs on the application's VPN start queue, off
    // the main thread and in the order asked, and its answer is applied here
    // on the main thread (updatePfd). A stop closes the descriptor of an
    // establish in flight as it returns; the Always-on guard supersedes it
    // (VpnTunnelEstablish). Used only with MainApplication: a restricted
    // process has none (onCreate) and never starts a tunnel.
    private val tunnelEstablish by lazy(LazyThreadSafetyMode.NONE) {
        VpnTunnelEstablish<VpnPacketFlowConfiguration, ParcelFileDescriptor>(
            (application as MainApplication).vpnStartQueue,
        )
    }

    // the pinned apps by uid currently installed as the flow-owner lookup,
    // used to skip reinstalling an identical one (see applyPinnedAppLookup)
    private var appliedPinnedByUid: Map<Int, String>? = null

    @Volatile
    private var closeMonitorStarted: Boolean = false

    private val closeMonitorGeneration = java.util.concurrent.atomic.AtomicLong(0)

    private enum class TunnelRetryKind {
        CONFIGURATION,
        ALWAYS_ON_GUARD,
    }

    private var tunnelRetryKind: TunnelRetryKind? = null
    private var tunnelRetryConfiguration: VpnPacketFlowConfiguration? = null
    private var tunnelRetryRunnable: Runnable? = null
    // the Always-on guard's failures in a row (alwaysOnGuardRetryDelayMillis);
    // the tunnel's own restarts follow the app's TunnelStartBackoff
    private var alwaysOnGuardRetryFailureCount = 0

        private var offline: Boolean = false


    override fun onCreate() {
        super.onCreate()
        // In a process the system started in restricted mode, for a full
        // backup or restore, the application is the platform's own
        // Application, not MainApplication, and the service has nothing to
        // run on: it promotes, as it must, and stops. The cast threw here, and
        // again in the catch below (Play Android vitals, 28 days to 12-01:
        // MainService.onCreate ClassCastException).
        val app = application as? MainApplication
        // startForegroundService() gives the service only a few seconds to
        // promote. Do it at the first service lifecycle callback, before SDK
        // admission, device attachment, TUN construction, or OEM scheduling
        // can consume that deadline.
        foregroundPromotionSucceeded = try {
            promoteToForeground("Starting…")
            if (app == null) {
                Log.w(TAG, "[service] no app state in a restricted process: stop")
                stopSelf()
                false
            } else {
                app.vpnServiceDidEnterForeground()
                // promoted: the sdk's startup may begin now, on its own thread,
                // so the start command waits less for it
                app.startApplicationState()
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "[service] foreground promotion failed: ${e.message}", e)
            app?.vpnServiceDidNotStart(this)
            stopSelf()
            false
        }
    }

    override fun onStartCommand(intent : Intent?, flags: Int, startId : Int): Int {
        // no app state in a restricted process (onCreate)
        val app = application as? MainApplication

        if (app == null || !foregroundPromotionSucceeded) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val stop = intent?.getBooleanExtra("stop", false) ?: false
        val start = intent?.getBooleanExtra("start", true) ?: false
        if (stopping) {
            // a start right after a stop, before the system let go of this
            // instance: onCreate does not run again, and the start still owes
            // its promotion. The app's retry makes it anew
            answerStartWhileStopping(
                promote = { promoteToForeground("Starting…") },
                leaveForeground = ::stopForegroundNotification,
                stopForThisStart = { stopSelf(startId) },
                startWanted = { start && !stop && app.vpnServiceStartStillWanted() },
                handBack = { app.vpnServiceDidNotStart(this) },
            )?.let { e -> Log.e(TAG, "[service] promotion while stopping failed: ${e.message}", e) }
            return START_NOT_STICKY
        }
        val redelivered =
            flags and android.app.Service.START_FLAG_REDELIVERY != 0 ||
                flags and android.app.Service.START_FLAG_RETRY != 0
        val source = intent?.getStringExtra("source")
        val frameworkAlwaysOn =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching { isAlwaysOn }.getOrDefault(false)
        val systemStart = vpnServiceSystemStart(source, frameworkAlwaysOn)
        val commandVersion = intent?.getIntExtra("command_version", 0) ?: 0
        val commandCompatible = vpnServiceCommandCompatible(source, commandVersion)
        when (
            decideDirectBootServiceStart(
                credentialStorageUnlocked = isCredentialStorageUnlocked(),
                stopRequested = stop,
                startRequested = start,
                systemStart = systemStart,
                commandCompatible = commandCompatible,
            )
        ) {
            DirectBootServiceDecision.STOP -> {
                Log.i(
                    TAG,
                    "[service] reject pre-unlock start stop=$stop start=$start " +
                        "systemStart=$systemStart commandCompatible=$commandCompatible",
                )
                app.vpnServiceDidNotStart(this, retryRequested = false)
                stop()
                return START_NOT_STICKY
            }
            DirectBootServiceDecision.HOLD_ALWAYS_ON_GUARD -> {
                return holdDirectBootAlwaysOnGuard(app)
            }
            DirectBootServiceDecision.USE_CREDENTIAL_STATE -> Unit
        }
        val command = StartCommand(
            stop = stop,
            start = start,
            redelivered = redelivered,
            systemStart = systemStart,
            commandCompatible = commandCompatible,
        )
        if (app.isApplicationStateReady) {
            return startCommand(app, command)
        }
        // On a cold system-owned VPN launch, MainApplication deliberately
        // defers gomobile/device restoration until this service has met the
        // foreground deadline; onCreate then started the sdk's part on its own
        // thread. The command is decided once the state is there, and the main
        // thread does not wait for it here: on a slow phone that alone passed
        // the service's deadline (Play Android vitals, 60 days to 12-02).
        // Until then the start counts as accepted: a process that dies first
        // has it delivered again, and decides it then.
        app.whenApplicationStateReady(null) {
            // stopped, revoked or destroyed meanwhile: there is nothing to start
            if (!stopping) startCommand(app, command)
        }
        return START_REDELIVER_INTENT
    }

    /** A start command as its intent was delivered. */
    private class StartCommand(
        val stop: Boolean,
        val start: Boolean,
        val redelivered: Boolean,
        val systemStart: Boolean,
        val commandCompatible: Boolean,
    )

    /** Decides a start command on the restored state and carries it out; what onStartCommand answers. */
    private fun startCommand(app: MainApplication, command: StartCommand): Int {
        val systemStart = command.systemStart
        // Read restored SDK state once. A listener can change the device state
        // while Android is delivering this command; the admission decision and
        // its diagnostic must describe the same snapshot.
        val deviceRequiresVpn = app.restoredVpnServiceRequired()
        val decision = decideVpnServiceStart(
            VpnServiceStartFacts(
                stopRequested = command.stop,
                startRequested = command.start,
                appMarkedActive = app.serviceActive,
                deviceRequiresVpn = deviceRequiresVpn,
                redelivered = command.redelivered,
                systemStart = systemStart,
                commandCompatible = command.commandCompatible,
            ),
        )

        if (decision == VpnServiceStartDecision.STOP) {
            Log.i(
                TAG,
                    "[service]reject start stop=${command.stop} start=${command.start} " +
                    "redelivered=${command.redelivered} " +
                    "systemStart=$systemStart appActive=${app.serviceActive} " +
                    "deviceRequiresVpn=$deviceRequiresVpn",
            )
            if (app.service?.get() !== this) {
                app.vpnServiceDidNotStart(this, retryRequested = false)
            }
            stop()
            // A stop/stale intent must not itself be retained for another
            // redelivery. START_REDELIVER_INTENT is only for a service we
            // actually accepted and intend Android to restore.
            return START_NOT_STICKY
        }

        if (app.service?.get() != this) {
            app.service?.get().let { currentService ->
                if (currentService != this) {
                    currentService?.stop()
                }
            }
            app.vpnServiceDidStart(this, systemStart)

//            val offline = intent.getBooleanExtra("offline", false)

            // the tunnel first (attachToCurrentDevice asks its establish),
            // then the notification's post, a call to the system
            attachToCurrentDevice()
            if (app.device == null && systemStart) {
                establishAlwaysOnGuard()
            }

            try {
                updateForegroundNotification()
            } catch (e: Exception) {
                // Promotion already succeeded in onCreate. A later cosmetic
                // notification update must not tear down a working VPN.
                Log.e(TAG, "[service] foreground notification update failed: ${e.message}", e)
            }
            startCloseMonitor()
        } else {
            // Duplicate delivery (including a redelivery racing the app's own
            // reconcile): adopt the exact instance and update notification
            // policy in place without rebuilding the TUN.
            app.vpnServiceDidStart(this, systemStart)
            runCatching { updateForegroundNotification() }
                .onFailure { Log.e(TAG, "[service] foreground notification update failed", it) }
            onDeviceAvailable()
            if (app.device == null && systemStart) {
                establishAlwaysOnGuard()
            }
        }

        // see https://developer.android.com/reference/android/app/Service#START_REDELIVER_INTENT
        return START_REDELIVER_INTENT
    }

    /**
     * Adopt only Android's system-owned Always-on start before first unlock.
     * No SDK object, credential encrypted file, or account preference is read.
     */
    private fun holdDirectBootAlwaysOnGuard(app: MainApplication): Int {
        val newlyAdopted = app.service?.get() !== this
        if (newlyAdopted) {
            app.service?.get()?.let { currentService ->
                if (currentService !== this) currentService.stop()
            }
        }
        app.vpnServiceDidStartDirectBoot(this)
        runCatching { updateForegroundNotification() }
            .onFailure { Log.e(TAG, "[service] Direct Boot notification update failed", it) }
        establishAlwaysOnGuard()
        if (newlyAdopted) startCloseMonitor()
        Log.i(TAG, "[service] holding fail-closed Always-on guard until user unlock")
        return START_REDELIVER_INTENT
    }

    private fun attachToCurrentDevice() {
        val app = application as MainApplication
        val currentDevice = app.device ?: return
        if (boundDevice === currentDevice) {
            // the tunnel first: its establish runs off the main thread, and
            // the notification's post, a call to the system, is not on the
            // way from the user's Connect to it
            reconcilePfd()
            // the dwell's timer stands still while the phone sleeps: a check
            // that came due then runs as it wakes (requestTunnelReconcile)
            updateSlowInternetNotice(notify = false)
            updateForegroundNotification()
            return
        }

        detachDeviceBindings(closePacketFlow = false)
        boundDevice = currentDevice
        providerCount = currentDevice.windowStatus?.providerStateAdded ?: 0L
        connected = 0 < providerCount

        fun currentOffline(): Boolean =
            currentDevice.offline && !currentDevice.vpnInterfaceWhileOffline
        offline = currentOffline()

        deviceOfflineSub = currentDevice.addOfflineChangeListener { _, _ ->
            Handler(mainLooper).post {
                if (boundDevice !== currentDevice) return@post
                val nextOffline = currentOffline()
                if (offline != nextOffline) {
                    offline = nextOffline
                    reconcilePfd()
                }
            }
        }

        fun updateWindowStatus(windowStatus: WindowStatus) {
            providerCount = windowStatus.providerStateAdded
            windowMinSatisfied = windowStatus.minSatisfied
            windowFailed = windowStatus.failed
            // Signed in, a window whose diagnosis turns to the platform being
            // unreachable offers the connection region picker, as a failed api
            // call does and as Windows did alone (the sdk's CantReachOnStall;
            // support inbox 7956, 7973). Once per turn, never the region itself.
            val stallReason = windowStatus.stallReason ?: ""
            CantReachPrompt.shared.reportStall(windowStallReason, stallReason)
            // On a device whose clock is wrong the diagnosis is device-clock-wrong
            // instead: the device clock message shows in the prompt's place, once
            // per turn (the sdk's DeviceClockWrongOnStall), and connected, as a
            // banner while the window status says the clock is wrong
            DeviceClockMessage.shared.reportWindowStatus(
                windowStallReason,
                stallReason,
                windowStatus.deviceClockWrong,
                windowStatus.deviceClockSkewMillis,
            )
            windowStallReason = stallReason
            connected = 0 < providerCount
            // connected: URnetwork was reached, and any can't-reach prompt is over
            CantReachPrompt.shared.noteConnection(connected, stallReason)
            updateForegroundNotification()
            reconcilePfd()
        }
        // Every provider's evaluation is a change of the window's status: a
        // connecting window reports many a second, and a run was posted for
        // each, which read the device's configuration and posted the
        // notification. One pending run takes the newest status.
        val newestWindowStatus = AtomicReference<WindowStatus>(null)
        val windowStatusUpdate = CoalescedPost(post = { mainHandler.post(it) }) {
            val windowStatus = newestWindowStatus.getAndSet(null)
            if (windowStatus != null && boundDevice === currentDevice) updateWindowStatus(windowStatus)
        }
        windowStatusChangeSub = currentDevice.addWindowStatusChangeListener { windowStatus ->
            newestWindowStatus.set(windowStatus)
            windowStatusUpdate.request()
        }
        currentDevice.windowStatus?.let(::updateWindowStatus)

        // before the first read of the installed apps, so no change is missed
        registerPackageChangeReceiver()
        // the app rules reach the tunnel as the sdk's plan (SplitTunnelEnforcement):
        // the first one is taken now, so the first interface already applies it,
        // and each change is handed to the adapter below
        val enforcement = currentDevice.openSplitTunnelEnforcement()
        enforcement.setCapabilities(androidSplitTunnelCapabilities(Build.VERSION.SDK_INT))
        splitTunnelEnforcement = enforcement
        tunnelApps.apply(enforcement.plan?.let(::splitTunnelAppSetsOf))
        enforcement.setAdapter(object : SplitTunnelAdapter {
            override fun applySplitTunnelPlan(plan: SplitTunnelPlan?) {
                val sets = plan?.let(::splitTunnelAppSetsOf) ?: return
                Handler(mainLooper).post {
                    if (boundDevice !== currentDevice) return@post
                    tunnelApps.apply(sets)
                    // Android has no way to reset another app's open sockets
                    // (plan.changedAppIds): the interface is established again
                    // with the new uid sets, which new connections take
                    applyTunnelApps()
                }
            }
        })
        applyPinnedAppLookup()
        blockActionOverridesSub = currentDevice.addBlockActionOverridesChangeListener {
            Handler(mainLooper).post {
                if (boundDevice === currentDevice) tunnelApps.rulesChanged()
            }
        }

        dnsResolverSettingsSub = currentDevice.addDnsResolverSettingsChangeListener {
            Handler(mainLooper).post {
                if (boundDevice === currentDevice) reconcilePfd()
            }
        }
        // killSwitch (routeLocal) and connectRequested (connectEnabled) are
        // material inputs to vpnPacketFlowMode: toggling either must rebuild
        // the TUN so the routing mode changes, not just the service start.
        routeLocalSub = currentDevice.addRouteLocalChangeListener {
            Handler(mainLooper).post {
                if (boundDevice === currentDevice) reconcilePfd()
            }
        }
        connectChangeSub = currentDevice.addConnectChangeListener {
            Handler(mainLooper).post {
                if (boundDevice !== currentDevice) return@post
                // a connection that ends starts the slow internet dwell over
                updateSlowInternetNotice(notify = false)
                updateForegroundNotification()
                reconcilePfd()
            }
        }
        connectLocationSub = currentDevice.addConnectLocationChangeListener {
            Handler(mainLooper).post {
                if (boundDevice === currentDevice) updateForegroundNotification()
            }
        }
        // connected only with the tunnel up: say when it starts or stops
        tunnelChangeSub = currentDevice.addTunnelChangeListener {
            Handler(mainLooper).post {
                if (boundDevice === currentDevice) updateForegroundNotification()
            }
        }
        // the sdk's no post-quantum exits notice takes the connecting or
        // couldn't connect title; the build reads it from the device
        postQuantumUnavailableSub = currentDevice.addPostQuantumUnavailableChangeListener {
            Handler(mainLooper).post {
                if (boundDevice === currentDevice) updateForegroundNotification()
            }
        }
        // say when the connection is slow. The listener reports each level
        // change on the sdk's thread, and nothing else throttles the
        // notification, so its reports fold into one main thread read. It
        // does not report the current value: read it once registered
        val transportDelayUpdate = CoalescedPost(post = { mainHandler.post(it) }) {
            if (boundDevice === currentDevice) updateSlowInternetNotice()
        }
        transportDelaySub = currentDevice.addTransportDelayChangeListener { transportDelayUpdate.request() }
        bridgeRoutes = null
        // told only when the list is another one, so a network without
        // Sidecar never rebuilds for it
        bridgeRoutesSub = currentDevice.addBridgeRoutesChangeListener { routes ->
            val prefixes = bridgeRoutePrefixes(routes)
            mainHandler.post {
                if (boundDevice !== currentDevice || bridgeRoutes == prefixes) return@post
                bridgeRoutes = prefixes
                reconcilePfd()
            }
        }
        // each is a call into the sdk, and a bridge can have one for every
        // peer: read on the start queue, before the establish that takes them
        // (reconcilePfd). After the listener is there, so none told between is
        // missed
        (application as MainApplication).vpnStartQueue.submit({ bridgeRoutePrefixes(currentDevice.bridgeRoutes) }) { answer ->
            // the listener told newer ones, or another device is bound
            if (boundDevice !== currentDevice || bridgeRoutes != null) return@submit
            bridgeRoutes = answer.getOrDefault(emptyList())
            reconcilePfd()
        }
        // the tunnel first, as above
        reconcilePfd()
        updateSlowInternetNotice(notify = false)
        updateForegroundNotification()
    }

    fun onDeviceAvailable() {
        if (android.os.Looper.myLooper() != mainLooper) {
            Handler(mainLooper).post { onDeviceAvailable() }
            return
        }
        val app = application as MainApplication
        if (app.service?.get() !== this) return
        attachToCurrentDevice()
    }

    fun requestTunnelReconcile(reason: String) {
        if (Looper.myLooper() != mainLooper) {
            mainHandler.post { requestTunnelReconcile(reason) }
            return
        }
        val app = application as MainApplication
        if (stopping || app.service?.get() !== this) return
        Log.i(TAG, "[service] reconcile requested reason=$reason")
        attachToCurrentDevice()
        reconcilePfd()
    }

    /**
     * The user's Reconnect (MainApplication.reconnectVpnService): rebuild the
     * tunnel now. reconcilePfd defers a rebuild to a scheduled TUN retry, whose
     * backoff reaches minutes after a few failed starts, so a Reconnect tapped
     * during it did nothing (support inbox 7814). The user asking is new
     * information: the app's TunnelStartBackoff starts over (the caller resets
     * it), the scheduled retry is dropped, and the rebuild runs on this call.
     */
    fun rebuildTunnelNow(reason: String) {
        if (Looper.myLooper() != mainLooper) {
            mainHandler.post { rebuildTunnelNow(reason) }
            return
        }
        val app = application as MainApplication
        if (stopping || app.service?.get() !== this) return
        Log.i(TAG, "[service] tunnel rebuild requested reason=$reason")
        cancelTunnelRetry(resetFailureCount = true)
        // a tunnel that is down is started again by this rebuild; one that is
        // up is only reconfigured, if at all, and its run goes on
        if (packetFlow?.isActive() != true) app.noteTunnelStart()
        attachToCurrentDevice()
        // and the installed apps are read again, should a package change have
        // been missed; the tunnel follows the answer if it is another one
        tunnelApps.refresh()
        reconcilePfd()
    }

    private fun desiredTunnelConfiguration(): VpnPacketFlowConfiguration {
        val app = application as MainApplication
        // no app is asked about here: this runs at every tunnel check. Until
        // the first read none are known, and no tunnel is established
        // (reconcilePfd); whether the tunnel would escape, which the Always-on
        // guard goes by, doesn't depend on them
        val apps = tunnelApps.apps ?: TunnelApps.NONE
        val clientIpv4 = vpnTunnelIpv4Address(app.device?.tunnelLocalAddress())
        // The tunnel binds this address (falling back to ESCAPE_FALLBACK_ADDRESS)
        // in updatePfd, so the DNS self-collision filter must use the same bound
        // address: a DNS entry equal to the bound address is locally terminated.
        val boundIpv4 = clientIpv4 ?: ESCAPE_FALLBACK_ADDRESS
        val deviceDnsIpv4s = tunnelDnsServers()
        // the IPv6 half, sourced and filtered the same way
        val clientIpv6 = vpnTunnelIpv6Address(app.device?.tunnelLocalAddressIpv6())
        val boundIpv6 = clientIpv6 ?: ESCAPE_FALLBACK_ADDRESS_IPV6
        val deviceDnsIpv6s = tunnelDnsServersIpv6()
        val configuration = VpnPacketFlowConfiguration(
            offline = offline,
            connected = connected,
            killSwitch = app.device?.routeLocal == false,
            connectRequested = app.device?.connectEnabled == true,
            includedAppIds = apps.allowed,
            excludedAppIds = apps.disallowed,
            appUids = apps.appUids,
            dnsIpv4s = vpnDnsServersForClient(boundIpv4, deviceDnsIpv4s, dnsIpv4s),
            clientIpv4 = clientIpv4,
            dnsIpv6s = vpnDnsServersIpv6ForClient(boundIpv6, deviceDnsIpv6s, dnsIpv6s),
            clientIpv6 = clientIpv6,
            bridgeRoutes = bridgeRoutes.orEmpty(),
        )
        // the user's connect is captured from the tap: while the start gate
        // reads a stale balance and while the connect is queued, the tunnel
        // holds it before the device has its destination
        val connectIntent = connectTunnelIntent(
            captureRequested = app.device?.let { app.connectCaptureRequested(it) } == true,
            connectEnabled = configuration.connectRequested,
            killSwitch = configuration.killSwitch,
        )
        return configuration.copy(
            connectRequested = connectIntent.connectRequested,
            held = connectIntent.held,
        )
    }

    /**
     * The Always-on guard replaces the tunnel only while there is no device or
     * the tunnel the device wants would escape; a provider dip under a connect
     * request keeps the capture tunnel, which already fails closed.
     */
    private fun alwaysOnGuardRequired(
        app: MainApplication,
        desired: VpnPacketFlowConfiguration?,
    ): Boolean = vpnAlwaysOnGuardRequired(
        systemAlwaysOn = app.isSystemAlwaysOnVpnActive(),
        deviceAvailable = desired != null,
        wouldEscape = desired?.packetFlowMode == VpnPacketFlowMode.ESCAPE,
    )

    private fun reconcilePfd() {
        val app = application as MainApplication
        // null exactly when no device is bound
        val desired = boundDevice?.let { desiredTunnelConfiguration() }
        if (alwaysOnGuardRequired(app, desired)) {
            if (tunnelRetryKind == TunnelRetryKind.CONFIGURATION) cancelTunnelRetry()
            // a tunnel establish still in flight would put its interface over
            // the guard's: the guard supersedes it and establishes after it
            if (
                (alwaysOnGuardPfd == null || tunnelEstablish.establishing != null) &&
                !(tunnelRetryKind == TunnelRetryKind.ALWAYS_ON_GUARD && tunnelRetryRunnable != null)
            ) {
                establishAlwaysOnGuard()
            }
            return
        }
        if (tunnelRetryKind == TunnelRetryKind.ALWAYS_ON_GUARD) cancelTunnelRetry()
        if (desired == null) {
            Log.i(TAG, "[service]device unavailable outside Always-on; stopping")
            stop()
            return
        }
        tunnelApps.retry()
        if (tunnelApps.apps == null) {
            // which of the rules' apps are installed is being read: whatever
            // holds the VPN now stays, and the answer reconciles again
            // (applyTunnelApps). A tunnel established before it would take in
            // or leave out the wrong apps
            return
        }
        // and the bridges' routes the same way: the answer reconciles again
        if (bridgeRoutes == null) return
        if (
            tunnelRetryKind == TunnelRetryKind.CONFIGURATION &&
            tunnelRetryConfiguration != desired
        ) {
            cancelTunnelRetry()
            // the retry's start, brought forward by the change: a tunnel that
            // is down starts with the establish below, and its run is judged
            if (packetFlow?.isActive() != true) app.noteTunnelStart()
        }
        when (
            vpnTunnelStep(
                packetFlowActive = packetFlow?.isActive() ?: false,
                heldTunnelUp = heldTunnelPfd != null,
                applied = appliedTunnelConfiguration,
                desired = desired,
            )
        ) {
            VpnTunnelStep.ESTABLISH -> {
                // an establish of this configuration in flight is answered in its
                // turn: no second one
                if (tunnelRetryRunnable == null && tunnelEstablish.establishing != desired) {
                    updatePfd(desired)
                }
            }
            VpnTunnelStep.START_HELD_FLOW -> {
                // the device has its destination: the held interface is the
                // one wanted. An establish in flight answers first, and its
                // answer reconciles again
                if (tunnelEstablish.establishing == null) {
                    startHeldPacketFlow(desired)
                }
            }
            VpnTunnelStep.NONE -> {
                if (tunnelRetryKind == TunnelRetryKind.CONFIGURATION) {
                    cancelTunnelRetry()
                }
            }
        }
    }

    /**
     * The held interface's packet flow, once the device has its destination:
     * the interface was established with the configuration the connect wants
     * ([vpnTunnelStep]), so the flow starts on it at once, with no second
     * establish. Main thread.
     */
    private fun startHeldPacketFlow(configuration: VpnPacketFlowConfiguration) {
        val device = boundDevice ?: return
        val descriptor = heldTunnelPfd ?: return
        // the flow owns it from here; a failed flow puts it back, held
        heldTunnelPfd = null
        Log.i(TAG, "[service]the device has its destination: starting the packet flow on the held tunnel")
        applyEstablishedTunnel(
            device,
            configuration,
            tunnelIpv6Report(configuration),
            Result.success(descriptor),
            heldDescriptor = true,
        )
    }

    /** What the log line of an applied tunnel says of its IPv6 half. */
    private fun tunnelIpv6Report(configuration: VpnPacketFlowConfiguration): String =
        if (configuration.packetFlowMode == VpnPacketFlowMode.ESCAPE) {
            "bypass"
        } else {
            configuration.clientIpv6 ?: ESCAPE_FALLBACK_ADDRESS_IPV6
        }

    private fun scheduleTunnelRetry(
        kind: TunnelRetryKind,
        configuration: VpnPacketFlowConfiguration? = null,
        reason: String,
    ) {
        if (stopping) return
        val sameTarget =
            tunnelRetryKind == kind && tunnelRetryConfiguration == configuration
        if (!sameTarget) {
            cancelTunnelRetry()
            tunnelRetryKind = kind
            tunnelRetryConfiguration = configuration
        }
        if (tunnelRetryRunnable != null) return

        val delayMillis = when (kind) {
            TunnelRetryKind.ALWAYS_ON_GUARD -> {
                // before first unlock no sdk object may load: the guard keeps
                // its own steps (VpnTunnelTimingSettings)
                alwaysOnGuardRetryDelayMillis(
                    (application as MainApplication).vpnTunnelTimingSettings,
                    alwaysOnGuardRetryFailureCount,
                ).also {
                    if (alwaysOnGuardRetryFailureCount < Int.MAX_VALUE) alwaysOnGuardRetryFailureCount += 1
                }
            }
            // The app's TunnelStartBackoff, with the stop or failure that asked
            // for this retry already noted: a tunnel that stops as it starts
            // waits longer each time (from 5 s to 5 min), and is never given up
            // while the service runs. A first stop after a run that stayed up
            // (a network change, a transient rebuild failure) still waits 0, so
            // that path stays as fast as the 250 ms step it replaces.
            TunnelRetryKind.CONFIGURATION -> (application as MainApplication).tunnelStartDelayMillis()
        }
        val retryDevice = boundDevice
        lateinit var runnable: Runnable
        runnable = Runnable {
            if (tunnelRetryRunnable !== runnable) return@Runnable
            tunnelRetryRunnable = null
            val app = application as MainApplication
            if (stopping || app.service?.get() !== this) return@Runnable
            when (kind) {
                TunnelRetryKind.ALWAYS_ON_GUARD -> {
                    if (alwaysOnGuardRequired(app, boundDevice?.let { desiredTunnelConfiguration() })) {
                        establishAlwaysOnGuard()
                    } else {
                        cancelTunnelRetry()
                        reconcilePfd()
                    }
                }
                TunnelRetryKind.CONFIGURATION -> {
                    // the app starts the tunnel again on its own, after the
                    // stop or failure that scheduled this retry
                    app.noteTunnelStart()
                    if (boundDevice !== retryDevice || configuration == null || tunnelApps.apps == null || bridgeRoutes == null) {
                        cancelTunnelRetry()
                        reconcilePfd()
                        return@Runnable
                    }
                    val desired = desiredTunnelConfiguration()
                    if (desired != configuration) {
                        cancelTunnelRetry()
                        reconcilePfd()
                    } else if (tunnelEstablish.establishing != configuration) {
                        updatePfd(configuration)
                    }
                }
            }
        }
        tunnelRetryRunnable = runnable
        Log.i(
            TAG,
            "[service] scheduling TUN retry kind=$kind delayMillis=$delayMillis reason=$reason",
        )
        mainHandler.postDelayed(runnable, delayMillis)
    }

    /** Drops a scheduled retry; [resetFailureCount] starts the guard's steps over. */
    private fun cancelTunnelRetry(resetFailureCount: Boolean = true) {
        tunnelRetryRunnable?.let(mainHandler::removeCallbacks)
        tunnelRetryRunnable = null
        tunnelRetryKind = null
        tunnelRetryConfiguration = null
        if (resetFailureCount) alwaysOnGuardRetryFailureCount = 0
    }

    private fun updatePfd(configuration: VpnPacketFlowConfiguration) {
        val app = application as MainApplication

        // The builder configuration is pure (VpnTunnelBuilder.kt), so the
        // routes, DNS, addresses and app rules of every mode are tested on the
        // JVM against a recording builder. The routes come from the sdk's one
        // list of local destinations the tunnel never captures
        // (tunnel_local_routes.go).
        val builder = Builder()
        // for the log line once the tunnel is applied
        val ipv6Report = tunnelIpv6Report(configuration)
        app.device?.let { device ->
            // Uploaded logs then show whether strict Private DNS (DoT) was in
            // force for a "connected but no DNS" report (see PrivateDnsMode).
            // Written to the sdk log too, which is what feedback uploads.
            diagnosticLog.info(SERVICE_LOG_TAG, privateDnsModeLogLine(app.privateDnsMode.value))
            // establish() is a binder call that can wait seconds on a busy
            // system server (Play Android vitals: ANRs in establishVpn under
            // updatePfd, factury crash/android A7), and the configuration
            // before it reads the sdk's routes one at a time over JNI and asks
            // the package manager for each app of the app rules. Both run on
            // the VPN start queue, after every establish asked before, and
            // the answer is applied on the main thread in that order
            // (applyEstablishedTunnel)
            tunnelEstablish.establish(
                key = configuration,
                establish = {
                    configureVpnTunnel(
                        builder = VpnServiceTunnelBuilder(builder),
                        configuration = configuration,
                        apiLevel = Build.VERSION.SDK_INT,
                        mtu = Sdk.getDefaultTunnelMtu(),
                        ipv4PrefixLength = clientIpv4PrefixLength,
                        ipv6PrefixLength = Sdk.getTunnelLocalPrefixLengthIpv6().toInt(),
                        routes = VpnTunnelRouteLists(
                            excludedRoutesIpv4 = sdkStringListToList(Sdk.getTunnelExcludedRoutesIpv4()),
                            captureRoutesIpv4 = sdkStringListToList(Sdk.getTunnelCaptureRoutesIpv4()),
                            captureRoutesIpv6 = sdkStringListToList(Sdk.getTunnelCaptureRoutesIpv6()),
                        ),
                        packageName = packageName,
                    )
                    builder.establish()
                },
            ) { answer ->
                applyEstablishedTunnel(device, configuration, ipv6Report, answer)
            }
        } ?: run {
            if (app.isSystemAlwaysOnVpnActive()) {
                Log.i(TAG, "[service]device disappeared during tunnel handover; retaining Always-on guard")
                establishAlwaysOnGuard()
            } else {
                stop()
            }
        }
    }

    /**
     * updatePfd's establish answered, on the main thread and in the order the
     * establishes were asked; never after a stop or the guard's supersede,
     * which close or hold what it returned (VpnTunnelEstablish). Also
     * startHeldPacketFlow's held interface ([heldDescriptor]), which a packet
     * flow that fails to start leaves held.
     */
    private fun applyEstablishedTunnel(
        device: DeviceLocal,
        configuration: VpnPacketFlowConfiguration,
        ipv6Report: String,
        answer: Result<ParcelFileDescriptor?>,
        heldDescriptor: Boolean = false,
    ) {
        val app = application as MainApplication
        if (app.device !== device) {
            // the device changed while its tunnel was established: the new
            // interface holds the VPN, with no packet flow, until the next
            // device's tunnel replaces it
            answer.getOrNull()?.let { tunnelEstablish.hold(it) }
            reconcilePfd()
            return
        }
        val pfd = answer.getOrElse { e ->
            Log.i(TAG, "[service]WARNING tunnel handover failed; retaining the existing interface: ${e.message}")
            // a failed start, so that a start that keeps failing backs off
            app.noteTunnelStopped()
            scheduleTunnelRetry(
                TunnelRetryKind.CONFIGURATION,
                configuration,
                "builder-establish-exception",
            )
            return
        }
        pfd?.let { descriptor ->
            // cancel the previous packet flow after the new fd is in place, to avoid leaking packets
            val replacedPacketFlow = packetFlow
            // and a held interface the new one replaces (startHeldPacketFlow
            // took the one it starts a flow on)
            val replacedHeldTunnel = heldTunnelPfd
            val replacementPacketFlow = if (configuration.held) {
                // held for the user's connect (connectTunnelIntent): the
                // interface captures and no packet flow reads it until the
                // device has its destination (startHeldPacketFlow)
                null
            } else try {
                createPacketFlow(device, descriptor, app.ioLoopDiagnostics) { endedPacketFlow, interfaceHold ->
                    mainHandler.post {
                        if (packetFlow === endedPacketFlow) {
                            packetFlow = null
                            // the interface stays up with nothing reading it
                            // until the retry's tunnel replaces it, or the
                            // service stops: the apps' traffic waits as long
                            // as the retry does, from no time after a run that
                            // stayed up to 5 min after failures in a row. The
                            // connect screen then shows the lost tunnel with
                            // Reconnect, and Disconnect lets the traffic go
                            interfaceHold?.let { tunnelEstablish.hold(it) }
                            if (app.service?.get() == this@MainService) {
                                device.tunnelStarted = false
                                // the tunnel stopped on its own: noted before
                                // the retry, which waits by it. A flow that
                                // ended as it started was retried at the first
                                // 250 ms step forever, because each establish
                                // that came up had reset the count
                                app.noteTunnelStopped()
                                scheduleTunnelRetry(
                                    TunnelRetryKind.CONFIGURATION,
                                    desiredTunnelConfiguration(),
                                    "packet-flow-ended",
                                )
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (heldDescriptor) {
                    // the held interface keeps holding the traffic until the
                    // retry's establish replaces it
                    heldTunnelPfd = descriptor
                } else {
                    runCatching { descriptor.close() }
                }
                Log.e(TAG, "[service] PacketFlow creation failed: ${e.message}", e)
                app.noteTunnelStopped()
                scheduleTunnelRetry(
                    TunnelRetryKind.CONFIGURATION,
                    configuration,
                    "packet-flow-create-exception",
                )
                return
            }
            packetFlow = replacementPacketFlow
            heldTunnelPfd = if (configuration.held) descriptor else null
            cancelTunnelRetry()
            appliedTunnelConfiguration = configuration
            val replacedGuard = alwaysOnGuardPfd
            alwaysOnGuardPfd = null
            replacedGuard?.close()
            replacedHeldTunnel?.close()
            replacedPacketFlow?.close()
            // the interfaces held for a device that changed, or superseded by
            // a guard that did not come up, are replaced now
            tunnelEstablish.closeSuperseded()
            Log.i(
                TAG,
                "[service]tunnel applied offline=${configuration.offline} connected=${configuration.connected} " +
                    "included=${configuration.includedAppIds.size} excluded=${configuration.excludedAppIds.size} " +
                    "dns=${configuration.dnsIpv4s} address=${configuration.clientIpv4} " +
                    "dnsIpv6=${configuration.dnsIpv6s} tunnelIpv6=${ipv6Report} held=${configuration.held}",
            )
            if (app.service?.get() == this@MainService) {
                // a held interface has no packet flow yet: the tunnel is
                // started once one runs on it
                device.tunnelStarted = !configuration.held
                // Connected for the restart pace: the interface is established
                // and its packet flow runs, or it holds the traffic, the
                // moment the app says the tunnel is up. Not the window's
                // providers: a tunnel with none still holds the traffic, and
                // its stopping is what the pace is for. A rebuild of a tunnel
                // that is up repeats it, which is a no-op
                app.noteTunnelConnected()
                // the configuration may have moved on while this one was
                // established, back to the one applied before it: no establish
                // was asked for that, so reconcile once
                if (tunnelEstablish.establishing == null) {
                    val desired = boundDevice?.let { desiredTunnelConfiguration() }
                    if (desired != null && desired != configuration) reconcilePfd()
                }
            } else {
                stop()
            }
        } ?: run {
            Log.i(TAG, "[service]WARNING tunnel was not started. Another existing tunnel may be blocking the start.")
            app.noteTunnelStopped()
            scheduleTunnelRetry(
                TunnelRetryKind.CONFIGURATION,
                configuration,
                "builder-establish-null",
            )
        }
    }

    /**
     * Android can start an Always-on VPN before the user has authenticated (or
     * keep it selected after logout). Hold a real dual-stack VPN interface so
     * the OS does not enter a restart loop. Internet traffic is intentionally
     * fail-closed until a DeviceLocal is restored, while the local network
     * stays reachable as in the capturing modes; the VPN app itself is
     * excluded so login and provider discovery can recover the session.
     */
    private fun establishAlwaysOnGuard(): Boolean {
        // a tunnel establish in flight would put its interface over the
        // guard's: the guard supersedes it, and establishes after it under the
        // VPN start queue's establish lock (VpnTunnelEstablish)
        val tunnelPending = tunnelEstablish.supersede()
        if (alwaysOnGuardPfd != null && !tunnelPending) {
            if (tunnelRetryKind == TunnelRetryKind.ALWAYS_ON_GUARD) cancelTunnelRetry()
            packetFlow?.close()
            packetFlow = null
            heldTunnelPfd?.close()
            heldTunnelPfd = null
            appliedTunnelConfiguration = null
            return true
        }
        // the guard's configuration is pure too (configureVpnAlwaysOnGuard),
        // and reads nothing from the sdk: its local routes come from the
        // compiled copy of the sdk's list (VpnLocalRoutes)
        val builder = Builder()
        configureVpnAlwaysOnGuard(
            builder = VpnServiceTunnelBuilder(builder),
            apiLevel = Build.VERSION.SDK_INT,
            packageName = packageName,
            routes = VpnLocalRoutes.routeLists,
        )
        // logcat only: the guard also runs before first unlock, where no SDK
        // object may be loaded (see holdDirectBootAlwaysOnGuard)
        Log.i(TAG, privateDnsModeLogLine((application as MainApplication).privateDnsMode.value))
        val established = try {
            // on the main thread, as it was; it waits only for a tunnel
            // establish the queue is running
            (application as MainApplication).vpnStartQueue.establishOnCaller { builder.establish() }
        } catch (e: Exception) {
            Log.i(TAG, "[service]could not establish Always-on authentication guard: ${e.message}")
            null
        } ?: run {
            scheduleTunnelRetry(
                TunnelRetryKind.ALWAYS_ON_GUARD,
                reason = "always-on-guard-establish-failed",
            )
            return false
        }

        cancelTunnelRetry()
        val previous = alwaysOnGuardPfd
        val replacedPacketFlow = packetFlow
        val replacedHeldTunnel = heldTunnelPfd
        alwaysOnGuardPfd = established
        packetFlow = null
        heldTunnelPfd = null
        appliedTunnelConfiguration = null
        previous?.close()
        replacedHeldTunnel?.close()
        replacedPacketFlow?.close()
        // the guard's interface came after what a superseded establish
        // returned: that is closed now
        tunnelEstablish.closeSuperseded()
        Log.i(TAG, "[service]Always-on authentication guard established")
        return true
    }

    /**
     * Whether Android has this app as its Always-on VPN now: VpnService.isAlwaysOn,
     * a binder call, which MainApplication asks on the VPN start queue
     * (VpnAlwaysOnState). Null below API 29, where Android does not say, and
     * when the call fails. Any thread.
     */
    fun systemAlwaysOnNow(): Boolean? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching { isAlwaysOn }.getOrNull() else null

    /**
     * Whether Android blocks every connection that does not use this VPN
     * (Always-on with "Block connections without VPN"):
     * VpnService.isLockdownEnabled, a binder call. Then an app outside the
     * tunnel cannot connect at all, whatever the split rules say: an OS limit
     * the app rules screen shows. False below API 29, where Android does not
     * say, and when the call fails. Any thread.
     */
    fun systemLockdownNow(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching { isLockdownEnabled }.getOrDefault(false)

    /** Keep the OS-owned VPN alive while MainApplication replaces/logs out its device. */
    fun retainAlwaysOnWithoutDevice(): Boolean {
        if (android.os.Looper.myLooper() != mainLooper) {
            Handler(mainLooper).post { retainAlwaysOnWithoutDevice() }
            return true
        }
        val app = application as MainApplication
        if (app.service?.get() !== this || !establishAlwaysOnGuard()) return false
        app.device?.tunnelStarted = false
        detachDeviceBindings(closePacketFlow = true)
        return true
    }

    private fun detachDeviceBindings(closePacketFlow: Boolean) {
        unregisterPackageChangeReceiver()
        boundDevice?.setFlowOwnerLookup(null)
        appliedPinnedByUid = null
        deviceOfflineSub?.close()
        deviceOfflineSub = null
        if (windowStallReason.isNotEmpty()) {
            // the window is gone, and its can't-reach prompt with it. Only after
            // a report: no sdk object is loaded before first unlock
            CantReachPrompt.shared.reportStall(windowStallReason, "")
        }
        // not connected: the next connection that connects ends a prompt again
        CantReachPrompt.shared.noteConnection(false, "")
        // the window is gone, and its device clock message with it
        DeviceClockMessage.shared.windowGone()
        windowStatusChangeSub?.close()
        windowStatusChangeSub = null
        windowStallReason = ""
        splitTunnelEnforcement?.let { enforcement ->
            enforcement.setAdapter(null)
            boundDevice?.closeViewController(enforcement)
        }
        splitTunnelEnforcement = null
        blockActionOverridesSub?.close()
        blockActionOverridesSub = null
        tunnelApps.clear()
        dnsResolverSettingsSub?.close()
        dnsResolverSettingsSub = null
        routeLocalSub?.close()
        routeLocalSub = null
        connectChangeSub?.close()
        connectChangeSub = null
        connectLocationSub?.close()
        connectLocationSub = null
        tunnelChangeSub?.close()
        tunnelChangeSub = null
        transportDelaySub?.close()
        transportDelaySub = null
        bridgeRoutesSub?.close()
        bridgeRoutesSub = null
        bridgeRoutes = emptyList()
        postQuantumUnavailableSub?.close()
        postQuantumUnavailableSub = null
        mainHandler.removeCallbacks(slowInternetCheck)
        slowInternetNotice = SlowInternetNotice()
        (application as MainApplication).widgetSnapshotWriter?.publishSlowInternet(null)
        boundDevice = null
        providerCount = 0
        windowMinSatisfied = false
        windowFailed = false
        connected = false
        updateForegroundNotification()
        if (tunnelRetryKind == TunnelRetryKind.CONFIGURATION) {
            cancelTunnelRetry()
        }
        if (closePacketFlow) {
            packetFlow?.close()
            packetFlow = null
            heldTunnelPfd?.close()
            heldTunnelPfd = null
            appliedTunnelConfiguration = null
        }
    }

    /**
     * Installs (or clears) the flow-owner lookup that powers per-app pinning:
     * the Go side asks it once per new flow which pinned app owns the flow,
     * and every flow of that app then rides one exit -- one egress IP for the
     * whole app, API session and CDNs alike. Swapped wholesale when the pinned
     * apps or their uids change; null when nothing is pinned so the Go side
     * skips the machinery entirely.
     */
    private fun applyPinnedAppLookup() {
        val device = boundDevice ?: return
        // the plan's pinned apps (none below API 29); the device keeps only
        // the lookup's answers that name one of them. Null while they are read
        val pinnedByUid = tunnelApps.apps?.pinnedByUid ?: return
        // installing a lookup is not free on the go side: it invalidates the
        // flow-owner cache and the recorded app placements, so every live
        // flow's next packet pays a fresh platform call on the single tun
        // reader for an answer only a new flow consumes. This fires on any
        // block-action change and on any package broadcast -- a play store
        // batch update would otherwise replay that burst dozens of times.
        //
        // the memo has the uids, not only the names: a reinstalled pinned app
        // has a new uid, and an update keeps it.
        if (pinnedByUid == appliedPinnedByUid) {
            return
        }
        appliedPinnedByUid = pinnedByUid
        // getConnectionOwnerUid is api 29+; below that a pin rule simply has
        // no per-app effect (the constellation table still groups by domain).
        // the two conditions are separate ifs so the NewApi lint sees a plain
        // version guard rather than a disjunction it may not fold
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            device.setFlowOwnerLookup(null)
            return
        }
        if (pinnedByUid.isEmpty()) {
            device.setFlowOwnerLookup(null)
            return
        }
        val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return
        device.setFlowOwnerLookup(PinnedAppFlowLookup(connectivityManager, pinnedByUid))
    }

    /**
     * The app rules' apps changed (a new plan, or an answer of
     * [TunnelAppsReader]): the pinned apps' lookup before the tunnel, so its
     * first flow finds it.
     */
    private fun applyTunnelApps() {
        applyPinnedAppLookup()
        reconcilePfd()
    }

    /**
     * Applies a package change to the tunnel and the pinned-app lookup.
     * Android resolves the builder's allowed and disallowed packages to uids
     * once, when the interface is established, and so does the lookup's
     * uid map; uids are not stable across an uninstall and reinstall (Android
     * recycles them). So when a package the plan names is installed,
     * reinstalled or removed, the interface is reconciled: an included app
     * reinstalled with a new uid would otherwise run outside an allowlist
     * tunnel, and an app installed after the interface was established would
     * keep the default instead of its rule, until some other change rebuilt
     * it. A pinned package's change also rebuilds the lookup.
     */
    private val packageChangeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            val changedPackage = intent?.data?.schemeSpecificPart
            // only a package the plan names changes the tunnel; every other
            // app's broadcast is noise (a play store batch update fires
            // dozens). An event with no package applies, safely.
            if (changedPackage != null && !tunnelApps.namesPackage(changedPackage)) {
                return
            }
            // the installed apps are read again off the main thread, and the
            // pinned lookup and the tunnel follow the answer (applyTunnelApps)
            tunnelApps.refresh()
        }
    }

    @Volatile
    private var packageChangeReceiverRegistered = false

    private fun registerPackageChangeReceiver() {
        if (packageChangeReceiverRegistered) {
            return
        }
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        // these are framework protected-broadcasts, so the export flag is not
        // required at runtime -- but UnspecifiedRegisterReceiverFlag is an
        // error-severity lint at this targetSdk, and lintVitalRelease is fatal
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            packageChangeReceiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        packageChangeReceiverRegistered = true
    }

    private fun unregisterPackageChangeReceiver() {
        if (!packageChangeReceiverRegistered) {
            return
        }
        try {
            unregisterReceiver(packageChangeReceiver)
        } catch (_: IllegalArgumentException) {
        }
        packageChangeReceiverRegistered = false
    }

    /**
     * The sdk's plan with the packages that are not installed, and this app,
     * left out ([tunnelAppsOf]). [tunnelApps] runs it, off the main thread.
     */
    private fun readTunnelApps(sets: SplitTunnelAppSets): TunnelApps =
        try {
            tunnelAppsOf(
                ownerPackageName = packageName,
                sets = sets,
                denylistBypassAppIds = ::denylistBypassAppIds,
                installed = installedAppUids(packageManager, sets.appCount),
            )
        } catch (e: Exception) {
            Log.e(TAG, "[service] reading the app rules' installed apps failed: ${e.message}", e)
            throw e
        }

    /**
     * The bypass apps of the plan the rules make without their include rules,
     * for an allowlist with no installed tunnel app (see
     * [tunnelAppSplitForPlan]). The sdk derives it (NewSplitTunnelPlan).
     */
    private fun denylistBypassAppIds(): Set<String> {
        val device = (application as MainApplication).device ?: return emptySet()
        val capabilities = androidSplitTunnelCapabilities(Build.VERSION.SDK_INT)
        capabilities.appInclude = false
        val plan = Sdk.newSplitTunnelPlan(device.blockActionOverrides, capabilities) ?: return emptySet()
        return splitTunnelAppSetsOf(plan).bypassAppIds
    }

    /**
     * The IPv4 DNS servers for the tunnel builder, from the SDK device like the
     * tunnel address.
     */
    private fun tunnelDnsServers(): List<String> {
        val app = application as MainApplication
        val device = app.device ?: return dnsIpv4s
        return sdkStringListToList(device.tunnelDnsAddressesIpv4()).ifEmpty { dnsIpv4s }
    }

    private fun bridgeRoutePrefixes(routes: BridgeRouteList?): List<String> =
        if (routes == null) emptyList() else sdkValues(routes.len(), routes::get) { it.prefix }

    /** The IPv6 DNS servers for the tunnel builder, from the SDK device. */
    private fun tunnelDnsServersIpv6(): List<String> {
        val app = application as MainApplication
        val device = app.device ?: return dnsIpv6s
        return sdkStringListToList(device.tunnelDnsAddressesIpv6()).ifEmpty { dnsIpv6s }
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    override fun onRevoke() {
        // The user disconnected the VPN in the system settings, or another VPN
        // took its place: the connection is disconnected first, so the service
        // stop below does not restart it (support inbox 8018)
        (application as MainApplication).vpnServiceRevoked()
        // The framework does not guarantee this callback on our main-looper
        // state owner. Serialize teardown with listener and TUN callbacks.
        if (Looper.myLooper() == mainLooper) {
            stop()
        } else {
            mainHandler.post { stop() }
        }
    }

//    override fun onLowMemory() {
//        super.onLowMemory()
//
//        Sdk.freeMemory()
//    }

    fun stop() {
        if (Looper.myLooper() != mainLooper) {
            mainHandler.post { stop() }
            return
        }
        if (stopping) return
        stopping = true
        // a restricted process has no MainApplication (onCreate) and started
        // nothing: the cast below threw here, from onDestroy, after onCreate
        // had stopped the service
        val app = application as? MainApplication ?: run {
            stopForegroundNotification()
            stopSelf()
            return
        }

        cancelTunnelRetry()
        // an establish in flight: what it returns is closed as it returns, and
        // no packet flow starts on it
        tunnelEstablish.stop()
        closeMonitorGeneration.incrementAndGet()
        detachDeviceBindings(closePacketFlow = true)
        alwaysOnGuardPfd?.close()
        alwaysOnGuardPfd = null

        stopForegroundNotification()
        stopSelf()

        if (app.service?.get() == this) {
            app.device?.tunnelStarted = false
            app.vpnServiceDidStop(this)
        }
    }


    private fun promoteToForeground(message: String) {
        val notificationManager = getSystemService(
                NOTIFICATION_SERVICE
                ) as NotificationManager
        notificationManager.createNotificationChannel(
            NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                getString(R.string.app_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
        )

        // before the service reads the device: the app's name and the message
        val notification = buildForegroundNotification(
            VpnNotificationContent(
                text = VpnNotificationText(
                    title = getString(R.string.app_name),
                    text = message,
                    bigText = message,
                ),
                slowInternetLevel = null,
                showDisconnect = false,
            ),
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
        notificationPosts.reset()
    }

    /**
     * Update the existing FGS notification without re-running promotion, when
     * what it says changed (VpnNotificationPosts).
     */
    @SuppressLint("NotificationPermission")
    private fun updateForegroundNotification() {
        mainHandler.removeCallbacks(foregroundNotificationUpdate)
        if (!foregroundStarted || stopping) return
        runCatching {
            val content = foregroundNotificationContent()
            val nowMillis = SystemClock.elapsedRealtime()
            when (val delayMillis = notificationPosts.delayMillis(content, nowMillis)) {
                null -> Unit
                0L -> {
                    val notificationManager = getSystemService(
                        NOTIFICATION_SERVICE,
                    ) as NotificationManager
                    notificationManager.notify(NOTIFICATION_ID, buildForegroundNotification(content))
                    notificationPosts.didPost(content, nowMillis)
                }
                else -> mainHandler.postDelayed(foregroundNotificationUpdate, delayMillis)
            }
        }.onFailure {
            // Notification content is cosmetic after the earliest promotion;
            // never sacrifice a working VPN because an OEM rejected an update.
            Log.e(TAG, "[service] foreground notification update failed: ${it.message}", it)
        }
    }

    /**
     * Observes the slow internet dwell with the bound device's transport delay
     * now, schedules its next check, and, with [notify], updates the
     * notification when what it says changed. Main thread.
     */
    private fun updateSlowInternetNotice(notify: Boolean = true) {
        val device = boundDevice
        val nowMillis = SystemClock.elapsedRealtime()
        val previous = slowInternetNotice
        val next = previous.observe(
            delay = transportDelayUi(device?.transportDelay),
            active = device?.connectEnabled == true,
            nowMillis = nowMillis,
            sleptMillis = phoneSleep.take(nowMillis, SystemClock.uptimeMillis()),
        )
        slowInternetNotice = next
        // the dashboard widget's pill follows the slow content; the writer
        // re-renders it only when it comes or goes, or its tunnel or label changes
        (application as MainApplication).widgetSnapshotWriter?.publishSlowInternet(next.slowReading)
        mainHandler.removeCallbacks(slowInternetCheck)
        next.nextCheckAtMillis(nowMillis)?.let { atMillis ->
            mainHandler.postDelayed(slowInternetCheck, atMillis - nowMillis)
        }
        if (notify && slowInternetNoticeChanged(previous, next)) {
            updateForegroundNotification()
        }
    }

    /**
     * The words the notification is made of (vpnNotificationText), read from
     * the resources at each build, so a locale change shows at the next update.
     */
    private val notificationStrings = object : VpnNotificationStrings {
        override val appName: String get() = getString(R.string.app_name)
        override val on: String get() = getString(R.string.on)
        override fun protectedAt(location: String): String = getString(R.string.vpn_notification_protected, location)
        override fun providerCount(count: Int): String =
            resources.getQuantityString(R.plurals.provider_count, count, count)
        override val connecting: String get() = getString(R.string.connecting_status_indicator)
        override val connectFailed: String get() = getString(R.string.conn_failed)
        override val tunnelDisconnected: String get() = getString(R.string.reconnect_tunnel_status_indicator)
        override fun postQuantumNoExits(location: String): String = getString(R.string.post_quantum_no_exits, location)
        override val slowInternet: String get() = getString(R.string.slow_internet)
        override val slowInternetFallback: String get() = getString(R.string.slow_internet_fallback_title)
        override val slowInternetStillConnected: String get() = getString(R.string.slow_internet_still_connected)
        override val uploadDelay: String get() = getString(R.string.slow_internet_upload_delay)
        override val downloadDelay: String get() = getString(R.string.slow_internet_download_delay)
        override val recovered: String get() = getString(R.string.slow_internet_recovered)
        override val recoveredDetail: String get() = getString(R.string.slow_internet_recovered_detail)
    }

    /** What the notification says now, read from the device and the service's state. Main thread. */
    private fun foregroundNotificationContent(): VpnNotificationContent {
        val currentDevice = boundDevice
        val location = currentDevice?.connectLocation
        val presentation = vpnNotificationPresentation(
            connectRequested = currentDevice?.connectEnabled == true,
            systemAlwaysOn = (application as MainApplication).isSystemAlwaysOnVpnActive(),
            providerCount = providerCount,
            minSatisfied = windowMinSatisfied,
            failed = windowFailed,
            locationProviderCount = location?.providerCount ?: 0,
            tunnelStarted = currentDevice?.tunnelStarted == true,
            locationName = location?.name,
            city = location?.city,
            region = location?.region,
            country = location?.country,
            bestAvailableLabel = getString(R.string.best_available_provider),
            slowInternetPhase = slowInternetNotice.phase,
            transportDelay = slowInternetNotice.delay,
            // named as the connect screen names it
            postQuantumUnavailableLocationName = currentDevice?.postQuantumUnavailable?.let { it.location?.name ?: "" },
        )
        // short for a Flip's cover screen and the lock screen: the status
        // first, then the place; the slow content swapped in while slow
        return vpnNotificationContent(presentation, notificationStrings)
    }

    private fun buildForegroundNotification(content: VpnNotificationContent): Notification {
        // a slow connection swaps the connected content in place: the same
        // notification and channel, and the Disconnect action stays
        var smallIcon = R.drawable.ic_status
        var largeIcon: Bitmap? = null
        var accentColor: Int? = null
        when (val level = content.slowInternetLevel) {
            null -> Unit
            // back to normal
            0 -> largeIcon = tunnelLargeIcon(0)
            else -> {
                // static per level: the status bar cannot animate it
                smallIcon = tunnelLevelIcon(level)
                largeIcon = tunnelLargeIcon(level)
                accentColor = DarkURColors.amber.toArgb()
            }
        }

        val builder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setSmallIcon(smallIcon)
            .setBadgeIconType(NotificationCompat.BADGE_ICON_NONE)
            .setContentText(content.text.text)
            .setContentTitle(content.text.title)
            .setContentIntent(contentPendingIntent)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.text.bigText))
        largeIcon?.let { builder.setLargeIcon(it) }
        accentColor?.let { builder.setColor(it) }

        if (content.showDisconnect) {
            builder.addAction(
                R.drawable.ic_close,
                getString(R.string.disconnect),
                disconnectPendingIntent,
            )
        }

        return builder.build()
    }

    /** The slow content's large icon at [level], 0 for back to normal, made once per level. Main thread. */
    private fun tunnelLargeIcon(level: Int): Bitmap {
        val index = level.coerceIn(0, tunnelLevelDepths.size)
        return tunnelLargeIcons[index] ?: tunnelLargeIconBitmap(
            sizePx = (TUNNEL_LARGE_ICON_DP * resources.displayMetrics.density).roundToInt(),
            depth = if (index == 0) TUNNEL_RECOVERED_LARGE_ICON_DEPTH else tunnelLevelDepths[index - 1].toFloat(),
        ).also { tunnelLargeIcons[index] = it }
    }


    private fun stopForegroundNotification() {
        mainHandler.removeCallbacks(foregroundNotificationUpdate)
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
            notificationPosts.reset()
        }
    }

        private fun startCloseMonitor() {
            val app = application as MainApplication
            // Reset the flag so a new monitor can always be started,
            // even if a previous monitor is still winding down.
            closeMonitorStarted = true
            val generation = closeMonitorGeneration.incrementAndGet()

            thread {
                var done = false
                while (!done) {
                    if (app.service?.get() != this@MainService) {
                        done = true
                    }
                    if (!done) {
                        synchronized(app.serviceActiveMonitor) {
                            if (!app.serviceActive) {
                                done = true
                            }
                            app.serviceActiveMonitor.wait(1000, 0)
                        }
                    }
                }
                Handler(mainLooper).post {
                    // Only stop if no newer monitor has been started since this one.
                    if (closeMonitorGeneration.get() == generation) {
                        stop()
                        closeMonitorStarted = false
                    }
                }
            }
        }

}


// The native worker may complete before its constructor returns. PacketFlow
// owns only the eventual close action; native done never reads that initializer.
private fun createPacketFlow(
    deviceLocal: DeviceLocal,
    pfd: ParcelFileDescriptor,
    diagnostic: com.bringyour.sdk.IoLoopDiagnosticSession?,
    endCallback: (PacketFlow, ParcelFileDescriptor?) -> Unit,
): PacketFlow = packetFlowBesideItsInterface(
    // with no descriptor left to give, the flow runs without its hold
    interfaceHold = runCatching { pfd.dup() }.getOrNull(),
    createIoLoop = { done ->
        val doneCallback = com.bringyour.sdk.IoLoopDoneCallback { done() }
        // The detached fd is the io loop's from the call on, which closes it
        // when it ends. newIoLoop returns no error, so nothing throws between
        // the detach and the hand-off (a Go panic ends the process): the
        // caller's close on a creation failure covers a throw before the
        // detach, when the descriptor still owns the fd.
        val ioLoop = if (diagnostic == null) {
            Sdk.newIoLoop(deviceLocal, pfd.detachFd(), doneCallback)
        } else {
            diagnostic.newIoLoop(deviceLocal, pfd.detachFd(), doneCallback)
        }
        ioLoop::close
    },
    endCallback = endCallback,
)

/**
 * The real VpnService.Builder behind VpnTunnelBuilder, one call for one call:
 * configureVpnTunnel and configureVpnAlwaysOnGuard decide every call, and this
 * only forwards it. excludeRoute builds the IpPrefix the builder takes, and
 * allowFamily maps the family onto AF_INET or AF_INET6.
 */
internal class VpnServiceTunnelBuilder(private val builder: VpnService.Builder) : VpnTunnelBuilder {
    override fun setSession(session: String) {
        builder.setSession(session)
    }

    override fun setMtu(mtu: Int) {
        builder.setMtu(mtu)
    }

    override fun setBlocking(blocking: Boolean) {
        builder.setBlocking(blocking)
    }

    override fun setUnderlyingNetworks(networks: Array<Network>?) {
        builder.setUnderlyingNetworks(networks)
    }

    override fun addAllowedApplication(packageName: String) {
        builder.addAllowedApplication(packageName)
    }

    override fun addDisallowedApplication(packageName: String) {
        builder.addDisallowedApplication(packageName)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun setMetered(metered: Boolean) {
        builder.setMetered(metered)
    }

    override fun allowFamily(family: VpnAddressFamily) {
        builder.allowFamily(
            when (family) {
                VpnAddressFamily.IPV4 -> AF_INET
                VpnAddressFamily.IPV6 -> AF_INET6
            }
        )
    }

    override fun addAddress(address: String, prefixLength: Int) {
        builder.addAddress(address, prefixLength)
    }

    override fun addDnsServer(address: String) {
        builder.addDnsServer(address)
    }

    override fun addRoute(address: String, prefixLength: Int) {
        builder.addRoute(address, prefixLength)
    }

    override fun addRoute(address: InetAddress, prefixLength: Int) {
        builder.addRoute(address, prefixLength)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun excludeRoute(address: InetAddress, prefixLength: Int) {
        builder.excludeRoute(IpPrefix(address, prefixLength))
    }
}
