package com.bringyour.network.ui.upgrade

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import com.bringyour.network.BuildConfig
import com.bringyour.network.MainApplication
import com.bringyour.network.QuickConnect
import com.bringyour.network.R
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.redeemTransferBalanceCode.RedeemTransferBalanceCodeSheet
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.connect.QuickConnectStatus
import com.bringyour.network.ui.theme.TextMuted

/*
 * Running out of data (owner decisions D1 to D3, 2026-12-15; the monetize
 * SPEC): "When people run out of data, we want them to subscribe first, then
 * if they are already subscribed, buy data packs."
 *
 * - Free plan (D2): the upgrade screen a blocked connect opens leads with
 *   "You've used today's free data" and sells Pro. The welcome offer is issued
 *   at this moment for a network never issued one (surface out_of_data) and
 *   shown while it is redeemable; otherwise the regular 14-day trial at the
 *   regular price. No data packs.
 * - Pro (D3), refused at the plan's data (the data limit, DataLimitGate): Buy
 *   data, which opens ur.io/buy-data, and Redeem a data code. At the data
 *   limit a running tunnel holds all traffic until the user disconnects, so
 *   the page could not load: while a connection is running or connecting,
 *   Buy data disconnects first, says so ("You'll be disconnected so the page
 *   can load."), and opens the page once the connection is down (owner, D3
 *   addendum, "Disconnect first, say so"), at most 10 s later (parity P3).
 *   With the app's kill switch on the tunnel blocks the page with or without
 *   a connection, so Buy data neither disconnects nor opens; the note says
 *   so, shown before the tap while the switch is on (D3 addendum 2). ur.io
 *   and the api are never exempted from the tunnel. The app's own calls (the redeem, the offer
 *   issue) are not held: the app's package is outside its own VPN.
 * - D1: a build sold through Google Play never links out to buy. It shows
 *   Redeem a data code and "Don't have a code? Data codes can be purchased at
 *   ur.io..." with no link. Every other build (the GitHub APK and F-Droid, the
 *   Solana dApp Store, the Ethos dApp store) gets Buy data.
 */

/**
 * The offer issue call's surface for running out (OnboardingOfferIssueArgs
 * .Surface). The sdk has no OfferSurface constant for it yet; an older server
 * refuses the surface, and the screen keeps the regular trial.
 */
const val OFFER_SURFACE_OUT_OF_DATA = "out_of_data"

/** Where Buy data goes, on the network space's link host. */
private const val BUY_DATA_PATH = "/buy-data"
private const val DEFAULT_LINK_HOST = "ur.io"

/**
 * The distributions (BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION) that may link
 * out to buy data (D1): every build not sold through a store with in-app
 * billing rules. An allowlist, so a new store flavor shows no link until
 * someone decides it may.
 *
 * - android_direct: the github flavor, the GitHub APK and F-Droid
 * - solana_dapp: the Solana dApp Store
 * - ethos_dapp: the Ethos dApp store
 *
 * play (Google Play) is the one store build, and links nowhere.
 */
private val BUY_DATA_LINK_DISTRIBUTIONS = setOf("android_direct", "solana_dapp", "ethos_dapp")

/** Whether a build of [distribution] shows Buy data (D1). */
fun buyDataLinkAllowed(distribution: String?): Boolean =
    distribution != null && distribution in BUY_DATA_LINK_DISTRIBUTIONS

/** This build shows Buy data. */
val BUY_DATA_LINK_ALLOWED: Boolean = buyDataLinkAllowed(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION)

/** The Buy data page on [linkHostName], the active network space's link host; blank is ur.io. */
fun buyDataUrl(linkHostName: String?): String =
    "https://${linkHostName?.trim().orEmpty().ifEmpty { DEFAULT_LINK_HOST }}$BUY_DATA_PATH"

/** What a tap on Buy data does. */
enum class BuyDataTap {
    /** A store build: there is no Buy data to tap. */
    NONE,
    /** Opens the page at once. */
    OPEN,
    /** Disconnects, says so, then opens the page (D3 addendum). */
    DISCONNECT_THEN_OPEN,
    /**
     * The app's kill switch is on: its tunnel blocks the page with or without a
     * connection, so nothing disconnects and nothing opens; it says so (D3
     * addendum 2).
     */
    KILL_SWITCH_NOTE,
}

/**
 * What Buy data does on a build that links out ([linkAllowed]): with the
 * app's own kill switch on ([killSwitch], `routeLocal` off), it says the page
 * can't load here, since the tunnel captures and blocks with or without a
 * connection (vpnServiceRequired); with a connection running or connecting
 * ([connectionRequested]) it disconnects first; else it opens the page.
 * Android's own always-on lockdown is not detected.
 */
fun buyDataTap(linkAllowed: Boolean, killSwitch: Boolean, connectionRequested: Boolean): BuyDataTap = when {
    !linkAllowed -> BuyDataTap.NONE
    killSwitch -> BuyDataTap.KILL_SWITCH_NOTE
    connectionRequested -> BuyDataTap.DISCONNECT_THEN_OPEN
    else -> BuyDataTap.OPEN
}

/**
 * The longest Buy data waits for the connection to go down before it opens
 * the page anyway, the settle included (parity P3: at most 10 s).
 */
internal const val BUY_DATA_DISCONNECT_WAIT_MILLIS = 10_000L

// how often the wait looks, and the moment it leaves the tunnel to close once
// the connection reads down
private const val BUY_DATA_POLL_MILLIS = 250L
private const val BUY_DATA_SETTLE_MILLIS = 500L

/**
 * The page opens now: the connection reads down ([status]), or the wait
 * has run [waitedMillis] to its end.
 */
internal fun buyDataOpensNow(status: QuickConnectStatus, waitedMillis: Long): Boolean =
    status == QuickConnectStatus.DISCONNECTED ||
        status == QuickConnectStatus.NOT_SIGNED_IN ||
        BUY_DATA_DISCONNECT_WAIT_MILLIS <= waitedMillis

/**
 * How long after the connection reads down the page waits for the tunnel to
 * close: the settle, cut so the whole wait stays within the cap (P3).
 */
internal fun buyDataSettleMillis(waitedMillis: Long): Long =
    BUY_DATA_SETTLE_MILLIS.coerceAtMost((BUY_DATA_DISCONNECT_WAIT_MILLIS - waitedMillis).coerceAtLeast(0L))

/** Opens [url] in the browser. */
private fun openBuyData(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * Disconnects, says so, and opens [url] once the connection is down. Process
 * wide on the main looper, since the data limit notice that asked goes away
 * with the connection.
 */
private fun disconnectThenOpenBuyData(app: MainApplication, disconnect: () -> Unit, url: String) {
    disconnect()
    Toast.makeText(app, R.string.out_of_data_buy_data_disconnect_note, Toast.LENGTH_LONG).show()
    val handler = Handler(Looper.getMainLooper())
    val start = SystemClock.elapsedRealtime()
    lateinit var check: Runnable
    check = Runnable {
        val waited = SystemClock.elapsedRealtime() - start
        if (buyDataOpensNow(QuickConnect.status(app), waited)) {
            handler.postDelayed({ openBuyData(app, url) }, buyDataSettleMillis(waited))
        } else {
            // the last look lands on the cap
            handler.postDelayed(check, BUY_DATA_POLL_MILLIS.coerceAtMost(BUY_DATA_DISCONNECT_WAIT_MILLIS - waited))
        }
    }
    handler.postDelayed(check, BUY_DATA_POLL_MILLIS)
}

/** What a free plan's out-of-data screen offers, for its events: the welcome offer while it shows, else the trial. */
fun outOfDataFreeOffer(welcomeOfferShown: Boolean): String =
    if (welcomeOfferShown) ClientEvents.UPSELL_OFFER_WELCOME else ClientEvents.UPSELL_OFFER_TRIAL

/**
 * Whether to issue the welcome offer now that a free network ran out (D2):
 * never issued (the plan response carries none, once it has loaded), not held
 * out of the in-app offer, and not Pro. The server issues once and never
 * again after an expiry, so a second call only reads the record.
 */
fun shouldIssueOutOfDataOffer(
    isPro: Boolean,
    balanceLoaded: Boolean,
    offerIssued: Boolean,
    offerHoldout: Boolean,
): Boolean = !isPro && balanceLoaded && !offerIssued && !offerHoldout

/**
 * Set by the upgrade destination while it is the free plan's out-of-data
 * screen: the plan picker's button reports its tap here, and the destination
 * sends upsell.out_of_data.tapped with the offer the screen shows.
 */
val LocalOutOfDataUpsellTapped = compositionLocalOf<(() -> Unit)?> { null }

// the day (UTC) the Pro plan's out-of-data actions last reported showing
private const val UPSELL_PREFERENCES = "out_of_data_upsell"
private const val PRO_SHOWN_DAY_KEY = "pro_shown_day"
private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

/** upsell.out_of_data.shown for the Pro plan's actions, at most once a day. */
private fun proUpsellShown(context: Context) {
    val preferences = context.getSharedPreferences(UPSELL_PREFERENCES, Context.MODE_PRIVATE)
    val day = Math.floorDiv(System.currentTimeMillis(), DAY_MILLIS)
    if (preferences.getLong(PRO_SHOWN_DAY_KEY, -1L) == day) {
        return
    }
    preferences.edit { putLong(PRO_SHOWN_DAY_KEY, day) }
    ClientEvents.upsellOutOfDataShown(ClientEvents.UPSELL_PLAN_PRO, ClientEvents.UPSELL_OFFER_DATA)
}

/**
 * A Pro plan refused at its data (D3), under the data limit notice: what a
 * data pack does, Buy data where this build may link out (D1), Redeem a data
 * code, and on a store build where codes are sold, without a link. The redeem
 * sheet is the Balance codes screen's; [refreshBalance] reads the balance
 * once a code is credited, which lifts the refusal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProOutOfDataActions(
    refreshBalance: () -> Unit,
    // a connection is running or connecting
    connectionRequested: Boolean = false,
    // the user's Disconnect
    disconnect: () -> Unit = {},
) {
    val context = LocalContext.current
    var isPresentingRedeemSheet by rememberSaveable { mutableStateOf(false) }
    val redeemSheetState = rememberFoldSafeSheetState()
    // Buy data was tapped with the kill switch on (D3 addendum 2)
    var killSwitchNoteShown by rememberSaveable { mutableStateOf(false) }
    // the app's own kill switch, followed live: its note shows before the
    // tap, as Apple's does (parity note to P7 of the audit)
    val device = (context.applicationContext as? MainApplication)?.device
    var killSwitchOn by remember(device) { mutableStateOf(device?.routeLocal == false) }
    if (BUY_DATA_LINK_ALLOWED) {
        DisposableEffect(device) {
            val sub = device?.addRouteLocalChangeListener { routeLocal ->
                Handler(Looper.getMainLooper()).post { killSwitchOn = !routeLocal }
            }
            onDispose { sub?.close() }
        }
    }

    LaunchedEffect(Unit) {
        proUpsellShown(context.applicationContext)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(id = R.string.out_of_data_pro_body),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .testTag("acceptance.out_of_data_pro_body")
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (BUY_DATA_LINK_ALLOWED) {
                URButton(
                    onClick = {
                        ClientEvents.upsellOutOfDataTapped(ClientEvents.UPSELL_PLAN_PRO, ClientEvents.UPSELL_OFFER_DATA)
                        val app = context.applicationContext as? MainApplication
                        val url = buyDataUrl(app?.deviceManager?.networkSpace?.linkHostName)
                        val tap = buyDataTap(
                            linkAllowed = BUY_DATA_LINK_ALLOWED,
                            killSwitch = app?.device?.routeLocal == false,
                            connectionRequested = connectionRequested,
                        )
                        when (tap) {
                            BuyDataTap.NONE -> {}
                            // the tunnel blocks the page either way: say so, open nothing
                            BuyDataTap.KILL_SWITCH_NOTE -> killSwitchNoteShown = true
                            // the held tunnel would hold the page too
                            BuyDataTap.DISCONNECT_THEN_OPEN -> if (app != null) {
                                disconnectThenOpenBuyData(app, disconnect, url)
                            } else {
                                openBuyData(context, url)
                            }
                            BuyDataTap.OPEN -> openBuyData(context, url)
                        }
                    },
                    style = ButtonStyle.OUTLINE,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("acceptance.out_of_data_buy_data")
                ) { buttonTextStyle ->
                    Text(
                        stringResource(id = R.string.out_of_data_buy_data),
                        style = buttonTextStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
            URButton(
                onClick = {
                    ClientEvents.upsellOutOfDataTapped(ClientEvents.UPSELL_PLAN_PRO, ClientEvents.UPSELL_OFFER_DATA)
                    isPresentingRedeemSheet = true
                },
                style = ButtonStyle.OUTLINE,
                modifier = Modifier
                    .weight(1f)
                    .testTag("acceptance.out_of_data_redeem_code")
            ) { buttonTextStyle ->
                Text(
                    stringResource(id = R.string.redeem_balance_code),
                    style = buttonTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        if (BUY_DATA_LINK_ALLOWED && (killSwitchOn || killSwitchNoteShown)) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = R.string.out_of_data_buy_data_kill_switch_note),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("acceptance.out_of_data_buy_data_kill_switch_note")
            )
        }
        if (!BUY_DATA_LINK_ALLOWED) {
            // a store build: where codes are sold, and no link to it (D1)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = R.string.balance_code_where_to_buy),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("acceptance.out_of_data_where_to_buy")
            )
        }
    }

    if (isPresentingRedeemSheet) {
        RedeemTransferBalanceCodeSheet(
            sheetState = redeemSheetState,
            setIsPresenting = { isPresentingRedeemSheet = it },
            onSuccess = { refreshBalance() },
        )
    }
}
