package com.bringyour.network

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.Data
import androidx.work.workDataOf
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.network.ui.components.formatRefreshCountdown
import com.bringyour.network.ui.components.freeRefreshCountdown
import com.bringyour.network.ui.components.nextFreeRefreshMillis
import com.bringyour.network.ui.upgrade.cryptoTermWindowOf
import com.bringyour.network.ui.upgrade.isGiftStore
import com.bringyour.network.utils.formatBalanceBytes
import com.bringyour.sdk.SubscriptionBalanceResult
import com.bringyour.sdk.SubscriptionDetailsResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.DateFormat
import java.time.OffsetDateTime
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/*
 * Data and plan alerts (owner decision D4, 2026-12-15; the monetize SPEC):
 *
 * - Low data, free plan only: once no more than 20% of the day's free data is
 *   left, the connect screen shows a banner with Get Pro, which opens the same
 *   Pro offer as running out does (D2).
 * - Pro ending, a year of Pro that will not renew on its own (crypto, USDC on
 *   Solana, a gift, a manual grant, any Pro window with auto-renew off): from
 *   14 days before its end, a banner with Renew. A crypto year ends at its
 *   grace end (the window's end_time, the date the server's pro_ending email
 *   names); its renewal is never asked for before the paid term ends (D4
 *   addendum, 2026-12-15). One renewal notice per screen (parity P15): the
 *   crypto term's own notice (CryptoTermNotice) is on the Account screen
 *   only, so the connect screen's banner shows beside it. Renew opens the
 *   store's own Manage subscription for a card, App Store or Google Play
 *   window, never a new purchase, and the plans for the rest (P9).
 *
 * Each may also post one local notification, on its own channel ("Data and
 * plan alerts"): low data at most once per free-data day, Pro ending once at
 * the 14-day mark. A year paid in a coin posts no Pro-ending notification:
 * its renewal notice is in the app only, and the server emails at 14 and 2
 * days (cross-app rule 2026-12-15); a gift, a manual grant and a store
 * subscription with renewal off (Google Play, the App Store, a card, Gamma)
 * do. Only when notifications are already allowed: the app never asks for
 * the permission for these. The Settings switch "Data and plan alerts" (on
 * by default) controls the notifications alone, never the banners: off
 * withdraws the pending and the shown ones (P13), and a sign-out keeps it as
 * the user set it.
 *
 * The free plan's low-data banner stands in for the sdk's low-data warning on
 * that plan (MainApplication.showLowDataWarningForBalance): one alert, under
 * the one switch. Pro keeps the sdk's warning.
 *
 * Where the facts come from:
 * - the low data, from every plan response the app reads (balanceRead), the
 *   way the usage bar reads it: available is balance_byte_count, of the day's
 *   start_balance_byte_count;
 * - the end of a Pro that will not renew, from GET /subscription/details
 *   (proDetailsRead), which the balance view model reads while the plan is
 *   Pro. The sdk's SubscriptionStateTracker reads the same details for the
 *   trial but does not hand them out (see REPORT-android.md).
 *
 * The Pro-ending notification is kept pending with the app's local
 * notifications (LocalNotificationScheduler, kind data_plan_alerts.pro_ending
 * under its one key) for the 14-day mark; a later end (a renewal), no end, the
 * end passing, the switch turned off, or a sign-out withdraws it, pending or
 * shown (P12). Like the trial reminder it is planned from the last details
 * the app read.
 */

/** The rules, kept pure so they are unit testable without an Android runtime. */
internal object DataPlanAlertRules {

    const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    /** Low means no more than this part of the day's start balance is left. */
    const val LOW_DATA_PERCENT = 20L

    /** The Pro-ending banner and notification start this long before the end. */
    const val PRO_ENDING_LEAD_MILLIS = 14L * DAY_MILLIS

    /**
     * The free-data day [nowMillis] falls in: the server grants the free
     * daily balance at 00:00 UTC (DataInfo.nextFreeRefreshMillis), so a day
     * runs from one UTC midnight to the next.
     */
    fun freeDataDay(nowMillis: Long): Long = Math.floorDiv(nowMillis, DAY_MILLIS)

    /**
     * The low-data banner shows: a free plan, with some data left, and that no
     * more than [LOW_DATA_PERCENT] of the day's start. Out of data (nothing
     * left) is the out-of-balance notice's.
     */
    fun lowData(isPro: Boolean, startBalanceByteCount: Long, balanceByteCount: Long): Boolean =
        !isPro &&
            0L < startBalanceByteCount &&
            0L < balanceByteCount &&
            balanceByteCount * 100L <= startBalanceByteCount * LOW_DATA_PERCENT

    /**
     * The end of a Pro that will not renew, or null: every Pro window the
     * network holds now is known not to renew, none is in a store's free
     * trial (the trial's status line speaks for it), and the one that ends
     * last is not a monthly one (the words are for a year of Pro). An unknown
     * renewal reads as renewing: no alert on a guess.
     */
    fun nonRenewingProEnd(windows: List<ProWindow>, nowMillis: Long): Long? =
        nonRenewingProEndWindow(windows, nowMillis)?.endTimeMillis

    /** The window whose end [nonRenewingProEnd] is, or null. */
    fun nonRenewingProEndWindow(windows: List<ProWindow>, nowMillis: Long): ProWindow? {
        val current = windows.filter { nowMillis < it.endTimeMillis }
        if (current.isEmpty() || current.any { it.renews || it.inTrial }) {
            return null
        }
        val last = current.maxBy { it.endTimeMillis }
        if (last.cadence == CADENCE_MONTHLY) {
            return null
        }
        return last
    }

    /**
     * Whether the end of a Pro window of [store] may post the one local
     * notification (cross-app rule, 2026-12-15; parity P7): a gift ([gift],
     * the sdk's gift family), a manual grant, or a store subscription with
     * renewal off (Google Play, the App Store, a card, Gamma, which renews by
     * default like a store). A year paid in a coin or by x402 never: its
     * renewal notice is in the app only and never a system notification, and
     * the server emails at 14 and 2 days (ZCASH-CONTRACT.md 6.2). A store no
     * one has decided on posts none. Its banner shows either way.
     */
    fun endNoticePosts(store: String, gift: Boolean): Boolean =
        gift || store.lowercase() in NOTIFYING_STORES

    /** The Pro-ending window: from 14 days before the end until it. */
    fun proEndingShows(endMillis: Long?, nowMillis: Long): Boolean =
        endMillis != null && endMillis - PRO_ENDING_LEAD_MILLIS <= nowMillis && nowMillis < endMillis

    /**
     * Where Renew for the Pro ending in a window of [store] goes (parity P9):
     * a card (stripe), App Store or Google Play window with renewal off is
     * turned back on in that store's own Manage subscription, never bought
     * again; a gift, a manual grant, a coin or Gamma opens the plans.
     */
    fun renewDestination(store: String?): RenewDestination = when (store?.lowercase()) {
        "google" -> RenewDestination.GOOGLE_PLAY_SUBSCRIPTIONS
        "stripe", "apple" -> RenewDestination.MANAGE_SUBSCRIPTION
        else -> RenewDestination.PLANS
    }

    /**
     * The first moment a renewal of the Pro ending at [endMillis] may be
     * asked for: a crypto year's renewal never before its paid term ends
     * (D4 addendum). Null when the ending Pro is not the crypto term's (its
     * window ends at the term's grace end, the details' end_time).
     */
    fun renewalPromptFloorMillis(endMillis: Long, term: CryptoTermWindow?): Long? =
        term?.takeIf { Math.abs(it.graceEndMillis - endMillis) < SAME_END_MILLIS }?.termEndMillis

    /**
     * The connect screen's Pro-ending banner shows: in its window, and not
     * before a crypto year's paid term ends (D4 addendum). The crypto term's
     * own notice is on the Account screen only, so it does not hide this one
     * (one renewal notice per screen, parity P15).
     */
    fun proEndingBannerShows(endMillis: Long?, nowMillis: Long, term: CryptoTermWindow?): Boolean {
        if (endMillis == null || !proEndingShows(endMillis, nowMillis)) {
            return false
        }
        val floor = renewalPromptFloorMillis(endMillis, term)
        return floor == null || floor <= nowMillis
    }

    /** When the Pro-ending notification is due: the 14-day mark, and for a crypto year not before its paid term ends. */
    fun proEndingNoticeAtMillis(endMillis: Long, term: CryptoTermWindow? = null): Long =
        maxOf(endMillis - PRO_ENDING_LEAD_MILLIS, renewalPromptFloorMillis(endMillis, term) ?: Long.MIN_VALUE)

    /**
     * Whether a store's entry renews: unknown renews, and an Apple family
     * member's Pro rides on the organizer's subscription, which the member is
     * not billed for (the server answers no renewal for it).
     */
    fun renews(store: String, autoRenew: Boolean, autoRenewKnown: Boolean, cancelAtPeriodEnd: Boolean): Boolean {
        if (store.equals(APPLE_FAMILY_STORE, ignoreCase = true)) {
            return true
        }
        if (cancelAtPeriodEnd) {
            return false
        }
        return !autoRenewKnown || autoRenew
    }

    // the server's market for an Apple family member's Pro (SubscriptionMarketAppleFamily)
    private const val APPLE_FAMILY_STORE = "apple_family"

    // the markets whose Pro-ending may notify besides a gift (endNoticePosts)
    private val NOTIFYING_STORES = setOf("manual", "google", "apple", "stripe", "gamma")

    // SubscriptionDetail.Cadence for a monthly plan (the sdk's SubscriptionCadenceMonthly)
    private const val CADENCE_MONTHLY = "monthly"

    // the details' end_time and the crypto term's grace_end_time name the same moment
    private const val SAME_END_MILLIS = 60_000L
}

/** One store's Pro window, from GET /subscription/details. */
internal data class ProWindow(
    val store: String,
    val endTimeMillis: Long,
    val renews: Boolean,
    // yearly | monthly | "" (SubscriptionDetail.Cadence)
    val cadence: String,
    val inTrial: Boolean,
    // its end may post the local notification (DataPlanAlertRules.endNoticePosts)
    val endNoticePosts: Boolean = false,
)

/** The Pro windows of a details answer; an entry whose end does not parse is left out. */
internal fun proWindows(
    result: SubscriptionDetailsResult?,
    gift: (String) -> Boolean = { isGiftStore(it) },
): List<ProWindow> {
    val list = result?.subscriptions ?: return emptyList()
    return (0 until list.len()).mapNotNull { list.get(it) }.mapNotNull { detail ->
        val end = rfc3339Millis(detail.endTime) ?: return@mapNotNull null
        val store = detail.store ?: ""
        ProWindow(
            store = store,
            endTimeMillis = end,
            renews = DataPlanAlertRules.renews(store, detail.autoRenew, detail.autoRenewKnown, detail.cancelAtPeriodEnd),
            cadence = detail.cadence ?: "",
            inTrial = detail.trial != null,
            endNoticePosts = DataPlanAlertRules.endNoticePosts(store, gift(store)),
        )
    }
}

internal fun rfc3339Millis(value: String?): Long? {
    if (value.isNullOrBlank()) {
        return null
    }
    return runCatching { OffsetDateTime.parse(value.trim()).toInstant().toEpochMilli() }.getOrNull()
}

/**
 * A year of Pro paid in a coin, from the plan response (crypto_term): when
 * its paid term ends and when the grace, and Pro with it, ends.
 */
internal data class CryptoTermWindow(val termEndMillis: Long, val graceEndMillis: Long)

internal fun cryptoTermWindow(termEndTime: String?, graceEndTime: String?): CryptoTermWindow? {
    val termEnd = rfc3339Millis(termEndTime) ?: return null
    val graceEnd = rfc3339Millis(graceEndTime) ?: return null
    return CryptoTermWindow(termEndMillis = termEnd, graceEndMillis = graceEnd)
}

/** The low-data banner: the data still available, on the free-data day it was read. */
data class LowDataAlert(val availableByteCount: Long, val day: Long)

/** Where the Pro-ending banner's Renew goes (DataPlanAlertRules.renewDestination). */
enum class RenewDestination {
    /** The plans (Get Pro): a gift, a manual grant, a coin, Gamma. */
    PLANS,
    /** Google Play's subscriptions page for this app. */
    GOOGLE_PLAY_SUBSCRIPTIONS,
    /** ur.io's Manage subscription where the flavor may link to it, else the Account screen: a card or the App Store. */
    MANAGE_SUBSCRIPTION,
}

/** The Pro-ending banner: the end, and where Renew goes. */
data class ProEndingAlert(val endMillis: Long, val renew: RenewDestination)

/**
 * The alerts' state for the screens, the Settings switch, and their
 * notifications. Any thread unless a member says otherwise.
 */
@Singleton
class DataPlanAlerts @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val context = context.applicationContext

    // lazy: the application is injected before credential storage unlocks
    // (Direct Boot), and these preferences live in credential storage
    private val preferences by lazy { alertPreferences(this.context) }

    private val _enabled by lazy { MutableStateFlow(preferences.getBoolean(KEY_ENABLED, ENABLED_DEFAULT)) }

    /** The Settings switch "Data and plan alerts": the notifications only. */
    val enabled: StateFlow<Boolean> by lazy { _enabled.asStateFlow() }

    private val _lowData = MutableStateFlow<LowDataAlert?>(null)

    /** The low-data banner to show, null for none (a Pro plan, enough data, or closed for the day). */
    val lowData: StateFlow<LowDataAlert?> = _lowData.asStateFlow()

    private val _proEnding = MutableStateFlow<ProEndingAlert?>(null)

    // the coin-paid term of the last plan response (cryptoTermWindowOf, null
    // on Play and for none)
    @Volatile
    private var termWindow: CryptoTermWindow? = null

    /** The Pro-ending banner to show, null for none. */
    val proEnding: StateFlow<ProEndingAlert?> = _proEnding.asStateFlow()

    /**
     * Turns the notifications on or off. Off withdraws them, pending and shown
     * (parity P13); on plans the Pro-ending one again. Neither posts again
     * what already posted: low data once per free-data day, Pro ending once
     * per end.
     */
    fun setEnabled(enabled: Boolean) {
        if (_enabled.value == enabled) {
            return
        }
        preferences.edit { putBoolean(KEY_ENABLED, enabled) }
        _enabled.value = enabled
        if (!enabled) {
            withdrawLowDataNotice()
        }
        planProEndingNotice(storedProEnd(), System.currentTimeMillis())
    }

    /**
     * A plan response the app read, from anywhere it reads one (the balance
     * view model, the start connect read, the widgets): the low-data banner
     * follows it, and its notification posts at most once per free-data day.
     */
    @Synchronized
    fun balanceRead(result: SubscriptionBalanceResult, nowMillis: Long = System.currentTimeMillis()) {
        // a crypto year's term: the Pro-ending banner and notification wait
        // for its paid term to end (D4 addendum)
        val term = cryptoTermWindowOf(result)
        if (term != termWindow) {
            termWindow = term
            updateProEnding(storedProEnd(), nowMillis)
        }
        val isPro = result.currentSubscription != null
        if (!DataPlanAlertRules.lowData(isPro, result.startBalanceByteCount, result.balanceByteCount)) {
            if (_lowData.value != null || preferences.getBoolean(KEY_LOW_DATA_NOTICE_SHOWN, false)) {
                _lowData.value = null
                // new data, or Pro: the notification is over too
                withdrawLowDataNotice()
            }
            return
        }
        val day = DataPlanAlertRules.freeDataDay(nowMillis)
        val alert = LowDataAlert(availableByteCount = result.balanceByteCount, day = day)
        _lowData.value = if (preferences.getLong(KEY_LOW_DATA_CLOSED_DAY, -1L) == day) null else alert
        if (preferences.getLong(KEY_LOW_DATA_NOTICE_DAY, -1L) != day && _enabled.value && allowed(context)) {
            if (postLowDataNotice(alert, nowMillis)) {
                preferences.edit {
                    putLong(KEY_LOW_DATA_NOTICE_DAY, day)
                    putBoolean(KEY_LOW_DATA_NOTICE_SHOWN, true)
                }
            }
        }
    }

    /** The user closed the low-data banner: it stays closed for the rest of the free-data day. */
    fun closeLowData() {
        preferences.edit { putLong(KEY_LOW_DATA_CLOSED_DAY, DataPlanAlertRules.freeDataDay(System.currentTimeMillis())) }
        _lowData.value = null
    }

    /**
     * The details read while the plan is Pro, or null when the plan is not
     * Pro: the Pro-ending banner follows them, and its notification is
     * planned for the 14-day mark. Main thread.
     */
    internal fun proDetailsRead(windows: List<ProWindow>?, nowMillis: Long = System.currentTimeMillis()) {
        val ending = windows?.let { DataPlanAlertRules.nonRenewingProEndWindow(it, nowMillis) }
        val end = ending?.endTimeMillis
        val posts = ending?.endNoticePosts == true
        val store = ending?.store
        if (end != storedProEnd() ||
            posts != preferences.getBoolean(KEY_PRO_END_NOTICE_POSTS, false) ||
            store != preferences.getString(KEY_PRO_END_STORE, null)
        ) {
            preferences.edit {
                if (end == null) remove(KEY_PRO_END) else putLong(KEY_PRO_END, end)
                putBoolean(KEY_PRO_END_NOTICE_POSTS, posts)
                if (store == null) remove(KEY_PRO_END_STORE) else putString(KEY_PRO_END_STORE, store)
            }
        }
        updateProEnding(end, nowMillis)
    }

    /** The banner and the pending notification for the Pro ending at [end], null for none. */
    @Synchronized
    private fun updateProEnding(end: Long?, nowMillis: Long) {
        val term = termWindow
        val closed = preferences.getLong(KEY_PRO_ENDING_CLOSED_DAY, -1L) == DataPlanAlertRules.freeDataDay(nowMillis)
        _proEnding.value = end?.takeIf {
            !closed && DataPlanAlertRules.proEndingBannerShows(it, nowMillis, term)
        }?.let {
            ProEndingAlert(
                endMillis = it,
                renew = DataPlanAlertRules.renewDestination(preferences.getString(KEY_PRO_END_STORE, null)),
            )
        }
        planProEndingNotice(end, nowMillis)
    }

    /** The user closed the Pro-ending banner: it comes back the next day, until the end. */
    fun closeProEnding() {
        preferences.edit { putLong(KEY_PRO_ENDING_CLOSED_DAY, DataPlanAlertRules.freeDataDay(System.currentTimeMillis())) }
        _proEnding.value = null
    }

    /**
     * A banner showed: its alert.*.shown event, at most once per free-data
     * day each, so a recomposition or a return to the screen sends none.
     */
    fun bannerShown(kind: AlertKind) {
        val day = DataPlanAlertRules.freeDataDay(System.currentTimeMillis())
        val key = when (kind) {
            AlertKind.LOW_DATA -> KEY_LOW_DATA_EVENT_DAY
            AlertKind.PRO_ENDING -> KEY_PRO_ENDING_EVENT_DAY
        }
        if (preferences.getLong(key, -1L) == day) {
            return
        }
        preferences.edit { putLong(key, day) }
        when (kind) {
            AlertKind.LOW_DATA -> ClientEvents.alertDataLowShown()
            AlertKind.PRO_ENDING -> ClientEvents.alertProEndingShown()
        }
    }

    /**
     * A sign-out: the banners and the notifications, pending and shown, go
     * with the account (parity P12). The switch stays as the user set it, as
     * the trial reminder's does (parity P13).
     */
    fun signedOut() {
        runCatching {
            _lowData.value = null
            _proEnding.value = null
            termWindow = null
            LocalNotificationScheduler.cancelKey(context, PRO_ENDING_KEY)
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(LOW_DATA_NOTIFICATION_ID)
            manager.cancel(PRO_ENDING_NOTIFICATION_ID)
            val enabled = preferences.getBoolean(KEY_ENABLED, ENABLED_DEFAULT)
            preferences.edit {
                clear()
                putBoolean(KEY_ENABLED, enabled)
            }
        }.onFailure {
            Log.i(TAG, "[data plan alerts]sign out: ${it.message}")
        }
    }

    private fun storedProEnd(): Long? =
        if (preferences.contains(KEY_PRO_END)) preferences.getLong(KEY_PRO_END, 0L) else null

    /**
     * Keeps the Pro-ending notification pending for the 14-day mark, posts it
     * now when the mark has passed, or withdraws it: once per end. The one
     * shown goes once it is over: a renewal (another end, or none), its end
     * passed, or the switch off (parity P12, P13).
     */
    private fun planProEndingNotice(end: Long?, nowMillis: Long) {
        val postedEnd = preferences.getLong(KEY_PRO_ENDING_NOTICE_END, -1L)
        if (postedEnd != -1L) {
            if (end != postedEnd || nowMillis >= postedEnd) {
                withdrawProEndingNotice()
                preferences.edit { remove(KEY_PRO_ENDING_NOTICE_END) }
            } else if (!_enabled.value) {
                // still posted once for this end: on again does not repost it
                withdrawProEndingNotice()
            }
        }
        if (end == null || !_enabled.value || nowMillis >= end ||
            // a year paid in a coin, or a store no one decided on: no notification
            !preferences.getBoolean(KEY_PRO_END_NOTICE_POSTS, false) ||
            preferences.getLong(KEY_PRO_ENDING_NOTICE_END, -1L) == end
        ) {
            LocalNotificationScheduler.cancelKey(context, PRO_ENDING_KEY)
            return
        }
        val noticeAt = DataPlanAlertRules.proEndingNoticeAtMillis(end, termWindow)
        if (noticeAt <= nowMillis) {
            LocalNotificationScheduler.cancelKey(context, PRO_ENDING_KEY)
            if (allowed(context) && postProEndingNotice(context, end)) {
                preferences.edit { putLong(KEY_PRO_ENDING_NOTICE_END, end) }
            }
            return
        }
        LocalNotificationScheduler.schedule(
            context,
            PRO_ENDING_KEY,
            PRO_ENDING_KIND,
            noticeAt,
            workDataOf(DATA_END_MILLIS to end),
        )
    }

    @SuppressLint("MissingPermission")
    private fun postLowDataNotice(alert: LowDataAlert, nowMillis: Long): Boolean {
        val resources = context.resources
        val time = formatRefreshCountdown(
            freeRefreshCountdown(nowMillis),
            hoursAndMinutes = { hours, minutes ->
                resources.getString(R.string.provider_connected_duration_hours, hours.toInt(), minutes.toInt())
            },
            minutesOnly = { minutes -> resources.getString(R.string.provider_connected_duration_minutes, minutes.toInt()) },
        )
        return post(
            context,
            LOW_DATA_NOTIFICATION_ID,
            context.getString(R.string.data_low_title),
            // the balance and the refresh only: Get Pro is the banner's, which the tap opens (owner decision 12)
            context.getString(R.string.data_low_notification_body, formatBalanceBytes(alert.availableByteCount), time),
            // it says nothing once the free data refreshes
            timeoutAfterMillis = nextFreeRefreshMillis(nowMillis) - nowMillis,
        )
    }

    private fun withdrawLowDataNotice() {
        runCatching { NotificationManagerCompat.from(context).cancel(LOW_DATA_NOTIFICATION_ID) }
        preferences.edit { putBoolean(KEY_LOW_DATA_NOTICE_SHOWN, false) }
    }

    private fun withdrawProEndingNotice() {
        runCatching { NotificationManagerCompat.from(context).cancel(PRO_ENDING_NOTIFICATION_ID) }
    }

    /** Which banner (bannerShown). */
    enum class AlertKind { LOW_DATA, PRO_ENDING }

    companion object {
        const val CHANNEL_ID = "data_plan_alerts"
        // the app's other local notifications post 7301 and 7401 to 7403
        const val LOW_DATA_NOTIFICATION_ID = 7_404
        const val PRO_ENDING_NOTIFICATION_ID = 7_405

        /** The Pro-ending notification's place among the local notifications (LocalNotificationWorker). */
        const val PRO_ENDING_KIND = "data_plan_alerts.pro_ending"
        private const val PRO_ENDING_KEY = "data_plan_alerts.pro_ending"
        private const val DATA_END_MILLIS = "data_plan_alerts_end_millis"

        private const val PREFERENCES = "data_plan_alerts"
        private const val KEY_ENABLED = "enabled"
        // owner D4: the switch is on until the user turns it off
        private const val ENABLED_DEFAULT = true
        private const val KEY_LOW_DATA_NOTICE_DAY = "low_data_notice_day"
        private const val KEY_LOW_DATA_NOTICE_SHOWN = "low_data_notice_shown"
        private const val KEY_LOW_DATA_CLOSED_DAY = "low_data_closed_day"
        private const val KEY_LOW_DATA_EVENT_DAY = "low_data_event_day"
        private const val KEY_PRO_END = "pro_end_millis"
        private const val KEY_PRO_END_NOTICE_POSTS = "pro_end_notice_posts"
        private const val KEY_PRO_END_STORE = "pro_end_store"
        private const val KEY_PRO_ENDING_NOTICE_END = "pro_ending_notice_end_millis"
        private const val KEY_PRO_ENDING_CLOSED_DAY = "pro_ending_closed_day"
        private const val KEY_PRO_ENDING_EVENT_DAY = "pro_ending_event_day"

        private fun alertPreferences(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

        /** Notifications are allowed, for the app and for this channel once it exists. Never asked for. */
        fun allowed(context: Context): Boolean {
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) {
                return false
            }
            val channel = manager.getNotificationChannelCompat(CHANNEL_ID)
            return channel == null || channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
        }

        /**
         * The Pro-ending notification came due (LocalNotificationWorker): it
         * posts only while its end is still the one the app read last, the
         * switch is on, it has not posted for that end, and the end is ahead.
         */
        fun deliverProEnding(context: Context, data: Data) {
            val appContext = context.applicationContext
            val end = data.getLong(DATA_END_MILLIS, 0L)
            val preferences = alertPreferences(appContext)
            if (end <= 0L ||
                !preferences.getBoolean(KEY_ENABLED, ENABLED_DEFAULT) ||
                !preferences.contains(KEY_PRO_END) ||
                preferences.getLong(KEY_PRO_END, 0L) != end ||
                !preferences.getBoolean(KEY_PRO_END_NOTICE_POSTS, false) ||
                preferences.getLong(KEY_PRO_ENDING_NOTICE_END, -1L) == end ||
                end <= System.currentTimeMillis() ||
                !allowed(appContext)
            ) {
                return
            }
            if (postProEndingNotice(appContext, end)) {
                preferences.edit { putLong(KEY_PRO_ENDING_NOTICE_END, end) }
            }
        }

        private fun postProEndingNotice(context: Context, endMillis: Long): Boolean = post(
            context,
            PRO_ENDING_NOTIFICATION_ID,
            context.getString(R.string.pro_ending_title, formatProEndDate(endMillis)),
            context.getString(R.string.pro_ending_body),
        )

        /** The end date as the banner and the notification write it, in the reader's locale. */
        fun formatProEndDate(endMillis: Long): String =
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(endMillis))

        /** Makes the channel, or names it again in the current language. */
        private fun createChannel(context: Context) {
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notification_channel_data_plan_alerts))
                    .build()
            )
        }

        /** Posts an alert's notification; a tap opens the app on Connect, where its banner is. */
        @SuppressLint("MissingPermission")
        private fun post(
            context: Context,
            id: Int,
            title: String,
            body: String,
            timeoutAfterMillis: Long? = null,
        ): Boolean = runCatching {
            createChannel(context)
            val open = PendingIntent.getActivity(
                context,
                id,
                Intent(context, QuickConnectActivity::class.java)
                    .setAction(QuickConnectActivity.ACTION_OPEN)
                    .putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_CONNECT),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                // the lock screen shows "URnetwork" alone where the user hides sensitive content
                .privateOnLockScreen(context, CHANNEL_ID)
                .apply { timeoutAfterMillis?.takeIf { 0L < it }?.let { setTimeoutAfter(it) } }
                .build()
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        }.getOrElse {
            Log.i(TAG, "[data plan alerts]not posted: ${it.message}")
            false
        }
    }
}
