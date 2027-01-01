package com.bringyour.network

import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.Sdk

/**
 * The interface MainService builds for a configuration, with no account, no
 * connection and no packet flow: what AppsOutsideTheVpnTest (androidTest) puts
 * up to ask Android what an app inside and outside it may do. The builder's
 * configuration, its adapter and the sdk's routes are the service's own
 * (configureVpnTunnel, VpnServiceTunnelBuilder). Debug builds only; not
 * exported and with no intent filter, so Android's VPN settings and Always-on
 * know MainService alone.
 */
class VpnRuleCheckService : VpnService() {
    companion object {
        /** The started instance, null when there is none. */
        @Volatile
        internal var running: VpnRuleCheckService? = null
            private set
    }

    private var tunnel: ParcelFileDescriptor? = null

    override fun onCreate() {
        super.onCreate()
        running = this
    }

    /** Puts up the interface of [configuration], in place of the one before. */
    internal fun establish(configuration: VpnPacketFlowConfiguration) {
        val builder = Builder()
        configureVpnTunnel(
            builder = VpnServiceTunnelBuilder(builder),
            configuration = configuration,
            apiLevel = Build.VERSION.SDK_INT,
            mtu = Sdk.getDefaultTunnelMtu(),
            ipv4PrefixLength = 32,
            ipv6PrefixLength = Sdk.getTunnelLocalPrefixLengthIpv6().toInt(),
            routes = VpnTunnelRouteLists(
                excludedRoutesIpv4 = sdkStringListToList(Sdk.getTunnelExcludedRoutesIpv4()),
                captureRoutesIpv4 = sdkStringListToList(Sdk.getTunnelCaptureRoutesIpv4()),
                captureRoutesIpv6 = sdkStringListToList(Sdk.getTunnelCaptureRoutesIpv6()),
            ),
            packageName = packageName,
        )
        val established = checkNotNull(builder.establish()) { "Android gave no interface: this app is not its VPN" }
        tunnel?.close()
        tunnel = established
    }

    /** Takes the interface down and ends the service, which Android holds until the interface is gone. */
    internal fun end() {
        closeTunnel()
        stopSelf()
    }

    override fun onRevoke() {
        closeTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        if (running === this) running = null
        closeTunnel()
        super.onDestroy()
    }

    private fun closeTunnel() {
        tunnel?.close()
        tunnel = null
    }
}
