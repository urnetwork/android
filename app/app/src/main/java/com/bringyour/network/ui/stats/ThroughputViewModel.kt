package com.bringyour.network.ui.stats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ProvidePauseReason
import com.bringyour.network.ProvidePauseState
import com.bringyour.network.openLiveReadings
import androidx.compose.ui.graphics.Color
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.shared.models.ProvideNetworkMode
import com.bringyour.network.ui.shared.models.provideIndicatorDotColorFor
import com.bringyour.network.ui.shared.models.provideIndicatorRingColorFor
import com.bringyour.sdk.Sdk
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.sdk.ContractViewController
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ThroughputPointList
import com.bringyour.sdk.TransportDistribution
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Throughput deltas for one route over one sample interval
 */
data class ThroughputSampleUi(
    val egressBytes: Long,
    val ingressBytes: Long,
    val egressPackets: Long,
    val ingressPackets: Long,
) {
    companion object {
        val Zero = ThroughputSampleUi(0, 0, 0, 0)
    }
}

/**
 * One throughput sample, split by route
 */
data class ThroughputPointUi(
    // sample end time, unix millis
    val timeMillis: Long,
    val remote: ThroughputSampleUi,
    val local: ThroughputSampleUi,
    val block: ThroughputSampleUi,
)

enum class ThroughputRoute {
    REMOTE,
    LOCAL,
    BLOCK;

    fun sample(point: ThroughputPointUi): ThroughputSampleUi {
        return when (this) {
            REMOTE -> point.remote
            LOCAL -> point.local
            BLOCK -> point.block
        }
    }
}

/**
 * One transport's slice of the window's remote traffic, ready to render as a
 * segment of the transport bar plus its legend entry. A mirror of the sdk's
 * `TransportShare`: every render value (share, cumulative boundary, whole
 * percent, used, enabled) is computed by the sdk view controller so the math
 * is shared and tested once for every platform.
 */
data class TransportShareUi(
    val transportType: TransportTypeUi,
    val h1PlusActive: Boolean = false,
    val egressBytes: Long = 0,
    val ingressBytes: Long = 0,
    val egressPackets: Long = 0,
    val ingressPackets: Long = 0,
    /**
     * fraction of the window's remote bytes, 0..1; 0 while idle
     */
    val share: Double = 0.0,
    /**
     * the right edge of the segment as a fraction of the bar width: the
     * cumulative share through this transport in stable order. Rendering every
     * segment from its neighbours' boundaries tiles exactly 100% of the bar
     */
    val boundary: Double = 0.0,
    /**
     * whole percent for the legend; the used percents sum to exactly 100.
     * A sliver can round to 0 while still used
     */
    val percent: Int = 0,
    /**
     * carried traffic in the window: draws a segment and a legend entry
     */
    val used: Boolean = false,
    /**
     * enabled by the transport settings; unused footer entry when idle
     */
    val enabled: Boolean = false,
) {
    val byteCount: Long
        get() = egressBytes + ingressBytes
}

/**
 * The window's remote traffic partitioned by the transport that carried it,
 * in the sdk's stable order with every transport present. Follows the same
 * window as the throughput points, so it drains to inactive as traffic ages
 * out. A mirror of the sdk's `TransportDistribution`.
 */
data class TransportDistributionUi(
    /**
     * stable order: h3, h1, dns, dnspump, p2p, unknown
     */
    val shares: List<TransportShareUi>,
    val byteCount: Long,
    /**
     * whether any transport carried traffic in the window
     */
    val active: Boolean,
) {
    /**
     * the segment boundaries in stable order, the vector the bar animates
     */
    val boundaries: List<Float>
        get() = shares.map { it.boundary.toFloat() }

    /**
     * the transports with traffic in the window, stable order
     */
    val used: List<TransportShareUi>
        get() = shares.filter { it.used }

    /**
     * the enabled transports without traffic in the window, stable order
     */
    val unused: List<TransportShareUi>
        get() = shares.filter { it.enabled && !it.used }

    companion object {
        val Empty = TransportDistributionUi(shares = listOf(), byteCount = 0, active = false)

        /**
         * maps the sdk distribution, dropping transport types this app does
         * not know (a newer sdk vocabulary)
         */
        fun fromSdk(distribution: TransportDistribution?): TransportDistributionUi {
            if (distribution == null) {
                return Empty
            }
            val shares = mutableListOf<TransportShareUi>()
            val list = distribution.shares
            if (list != null) {
                val n = list.len()
                for (i in 0 until n) {
                    val share = list.get(i) ?: continue
                    val transportType = TransportTypeUi.fromRawValue(share.transportType) ?: continue
                    shares.add(
                        TransportShareUi(
                            transportType = transportType,
                            h1PlusActive = transportType == TransportTypeUi.H1 && share.h1PlusConnectionCount > 0,
                            egressBytes = share.egressByteCount,
                            ingressBytes = share.ingressByteCount,
                            egressPackets = share.egressPacketCount,
                            ingressPackets = share.ingressPacketCount,
                            share = share.share,
                            boundary = share.boundary,
                            percent = share.percent.toInt(),
                            used = share.used,
                            enabled = share.enabled,
                        )
                    )
                }
            }
            return TransportDistributionUi(
                shares = shares,
                byteCount = distribution.byteCount,
                active = distribution.active,
            )
        }
    }
}

/** One reading of the throughput, its transports and the provide state. */
private class ThroughputSnapshot(
    val clientPoints: List<ThroughputPointUi>,
    val providerPoints: List<ThroughputPointUi>,
    val clientTransportDistribution: TransportDistributionUi,
    val providerTransportDistribution: TransportDistributionUi,
    val hasProviderStats: Boolean,
    val provideControlMode: ProvideControlMode,
    val provideMode: Long,
    val providePaused: Boolean,
    val provideNetworkMode: ProvideNetworkMode,
)

/**
 * Wraps the sdk contract view controller and publishes the live
 * client and provider throughput series
 */
@HiltViewModel
class ThroughputViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    private val providePauseState: ProvidePauseState,
) : ViewModel(), DefaultLifecycleObserver {

    private val subs = mutableListOf<Sub>()
    private var liveSnapshot: ConflatedSnapshot<ThroughputSnapshot>? = null
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, ContractViewController>(
            open = { openLiveUpdates(it) },
            close = { device, vc -> closeLiveUpdates(device, vc) },
        )

    var clientPoints by mutableStateOf<List<ThroughputPointUi>>(listOf())
        private set

    var providerPoints by mutableStateOf<List<ThroughputPointUi>>(listOf())
        private set

    /**
     * the remote traffic of the window partitioned by transport, ready to
     * render (see `TransportDistributionUi`)
     */
    var clientTransportDistribution by mutableStateOf(TransportDistributionUi.Empty)
        private set

    var providerTransportDistribution by mutableStateOf(TransportDistributionUi.Empty)
        private set

    /**
     * false when the device has no provider (providing disabled)
     */
    var hasProviderStats by mutableStateOf(false)
        private set

    /**
     * The provide mode as the stats and earnings screens render it: the
     * control mode the user picked, and the live effective tier + pause the
     * indicator colors encode (the same functions settings uses).
     */
    var provideControlMode by mutableStateOf(ProvideControlMode.NEVER)
        private set
    var provideMode by mutableStateOf(Sdk.ProvideModeNone)
        private set
    var providePaused by mutableStateOf(false)
        private set
    var provideNetworkMode by mutableStateOf(ProvideNetworkMode.WIFI)
        private set
    /**
     * why the app paused providing: no matching network, Battery Saver, or
     * not charging (see `providePauseDecision`)
     */
    var providePauseReason by mutableStateOf(ProvidePauseReason.NONE)
        private set
    val provideIndicatorColor: Color
        get() = provideIndicatorDotColorFor(provideMode, providePaused)
    val provideIndicatorRingColor: Color?
        get() = provideIndicatorRingColorFor(provideMode, providePaused)

    /**
     * Why the provider may get no traffic, from the live provide state and
     * the provider traffic of the window (see `providerIdleReason`)
     */
    val providerIdleReason: ProviderIdleReason
        get() = providerIdleReason(
            controlMode = provideControlMode,
            liveProvideMode = provideMode,
            providePaused = providePaused,
            provideNetworkMode = provideNetworkMode,
            recentProviderBytes = providerTransportDistribution.byteCount,
            providePauseReason = providePauseReason,
        )

    /**
     * Whether the provider plots show: the provide mode the user picked
     * (the same value the provide-mode row displays) must not be Never, and
     * the device must be publishing provider stats. With the mode on Never the
     * stats and earnings screens show the providing-disabled message instead,
     * whatever the device's live provide state says.
     */
    val providerStatsEnabled: Boolean
        get() = provideControlMode != ProvideControlMode.NEVER && hasProviderStats

    var windowSeconds by mutableStateOf(60L)
        private set

    /**
     * The key the screens put their charts under (TransferChart,
     * TransportDistributionBar). It moves once, when the opening reading of a
     * view model opened as it was created lands: its screen's first frame
     * drew the initial state while that reading ran off the main thread
     * (openLiveUpdates), and the charts, keyed anew, take it in place as they
     * took the one read on the main thread before, instead of easing in from
     * empty (a 500 ms rescale from clipped peaks, a 1 s fade and sweep of the
     * transport bar). Every other reading eases in as before.
     */
    var chartKey by mutableIntStateOf(0)
        private set

    // the reading asked as the view model was created has yet to land (chartKey)
    private var creationReadingPending = false

    init {
        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                setupDevice(device)
            }
        }
        viewModelScope.launch {
            providePauseState.decision.collect { decision ->
                providePauseReason = decision.reason
            }
        }
        // the controller opened as the view model was created, with its
        // screen's first frame: that reading lands in place (chartKey)
        creationReadingPending = controllerOwner.controller != null
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    /**
     * Stats are presentation work, not part of the packet path. Keep the SDK
     * controller open only while this app is visible so another foreground
     * app's first page load does not pay for JNI snapshots and Compose state.
     */
    private fun setupDevice(device: DeviceLocal?) {
        clientPoints = listOf()
        providerPoints = listOf()
        clientTransportDistribution = TransportDistributionUi.Empty
        providerTransportDistribution = TransportDistributionUi.Empty
        hasProviderStats = false
        provideControlMode = ProvideControlMode.NEVER
        provideMode = Sdk.ProvideModeNone
        providePaused = false
        provideNetworkMode = ProvideNetworkMode.WIFI
        controllerOwner.setDevice(device)
    }

    private fun openLiveUpdates(device: DeviceLocal): ContractViewController {
        val vc = device.openContractViewController()
        windowSeconds = vc.windowDurationSeconds
        // Every reading is two series of up to a minute of points and the
        // device's provide state, a few thousand calls over JNI, which each
        // report made on the main thread (Play Android vitals, 60 days to
        // 12-02: ANRs under ThroughputViewModel.update), and so did the
        // opening one, as the screen opened (anr-cf75e2bc, anr-a2dff037
        // under openLiveUpdates): every one is read off the main thread
        liveSnapshot = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readSnapshot(device, vc) },
            publish = { publish(it) },
            subscribe = { request ->
                subs.add(vc.addThroughputListener { request() })
                // the distribution's enabled flags follow the device transport
                // settings (the view controller caches them from these same
                // listeners). Re-read on a policy change so the unused footer
                // is right while the window is idle and no throughput tick is
                // due.
                subs.add(device.addTransportSettingsChangeListener { request() })
                subs.add(device.addProviderTransportSettingsChangeListener { request() })
                // the provide indicator follows the live effective tier
                device.addProvideModeChangeListener { request() }?.let { subs.add(it) }
                // the idle reason follows the pause, the Wi-Fi-only setting and
                // the picked mode. The throughput tick goes quiet while the
                // window is idle, which is exactly when a paused provider
                // needs its reason
                device.addProvidePausedChangeListener { request() }?.let { subs.add(it) }
                device.addProvideNetworkModeChangeListener { request() }?.let { subs.add(it) }
                device.addProvideControlModeChangeListener { request() }?.let { subs.add(it) }
            },
            start = { vc.start() },
        )
        return vc
    }

    private fun closeLiveUpdates(device: DeviceLocal, vc: ContractViewController) {
        // a reading under way is not published; the closed controller still
        // answers it
        liveSnapshot?.close()
        liveSnapshot = null
        subs.forEach { it.close() }
        subs.clear()
        vc.stop()
        device.closeViewController(vc)
    }

    /** One reading of the controller and the device. Any thread. */
    private fun readSnapshot(device: DeviceLocal, vc: ContractViewController) = ThroughputSnapshot(
        clientPoints = mapPoints(vc.throughputPoints),
        providerPoints = mapPoints(vc.providerThroughputPoints),
        clientTransportDistribution = TransportDistributionUi.fromSdk(vc.transportDistribution),
        providerTransportDistribution = TransportDistributionUi.fromSdk(vc.providerTransportDistribution),
        hasProviderStats = vc.providerPacketStats != null,
        provideControlMode = ProvideControlMode.fromString(device.provideControlMode)
            ?: ProvideControlMode.NEVER,
        provideMode = device.provideMode,
        providePaused = device.providePaused,
        provideNetworkMode = device.provideNetworkMode?.let { ProvideNetworkMode.fromString(it) }
            ?: ProvideNetworkMode.WIFI,
    )

    /**
     * Publishes a reading, on the main thread. The distribution is inactive
     * while the window is idle; only a real change is published so an idle
     * tick doesn't retrigger the bar. The reading asked as the view model was
     * created moves the charts' key with it (chartKey).
     */
    private fun publish(snapshot: ThroughputSnapshot) {
        if (creationReadingPending) {
            creationReadingPending = false
            chartKey += 1
        }
        clientPoints = snapshot.clientPoints
        providerPoints = snapshot.providerPoints
        if (snapshot.clientTransportDistribution != clientTransportDistribution) {
            clientTransportDistribution = snapshot.clientTransportDistribution
        }
        if (snapshot.providerTransportDistribution != providerTransportDistribution) {
            providerTransportDistribution = snapshot.providerTransportDistribution
        }
        hasProviderStats = snapshot.hasProviderStats
        provideControlMode = snapshot.provideControlMode
        provideMode = snapshot.provideMode
        providePaused = snapshot.providePaused
        provideNetworkMode = snapshot.provideNetworkMode
    }

    private fun mapPoints(list: ThroughputPointList?): List<ThroughputPointUi> {
        if (list == null) {
            return listOf()
        }
        val points = mutableListOf<ThroughputPointUi>()
        val n = list.len()
        for (i in 0 until n) {
            val point = list.get(i) ?: continue
            points.add(
                ThroughputPointUi(
                    timeMillis = point.time,
                    remote = point.remote?.let {
                        ThroughputSampleUi(
                            it.egressByteCount,
                            it.ingressByteCount,
                            it.egressPacketCount,
                            it.ingressPacketCount
                        )
                    } ?: ThroughputSampleUi.Zero,
                    local = point.local?.let {
                        ThroughputSampleUi(
                            it.egressByteCount,
                            it.ingressByteCount,
                            it.egressPacketCount,
                            it.ingressPacketCount
                        )
                    } ?: ThroughputSampleUi.Zero,
                    block = point.block?.let {
                        ThroughputSampleUi(
                            it.egressByteCount,
                            it.ingressByteCount,
                            it.egressPacketCount,
                            it.ingressPacketCount
                        )
                    } ?: ThroughputSampleUi.Zero,
                )
            )
        }
        return points
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }
}
