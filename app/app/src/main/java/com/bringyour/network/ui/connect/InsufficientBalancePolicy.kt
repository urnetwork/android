package com.bringyour.network.ui.connect

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ConnectStatus
import com.bringyour.network.ui.shared.viewmodels.Plan
import com.bringyour.network.widgets.WidgetBalanceSnapshot

/**
 * Decisions for the insufficient balance state, kept pure so they are unit
 * testable without an Android runtime.
 *
 * Insufficient balance is a billing state reported by the server contract, and
 * backend incidents can raise it on funded accounts too. While it holds, connect
 * stays requested and the tunnel keeps capturing, so no traffic leaves outside
 * the tunnel without the user knowing. The app never disconnects on its own:
 * it tells the user (in-app alert plus one notification per entry into the
 * state) and always offers an explicit disconnect next to upgrade.
 *
 * "Held in the tunnel" is a claim about a running tunnel. A connection can be
 * requested with none (its permission refused, another VPN in the way, a packet
 * flow that ended and is being retried), and then nothing is held: the alert and
 * the notification say what the traffic is doing ([refusedTraffic]).
 *
 * A paying account refused at a data limit gets the same alert and notification
 * in words for the limit, with no upgrade on offer ([DataLimitGate]).
 *
 * Where the store's traffic rides the tunnel (the Play flavor,
 * PLAN_CHECKOUT_RIDES_TUNNEL) a held tunnel stops a purchase too. There is no way
 * around it, which could leak: the alert says to disconnect first
 * ([OutOfBalanceNotice.disconnectFirst]), and the user does.
 *
 * Two cases are kept apart (product decision, 2026-10-03):
 * - Start connect: a new connect request from any surface (the connect
 *   screen, a location pick, a link, the Quick Settings tile, the launcher
 *   shortcuts, the widget button). Blocked while out of balance; the surface
 *   opens the upgrade screen instead. See [startConnectBlocked].
 * - Already connected: a connection the user asked for earlier, including the
 *   system restarting or restoring it (boot, package update, service
 *   redelivery) and system Always-on, which owns its own connection. Never
 *   dropped or refused because of balance; traffic is held as above. See
 *   [quickConnectStep] and [InsufficientBalanceMonitor].
 */

/**
 * Whether the connect controls are replaced by the upgrade flow. Supporters and
 * an in-flight subscription balance poll are never gated.
 */
internal fun insufficientBalanceGate(
    insufficientBalance: Boolean,
    currentPlan: Plan,
    isPollingSubscriptionBalance: Boolean,
): Boolean = insufficientBalance && currentPlan != Plan.Supporter && !isPollingSubscriptionBalance

/**
 * The last account balance fetched from the server has nothing left: none
 * available and none held in open contracts (which return what they do not
 * use). Unknown (never fetched, or signed out) and Supporter are never
 * exhausted. The contract status only reports insufficient balance while a
 * connection is up and the SDK clears it with the destination, so this is
 * what a start connect from the disconnected state can see; a start connect
 * reads it only fresh (see [startConnectBalance]).
 */
internal fun accountBalanceExhausted(balance: WidgetBalanceSnapshot?): Boolean =
    balance != null &&
        !balance.isPro &&
        balance.balanceByteCount <= 0 &&
        balance.openTransferByteCount <= 0

/**
 * The insufficient balance the connect controls show. The contract status
 * always counts; the account balance counts only before a connection is
 * requested, so the held-traffic state stays tied to what the connection
 * itself reports.
 */
internal fun displayInsufficientBalance(
    contractInsufficientBalance: Boolean,
    accountBalanceExhausted: Boolean,
    connectRequested: Boolean,
): Boolean = contractInsufficientBalance || (!connectRequested && accountBalanceExhausted)

/**
 * Whether a new connect request must not start the tunnel: the same gate as
 * the connect screen's connect/upgrade swap, over the contract status or the
 * account balance. Never applies to a connection already requested; see
 * [quickConnectStep].
 */
internal fun startConnectBlocked(
    contractInsufficientBalance: Boolean,
    accountBalanceExhausted: Boolean,
    currentPlan: Plan,
    isPollingSubscriptionBalance: Boolean,
): Boolean = insufficientBalanceGate(
    contractInsufficientBalance || accountBalanceExhausted,
    currentPlan,
    isPollingSubscriptionBalance,
)

/**
 * How old the account balance may be for a start connect to be blocked on it.
 * The snapshot is otherwise refreshed only every 30 minutes outside the app,
 * so a zero from before a purchase or a daily refill would send a funded
 * account to upgrade. Matches the other platforms.
 */
internal const val START_CONNECT_BALANCE_MAX_AGE_MILLIS = 60_000L

/** How long a start connect waits for a fresh account balance. */
internal const val START_CONNECT_BALANCE_FETCH_TIMEOUT_MILLIS = 5_000L

/** The account balance was fetched recently enough to block a start connect. */
internal fun startConnectBalanceFresh(balance: WidgetBalanceSnapshot?, nowMillis: Long): Boolean =
    balance != null &&
        balance.updatedAtMillis <= nowMillis &&
        nowMillis - balance.updatedAtMillis <= START_CONNECT_BALANCE_MAX_AGE_MILLIS

/**
 * The account balance a start connect decides on. A fresh cached balance is
 * used as is. Otherwise the balance is fetched: `fetch` calls back once with
 * the fetched balance, or null when the fetch failed or timed out. A failed
 * fetch never blocks (null is not exhausted): the server refuses the contract
 * anyway, and the connection's held state and alert cover it.
 */
internal fun startConnectBalance(
    cached: WidgetBalanceSnapshot?,
    nowMillis: Long,
    fetch: (onBalance: (WidgetBalanceSnapshot?) -> Unit) -> Unit,
    onBalance: (WidgetBalanceSnapshot?) -> Unit,
) {
    if (startConnectBalanceFresh(cached, nowMillis)) {
        onBalance(cached)
    } else {
        fetch(onBalance)
    }
}

/**
 * The start connect gate over its inputs: `onResult` gets once whether the
 * start is refused. Whether the plan is known to be Supporter (the ui's or
 * the jwt's), whether a balance poll runs, and the contract status are read
 * when it decides.
 *
 * A known Supporter plan and a running poll are never refused, so they
 * decide at once, without fetching the balance: the fetch kept a connect tap
 * waiting for up to [START_CONNECT_BALANCE_FETCH_TIMEOUT_MILLIS] (owner
 * report 2026-10-16). Otherwise the account balance decides
 * ([startConnectBalance]), and a fetched balance can still show Pro.
 */
internal fun checkStartConnect(
    isProKnown: () -> Boolean,
    isPollingSubscriptionBalance: () -> Boolean,
    contractInsufficientBalance: () -> Boolean,
    cached: WidgetBalanceSnapshot?,
    nowMillis: Long,
    fetch: (onBalance: (WidgetBalanceSnapshot?) -> Unit) -> Unit,
    onResult: (blocked: Boolean) -> Unit,
) {
    if (isProKnown() || isPollingSubscriptionBalance()) {
        onResult(false)
        return
    }
    startConnectBalance(cached, nowMillis, fetch) { balance ->
        onResult(
            startConnectBlocked(
                contractInsufficientBalance = contractInsufficientBalance(),
                accountBalanceExhausted = accountBalanceExhausted(balance),
                currentPlan = if (isProKnown() || balance?.isPro == true) Plan.Supporter else Plan.Basic,
                isPollingSubscriptionBalance = isPollingSubscriptionBalance(),
            )
        )
    }
}

/**
 * Passes on only the first of a balance fetch's result and its timeout, so a
 * start connect decides exactly once. Main thread only.
 */
internal class FirstBalance(private val onBalance: (WidgetBalanceSnapshot?) -> Unit) {
    private var delivered = false

    fun offer(balance: WidgetBalanceSnapshot?) {
        if (!delivered) {
            delivered = true
            onBalance(balance)
        }
    }
}

internal enum class QuickConnectStep {
    /** The request matches the current state: nothing to do. */
    NONE,
    CONNECT,
    DISCONNECT,
    /** Out of balance: do not start the tunnel, open the upgrade screen. */
    UPGRADE,
}

/**
 * What a quick connect surface (tile, shortcut, widget button) does. A
 * connection already requested is kept as is whatever the balance, so a
 * connect while connected never turns into a disconnect or an upgrade.
 */
internal fun quickConnectStep(
    connectEnabled: Boolean,
    connect: Boolean,
    startConnectBlocked: Boolean,
): QuickConnectStep = when {
    connectEnabled == connect -> QuickConnectStep.NONE
    !connect -> QuickConnectStep.DISCONNECT
    startConnectBlocked -> QuickConnectStep.UPGRADE
    else -> QuickConnectStep.CONNECT
}

/**
 * Whether a quick connect request ends a connect waiting on the balance
 * (BalanceRecovery): the user's own connect, and every disconnect they ask
 * for. That includes one with nothing connected (the step does nothing),
 * such as a tap on the connecting tile that ends a start still waiting on
 * the gate: a refused start's recovery must not reconnect after it.
 */
internal fun quickConnectClearsBalanceRecovery(connect: Boolean, step: QuickConnectStep): Boolean =
    !connect || step == QuickConnectStep.CONNECT

internal data class ConnectActionButtons(
    val upgrade: Boolean,
    val connect: Boolean,
    val disconnect: Boolean,
    val reconnect: Boolean,
    val retry: Boolean = false,
)

/**
 * The drawer's action buttons. In the gate only connect is replaced by upgrade:
 * disconnect remains whenever a connection is requested, so the gate can never
 * strand the user in a tunnel with no exit. A failed connect (the sdk's
 * CONNECT_FAILED) offers retry next to disconnect: the session is still
 * standing, and a retry connects to the selected location again, which rebuilds
 * the connection (the windows app's Retry; linux keeps the disconnect).
 */
internal fun connectActionButtons(
    insufficientBalance: Boolean,
    currentPlan: Plan,
    isPollingSubscriptionBalance: Boolean,
    connectStatus: ConnectStatus,
    displayReconnectTunnel: Boolean,
): ConnectActionButtons {
    val connectionRequested = connectStatus != ConnectStatus.DISCONNECTED
    if (insufficientBalanceGate(insufficientBalance, currentPlan, isPollingSubscriptionBalance)) {
        return ConnectActionButtons(
            upgrade = true,
            connect = false,
            disconnect = connectionRequested,
            reconnect = false,
        )
    }
    return ConnectActionButtons(
        upgrade = false,
        connect = !connectionRequested,
        disconnect = connectionRequested && !displayReconnectTunnel,
        reconnect = displayReconnectTunnel,
        retry = connectStatus == ConnectStatus.CONNECT_FAILED && !displayReconnectTunnel,
    )
}

/**
 * Why the balance is out, from the last account balance: what is missing is
 * either held by open connections, which return what they do not use as they
 * close, or used up until the free refresh or an upgrade.
 */
internal enum class OutOfBalanceKind {
    /** No balance known, Pro, or the balance reads available again: say neither. */
    UNKNOWN,
    /** Enough is reserved (Pending) that its return could bring data back. */
    RESERVED,
    /** Nothing meaningful is reserved: out until the free refresh or an upgrade. */
    EXHAUSTED,
}

/**
 * Reserved or exhausted, by the same threshold the self-recovery waits for
 * ([BALANCE_RECOVERY_THRESHOLD_BYTES]): reserved when at least that much is
 * held by open connections. No time is promised for its return; connections
 * close when they are used up or end.
 */
internal fun outOfBalanceKind(balance: WidgetBalanceSnapshot?): OutOfBalanceKind = when {
    balance == null || balance.isPro -> OutOfBalanceKind.UNKNOWN
    BALANCE_RECOVERY_THRESHOLD_BYTES <= balance.balanceByteCount -> OutOfBalanceKind.UNKNOWN
    BALANCE_RECOVERY_THRESHOLD_BYTES <= balance.openTransferByteCount -> OutOfBalanceKind.RESERVED
    else -> OutOfBalanceKind.EXHAUSTED
}

/**
 * What the traffic is doing while a connection is refused. The tunnel is what
 * holds it: with none running, nothing is held and the traffic goes out the
 * normal way, and saying otherwise implies a protection the user does not have.
 */
internal enum class RefusedTraffic {
    /** No connection is requested: nothing to say about the traffic. */
    NONE,
    /** The tunnel runs and captures the traffic, which waits in it. */
    HELD,
    /** A connection is requested and no tunnel is running. */
    NOT_PROTECTED,
}

internal fun refusedTraffic(connectRequested: Boolean, tunnelStarted: Boolean): RefusedTraffic = when {
    !connectRequested -> RefusedTraffic.NONE
    tunnelStarted -> RefusedTraffic.HELD
    else -> RefusedTraffic.NOT_PROTECTED
}

/** The line for what the traffic is doing, or null for no line. */
@StringRes
internal fun refusedTrafficTextId(dataLimit: Boolean, traffic: RefusedTraffic): Int? = when (traffic) {
    RefusedTraffic.NONE -> null
    RefusedTraffic.HELD ->
        if (dataLimit) R.string.data_limit_held_notice else R.string.insufficient_balance_held_notice
    RefusedTraffic.NOT_PROTECTED -> R.string.conn_not_protected
}

/**
 * A refusal the plan does not explain. The server refuses a paying account with
 * the same status it gives an empty one when a data limit stands in the way: the
 * client's own data cap, or the plan's data. The upgrade gate never applies to
 * it, so without this the account hears nothing.
 *
 * Supporter and the status together do not always mean that. A refusal made
 * before a purchase still stands right after it: the status changes only with the
 * next contract result, and a held connection that sends nothing may not get one.
 * So a refusal seen while the plan was not Supporter says nothing about the
 * Supporter plan until it clears. Process-wide, as the monitor is: an activity
 * recreated over the old refusal must not take it for a limit.
 */
internal class DataLimitGate {
    private var refusedBeforeSupporter = false

    fun observe(
        insufficientBalance: Boolean,
        currentPlan: Plan,
        isPollingSubscriptionBalance: Boolean,
    ): Boolean {
        if (!insufficientBalance) {
            refusedBeforeSupporter = false
            return false
        }
        if (currentPlan != Plan.Supporter) {
            refusedBeforeSupporter = true
        }
        return currentPlan == Plan.Supporter && !refusedBeforeSupporter && !isPollingSubscriptionBalance
    }
}

/** What the out-of-balance notice shows. */
internal data class OutOfBalanceNotice(
    /** "Free data refreshes in {time}." with a Why? link to the data sheet. */
    val refresh: Boolean,
    /** What the traffic is doing with a connection requested. */
    val traffic: RefusedTraffic,
    /** "{amount} is reserved ..." or "You're out of data ...", or neither. */
    val kind: OutOfBalanceKind = OutOfBalanceKind.UNKNOWN,
    /** "You'll be reconnected when data is available again." */
    val willReconnect: Boolean = false,
    /** A Cancel action next to it: a refused start has no Disconnect to stop it. */
    val cancel: Boolean = false,
    /**
     * "To upgrade, press Disconnect first ...": this flavor's checkout goes through
     * the tunnel, and the tunnel is holding the traffic.
     */
    val disconnectFirst: Boolean = false,
)

/**
 * The notice under the drawer's buttons while out of balance. It leads with
 * when the free data refreshes, whether or not a connection is requested, so
 * the upgrade button does not read as the only way back; Why? opens the
 * "About your data" sheet. Then whether the data is reserved or used up, and
 * what the traffic is doing while a connection is requested.
 *
 * While a connect the user asked for waits on the balance (BalanceRecovery,
 * null when there is none), it says the app reconnects by itself: for a held
 * connection, and for a refused start even once the gate has lifted, since
 * that start can still fire. A refused start gets Cancel, the only way to
 * stop it.
 *
 * On a flavor whose checkout goes through the tunnel ([checkoutRidesTunnel]), a
 * tunnel holding the traffic stops a purchase too, so it says to disconnect first,
 * beside the Disconnect it names. Nothing disconnects for the user. With no tunnel
 * running nothing is in the way.
 */
internal fun outOfBalanceNotice(
    buttons: ConnectActionButtons,
    kind: OutOfBalanceKind = OutOfBalanceKind.UNKNOWN,
    recovery: BalanceRecoveryState? = null,
    tunnelStarted: Boolean,
    checkoutRidesTunnel: Boolean = false,
): OutOfBalanceNotice {
    val held = buttons.upgrade && buttons.disconnect
    val startWaiting = recovery?.startWaiting == true
    val willReconnect = recovery?.retriesLeft == true && (startWaiting || held)
    val traffic = refusedTraffic(connectRequested = held, tunnelStarted = tunnelStarted)
    return OutOfBalanceNotice(
        refresh = buttons.upgrade,
        traffic = traffic,
        kind = if (buttons.upgrade) kind else OutOfBalanceKind.UNKNOWN,
        willReconnect = willReconnect,
        cancel = willReconnect && startWaiting,
        disconnectFirst = checkoutRidesTunnel && traffic == RefusedTraffic.HELD,
    )
}

/**
 * Whether the upgrade screen leads with when the free data refreshes and
 * offers Wait for refresh: only when a start connect blocked by the balance
 * opened it (the drawer's out-of-balance button, or a quick connect surface
 * sent to upgrade). Supporters are never blocked, and get no free grant.
 */
internal fun upgradeShowsFreeRefresh(
    openedByStartConnectBlock: Boolean,
    currentPlan: Plan,
): Boolean = openedByStartConnectBlock && currentPlan != Plan.Supporter

/**
 * The session controls the monitor reports to. disconnect is the user's
 * control; the monitor holds it only to make explicit that out of balance
 * never calls it.
 */
internal interface InsufficientBalanceSession {
    fun disconnect()

    /** Posts the notice, or replaces the one showing. With [alerts] false it shows without alerting. */
    fun postNotice(dataLimit: Boolean, traffic: RefusedTraffic, alerts: Boolean)
    fun cancelNotice()
}

/**
 * The sdk's quiet time for the notice (InsufficientBalanceNoticeQuietTime): a
 * notice back within 10 minutes of the last one going away shows without
 * alerting, and each day's new run out still alerts.
 */
internal interface NoticeQuietTime {
    /** A notice goes up where none shows: true when it alerts. */
    fun post(): Boolean

    /** The notice that showed went away. */
    fun remove()
}

/**
 * Reacts to contract status, plan, balance poll and connection observations.
 * An episode starts when insufficient balance is first seen and ends when it
 * clears. The notice says what the traffic is doing, so it is posted once per
 * episode at the first observation where the gate holds or the data limit reads
 * and a connection is requested (a supporter plan or a balance poll at entry
 * defers it), and replaced in place if that stops being true (the tunnel came up,
 * or went away). It is removed when the episode ends or the user disconnects. A
 * disconnect does not re-arm it within the episode.
 *
 * A notice that goes up where none shows alerts as the sdk's [quietTime] says:
 * one back soon after the last one went away shows without alerting. A
 * correction in place never alerts.
 *
 * The plan and the balance poll only exist in the ui, so only [update] posts an
 * episode's notice. The ui runs while the app is in front; what the device says
 * reaches the notice at any time ([deviceChanged]). Not thread safe; feed it from
 * one thread.
 */
internal class InsufficientBalanceMonitor(
    private val session: InsufficientBalanceSession,
    private val quietTime: NoticeQuietTime,
) {
    private var noticePosted = false
    private var noticeShown = false
    private var noticeSaid: Pair<Boolean, RefusedTraffic>? = null

    // the balance came back with the notice up: a refusal brings it back
    private var noticeWithdrawn = false

    fun update(
        insufficientBalance: Boolean,
        currentPlan: Plan,
        isPollingSubscriptionBalance: Boolean,
        connectRequested: Boolean,
        dataLimit: Boolean,
        tunnelStarted: Boolean,
    ) {
        if (!insufficientBalance) {
            noticePosted = false
            noticeWithdrawn = false
            hideNotice()
            return
        }
        if (!connectRequested) {
            noticeWithdrawn = false
            hideNotice()
            return
        }
        if (!dataLimit &&
            !insufficientBalanceGate(insufficientBalance, currentPlan, isPollingSubscriptionBalance)
        ) {
            return
        }
        val traffic = refusedTraffic(connectRequested = true, tunnelStarted = tunnelStarted)
        if (!noticePosted || (noticeShown && (dataLimit to traffic) != noticeSaid)) {
            postNotice(dataLimit, traffic)
        }
    }

    /**
     * The device's contract status, connection request or tunnel changed,
     * whether or not the ui runs. It never posts an episode's first notice, which
     * needs the plan. A notice that shows goes once the balance is back or the
     * connection ends (its own Disconnect, with the app closed), comes back with
     * a refusal after the balance came back, and says what the traffic is doing
     * now.
     */
    fun deviceChanged(insufficientBalance: Boolean, connectRequested: Boolean, tunnelStarted: Boolean) {
        if (!insufficientBalance) {
            noticePosted = false
        }
        if (!connectRequested) {
            noticeWithdrawn = false
            hideNotice()
            return
        }
        if (!insufficientBalance) {
            noticeWithdrawn = noticeWithdrawn || noticeShown
            hideNotice()
            return
        }
        val dataLimit = noticeSaid?.first ?: return
        val traffic = refusedTraffic(connectRequested = true, tunnelStarted = tunnelStarted)
        if (noticeWithdrawn || (noticeShown && (dataLimit to traffic) != noticeSaid)) {
            postNotice(dataLimit, traffic)
        }
    }

    private fun postNotice(dataLimit: Boolean, traffic: RefusedTraffic) {
        // only a notice that goes up asks: a correction never alerts
        val alerts = !noticeShown && quietTime.post()
        noticePosted = true
        noticeShown = true
        noticeWithdrawn = false
        noticeSaid = dataLimit to traffic
        session.postNotice(dataLimit, traffic, alerts)
    }

    private fun hideNotice() {
        if (noticeShown) {
            noticeShown = false
            quietTime.remove()
            session.cancelNotice()
        }
    }
}
