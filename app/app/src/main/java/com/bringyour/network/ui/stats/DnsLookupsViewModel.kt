package com.bringyour.network.ui.stats

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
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
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.openLiveReadings
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.DnsLookup
import com.bringyour.sdk.DnsLookupViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

// coalescing window for bursts of lookup updates, as for the local traffic list
private const val DNS_LOOKUPS_COALESCE_MILLIS = 100L

/**
 * One dns lookup of an app on this device and its result, as its row shows it
 * (sdk DnsLookup and DescribeDnsLookup). A lookup never changes once the
 * device makes it.
 */
@Immutable
data class DnsLookupUi(
    val id: String,
    // unix ms when the result reached the app, or when the device gave up
    val timeMillis: Long,
    val name: String,
    // the record type's mnemonic: A, AAAA, HTTPS, ...
    val type: String,
    // the result's tone: a block, or no usable answer
    val blocked: Boolean,
    val failed: Boolean,
    // the result's key; empty for an answer, which shows its addresses, else
    // its response code
    val resultKey: String,
    val addrs: List<String>,
    val rcode: String,
    // who answered, empty when nothing did: a key that takes the preset's
    // provider, or the name of a regional pick's country
    val sourceKey: String,
    val sourceNameProvider: String,
    val sourceCountryCode: String,
    val cached: Boolean,
    val stale: Boolean,
    val latencyMillis: Long,
    // the host of the DoH server that answered, or empty
    val server: String,
)

/** One reading of the lookups: the rows newest first, without the pending ones, and how many are pending. */
private class DnsLookupsReading(
    val rows: List<DnsLookupUi>,
    val pendingCount: Int,
)

/**
 * Reads one DnsLookupViewController's lookups, off the main thread and one
 * reading at a time (openLiveReadings). A lookup never changes once the
 * device makes it, so a row already read is kept rather than read again
 * through the sdk.
 */
private class DnsLookupsReader(private val vc: DnsLookupViewController) {
    // the rows of the last reading, by lookup id
    private var rowsById = mapOf<String, DnsLookupUi>()

    fun read(): DnsLookupsReading {
        val rows = mutableListOf<DnsLookupUi>()
        val list = vc.dnsLookups
        if (list != null) {
            val n = list.len()
            for (i in 0 until n) {
                val lookup = list.get(i) ?: continue
                val lookupId = lookup.dnsLookupId?.idStr
                rows.add(
                    lookupId?.let { rowsById[it] }
                        ?: toUi(lookupId ?: "$i-${lookup.time}", lookup)
                )
            }
        }
        rowsById = rows.associateBy { it.id }
        // the controller's list is oldest first
        return DnsLookupsReading(rows = rows.reversed(), pendingCount = vc.pendingCount().toInt())
    }

    private fun toUi(id: String, lookup: DnsLookup): DnsLookupUi {
        val summary = Sdk.describeDnsLookup(lookup)
        val result = lookup.result
        return DnsLookupUi(
            id = id,
            timeMillis = lookup.time,
            name = lookup.name.orEmpty(),
            type = lookup.type.orEmpty(),
            blocked = result == Sdk.DnsLookupResultBlocked,
            failed = result == Sdk.DnsLookupResultFailed,
            resultKey = summary?.resultKey.orEmpty(),
            addrs = sdkStringListToList(lookup.addrs),
            rcode = lookup.rcode.orEmpty(),
            sourceKey = summary?.sourceKey.orEmpty(),
            sourceNameProvider = summary?.sourceNameProvider.orEmpty(),
            sourceCountryCode = summary?.sourceCountryCode.orEmpty(),
            cached = lookup.cached,
            stale = lookup.stale,
            latencyMillis = lookup.latencyMillis,
            server = lookup.server.orEmpty(),
        )
    }
}

/**
 * Publishes this device's recent dns lookups for the DNS screen, as
 * BlockActionsViewModel publishes the local traffic list: a
 * DnsLookupViewController is open on the current device while the app is in
 * the foreground, until the screen's view model is cleared, and its updates
 * are coalesced into one reading per burst. The controller keeps the block
 * action controller's window, so the two lists age alike. While the list is
 * away from its top ([setAtTop]) the controller holds it still and counts the
 * newer lookups.
 *
 * Every reading, the opening one too, is up to about 200 lookups over JNI,
 * which each burst made on the main thread: each is read off the main thread
 * and published on it (openLiveReadings), as the throughput screen's are
 * (Play Android vitals: the main thread in sdk list reads under the stats
 * view models' openLiveUpdates and updates, anr-eb145c6b; factury
 * crash/android A12).
 *
 * The lookups stay in memory: nothing here logs, saves or sends them.
 */
@HiltViewModel
class DnsLookupsViewModel @Inject constructor(
    deviceManager: DeviceManager,
) : ViewModel(), DefaultLifecycleObserver {

    private var dnsLookupVc: DnsLookupViewController? = null
    private val subs = mutableListOf<Sub>()
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, DnsLookupViewController>(
            open = { openLiveUpdates(it) },
            close = { device, vc -> closeLiveUpdates(device, vc) },
        )

    // coalesces bursts of lookup updates (see the listener below)
    private var dnsLookupsUpdateJob: Job? = null

    // the open controller's readings, off the main thread
    private var liveSnapshot: ConflatedSnapshot<DnsLookupsReading>? = null

    // whether the screen's list is at its top, kept for the next controller: each
    // one starts at the top
    private var atTop = true

    /**
     * newest first, without the pending ones
     */
    var dnsLookups by mutableStateOf<List<DnsLookupUi>>(listOf())
        private set

    // how many lookups came while the list is away from its top, and wait behind
    // its "N new" pill; 0 at the top
    var pendingCount by mutableStateOf(0)
        private set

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
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    private fun setupDevice(device: DeviceLocal?) {
        dnsLookups = listOf()
        pendingCount = 0
        controllerOwner.setDevice(device)
    }

    /**
     * Reports whether the screen's list is at the top of its lookups. What the
     * list shows changes with it, so a reading is asked at once.
     */
    fun setAtTop(atTop: Boolean) {
        if (this.atTop == atTop) {
            return
        }
        this.atTop = atTop
        dnsLookupVc?.setAtTop(atTop)
        liveSnapshot?.request()
    }

    private fun openLiveUpdates(device: DeviceLocal): DnsLookupViewController {
        val vc = device.openDnsLookupViewController()
        dnsLookupVc = vc
        val reader = DnsLookupsReader(vc)
        liveSnapshot = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { reader.read() },
            publish = { publish(it) },
            subscribe = { request ->
                subs.add(vc.addDnsLookupsListener {
                    // Coalesce bursts into one reading: this fires on an sdk
                    // thread for each epoch's lookups and each eviction.
                    dnsLookupsUpdateJob?.cancel()
                    dnsLookupsUpdateJob = viewModelScope.launch {
                        delay(DNS_LOOKUPS_COALESCE_MILLIS)
                        request()
                    }
                })
            },
            start = {
                // the app came back or the device changed, and the list may be scrolled
                vc.setAtTop(atTop)
                vc.start()
            },
        )
        return vc
    }

    private fun closeLiveUpdates(device: DeviceLocal, vc: DnsLookupViewController) {
        // a reading under way is not published; the closed controller still
        // answers it
        liveSnapshot?.close()
        liveSnapshot = null
        dnsLookupsUpdateJob?.cancel()
        dnsLookupsUpdateJob = null
        subs.forEach { it.close() }
        subs.clear()
        vc.stop()
        device.closeViewController(vc)
        if (dnsLookupVc === vc) {
            dnsLookupVc = null
        }
    }

    /** A reading, on the main thread. */
    private fun publish(reading: DnsLookupsReading) {
        dnsLookups = reading.rows
        pendingCount = reading.pendingCount
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }
}
