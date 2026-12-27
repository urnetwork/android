package com.bringyour.network

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import com.bringyour.network.ui.settings.HotspotProxyLinks
import com.bringyour.network.ui.wallet.BittensorKeyScreenRequests
import com.bringyour.network.ui.wallet.PayoutKeyOwner
import com.bringyour.sdk.Sdk

/**
 * A no-UI trampoline behind the launcher shortcuts ("Connect", "Disconnect"):
 * applies the request through [QuickConnect] and finishes at once. Only when
 * the app is needed — logged out, the first-ever connect that has to show
 * the system VPN consent dialog, or a connect blocked by insufficient balance
 * (on the upgrade screen) — does it open the app instead. A connect may
 * wait briefly for a fresh account balance (see QuickConnect), so it is
 * declared translucent rather than Theme.NoDisplay, which must finish inside
 * onCreate.
 *
 * It also takes a join notification's tap, the hotspot proxy's devices link
 * (urnetwork://hotspot-proxy, sdk HotspotProxyDevicesLink), as
 * [HotspotProxyLinkActivity] takes another app's: a link only opens Settings >
 * Hotspot proxy on the device it names and never acts on one; any other link
 * only opens the app.
 *
 * Not exported (AndroidManifest.xml): it connects and disconnects, so only the
 * app starts it, by its class. The launcher starts a static shortcut as the
 * app, and the widgets and notifications hold the app's PendingIntents.
 * Another app, automation apps such as Tasker included, cannot start it. A
 * request it does not know only opens the app and never toggles.
 */
class QuickConnectActivity : Activity() {

    companion object {
        const val ACTION_CONNECT = "com.bringyour.network.action.QUICK_CONNECT"
        const val ACTION_DISCONNECT = "com.bringyour.network.action.QUICK_DISCONNECT"
        const val ACTION_TOGGLE = "com.bringyour.network.action.QUICK_TOGGLE"

        /**
         * The overview widget's toggle, which also sits on the lock screen
         * and Samsung's cover screen: while the device is locked it has the
         * user unlock first, then toggles without opening the app.
         */
        const val ACTION_UNLOCK_TOGGLE = "com.bringyour.network.action.QUICK_UNLOCK_TOGGLE"

        /**
         * Open the app on a screen (a widget tap, a reminder's tap): extra
         * [EXTRA_ROUTE] names it, and a connection reminder adds its own
         * (ReengageReminderNotification.opened).
         */
        const val ACTION_OPEN = "com.bringyour.network.action.OPEN"

        /** The widgets pass the action as an extra (Glance starts activities by component, not intent action). */
        const val EXTRA_ACTION = "quick_action"
        const val EXTRA_ROUTE = "route"
        val ACTION_PARAMETER = androidx.glance.action.ActionParameters.Key<String>(EXTRA_ACTION)
        val ROUTE_PARAMETER = androidx.glance.action.ActionParameters.Key<String>(EXTRA_ROUTE)

        const val ROUTE_CONNECT = "connect"
        const val ROUTE_PROVIDER_LOCATIONS = "provider_locations"
        const val ROUTE_CONTRACT_STATS = "contract_stats"
        /** A connect blocked by insufficient balance (see QuickConnect.Result.NEEDS_UPGRADE). */
        const val ROUTE_UPGRADE = "upgrade"
        /** The payout key's reminder, tapped: Earnings with its Key screen (BittensorKeyReminderNotice). */
        const val ROUTE_EARNINGS_KEY = "earnings_key"
        internal const val EXTRA_PAYOUT_OWNER = "payout_key_owner"
        /** The Top 200 claim's notification, tapped: Earnings with the Top 200 screen (Top200ReminderNotice). */
        const val ROUTE_TOP200_CLAIM = "top200_claim"
        /** The trial reminder, tapped: Settings, where the plan row shows the trial (TrialReminderNotice). */
        const val ROUTE_SUBSCRIPTION = "subscription"
        /** A widget's compute balance bar, tapped: Compute balance (T7). */
        const val ROUTE_COMPUTE_BALANCE = "compute_balance"
        /** Open the current user's Needs you list without passing a request or decision. */
        const val ROUTE_NEEDS_YOU = "needs_you"
        /** A program that finished, tapped: its page (ProgramNotifications). Its id follows. */
        const val ROUTE_PROGRAM = "program:"
        /** The week's notice of open work, tapped: Left open (LeftOpenNotifications). */
        const val ROUTE_LEFT_OPEN = "left_open"
        /** An approval that waits, tapped: that one, open to read (SidecarNotices). Its id follows. */
        const val ROUTE_APPROVAL = "approval:"
        /** New mail, tapped: the message (SidecarNotices). Its id follows. */
        const val ROUTE_MAIL = "mail:"
        /** An answer to the person's own request, tapped: the team's repositories (SidecarNotices). Its id follows. */
        const val ROUTE_ANSWER = "answer:"
        /** A support reply's notification, tapped: the Support tab's conversation (SupportReplyNotification). */
        const val ROUTE_SUPPORT = "support"
        /** A hotspot proxy devices link, a join notification's tap: Settings > Hotspot proxy (HotspotProxyLinks). */
        const val ROUTE_HOTSPOT_PROXY = "hotspot_proxy"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext as MainApplication
        // the request acts on the device: in a process just started for it,
        // it runs once the startup has restored the device, without holding
        // the main thread (MainApplication's applicationStartup); nothing
        // shows meanwhile
        app.whenApplicationStateReady(null) {
            if (!isDestroyed) {
                handleRequest(app)
            }
        }
    }

    /** Applies the request this activity was started for, then finishes. */
    private fun handleRequest(app: MainApplication) {
        val action = intent?.action ?: intent?.getStringExtra(EXTRA_ACTION)
        if (action == Intent.ACTION_VIEW) {
            // a join notification's tap: a link opens a screen and never toggles
            HotspotProxyLinkActivity.deliver(app, intent?.dataString)
            openApp()
            return
        }
        if (action == ACTION_OPEN) {
            // a widget tap: hand the screen to the app and open it through its
            // normal entry (LoginActivity decides between sign-in and MainActivity)
            val route = intent?.getStringExtra(EXTRA_ROUTE) ?: ROUTE_CONNECT
            if (route != ROUTE_EARNINGS_KEY || BittensorKeyScreenRequests.prepareReminder(
                    PayoutKeyOwner.active(app.deviceManager),
                    intent?.getStringExtra(EXTRA_PAYOUT_OWNER),
                )
            ) {
                app.widgetRoute.value = route
            }
            // a connection reminder's tap: the sdk records the open
            ReengageReminderNotification.opened(intent)?.let { opened ->
                app.reengage.reminderOpened(opened.day, opened.highlight)
            }
            openApp()
            return
        }
        val onResult: (QuickConnect.Result) -> Unit = { result ->
            if (result != QuickConnect.Result.APPLIED) {
                openApp()
            } else {
                finish()
            }
        }
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (action == ACTION_UNLOCK_TOGGLE && keyguard?.isKeyguardLocked == true) {
            // the system asks for the unlock only for an activity shown over
            // the keyguard (else onDismissError); one it hides is stopped,
            // and with no history finished, before the user could unlock.
            // Nothing toggles unless the unlock succeeds
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    QuickConnect.toggle(app, source = "shortcut", onResult = onResult)
                }

                override fun onDismissCancelled() {
                    finish()
                }

                override fun onDismissError() {
                    finish()
                }
            })
            return
        }
        when (action) {
            ACTION_CONNECT -> QuickConnect.setConnected(app, connect = true, source = "shortcut", onResult = onResult)
            ACTION_DISCONNECT -> QuickConnect.setConnected(app, connect = false, source = "shortcut", onResult = onResult)
            // the overview's toggle while unlocked toggles at once
            ACTION_TOGGLE, ACTION_UNLOCK_TOGGLE -> QuickConnect.toggle(app, source = "shortcut", onResult = onResult)
            // a request it does not know only opens the app
            else -> openApp()
        }
    }

    /**
     * Hands the user to the app and finishes. It runs after the wait for the
     * startup, and a connect's after the wait for its balance, by when the
     * user may have left, and the system may refuse the start
     * (ActivityStart): the refusal is logged, the request has been applied,
     * and the trampoline finishes either way.
     */
    private fun openApp() {
        ActivityStart.handOff(
            this,
            QuickConnect.launchAppIntent(this),
            ActivityStart.logRefusal("the app's start from the quick connect trampoline"),
        )
    }
}
