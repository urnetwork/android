package com.bringyour.network

import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.bringyour.network.ui.connect.QuickConnectStatus
import com.bringyour.sdk.ClientEventQueue
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.LocalNotification
import com.bringyour.sdk.LocalNotificationPlan
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.ReengageInApp
import com.bringyour.sdk.ReengageWelcomeBack
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import com.bringyour.sdk.SubscriptionBalanceResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * In-app re-engagement on Android (mmm/reengagement/PLAN.md "IN THE APP"; the
 * owner's go of 2026-11-30): a local reminder after 14 and 30 days without a
 * connection, a welcome-back sheet on the first start after 30 quiet days, and
 * the offer of Always-on VPN after a connection. Every rule is the sdk's
 * (ReengageInApp), the same on every app: when a reminder is due and what it
 * names, when the sheet shows and what it lists, when the offer is made. This
 * owner tells the sdk what Android knows and applies what it answers: it keeps
 * the reminders the sdk plans pending (LocalNotificationScheduler), hands the
 * due one to ReengageReminderNotification, and publishes the sheet and the
 * offer for the main screens (ReengagePrompts). It never turns anything on and
 * never disconnects.
 *
 * What it tells the sdk:
 * - connected: when the connection the surfaces call Connected
 *   (QuickConnect.status) starts and when it ends, and at each return to the
 *   foreground or reminder coming due while it holds (recordConnected); at a
 *   return without it, it only asks for the plan again (getReminderPlan)
 * - every plan response the app reads ([planAnswered]), and the device's region
 * - the Settings switch and the user's taps on the sheet and the offer
 *
 * One ReengageInApp per network space, made beside the space's product-event
 * queue, whose events it sends ([networkSpaceChanged]). Its state is a file in
 * the space's local state, so a sign-out clears it. The sdk calls read and
 * write that file, so they run off the main thread, one at a time in the order
 * asked, each for the session it was asked in: a sign-out ([beginSignOut] to
 * [signedOut]) and another space drop the calls still queued for the state
 * before, so none writes into the state a sign-out cleared.
 *
 * Main thread, unless a member says otherwise.
 */
internal class ReengageInAppOwner(private val app: MainApplication) {

    /** A space's ReengageInApp, for the calls asked while the session is current. */
    private class Session(val inApp: ReengageInApp)

    // the session the sdk calls run for; null from the start of a sign-out to
    // its end. Any thread
    @Volatile
    private var session: Session? = null

    // the space's ReengageInApp, which outlives a sign-out
    private var spaceInApp: ReengageInApp? = null

    // the sdk calls, one at a time in the order asked
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "reengage") }
    private val mainHandler = Handler(Looper.getMainLooper())

    // the signed-in device followed, its subscriptions, and whether its
    // connection was Connected at the last check
    private var device: DeviceLocal? = null
    private var deviceSubs: List<Sub> = listOf()
    private var connected = false

    // the window, the tunnel and the commands report in bursts: one check at a
    // time on the main thread
    private val connectedCheck = CoalescedPost(post = { mainHandler.post(it) }) { checkConnected() }

    private val _welcomeBack = MutableStateFlow<ReengageWelcomeBack?>(null)

    /** The welcome-back sheet for the main screens to show, until the user closes it; null for none. */
    val welcomeBack: StateFlow<ReengageWelcomeBack?> = _welcomeBack.asStateFlow()

    private val _autoConnectOffer = MutableStateFlow(false)

    /** The main screens offer Always-on VPN, until the user answers. */
    val autoConnectOffer: StateFlow<Boolean> = _autoConnectOffer.asStateFlow()

    // the offer published has told the sdk it showed
    private var autoConnectOfferShownSent = false

    private val _remindersEnabled = MutableStateFlow(true)

    /** The Settings switch, Connection reminders: on unless the user turned it off. */
    val remindersEnabled: StateFlow<Boolean> = _remindersEnabled.asStateFlow()

    /**
     * Follows the signed-in device's connection for the life of the process.
     * Call once.
     */
    fun start() {
        app.deviceManager.addDeviceChangeListener { next ->
            mainHandler.post { attach(next) }
        }
        // a command made or run moves the status (QuickConnect.status)
        app.connectCommands.addListener { connectedCheck.request() }
    }

    /**
     * The active network space changed (MainApplication.updateActiveNetworkSpace):
     * its own ReengageInApp, beside its product-event queue, which sends the
     * program's events. The calls still queued for the last space are dropped.
     */
    fun networkSpaceChanged(networkSpace: NetworkSpace, eventQueue: ClientEventQueue?) {
        val next = Sdk.newReengageInApp(networkSpace, Sdk.EventPlatformAndroid, eventQueue)
        spaceInApp = next
        session = Session(next)
        clearPrompts()
        // the region the device is set to, never the network's, for the
        // changes that are news only in some countries
        val region = Locale.getDefault().country
        runForSession { _, inApp -> inApp.setDeviceRegion(region) }
        refreshRemindersEnabled()
    }

    /**
     * The app came to the foreground (the process lifecycle's start): the sdk
     * records the device connected now while it is, else plans the reminders
     * again.
     */
    fun foregrounded() {
        val connectedNow = connected
        runForSession { _, inApp ->
            applyReminderPlan(
                if (connectedNow) {
                    inApp.recordConnected(notificationsPermitted(), utcOffsetSeconds())
                } else {
                    inApp.getReminderPlan(notificationsPermitted(), utcOffsetSeconds())
                }
            )
        }
    }

    /**
     * A plan response the app read: the reminder test's arm and the dated
     * "what changed" items. Every balance read hands it here, as it does to
     * the low-data warning: the balance view model, the start connect gate
     * and the widgets. One for a sign-in that has ended since says nothing.
     * Any thread.
     */
    fun planAnswered(result: SubscriptionBalanceResult) {
        if (app.device == null) {
            return
        }
        runForSession { _, inApp -> inApp.setPlan(result) }
    }

    /**
     * A sign-out starts (MainApplication.logoutInternal): no sdk call runs from
     * here until it ends, so none writes into the state it clears, and the
     * prompts go with the sign-in.
     */
    fun beginSignOut() {
        session = null
        clearPrompts()
    }

    /**
     * The sign-out cleared the space's state: its reminders are withdrawn,
     * pending and shown, and the plan of the cleared state, which schedules
     * none, is applied.
     */
    fun signedOut() {
        val current = spaceInApp ?: return
        session = Session(current)
        ReengageReminderNotification.cancelShown(app)
        runForSession { _, inApp ->
            LocalNotificationScheduler.cancel(app, Sdk.reengageReminderKeys())
            applyReminderPlan(inApp.getReminderPlan(notificationsPermitted(), utcOffsetSeconds()))
        }
        refreshRemindersEnabled()
    }

    /** Reads the Settings switch from the sdk again. */
    fun refreshRemindersEnabled() {
        runForSession { asked, inApp ->
            val enabled = inApp.remindersEnabled
            mainHandler.post {
                if (session === asked) {
                    _remindersEnabled.value = enabled
                }
            }
        }
    }

    /** The user turned Connection reminders on or off: the reminders are planned again. */
    fun setRemindersEnabled(enabled: Boolean) {
        _remindersEnabled.value = enabled
        runForSession { _, inApp ->
            inApp.remindersEnabled = enabled
            applyReminderPlan(inApp.getReminderPlan(notificationsPermitted(), utcOffsetSeconds()))
        }
    }

    /**
     * The main screens started: asks the sdk for the welcome-back sheet to
     * show now. A sheet not yet closed stays as it is.
     */
    fun checkWelcomeBack() {
        runForSession { asked, inApp ->
            val sheet = inApp.welcomeBack ?: return@runForSession
            mainHandler.post {
                if (session === asked && _welcomeBack.value == null) {
                    _welcomeBack.value = sheet
                }
            }
        }
    }

    /** The sheet showed, which starts the sdk's wait before the next one. */
    fun welcomeBackShown() {
        runForSession { _, inApp -> inApp.welcomeBackShown() }
    }

    /** The sheet's Connect, before the app connects as its Connect button does. */
    fun welcomeBackConnect() {
        _welcomeBack.value = null
        runForSession { _, inApp -> inApp.welcomeBackConnect() }
    }

    /** The sheet closed without a connection: Not now, a swipe, Back, or Something else's feedback screen. */
    fun welcomeBackDismissed() {
        _welcomeBack.value = null
        runForSession { _, inApp -> inApp.welcomeBackDismissed() }
    }

    /** A "why did you stop" answer (Sdk.reengageReasons()), which the server takes as the R2 email's one-tap answers. */
    fun submitStopReason(reason: String) {
        runForSession { _, inApp -> inApp.submitStopReason(reason) }
    }

    /** The offer showed: the sdk never makes it again. Once per offer published. */
    fun autoConnectOfferShown() {
        if (autoConnectOfferShownSent) {
            return
        }
        autoConnectOfferShownSent = true
        runForSession { _, inApp -> inApp.autoConnectOfferShown(Sdk.ReengageAutoConnectAlwaysOn) }
    }

    /** The offer's Open VPN settings, before the app opens them; only the user turns Always-on on there. */
    fun autoConnectOfferAccepted() {
        _autoConnectOffer.value = false
        runForSession { _, inApp -> inApp.autoConnectOfferAccepted(Sdk.ReengageAutoConnectAlwaysOn) }
    }

    /** The offer closed without its tap. */
    fun autoConnectOfferDismissed() {
        _autoConnectOffer.value = false
        runForSession { _, inApp -> inApp.autoConnectOfferDismissed(Sdk.ReengageAutoConnectAlwaysOn) }
    }

    /** The user opened the app from a reminder: its quiet days and the change it named. Any thread. */
    fun reminderOpened(day: Long, highlight: String) {
        runForSession { _, inApp -> inApp.recordReminderOpened(day, highlight) }
    }

    /**
     * The reminder for `day` to post now, or null: the sdk re-checks every
     * rule at this moment. A connection that holds now is recorded instead,
     * as at a start while connected: one held since before the reminder was
     * planned, with no start, end or foreground seen since, is not a quiet
     * stretch. Null while no space's state is open in this process, as
     * before the app's state is up and during a sign-out. On the caller's
     * thread (the reminder's worker): the sdk is safe for concurrent use, and
     * the status reads the device from any thread.
     */
    fun takeDueReminder(day: Long, permitted: Boolean): LocalNotification? {
        val current = session ?: return null
        if (QuickConnect.status(app) == QuickConnectStatus.CONNECTED) {
            runForSession { _, inApp ->
                applyReminderPlan(inApp.recordConnected(permitted, utcOffsetSeconds()))
            }
            return null
        }
        return current.inApp.takeDueReminder(day, permitted)
    }

    /**
     * Follows a new device, or none (a sign-in, a sign-out, another space).
     * The last device's connection is not one that ended now: one that ends
     * with a sign-out is not recorded into the state the sign-out clears.
     */
    private fun attach(next: DeviceLocal?) {
        deviceSubs.forEach { it.close() }
        device = next
        connected = false
        deviceSubs = listOfNotNull(
            next?.addWindowStatusChangeListener { connectedCheck.request() },
            next?.addTunnelChangeListener { connectedCheck.request() },
            next?.addConnectChangeListener { connectedCheck.request() },
        )
        connectedCheck.request()
    }

    /** Compares the followed device's status with the last check's, and acts on a start or an end of Connected. */
    private fun checkConnected() {
        val current = device ?: return
        // the device was replaced or signed out since: its attach decides
        if (app.device !== current) {
            return
        }
        val now = QuickConnect.status(app) == QuickConnectStatus.CONNECTED
        if (now == connected) {
            return
        }
        connected = now
        if (now) {
            connectionStarted()
        } else {
            connectionEnded()
        }
    }

    /**
     * Connected: the quiet stretch ends, so the reminders move, and the sdk
     * says whether to offer Always-on VPN. The offer shows only while the app
     * is in front and the connection holds, as the low-data warning's alert
     * does: the sdk records nothing until it shows, so a connection made in
     * the background is offered at a later one.
     */
    private fun connectionStarted() {
        // a reminder still shown was about the quiet stretch this ends
        ReengageReminderNotification.cancelShown(app)
        // the offer's facts at the connection: the system's VPN settings,
        // where the user turns Always-on on, open here; and Always-on is on
        // already, as the system started the tunnel as Always-on or the
        // running service says (API 29 and later), false when nothing says
        val available = Intent(Settings.ACTION_VPN_SETTINGS).resolveActivity(app.packageManager) != null
        val service = app.service?.get()
        val alreadyOn = app.isSystemAlwaysOnVpnActive() || (
            service != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                runCatching { service.isAlwaysOn }.getOrDefault(false)
            )
        runForSession { asked, inApp ->
            applyReminderPlan(inApp.recordConnected(notificationsPermitted(), utcOffsetSeconds()))
            if (inApp.shouldOfferAutoConnect(available, alreadyOn)) {
                mainHandler.post {
                    val foreground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    if (session === asked && connected && foreground && !_autoConnectOffer.value) {
                        Log.i(TAG, "[reengage]offering Always-on VPN")
                        autoConnectOfferShownSent = false
                        _autoConnectOffer.value = true
                    }
                }
            }
        }
    }

    /** No longer Connected: this moment is the last connection, which starts the quiet stretch. */
    private fun connectionEnded() {
        runForSession { _, inApp ->
            applyReminderPlan(inApp.recordConnected(notificationsPermitted(), utcOffsetSeconds()))
        }
    }

    /** The prompts go with the sign-in or the space they were for. */
    private fun clearPrompts() {
        _welcomeBack.value = null
        _autoConnectOffer.value = false
    }

    /**
     * Keeps the plan's reminders pending, their channel made first, so the
     * user can mute it before one comes. The reengage thread.
     */
    private fun applyReminderPlan(plan: LocalNotificationPlan?) {
        plan ?: return
        if (0 < (plan.notifications?.len() ?: 0L)) {
            ReengageReminderNotification.createChannel(app)
        }
        LocalNotificationScheduler.apply(app, plan)
    }

    /** The sdk's notificationsPermitted, asked at each call: the permission or the channel can change any time. */
    private fun notificationsPermitted(): Boolean = ReengageReminderNotification.permitted(app)

    /** The device's offset from UTC now, which places a reminder in the local day. */
    private fun utcOffsetSeconds(): Long =
        TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong() / 1000L

    /**
     * Runs `work` on the reengage thread for the session current now, unless
     * a sign-out or another space has replaced it by the time it runs. Any
     * thread.
     */
    private fun runForSession(work: (asked: Session, inApp: ReengageInApp) -> Unit) {
        val asked = session ?: return
        executor.execute {
            if (session !== asked) {
                return@execute
            }
            try {
                work(asked, asked.inApp)
            } catch (e: Exception) {
                Log.w(TAG, "[reengage]${e.message}", e)
            }
        }
    }
}
