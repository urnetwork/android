package com.bringyour.network

/**
 * Everything the VPN notification (MainService's foreground notification)
 * shows: equal contents look the same.
 */
internal data class VpnNotificationContent(
    val text: VpnNotificationText,
    /**
     * The level of the slow content's icons (SlowInternetPresentation.Slow), 0
     * for back to normal (Recovered), null for the normal content.
     */
    val slowInternetLevel: Int?,
    val showDisconnect: Boolean,
)

internal fun vpnNotificationContent(
    presentation: VpnNotificationPresentation,
    strings: VpnNotificationStrings,
): VpnNotificationContent = VpnNotificationContent(
    text = vpnNotificationText(presentation, strings),
    slowInternetLevel = when (val slowInternet = presentation.slowInternet) {
        is SlowInternetPresentation.Slow -> slowInternet.level
        SlowInternetPresentation.Recovered -> 0
        null -> null
    },
    showDisconnect = presentation.showDisconnect,
)

/**
 * When the VPN notification's content is posted: only when it changed, and at
 * most once per [minIntervalMillis], the last content of a burst when the
 * interval ends.
 *
 * Each post is a call to the system that the main thread waits for, and the
 * service updates the notification for every change of the window's status, its
 * location, its tunnel and more. While a window connects it posted the same
 * content many times a second, and a busy system held the main thread for each
 * (Play Android vitals, 60 days to 12-02: 14 ANR issues under
 * updateForegroundNotification). The system also drops an app's posts past a
 * few a second, the last one included, so a burst's last content waits for its
 * turn rather than being posted into that limit.
 *
 * Main thread only.
 */
internal class VpnNotificationPosts(private val minIntervalMillis: Long) {
    private var posted: VpnNotificationContent? = null
    private var postedAtMillis = 0L

    /**
     * What to do with the content now: null for nothing, 0 to post it now, else
     * the milliseconds after which to ask again.
     */
    fun delayMillis(content: VpnNotificationContent, nowMillis: Long): Long? = when (posted) {
        content -> null
        null -> 0L
        else -> (postedAtMillis + minIntervalMillis - nowMillis).coerceIn(0L, minIntervalMillis)
    }

    /** The content was posted. A post that failed is not reported: the next update tries again. */
    fun didPost(content: VpnNotificationContent, nowMillis: Long) {
        posted = content
        postedAtMillis = nowMillis
    }

    /** The notification was promoted with other content, or removed: the next content is posted at once. */
    fun reset() {
        posted = null
    }
}
