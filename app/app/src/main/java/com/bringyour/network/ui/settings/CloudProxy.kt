package com.bringyour.network.ui.settings

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.sdk.Sdk

/**
 * The in-app entry to the existing ur.io cloud proxies (open bug P150, section
 * 30). ur.io/app/proxies already issues an always-on HTTPS proxy plus SOCKS and
 * WireGuard proxies on Pro, with routing hosted on the platform, so a user can
 * run URnetwork as a proxy without the Android VPN slot. The app declines a
 * local TUN-less mode for now and links to that page instead.
 *
 * Kept pure (CloudProxyTest) so the URL builder and the entry's visibility are
 * unit testable without an Android runtime.
 */
object CloudProxy {
    /** The default proxies host when the active network space names no link host. */
    const val DEFAULT_PROXIES_HOST = "ur.io"

    /** The path of the cloud proxies page on the link host. */
    private const val PROXIES_PATH = "/app/proxies"

    /** Tells ur.io that a store's app opened the page. */
    private const val STORE_APP_MARKER = "store_app=1"

    /**
     * The https url of the cloud proxies page.
     *
     * [linkHostName] is the active network space's link host (GetLinkHostName);
     * blank falls back to [DEFAULT_PROXIES_HOST], so a self-hosted space with no
     * link host still reaches the official page.
     *
     * [authCode] is an optional one-time sign-in code (POST /auth/code-create)
     * that opens the page signed in. It is a bearer secret, so only a one-time
     * code is ever placed in the url -- never a long-lived token. null opens the
     * page without one.
     *
     * [storeApp] marks the link as opened by a store's app ([isStoreApp]).
     */
    fun proxiesUrl(linkHostName: String?, authCode: String? = null, storeApp: Boolean = false): String {
        val host = linkHostName?.trim().orEmpty().ifEmpty { DEFAULT_PROXIES_HOST }
        val base = "https://$host$PROXIES_PATH"
        val code = authCode?.trim().orEmpty()
        val query = listOfNotNull(
            "auth_code=$code".takeIf { code.isNotEmpty() },
            STORE_APP_MARKER.takeIf { storeApp },
        )
        return if (query.isEmpty()) base else "$base?${query.joinToString("&")}"
    }

    /**
     * Whether the build of [distribution] (BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION)
     * marks its link: Google Play restricts sending someone to a purchase outside
     * it, and ur.io sells Pro, so for a marked link the page shows no price, plan
     * or purchase.
     */
    fun isStoreApp(distribution: String): Boolean = distribution == "play"

    /**
     * Whether the cloud-proxy entry shows. The cloud proxies are tied to an
     * account, so the entry is shown only to a signed-in (non-guest) user; a
     * guest has no account to own a proxy.
     */
    fun entryVisible(loginMode: LoginMode): Boolean = loginMode == LoginMode.Authenticated

    /**
     * The entry's note, for what the server reports of hosted proxies ([entry],
     * a Sdk.HostedProxiesEntry constant). A store app may not send someone to a
     * purchase outside the store, and once hosted proxies are part of Pro the
     * page sells it: so the note then names no plan beside the link, and for an
     * account that needs Pro the entry opens the app's own upgrade screen
     * ([entryOpensUpgrade]). A value this app does not know reads as before.
     */
    @StringRes
    fun entryNoteId(entry: String): Int = when (entry) {
        Sdk.HostedProxiesEntrySite -> R.string.opens_ur_io_in_browser
        Sdk.HostedProxiesEntryUpgrade -> R.string.hosted_proxies_pro_required
        else -> R.string.use_on_tv_console_router_note
    }

    /** Whether the entry opens the app's upgrade screen in place of the page. */
    fun entryOpensUpgrade(entry: String): Boolean = entry == Sdk.HostedProxiesEntryUpgrade
}
