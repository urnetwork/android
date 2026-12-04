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
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.OsConstants.AF_INET
import android.system.OsConstants.AF_INET6
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.bringyour.network.ui.components.tunnelLevelDepths
import com.bringyour.network.ui.components.tunnelLevelIcon
import com.bringyour.network.ui.connect.transportDelayUi
import com.bringyour.network.ui.connection_region.CantReachPrompt
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import com.bringyour.sdk.WindowStatus
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.roundToInt

    // see https://developer.android.com/develop/connectivity/vpn
    @SuppressLint("VpnServicePolicy")
    class MainService : VpnService() {
    companion object {
        const val NOTIFICATION_ID = 101
        const val NOTIFICATION_CHANNEL_ID = "urnetwork"
        // The pre-unlock guard is a blackhole and never hands packets to the
        // SDK, so it must not load gomobile merely to ask for the normal data
        // tunnel MTU. 1280 is conservative for IPv4 and the IPv6 minimum.
        const val ALWAYS_ON_GUARD_MTU = 1280
        /**
         * IPv4 used to establish the tunnel when the SDK has not handed back a
         * tunnel address, so a tunnel is always built (fail-closed). TEST-NET-1
         * (192.0.2.0/24) is reserved documentation space. With capture routes it
         * is a blocking blackhole; with no routes (escape) it routes nothing.
         */
        const val ESCAPE_FALLBACK_ADDRESS = "192.0.2.1"
        /**
         * The IPv6 counterpart of ESCAPE_FALLBACK_ADDRESS: used when the SDK has
         * not handed back an IPv6 tunnel address, so the IPv6 half is always
         * built too. 2001:db8::/32 is reserved documentation space (RFC 3849).
         * With the capture route it is a blocking blackhole for IPv6; in escape
         * mode no IPv6 address is added at all.
         */
        const val ESCAPE_FALLBACK_ADDRESS_IPV6 = "2001:db8::1"

        fun defaultExcludedPackageNames(): List<String> {
            // TODO grass, spectrum, session, discord
            return listOf(
                "com.discord",
                // session
                "network.loki.messenger"
            ) + solanaMobilePackageNames() + spectrumPackageNames()
        }

        fun solanaMobilePackageNames(): List<String> {
            return listOf(
                "com.solanamobile.dappstore",
                "com.solanamobile.wallet",
                "io.getgrass.www"
            )
        }

        fun spectrumPackageNames(): List<String> {
            return listOf(
                // spectrum
                "com.TWCableTV",
                "com.spectrum.access",
                "com.brighthouse.mybhn",
                "com.twcable.twcnews",
                "com.spectrum.tv.android.tvsa",
                "com.twcsports.android",
                "com.charter.university"
            )
        }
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
    private var blockActionOverridesSub: Sub? = null
    private var dnsResolverSettingsSub: Sub? = null
    private var connected: Boolean = false
    private var providerCount: Long = 0
    // the window status the notification says, with providerCount
    private var windowMinSatisfied: Boolean = false
    private var windowFailed: Boolean = false
    // the window's last diagnosis (WindowStatus.stallReason), for the sdk's
    // can't-reach rule on a signed-in connect (CantReachPrompt.reportStall)
    private var windowStallReason: String = ""
    /** Refreshes the notification when the tunnel starts or stops. */
    private var tunnelChangeSub: Sub? = null
    /** Says in the notification when the connection is slow (apple/DELAY.md §7.2). */
    private var transportDelaySub: Sub? = null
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

    // the pinned app set currently installed as the flow-owner lookup, used
    // to skip reinstalling an identical one (see applyPinnedAppLookup).
    // guarded by applyPinnedAppLookup's own synchronization
    private var appliedPinnedAppIds: Set<String>? = null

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
    private var tunnelRetryFailureCount = 0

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

            try {
                updateForegroundNotification()
            } catch (e: Exception) {
                // Promotion already succeeded in onCreate. A later cosmetic
                // notification update must not tear down a working VPN.
                Log.e(TAG, "[service] foreground notification update failed: ${e.message}", e)
            }

            attachToCurrentDevice()
            if (app.device == null && systemStart) {
                establishAlwaysOnGuard()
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
            // the dwell's timer stands still while the phone sleeps: a check
            // that came due then runs as it wakes (requestTunnelReconcile)
            updateSlowInternetNotice(notify = false)
            updateForegroundNotification()
            reconcilePfd()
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

        blockActionOverridesSub = currentDevice.addBlockActionOverridesChangeListener {
            Handler(mainLooper).post {
                if (boundDevice !== currentDevice) return@post
                applyPinnedAppLookup()
                reconcilePfd()
            }
        }
        applyPinnedAppLookup()
        registerPackageChangeReceiver()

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
        updateSlowInternetNotice(notify = false)
        updateForegroundNotification()
        reconcilePfd()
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
     * backoff reaches 30 s after a few failed establishes, so a Reconnect tapped
     * during it did nothing (support inbox 7814). The user asking is new
     * information: the backoff and its failure count start over, and the rebuild
     * runs on this call.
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
        attachToCurrentDevice()
        reconcilePfd()
    }

    private fun desiredTunnelConfiguration(): VpnPacketFlowConfiguration {
        val app = application as MainApplication
        val (includedAppIds, excludedAppIds) = tunnelAppSplit()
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
        return VpnPacketFlowConfiguration(
            offline = offline,
            connected = connected,
            killSwitch = app.device?.routeLocal == false,
            connectRequested = app.device?.connectEnabled == true,
            includedAppIds = includedAppIds.toSet(),
            excludedAppIds = excludedAppIds.toSet(),
            dnsIpv4s = vpnDnsServersForClient(boundIpv4, deviceDnsIpv4s, dnsIpv4s),
            clientIpv4 = clientIpv4,
            dnsIpv6s = vpnDnsServersIpv6ForClient(boundIpv6, deviceDnsIpv6s, dnsIpv6s),
            clientIpv6 = clientIpv6,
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
            if (
                alwaysOnGuardPfd == null &&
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
        if (
            tunnelRetryKind == TunnelRetryKind.CONFIGURATION &&
            tunnelRetryConfiguration != desired
        ) {
            cancelTunnelRetry()
        }
        if (vpnPacketFlowNeedsRebuild(
                packetFlow?.isActive() ?: false,
                appliedTunnelConfiguration,
                desired,
            )
        ) {
            if (tunnelRetryRunnable == null) {
                updatePfd(desired)
            }
        } else if (tunnelRetryKind == TunnelRetryKind.CONFIGURATION) {
            cancelTunnelRetry()
        }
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

        val delayMillis = tunnelRetryDelayMillis(
            (application as MainApplication).vpnTunnelTimingSettings,
            tunnelRetryFailureCount,
        )
        if (tunnelRetryFailureCount < Int.MAX_VALUE) tunnelRetryFailureCount += 1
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
                    if (boundDevice !== retryDevice || configuration == null) {
                        cancelTunnelRetry()
                        reconcilePfd()
                        return@Runnable
                    }
                    val desired = desiredTunnelConfiguration()
                    if (desired != configuration) {
                        cancelTunnelRetry()
                        reconcilePfd()
                    } else {
                        updatePfd(configuration)
                    }
                }
            }
        }
        tunnelRetryRunnable = runnable
        Log.i(
            TAG,
            "[service] scheduling TUN retry kind=$kind failure=$tunnelRetryFailureCount " +
                "delayMillis=$delayMillis reason=$reason",
        )
        mainHandler.postDelayed(runnable, delayMillis)
    }

    private fun cancelTunnelRetry(resetFailureCount: Boolean = true) {
        tunnelRetryRunnable?.let(mainHandler::removeCallbacks)
        tunnelRetryRunnable = null
        tunnelRetryKind = null
        tunnelRetryConfiguration = null
        if (resetFailureCount) tunnelRetryFailureCount = 0
    }

    private fun updatePfd(configuration: VpnPacketFlowConfiguration) {
        val app = application as MainApplication

        val builder = Builder()
        builder.setSession("URnetwork")
        // Matches connect's provider packetizer and keeps one encrypted tunnel
        // packet within H3's single-DATAGRAM payload ceiling.
        builder.setMtu(Sdk.getDefaultTunnelMtu())
        builder.setBlocking(false)
        builder.setUnderlyingNetworks(null)
        val tunnelIncludedAppIds = configuration.includedAppIds
        val tunnelExcludedAppIds = configuration.excludedAppIds
        val tunnelDnsIpv4s = configuration.dnsIpv4s
        val tunnelDnsIpv6s = configuration.dnsIpv6s

        // Routing mode is a pure decision so the fail-closed/escape path is
        // unit-testable without an Android runtime. Named args avoid a silent
        // positional swap of the two booleans. ESCAPE (offline, or up purely
        // for provide with no live exit) keeps the tunnel established but adds
        // no routes and no DNS, so Android points nothing at it: every app
        // (including the tunnel owner) keeps its native network and DNS, and
        // there is no dependence on an installed allow-listed package. The
        // owner stays inside the ESCAPE tunnel: MainApplication tracks the
        // physical default with a VPN-blind callback, not the per-app default.
        // The same mode decides whether Always-on holds its guard instead.
        val mode = configuration.packetFlowMode
        when (mode) {
            VpnPacketFlowMode.ESCAPE -> {
                // no app rules; the escape build below adds routes/DNS only for
                // non-escape modes, so nothing is captured
            }
            VpnPacketFlowMode.PER_APP_ALLOWLIST -> {
                    // per-app inclusions take precedence: allowlist mode, only
                    // the included apps use the tunnel. tunnelAppSplit
                    // sanitizes the VPN owner before this mode decision, so a
                    // stale self-only rule cannot create an empty Android UID
                    // set.
                    for (includedPackageName in tunnelIncludedAppIds) {
                        try {
                            builder.addAllowedApplication(includedPackageName)
                        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                        }
                    }
                }
                VpnPacketFlowMode.DENYLIST -> {
                    // denylist mode: everything not the tunnel owner uses the
                    // tunnel, except the default excluded apps and per-app
                    // exclusions
                    builder.addDisallowedApplication(packageName)
                    for (excludedPackageName in defaultExcludedPackageNames() + tunnelExcludedAppIds) {
                        try {
                            builder.addDisallowedApplication(excludedPackageName)
                        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                        }
                    }
                }
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        when (configuration.ipv6Policy) {
            VpnIpv6Policy.CAPTURE -> {
                // For CAPTURE modes (allowlist/denylist): the IPv6 half is
                // configured below exactly like the IPv4 half (address, ::/0
                // minus the local scopes, DNS), so IPv6 rides the tunnel and
                // fails closed with the kill switch. The ESCAPE path adds no
                // IPv6 address or route: every app keeps its native IPv6.
            }
        }

        val clientIpv4 = configuration.clientIpv4
        val isEscape = mode == VpnPacketFlowMode.ESCAPE
        // Always establish a tunnel, even when the SDK has not handed back a
        // tunnel address. Without an address builder.establish() throws and
        // the catch retains the previous interface, or with no prior interface
        // leaves no TUN at all. For a kill-switch or connected state that
        // fails open (traffic to the ISP in the clear). Use a fixed
        // documentation address (same class the always-on guard uses) as a
        // fail-closed fallback: with capture routes it is a blocking blackhole;
        // with no routes (escape) it routes nothing.
        val tunnelAddress = clientIpv4 ?: ESCAPE_FALLBACK_ADDRESS
        val tunnelAddressIpv6 = configuration.clientIpv6 ?: ESCAPE_FALLBACK_ADDRESS_IPV6
        val ipv6Report = if (isEscape) "bypass" else tunnelAddressIpv6
        if (isEscape) {
            // Escaping: allow both families. With no app rules every app is in
            // scope, so without allowFamily(AF_INET6) the unconfigured IPv6
            // family would be blocked for every app. IPv4 address only, no
            // IPv6 address, no routes, no DNS: Android routes nothing into it
            // and every app keeps its native network and DNS.
            builder.allowFamily(AF_INET)
            builder.allowFamily(AF_INET6)
        } else {
            // Capturing: both families are configured on the tunnel below.
            builder.allowFamily(AF_INET)
            builder.allowFamily(AF_INET6)
        }
        builder.addAddress(
            tunnelAddress,
            clientIpv4PrefixLength
        )
            if (!isEscape) {
                // DNS from the SDK device (see `tunnelDnsServers`). It must
                // be a distinct address routed through the TUN: Android
                // locally terminates packets addressed to clientIpv4 before
                // PacketFlow can hand them to UpgradeMux.
                for (dnsIpv4 in tunnelDnsIpv4s) {
                    builder.addDnsServer(dnsIpv4)
                }
                // the IPv6 half: the SDK's ULA tunnel address on its /64, and
                // the IPv6 DNS stand-in, distinct from the address for the same
                // local-termination reason as IPv4
                builder.addAddress(
                    tunnelAddressIpv6,
                    Sdk.getTunnelLocalPrefixLengthIpv6().toInt()
                )
                for (dnsIpv6 in tunnelDnsIpv6s) {
                    builder.addDnsServer(dnsIpv6)
                }
            if (Build.VERSION_CODES.TIRAMISU <= Build.VERSION.SDK_INT) {
                builder.addRoute("0.0.0.0", 0)
                builder.excludeRoute(IpPrefix(InetAddress.getByName("10.0.0.0"), 8))
                builder.excludeRoute(IpPrefix(InetAddress.getByName("172.16.0.0"), 12))
                builder.excludeRoute(IpPrefix(InetAddress.getByName("192.168.0.0"), 16))
            } else {
                /*
                python script:

                n = [ipaddress.ip_network('0.0.0.0/0')]
                for m in [ipaddress.ip_network('10.0.0.0/8'), ipaddress.ip_network('172.16.0.0/12'), ipaddress.ip_network('192.168.0.0/16')]:
                    n = [
                        b
                        for a in n
                        for b in (list(a.address_exclude(m)) if a.overlaps(m) else [a])
                    ]
                for a in n:
                    print('builder.addRoute("{}", {})'.format(a.network_address, a.prefixlen))
                */
                builder.addRoute("224.0.0.0", 3)
                builder.addRoute("208.0.0.0", 4)
                builder.addRoute("200.0.0.0", 5)
                builder.addRoute("196.0.0.0", 6)
                builder.addRoute("194.0.0.0", 7)
                builder.addRoute("193.0.0.0", 8)
                builder.addRoute("192.0.0.0", 9)
                builder.addRoute("192.192.0.0", 10)
                builder.addRoute("192.128.0.0", 11)
                builder.addRoute("192.176.0.0", 12)
                builder.addRoute("192.160.0.0", 13)
                builder.addRoute("192.172.0.0", 14)
                builder.addRoute("192.170.0.0", 15)
                builder.addRoute("192.169.0.0", 16)
                builder.addRoute("128.0.0.0", 3)
                builder.addRoute("176.0.0.0", 4)
                builder.addRoute("160.0.0.0", 5)
                builder.addRoute("168.0.0.0", 6)
                builder.addRoute("174.0.0.0", 7)
                builder.addRoute("173.0.0.0", 8)
                builder.addRoute("172.128.0.0", 9)
                builder.addRoute("172.64.0.0", 10)
                builder.addRoute("172.32.0.0", 11)
                builder.addRoute("172.0.0.0", 12)
                builder.addRoute("64.0.0.0", 2)
                builder.addRoute("32.0.0.0", 3)
                builder.addRoute("16.0.0.0", 4)
                builder.addRoute("0.0.0.0", 5)
                builder.addRoute("12.0.0.0", 6)
                builder.addRoute("8.0.0.0", 7)
                builder.addRoute("11.0.0.0", 8)
            }
            // IPv6: everything except the scopes that must stay on the native
            // network (link-local, unique-local, multicast, loopback). Use the
            // split table on every API: excludeRoute also rejects ::1/128.
            // (see VpnRoutes.kt, which is checked against this v4 table too)
            vpnSubmitIpv6Routes { route ->
                builder.addRoute(route.address, route.prefixLength)
            }
            }
        app.device?.let { device ->
            // Uploaded logs then show whether strict Private DNS (DoT) was in
            // force for a "connected but no DNS" report (see PrivateDnsMode).
            // Written to the sdk log too, which is what feedback uploads.
            diagnosticLog.info(SERVICE_LOG_TAG, privateDnsModeLogLine(app.privateDnsMode.value))
            val pfd = try {
                builder.establish()
            } catch (e: Exception) {
                Log.i(TAG, "[service]WARNING tunnel handover failed; retaining the existing interface: ${e.message}")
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
                val replacementPacketFlow = try {
                    createPacketFlow(device, descriptor, app.ioLoopDiagnostics) { endedPacketFlow ->
                        mainHandler.post {
                            if (packetFlow === endedPacketFlow) {
                                packetFlow = null
                                if (app.service?.get() == this@MainService) {
                                    device.tunnelStarted = false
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
                    runCatching { descriptor.close() }
                    Log.e(TAG, "[service] PacketFlow creation failed: ${e.message}", e)
                    scheduleTunnelRetry(
                        TunnelRetryKind.CONFIGURATION,
                        configuration,
                        "packet-flow-create-exception",
                    )
                    return
                }
                packetFlow = replacementPacketFlow
                cancelTunnelRetry()
                appliedTunnelConfiguration = configuration
                val replacedGuard = alwaysOnGuardPfd
                alwaysOnGuardPfd = null
                replacedGuard?.close()
                replacedPacketFlow?.close()
                Log.i(
                    TAG,
                    "[service]tunnel applied offline=${configuration.offline} connected=${configuration.connected} " +
                        "included=${configuration.includedAppIds.size} excluded=${configuration.excludedAppIds.size} " +
                        "dns=${configuration.dnsIpv4s} address=${configuration.clientIpv4} " +
                        "dnsIpv6=${configuration.dnsIpv6s} tunnelIpv6=${ipv6Report}",
                )
                if (app.service?.get() == this@MainService) {
                    device.tunnelStarted = true
                } else {
                    stop()
                }
            } ?: run {
                Log.i(TAG, "[service]WARNING tunnel was not started. Another existing tunnel may be blocking the start.")
                scheduleTunnelRetry(
                    TunnelRetryKind.CONFIGURATION,
                    configuration,
                    "builder-establish-null",
                )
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
     * Android can start an Always-on VPN before the user has authenticated (or
     * keep it selected after logout). Hold a real dual-stack VPN interface so
     * the OS does not enter a restart loop. Traffic is intentionally fail-closed until
     * a DeviceLocal is restored; the VPN app itself is excluded so login and
     * provider discovery can recover the session.
     */
    private fun establishAlwaysOnGuard(): Boolean {
        if (alwaysOnGuardPfd != null) {
            if (tunnelRetryKind == TunnelRetryKind.ALWAYS_ON_GUARD) cancelTunnelRetry()
            packetFlow?.close()
            packetFlow = null
            appliedTunnelConfiguration = null
            return true
        }
        val builder = Builder()
            .setSession("URnetwork — sign in required")
            .setMtu(ALWAYS_ON_GUARD_MTU)
            .setBlocking(false)
            .setUnderlyingNetworks(null)
            .addDisallowedApplication(packageName)
            .addAddress("192.0.2.1", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("192.0.2.2")
            // the IPv6 half of the guard, so lockdown blackholes IPv6 too
            // instead of leaving the family unconfigured and bypassing
            .addAddress(ESCAPE_FALLBACK_ADDRESS_IPV6, 128)
            .addRoute("::", 0)
            .addDnsServer("2001:db8::2")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }
        // logcat only: the guard also runs before first unlock, where no SDK
        // object may be loaded (see holdDirectBootAlwaysOnGuard)
        Log.i(TAG, privateDnsModeLogLine((application as MainApplication).privateDnsMode.value))
        val established = try {
            builder.establish()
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
        alwaysOnGuardPfd = established
        packetFlow = null
        appliedTunnelConfiguration = null
        previous?.close()
        replacedPacketFlow?.close()
        Log.i(TAG, "[service]Always-on authentication guard established")
        return true
    }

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
        appliedPinnedAppIds = null
        deviceOfflineSub?.close()
        deviceOfflineSub = null
        if (windowStallReason.isNotEmpty()) {
            // the window is gone, and its can't-reach prompt with it. Only after
            // a report: no sdk object is loaded before first unlock
            CantReachPrompt.shared.reportStall(windowStallReason, "")
        }
        // not connected: the next connection that connects ends a prompt again
        CantReachPrompt.shared.noteConnection(false, "")
        windowStatusChangeSub?.close()
        windowStatusChangeSub = null
        windowStallReason = ""
        blockActionOverridesSub?.close()
        blockActionOverridesSub = null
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
            appliedTunnelConfiguration = null
        }
    }

    /**
     * Installs (or clears) the flow-owner lookup that powers per-app pinning:
     * the Go side asks it once per new flow which pinned app owns the flow,
     * and every flow of that app then rides one exit -- one egress IP for the
     * whole app, API session and CDNs alike. Swapped wholesale on every rules
     * change; null when nothing is pinned so the Go side skips the machinery
     * entirely.
     */
    @Synchronized
    private fun applyPinnedAppLookup(force: Boolean = false) {
        val app = application as MainApplication
        val device = app.device ?: return
        val pinnedPackages = sdkStringListToSet(device.pinnedAppIds)
        // installing a lookup is not free on the go side: it invalidates the
        // flow-owner cache and the recorded app placements, so every live
        // flow's next packet pays a fresh platform call on the single tun
        // reader for an answer only a new flow consumes. This fires on any
        // block-action change and on any package broadcast -- a play store
        // batch update would otherwise replay that burst dozens of times.
        //
        // force bypasses the memo: a package event never changes the pinned
        // package-name set, only the uid map frozen inside the lookup, so
        // the receiver's rebuild would otherwise always be a no-op -- and a
        // reinstalled (uid-recycled) pinned app would keep a stale map.
        if (!force && pinnedPackages == appliedPinnedAppIds) {
            return
        }
        appliedPinnedAppIds = pinnedPackages
        // getConnectionOwnerUid is api 29+; below that a pin rule simply has
        // no per-app effect (the constellation table still groups by domain).
        // the two conditions are separate ifs so the NewApi lint sees a plain
        // version guard rather than a disjunction it may not fold
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            device.setFlowOwnerLookup(null)
            return
        }
        if (pinnedPackages.isEmpty()) {
            device.setFlowOwnerLookup(null)
            return
        }
        val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return
        device.setFlowOwnerLookup(
            PinnedAppFlowLookup(connectivityManager, packageManager, pinnedPackages)
        )
    }

    /**
     * Rebuilds the pinned-app lookup when packages change. The lookup maps
     * uid -> package once at construction, and uids are not stable across an
     * uninstall/reinstall -- worse, Android recycles them, so a stale map can
     * attribute a newly installed app's flows to a pinned package. Cheap to
     * rebuild, so rebuild on any package event.
     */
    private val packageChangeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            // getPackageUid per pinned app plus two gomobile crossings: small,
            // but this runs on the main looper inside a broadcast, and a
            // package replace fires it more than once
            val changedPackage = intent?.data?.schemeSpecificPart
            thread {
                // only a PINNED package's install state can invalidate the
                // frozen uid map; every other app's broadcast is noise, and
                // reinstalling an identical lookup wipes the go-side flow
                // caches (a play store batch update would replay that burst
                // dozens of times). An event with no package forces, safely.
                val app = application as MainApplication
                val pinned = sdkStringListToSet(app.device?.pinnedAppIds)
                if (changedPackage != null && changedPackage !in pinned) {
                    return@thread
                }
                applyPinnedAppLookup(force = true)
            }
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
     * The (allow-list, deny-list) app sets for the tunnel builder.
     *
     * The sdk names these from the route's point of view and this inverts
     * them: a local-routed app bypasses the vpn (builder disallow), a
     * remote-routed app uses it (builder allow).
     *
     * Pinned apps need care. Pinning holds an app to one exit inside the
     * tunnel -- it is placement, not membership -- so the sdk deliberately
     * omits pinned apps from both sets. But "allowlist mode" is built from
     * the allow set alone ("excluded by omission" below), so simply omitting
     * a pinned app drops it out of the vpn entirely the moment any other app
     * is included. Union the pinned apps into the allow set exactly when
     * allowlist mode is active; in denylist mode omission is correct, since
     * everything not denied already uses the tunnel.
     */
    private fun tunnelAppSplit(): Pair<Set<String>, Set<String>> {
        val app = application as MainApplication
        val device = app.device ?: return Pair(emptySet(), emptySet())
        val overrideAppIds = device.localOverrideAppIds ?: return Pair(emptySet(), emptySet())
        var tunnelIncluded = sdkStringListToSet(overrideAppIds.excluded)
        val tunnelExcluded = sdkStringListToSet(overrideAppIds.included)
        if (tunnelIncluded.isNotEmpty()) {
            // subtract what the denylist branch would have excluded anyway
            // (this app, the default exclusions, and any explicit exclude
            // rule), or a pinned app that is also default-excluded would be
            // in the tunnel in allowlist mode and out of it in denylist mode
            // -- the same rule meaning opposite things depending on whether
            // an unrelated include rule happens to exist
            val neverTunneled = defaultExcludedPackageNames().toSet() +
                tunnelExcluded +
                packageName
            tunnelIncluded = tunnelIncluded +
                (sdkStringListToSet(device.pinnedAppIds) - neverTunneled)
        }
        return sanitizeTunnelAppSplit(
            packageName,
            tunnelIncluded,
            tunnelExcluded,
            isPackageInstalled = { isPackageInstalled(it) },
        )
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION_CODES.TIRAMISU <= Build.VERSION.SDK_INT) {
                packageManager.getApplicationInfo(
                    packageName,
                    android.content.pm.PackageManager.ApplicationInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
            true
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            false
        }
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

    /** The IPv6 DNS servers for the tunnel builder, from the SDK device. */
    private fun tunnelDnsServersIpv6(): List<String> {
        val app = application as MainApplication
        val device = app.device ?: return dnsIpv6s
        return sdkStringListToList(device.tunnelDnsAddressesIpv6()).ifEmpty { dnsIpv6s }
    }

    private fun sdkStringListToSet(list: com.bringyour.sdk.StringList?): Set<String> {
        if (list == null) {
            return emptySet()
        }
        val set = mutableSetOf<String>()
        val n = list.len()
        for (i in 0 until n) {
            set.add(list.get(i))
        }
        return set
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
        val app = application as MainApplication

        cancelTunnelRetry()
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
                accentColor = Amber.toArgb()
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
    endCallback: (PacketFlow) -> Unit,
): PacketFlow = PacketFlow(
    createIoLoop = { done ->
        val doneCallback = com.bringyour.sdk.IoLoopDoneCallback { done() }
        val ioLoop = if (diagnostic == null) {
            Sdk.newIoLoop(deviceLocal, pfd.detachFd(), doneCallback)
        } else {
            diagnostic.newIoLoop(deviceLocal, pfd.detachFd(), doneCallback)
        }
        ioLoop::close
    },
    endCallback = endCallback,
)
