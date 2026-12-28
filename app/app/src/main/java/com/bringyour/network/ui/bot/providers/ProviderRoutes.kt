package com.bringyour.network.ui.bot.providers

internal const val PROVIDER_ROUTE_PREFIX = "overrun/"
private const val STOP = "/stop"

/**
 * What a notification of a provider opens, as the text its tap carries.
 * [notice] is the controller's own random key: the text holds no account,
 * model, bill or decision, and [stop] only opens the question.
 */
internal data class ProviderRoute(val notice: String, val stop: Boolean) {
    override fun toString(): String = PROVIDER_ROUTE_PREFIX + notice + if (stop) STOP else ""
}

/** The route in [text], null for another screen's. */
internal fun providerRoute(text: String): ProviderRoute? {
    if (!text.startsWith(PROVIDER_ROUTE_PREFIX)) return null
    val target = text.removePrefix(PROVIDER_ROUTE_PREFIX)
    val notice = target.removeSuffix(STOP)
    if (notice.isEmpty() || '/' in notice) return null
    return ProviderRoute(notice, stop = notice != target)
}
