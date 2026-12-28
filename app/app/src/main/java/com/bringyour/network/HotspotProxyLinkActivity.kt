package com.bringyour.network

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.bringyour.network.ui.settings.HotspotProxyLinks
import com.bringyour.sdk.Sdk

/**
 * The hotspot proxy's devices links, urnetwork://hotspot-proxy (sdk
 * HotspotProxyDevicesLink), from any app: exported, the one entry besides the
 * launcher that another app may start. A link only opens Settings > Hotspot
 * proxy on the device it names and never acts on one; any other link, action
 * or extra only opens the app. It never connects, disconnects or toggles:
 * that is [QuickConnectActivity], which only the app starts.
 *
 * No UI, translucent like the trampoline: in a process just started for the
 * link it waits for the startup to restore the device, without holding the
 * main thread, then hands the user to the app.
 */
class HotspotProxyLinkActivity : Activity() {

    companion object {
        /**
         * Hands a devices link to the hotspot proxy's screen and asks the app
         * for that screen; any other link is dropped. Opens nothing itself.
         */
        fun deliver(app: MainApplication, link: String?) {
            if (link != null && Sdk.parseHotspotProxyDevicesLink(link) != null) {
                HotspotProxyLinks.deliver(link)
                app.widgetRoute.value = QuickConnectActivity.ROUTE_HOTSPOT_PROXY
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext as MainApplication
        app.whenApplicationStateReady(null) {
            if (!isDestroyed) {
                openLink(app)
            }
        }
    }

    /** Opens the link's screen, if it names one, then the app, and finishes. */
    private fun openLink(app: MainApplication) {
        if (intent?.action == Intent.ACTION_VIEW) {
            deliver(app, intent?.dataString)
        }
        ActivityStart.handOff(
            this,
            QuickConnect.launchAppIntent(this),
            ActivityStart.logRefusal("the app's start from a hotspot proxy link"),
        )
    }
}
