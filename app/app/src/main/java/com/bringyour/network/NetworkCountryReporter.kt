package com.bringyour.network

import java.util.concurrent.Executor

/**
 * The country of the mobile network the device is on, reported to the sdk for
 * the extender spoof list (open bug P052).
 *
 * The sdk fronts its extender dials with a name from the spoof list of the
 * country the device is in, which the extender hint from the api tells it. On
 * a whitelist-only mobile network (Russian carriers) only domestic addresses
 * and names are routable, so that hint cannot be fetched. The sdk then falls
 * back to the network country reported here (Sdk.setNetworkCountryCode):
 * TelephonyManager.networkCountryIso while the default network is cellular,
 * and nothing on Wi-Fi or any other network, whose country telephony does not
 * describe. The value never leaves the device.
 *
 * The selection is pure and the reporter takes its two Android touches as
 * functions, so both are unit testable (NetworkCountryReporterTest), and so is
 * the thread the follower runs them on (NetworkCountryOffMainTest).
 */

/**
 * The country to report for the default network: the lower case ISO 3166-1
 * alpha-2 network country while it is cellular, else "". A country that is not
 * two letters -- telephony answers "" while the radio is not registered -- is
 * "" as well.
 */
internal fun networkCountryCodeFor(isCellular: Boolean, networkCountryIso: String?): String {
    if (!isCellular) {
        return ""
    }
    val countryCode = networkCountryIso?.trim()?.lowercase() ?: return ""
    if (countryCode.length != 2 || !countryCode.all { it in 'a'..'z' }) {
        return ""
    }
    return countryCode
}

/**
 * Reports the network country of each default network to the sdk, once per
 * change. [readNetworkCountryIso] reads TelephonyManager.networkCountryIso and
 * is called only on cellular; [report] is Sdk.setNetworkCountryCode. Called on
 * one thread at a time: first on the startup thread, before the network space
 * manager builds its spaces, then on the network country's thread
 * (NetworkCountryFollower), which is where the default network callback is
 * delivered; the startup orders the two (MainApplication's applicationStartup
 * starts the follower on the main thread after the startup's report).
 */
internal class NetworkCountryReporter(
    private val readNetworkCountryIso: () -> String?,
    private val report: (String) -> Unit,
) {
    private var reportedCountryCode: String? = null

    /**
     * The default network is now cellular or not; false as well when there is
     * no default network at all.
     */
    fun defaultNetworkChanged(isCellular: Boolean) {
        val countryCode = networkCountryCodeFor(
            isCellular,
            if (isCellular) readNetworkCountryIso() else null,
        )
        if (countryCode == reportedCountryCode) {
            return
        }
        reportedCountryCode = countryCode
        report(countryCode)
    }
}

/** The network country's thread (MainApplication's networkCountryHandler), as the device check knows it. */
internal const val NETWORK_COUNTRY_THREAD_NAME = "network-country"

/**
 * The network country of each default network, followed off the main thread
 * (MainApplication's networkCountry). The country's read
 * (TelephonyManager.networkCountryIso, ISub.getDefaultSubId over binder), the
 * active network's (ConnectivityManager) and the report
 * (Sdk.setNetworkCountryCode, which waits on the sdk) ran on the main thread,
 * the callback's for every capability change of a cellular default network,
 * which comes often, and waited seconds there on a busy system server or sdk
 * (Play Android vitals: anr-836ce065 in getNetworkCountryIso under the
 * callback's onCapabilitiesChanged, anr-db6f8e58 in the sdk's report; factury
 * crash/android A18).
 *
 * They run on [countryThread] now, one at a time in the order asked: the
 * reporter's one thread after the startup's. The default network callback is
 * registered with that thread's handler, and a delivery is handed to it here
 * whatever thread it comes on, so each is read and reported there in order,
 * after the current network's report ([follow]). The whitelist probe's reads
 * after a failed connect run there too ([connectFailed]). Any thread.
 */
internal class NetworkCountryFollower(
    private val reporter: NetworkCountryReporter,
    private val isActiveNetworkCellular: () -> Boolean,
    private val readNetworkCountryIso: () -> String?,
    private val countryThread: Executor,
) {
    /**
     * Follows the default network from now on: the current one's report is
     * queued on the country thread, then [register] registers the callback,
     * on the caller's thread, so its deliveries come after that report. The
     * startup's own report, on the startup thread before the spaces are
     * built, came before this call.
     */
    fun follow(register: () -> Unit) {
        countryThread.execute { reporter.defaultNetworkChanged(isActiveNetworkCellular()) }
        register()
    }

    /**
     * The default network is now cellular or not, false as well when it is
     * lost: the callback's delivery, reported on the country thread after
     * everything asked before it.
     */
    fun defaultNetworkChanged(isCellular: Boolean) {
        countryThread.execute { reporter.defaultNetworkChanged(isCellular) }
    }

    /**
     * A connect failed: [maybeRun] gets whether the active network is cellular
     * and the network country (the whitelist probe's trigger), both read on
     * the country thread, and runs there.
     */
    fun connectFailed(maybeRun: (isCellular: Boolean, countryIso: String?) -> Unit) {
        countryThread.execute { maybeRun(isActiveNetworkCellular(), readNetworkCountryIso()) }
    }
}
