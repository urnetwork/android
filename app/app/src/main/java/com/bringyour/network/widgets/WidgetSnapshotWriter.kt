package com.bringyour.network.widgets

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import com.bringyour.network.DeviceManager
import com.bringyour.network.TransportDelayUi
import com.bringyour.network.ui.components.ComputeBarUi
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.ConnectedProviderLocationList
import com.bringyour.sdk.ContractDetailsViewController
import com.bringyour.sdk.ContractPeerRowList
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.GetProviderStatusCallback
import com.bringyour.sdk.ProviderLocationsViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import com.bringyour.sdk.SubscriptionBalanceCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which widgets exist and how to re-render them. Implemented by the Glance
 * side; kept behind an interface so the writer stays free of widget
 * framework types.
 */
interface WidgetRefresh {
    fun hasWidgets(kind: String): Boolean
    fun reloadDashboard()
    fun reloadProviderGlobe()
    fun reloadContracts()
    fun reloadAll() {
        reloadDashboard()
        reloadProviderGlobe()
        reloadContracts()
    }
}

/**
 * Publishes what the Home Screen widgets show from the process that holds
 * the truth — on Android that is this process, next to the SDK device: the
 * connected location, the connected providers in the app's display order,
 * the per-minute throughput folded from the device's cumulative packet
 * counters, the open client contracts by peer, and, on a slow cadence, the
 * transfer balance and, while a dashboard is placed, the unpaid data
 * provided. Everything is written to a snapshot file and the widgets are
 * asked to re-render, on a throttle.
 *
 * The Apple counterpart is extension/WidgetSnapshotWriter.swift. Two things
 * differ here: the SDK's own view controllers do the provider ordering and
 * the contract grouping (they are in-process), and they are opened only
 * while a widget that needs them is placed, because they are presentation
 * work rather than part of the packet path.
 *
 * All work happens on one background thread; SDK listener callbacks hop
 * onto it.
 */
class WidgetSnapshotWriter(
    private val context: Context,
    private val deviceManager: DeviceManager,
    private val refresh: WidgetRefresh,
) {

    companion object {
        private const val TAG = "WidgetSnapshotWriter"

        /** How often the snapshot file is rewritten while the tunnel is up. */
        const val WRITE_INTERVAL_MILLIS = 60_000L
        /** Routine widget re-render cadence while the tunnel is up. */
        const val ROUTINE_RELOAD_INTERVAL_MILLIS = 5 * 60_000L
        /** Floor between globe re-renders driven by providers joining or leaving. */
        const val PROVIDER_RELOAD_INTERVAL_MILLIS = 60_000L
        /** Floor between contracts re-renders driven by peers or contracts coming and going. */
        const val CONTRACT_RELOAD_INTERVAL_MILLIS = 60_000L
        /** Contract row events are coalesced to at most one snapshot per this interval. */
        const val CONTRACT_REFRESH_INTERVAL_MILLIS = 2_000L
        const val BALANCE_INTERVAL_MILLIS = 30 * 60_000L
        const val BALANCE_INITIAL_DELAY_MILLIS = 15_000L
        const val CONTRACT_PEER_LIMIT = 12
        const val CONTRACT_STACK_LIMIT = 6
    }

    private val thread = HandlerThread("widget-snapshot").apply { start() }
    private val handler = Handler(thread.looper)

    private var device: DeviceLocal? = null
    private val subs = ArrayList<Sub>()
    private var providerVc: ProviderLocationsViewController? = null
    private var providerSelectionSub: Sub? = null
    private var contractsVc: ContractDetailsViewController? = null
    private var contractRowsSub: Sub? = null

    private var accumulator: WidgetThroughputAccumulator
    /** The dashboard's unpaid data provided line, null for none. */
    private var unpaid: WidgetUnpaidSnapshot?

    init {
        // the last snapshot resumes, so a restart neither flattens the chart
        // nor drops the unpaid data line until the next read
        val resumed = WidgetSnapshotStore.loadTunnel(context)
        accumulator = WidgetThroughputAccumulator(resumed?.throughput, resumed?.today)
        unpaid = resumed?.unpaid
    }

    private var location: WidgetLocationSnapshot? = null
    private var providers: List<WidgetProviderSnapshot> = emptyList()
    private var contracts: List<WidgetContractPeerSnapshot> = emptyList()
    private var providing = false
    private var provideMode = ""
    private var connectEnabled = false
    // what the dashboard's title last said (QuickConnect.status), and the
    // location it named in the sdk's no post-quantum exits notice in its place
    private var dashboardStatus: com.bringyour.network.ui.connect.QuickConnectStatus? = null
    private var dashboardPostQuantumUnavailable: String? = null
    private var lastWritten: WidgetTunnelSnapshot? = null
    private var contractRefreshPending = false
    private var lastContractRefreshAt: Long? = null

    private val routineReload = WidgetReloadThrottle(handler, ROUTINE_RELOAD_INTERVAL_MILLIS) { refresh.reloadAll() }
    private val providerReload = WidgetReloadThrottle(handler, PROVIDER_RELOAD_INTERVAL_MILLIS) { refresh.reloadProviderGlobe() }
    private val contractReload = WidgetReloadThrottle(handler, CONTRACT_RELOAD_INTERVAL_MILLIS) { refresh.reloadContracts() }

    private val writeTick = object : Runnable {
        override fun run() {
            if (device == null) return
            ensureControllers()
            if (write()) routineReload.request()
            handler.postDelayed(this, WRITE_INTERVAL_MILLIS)
        }
    }

    private val balanceTick = object : Runnable {
        override fun run() {
            refreshBalance()
            refreshUnpaid()
            handler.postDelayed(this, BALANCE_INTERVAL_MILLIS)
        }
    }

    private val balancePlacedState = MutableStateFlow(false)

    /** Whether a widget with the balance bars is placed or previewed: the compute balance is read for it while the app is away. */
    val balancePlaced: StateFlow<Boolean> = balancePlacedState.asStateFlow()

    private fun lookForBalanceWidgets() {
        balancePlacedState.value =
            previewVisible || refresh.hasWidgets(WidgetKinds.DASHBOARD) || refresh.hasWidgets(WidgetKinds.OVERVIEW)
    }

    /** Follows the device for the life of the process. Call once. */
    fun start() {
        deviceManager.addDeviceChangeListener { device ->
            handler.post { attach(device) }
        }
    }

    /** A widget was added or removed: open or close the controllers it needs. */
    fun widgetsChanged() {
        handler.post {
            ensureControllers()
            lookForBalanceWidgets()
            write()
            refresh.reloadAll()
            // a dashboard just placed shows the unpaid data line without
            // waiting for the slow cadence
            refreshUnpaid()
        }
    }

    /** A quick connect start began or ended waiting on its balance: the dashboard's button shows it. */
    fun quickConnectChanged() {
        handler.post { refresh.reloadDashboard() }
    }

    /** The app fetched the balance: publish it for the dashboard. */
    fun publishBalance(snapshot: WidgetBalanceSnapshot) {
        handler.post {
            if (WidgetSnapshotStore.save(context, snapshot)) refresh.reloadDashboard()
        }
    }

    /**
     * The compute balance bar was read (ComputeBarHost), or there is none any
     * more: null. A read that failed keeps what the widgets show, as a failed
     * balance read does.
     */
    internal fun publishCompute(bar: ComputeBarUi?) {
        handler.post {
            // what comes after the sign-out is of the account that left
            if (bar != null && (device == null || bar.shown && !bar.hasAmounts)) return@post
            val next = widgetCompute(bar)
            if (next == WidgetSnapshotStore.loadCompute(context)) return@post
            if (WidgetSnapshotStore.saveCompute(context, next)) refresh.reloadDashboard()
        }
    }

    /**
     * The VPN notification's slow internet dwell (MainService) shows
     * [reading], or no slow content (null): publish it for the dashboard's
     * pill. It re-renders only when the pill comes or goes, or its tunnel or
     * label changes (dashboardSlowInternetChanged); new numbers ride along
     * with the next re-render.
     */
    fun publishSlowInternet(reading: TransportDelayUi?) {
        handler.post {
            val previous = WidgetSnapshotStore.slowInternet
            WidgetSnapshotStore.slowInternet = reading
            if (dashboardSlowInternetChanged(previous, reading)) refresh.reloadDashboard()
        }
    }

    /** Logout: the widgets must not keep showing the signed-out account. */
    fun clear() {
        handler.post {
            detach()
            WidgetSnapshotStore.clear(context)
            accumulator = WidgetThroughputAccumulator()
            unpaid = null
            lastWritten = null
            refresh.reloadAll()
        }
    }

    // MARK: device

    private fun attach(device: DeviceLocal?) {
        detach()
        if (device == null) {
            write(active = false)
            refresh.reloadAll()
            return
        }
        this.device = device
        // the counters are asked for before their listeners are added: a
        // change missed in between is in the next report, which counts on
        // from here, and a report older than the answer would read as a
        // counter that started over
        device.packetStats?.let { accumulator.recordClient(it.remoteEgressByteCount, it.remoteIngressByteCount) }
        device.providerPacketStats?.let {
            accumulator.recordProvider(
                it.localEgressByteCount + it.blockEgressByteCount,
                it.localIngressByteCount + it.blockIngressByteCount,
            )
        }

        subs += device.addConnectChangeListener { enabled ->
            handler.post {
                if (this.device !== device) return@post
                connectEnabled = enabled
                // connect / disconnect: re-render every surface at once
                write()
                refresh.reloadAll()
            }
        }
        subs += device.addConnectLocationChangeListener { connectLocation ->
            handler.post {
                if (this.device !== device) return@post
                val snapshot = locationSnapshot(connectLocation)
                if (snapshot == location) return@post
                location = snapshot
                write()
                refresh.reloadDashboard()
                providerReload.request(urgent = true)
            }
        }
        subs += device.addProvideChangeListener { provideEnabled ->
            handler.post {
                if (this.device !== device || providing == provideEnabled) return@post
                providing = provideEnabled
                write()
                routineReload.request(urgent = true)
            }
        }
        subs += device.addProvideControlModeChangeListener { mode ->
            handler.post {
                val next = mode ?: ""
                if (this.device !== device || provideMode == next) return@post
                provideMode = next
                write()
                routineReload.request(urgent = true)
            }
        }
        // asked only now, with the listeners in place: a change that comes
        // while the device answers is posted to this thread, so it is applied
        // after the answer and the newest state stays
        connectEnabled = device.connectEnabled
        providing = device.provideEnabled
        provideMode = device.provideControlMode ?: ""
        location = locationSnapshot(device.connectLocation)
        // the dashboard says connected only once the window holds its
        // providers and the tunnel is up: follow both, re-rendering it when
        // what it says changes
        subs += device.addWindowStatusChangeListener {
            handler.post {
                if (this.device === device) dashboardStatusChanged()
            }
        }
        subs += device.addTunnelChangeListener {
            handler.post {
                if (this.device === device) dashboardStatusChanged()
            }
        }
        // and the sdk's no post-quantum exits notice, which takes the title's
        // connecting or couldn't connect line
        subs += device.addPostQuantumUnavailableChangeListener {
            handler.post {
                if (this.device === device) dashboardStatusChanged()
            }
        }
        subs += device.addConnectedProviderLocationChangeListener {
            handler.post {
                if (this.device !== device) return@post
                refreshProviders()
            }
        }
        subs += device.addPacketStatsChangeListener { stats ->
            if (stats == null) return@addPacketStatsChangeListener
            val egress = stats.remoteEgressByteCount
            val ingress = stats.remoteIngressByteCount
            val egressPackets = stats.remoteEgressPacketCount
            val ingressPackets = stats.remoteIngressPacketCount
            handler.post {
                if (this.device !== device) return@post
                accumulator.recordClient(egress, ingress, egressPackets, ingressPackets)
            }
        }
        subs += device.addProviderPacketStatsChangeListener { stats ->
            if (stats == null) return@addProviderPacketStatsChangeListener
            val egress = stats.localEgressByteCount + stats.blockEgressByteCount
            val ingress = stats.localIngressByteCount + stats.blockIngressByteCount
            val egressPackets = stats.localEgressPacketCount + stats.blockEgressPacketCount
            val ingressPackets = stats.localIngressPacketCount + stats.blockIngressPacketCount
            handler.post {
                if (this.device !== device) return@post
                accumulator.recordProvider(egress, ingress, egressPackets, ingressPackets)
            }
        }

        ensureControllers()
        lookForBalanceWidgets()
        refreshProviders()
        write()
        refresh.reloadAll()
        handler.postDelayed(writeTick, WRITE_INTERVAL_MILLIS)
        handler.postDelayed(balanceTick, BALANCE_INITIAL_DELAY_MILLIS)
    }

    /**
     * The window, the tunnel or the sdk's no post-quantum exits notice
     * changed: re-render the dashboard when its title's status, or the
     * location the notice names in its place, changes.
     */
    private fun dashboardStatusChanged() {
        val app = context.applicationContext as? com.bringyour.network.MainApplication ?: return
        val status = com.bringyour.network.QuickConnect.status(app)
        val postQuantumUnavailable = com.bringyour.network.QuickConnect.postQuantumUnavailable(app, status)
        if (status == dashboardStatus && postQuantumUnavailable == dashboardPostQuantumUnavailable) return
        dashboardStatus = status
        dashboardPostQuantumUnavailable = postQuantumUnavailable
        refresh.reloadDashboard()
    }

    private fun detach() {
        handler.removeCallbacks(writeTick)
        handler.removeCallbacks(balanceTick)
        routineReload.cancel()
        providerReload.cancel()
        contractReload.cancel()
        subs.forEach { runCatching { it.close() } }
        subs.clear()
        closeProviderController()
        closeContractsController()
        device = null
    }

    /**
     * Account > Widgets is on screen with the live previews: while it is,
     * every widget counts as placed, so the controllers a placed widget would
     * need (providers, contracts) are open and every publish reaches it.
     */
    fun setPreviewVisible(visible: Boolean) {
        handler.post {
            if (previewVisible == visible) return@post
            previewVisible = visible
            lookForBalanceWidgets()
            if (device == null) return@post
            ensureControllers()
            write()
            // the dashboard preview draws the unpaid data line as a placed one would
            if (visible) refreshUnpaid()
        }
    }
    private var previewVisible = false

    // MARK: controllers, opened only for placed widgets (or the live previews)

    private fun ensureControllers() {
        val device = this.device ?: return
        val wantGlobe = previewVisible || refresh.hasWidgets(WidgetKinds.PROVIDER_GLOBE)
        if (wantGlobe && providerVc == null) {
            providerVc = device.openProviderLocationsViewController()?.also { vc ->
                providerSelectionSub = vc.addSelectedProviderLocationChangeListener {
                    handler.post { if (this.device === device) refreshProviders() }
                }
            }
            refreshProviders()
        } else if (!wantGlobe && providerVc != null) {
            closeProviderController()
        }

        // the overview draws the contract circles too; its globe needs only
        // the providers' places, which the device's own list carries
        val wantContracts = previewVisible || refresh.hasWidgets(WidgetKinds.CONTRACTS) ||
            refresh.hasWidgets(WidgetKinds.OVERVIEW)
        if (wantContracts && contractsVc == null) {
            contractsVc = device.openClientContractDetailsViewController()?.also { vc ->
                contractRowsSub = vc.addContractRowsListener {
                    handler.post { if (this.device === device) scheduleContractRefresh() }
                }
                // the widget always shows the most relevant rows, never a
                // scrolled-away frozen order
                vc.setAtTop(true)
                vc.start()
            }
            refreshContracts()
        } else if (!wantContracts && contractsVc != null) {
            closeContractsController()
            contracts = emptyList()
        }
    }

    private fun closeProviderController() {
        providerSelectionSub?.let { runCatching { it.close() } }
        providerSelectionSub = null
        providerVc?.let { vc -> device?.let { runCatching { it.closeViewController(vc) } } }
        providerVc = null
    }

    private fun closeContractsController() {
        contractRowsSub?.let { runCatching { it.close() } }
        contractRowsSub = null
        contractsVc?.let { vc -> device?.let { runCatching { it.closeViewController(vc) } } }
        contractsVc = null
    }

    // MARK: providers

    private fun refreshProviders() {
        val device = this.device ?: return
        // the view controller orders west to east about the centroid, as the
        // provider details view does; without one (no globe widget placed) the
        // device's oldest-first list still feeds the dashboard's count
        val list = providerVc?.providerLocations ?: device.connectedProviderLocations
        val snapshot = providerSnapshots(list)
        if (snapshot == providers) return
        providers = snapshot
        write()
        providerReload.request()
    }

    // MARK: contracts

    private fun scheduleContractRefresh() {
        if (contractRefreshPending) return
        contractRefreshPending = true
        handler.postDelayed({
            contractRefreshPending = false
            refreshContracts()
        }, widgetWaitMillis(lastContractRefreshAt, SystemClock.elapsedRealtime(), CONTRACT_REFRESH_INTERVAL_MILLIS))
    }

    private fun refreshContracts() {
        val vc = contractsVc ?: return
        lastContractRefreshAt = SystemClock.elapsedRealtime()
        val snapshot = contractSnapshots(vc.contractRows)
        val membershipChanged = membership(snapshot) != membership(contracts)
        contracts = snapshot
        if (membershipChanged) {
            write()
            contractReload.request()
        }
    }

    private fun membership(peers: List<WidgetContractPeerSnapshot>): List<String> = peers.map { peer ->
        peer.id + ":" + peer.send.joinToString(",") { it.id } + "|" + peer.receive.joinToString(",") { it.id }
    }

    // MARK: snapshot

    /** Writes the current state; returns whether anything changed. */
    private fun write(active: Boolean? = null): Boolean {
        val tunnelActive = active ?: (device != null && (connectEnabled || providing))
        val snapshot = WidgetTunnelSnapshot(
            updatedAtMillis = System.currentTimeMillis(),
            tunnelActive = tunnelActive,
            providing = providing,
            provideMode = provideMode,
            location = location,
            providers = providers,
            throughput = accumulator.snapshot,
            contracts = contracts,
            today = accumulator.today,
            unpaid = unpaid,
        )
        val changed = lastWritten?.copy(updatedAtMillis = snapshot.updatedAtMillis) != snapshot
        if (WidgetSnapshotStore.save(context, snapshot)) {
            lastWritten = snapshot
        } else {
            Log.w(TAG, "failed to write the tunnel snapshot")
        }
        return changed
    }

    private fun refreshBalance() {
        // the device read from: its balance goes to that device's subscription state alone
        val readDevice = device ?: return
        val api = readDevice.api ?: return
        api.subscriptionBalance(SubscriptionBalanceCallback { result, err ->
            if (err != null || result == null) return@SubscriptionBalanceCallback
            publishBalance(
                WidgetBalanceSnapshot(
                    updatedAtMillis = System.currentTimeMillis(),
                    startBalanceByteCount = result.startBalanceByteCount,
                    balanceByteCount = result.balanceByteCount,
                    openTransferByteCount = result.openTransferByteCount,
                    isPro = result.currentSubscription != null,
                )
            )
            // little data left: the sdk decides and MainApplication shows it.
            // Here on the callback's thread, as the sdk reads and writes its
            // local state. And the subscription state, which takes every
            // balance read
            val application = context.applicationContext as? com.bringyour.network.MainApplication
            application?.showLowDataWarningForBalance(result)
            application?.publishBalanceRead(readDevice, result)
            // and the re-engagement test's arm and "what changed" items
            application?.reengage?.planAnswered(result)
        })
    }

    /**
     * Reads the provider status for the dashboard's unpaid data provided line,
     * which the sdk decides from the answer. Only while a dashboard, the one
     * widget with the line, is placed or previewed: the provider status is a
     * heavier read than the balance. A failed read keeps the last line.
     */
    private fun refreshUnpaid() {
        val device = this.device ?: return
        val api = device.api ?: return
        if (!previewVisible && !refresh.hasWidgets(WidgetKinds.DASHBOARD)) return
        api.getProviderStatus(GetProviderStatusCallback { result, err ->
            if (err != null || result == null) return@GetProviderStatusCallback
            val snapshot = Sdk.widgetUnpaidDataProvidedForProviderStatus(result)?.let {
                WidgetUnpaidSnapshot(epoch = it.epoch, unpaidByteCount = it.unpaidByteCount)
            }
            handler.post {
                if (this.device !== device || snapshot == unpaid) return@post
                unpaid = snapshot
                write()
                refresh.reloadDashboard()
            }
        })
    }

    // MARK: mapping

    private fun locationSnapshot(location: ConnectLocation?): WidgetLocationSnapshot? {
        if (location == null) return null
        val countryCode = location.countryCode.orEmpty().lowercase()
        return WidgetLocationSnapshot(
            name = location.name.orEmpty(),
            countryCode = countryCode,
            city = location.city.orEmpty(),
            region = location.region.orEmpty(),
            country = location.country.orEmpty(),
            bestAvailable = location.connectLocationId?.bestAvailable == true,
            networkPeer = location.networkPeer,
            providerCount = location.providerCount,
            colorHex = if (countryCode.isEmpty()) "" else Sdk.getColorHex(countryCode),
        )
    }

    private fun providerSnapshots(list: ConnectedProviderLocationList?): List<WidgetProviderSnapshot> {
        if (list == null) return emptyList()
        val out = ArrayList<WidgetProviderSnapshot>()
        for (i in 0 until list.len()) {
            val item = list.get(i) ?: continue
            // the same plot rule as the app: city centroid, else region
            var lat: Double? = null
            var lon: Double? = null
            if (item.hasCityCoordinates) {
                lat = item.cityLat
                lon = item.cityLon
            } else if (item.hasRegionCoordinates) {
                lat = item.regionLat
                lon = item.regionLon
            }
            val countryCode = item.countryCode.orEmpty().lowercase()
            out += WidgetProviderSnapshot(
                id = item.clientId?.string().orEmpty().ifEmpty { i.toString() },
                country = item.country.orEmpty(),
                countryCode = countryCode,
                region = item.region.orEmpty(),
                city = item.city.orEmpty(),
                lat = lat,
                lon = lon,
                connectedSinceMillis = item.connectedSinceMillis,
                colorHex = if (countryCode.isEmpty()) "" else Sdk.getColorHex(countryCode),
            )
        }
        return out
    }

    private fun contractSnapshots(rows: ContractPeerRowList?): List<WidgetContractPeerSnapshot> {
        if (rows == null) return emptyList()
        val out = ArrayList<WidgetContractPeerSnapshot>()
        for (i in 0 until rows.len()) {
            val row = rows.get(i) ?: continue
            if (row.closing) continue
            fun entries(list: com.bringyour.sdk.ContractEntryList?): List<WidgetContractSnapshot> {
                if (list == null) return emptyList()
                val entries = ArrayList<WidgetContractSnapshot>()
                for (j in 0 until minOf(list.len(), CONTRACT_STACK_LIMIT.toLong())) {
                    val e = list.get(j) ?: continue
                    entries += WidgetContractSnapshot(
                        id = e.contractId,
                        usedByteCount = e.usedByteCount,
                        totalByteCount = e.totalByteCount,
                        bitRate = e.bitRate,
                        hasStream = e.hasStream,
                    )
                }
                return entries
            }
            out += WidgetContractPeerSnapshot(
                id = row.clientId,
                send = entries(row.sendContracts),
                receive = entries(row.receiveContracts),
                sendByteCount = row.sendByteCount,
                receiveByteCount = row.receiveByteCount,
                lastActivityMillis = row.lastActivityMillis,
            )
            if (CONTRACT_PEER_LIMIT <= out.size) break
        }
        return out
    }
}

/**
 * Coalesces re-render requests so a chatty source cannot churn the launcher:
 * urgent requests go through at once, routine ones wait for the interval.
 */
class WidgetReloadThrottle(
    private val handler: Handler,
    private val intervalMillis: Long,
    private val reload: () -> Unit,
) {
    private var lastReloadAt: Long? = null
    private var pending: Runnable? = null

    fun request(urgent: Boolean = false) {
        val waitMillis = widgetWaitMillis(lastReloadAt, SystemClock.elapsedRealtime(), intervalMillis)
        if (urgent || waitMillis == 0L) {
            fire()
            return
        }
        if (pending != null) return
        val runnable = Runnable {
            pending = null
            fire()
        }
        pending = runnable
        handler.postDelayed(runnable, waitMillis)
    }

    fun cancel() {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
    }

    private fun fire() {
        cancel()
        lastReloadAt = SystemClock.elapsedRealtime()
        reload()
    }
}

/**
 * How long a widget step that runs at most once per [intervalMillis] waits, 0
 * for none. [lastAtMillis] is when it last ran, null before the first. Never
 * longer than the interval, whatever the clock did: on the phone's time, a
 * clock set back an hour held the widgets for that hour.
 */
internal fun widgetWaitMillis(lastAtMillis: Long?, nowMillis: Long, intervalMillis: Long): Long =
    if (lastAtMillis == null) 0L else (lastAtMillis + intervalMillis - nowMillis).coerceIn(0L, intervalMillis)

/** What a widget draws of the app's compute balance [bar]. */
internal fun widgetCompute(bar: ComputeBarUi?): WidgetComputeSnapshot? = bar?.takeIf { it.shown }?.let {
    WidgetComputeSnapshot(
        usedPoints = it.usedPoints,
        setAsidePoints = it.setAsidePoints,
        availablePoints = it.availablePoints,
        usedNanoUsd = it.usedNanoUsd,
        setAsideNanoUsd = it.setAsideNanoUsd,
        availableNanoUsd = it.availableNanoUsd,
        storageShown = it.storageShown,
        storageUsedByteCount = it.storageUsedByteCount,
        storageIncludedByteCount = it.storageIncludedByteCount,
        storageUsedPoints = it.storageUsedPoints,
        storageLeftPoints = it.storageLeftPoints,
    )
}
