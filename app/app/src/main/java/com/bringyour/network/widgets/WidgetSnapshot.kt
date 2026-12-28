package com.bringyour.network.widgets

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import android.content.Context
import com.bringyour.network.TransportDelayUi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId

/**
 * What the Home Screen widgets render, and where it comes from. The Apple
 * counterpart is network/Shared/Widgets/WidgetSnapshots.swift; the field
 * names and semantics are kept identical so the two designs stay in step.
 *
 * Android is single-process: the app, the VPN service and the widgets'
 * update code all run next to the Go SDK, so unlike iOS nothing has to
 * cross a process boundary. The snapshot is still written to a file, for
 * two reasons: a widget renders from whatever was last pushed to the
 * launcher, and when the process comes back (a cold start from a widget
 * tap, a reboot) the last hour of throughput and the last known providers
 * are there to draw before the tunnel reports anything.
 */

object WidgetKinds {
    const val DASHBOARD = "dashboard"
    const val PROVIDER_GLOBE = "globe"
    const val CONTRACTS = "contracts"
    /** The three together, on the home screen, the lock screen and Samsung's cover screen (OverviewWidget). */
    const val OVERVIEW = "overview"
}

@Serializable
data class WidgetLocationSnapshot(
    val name: String,
    val countryCode: String,
    val city: String,
    val region: String,
    val country: String,
    val bestAvailable: Boolean,
    val networkPeer: Boolean,
    val providerCount: Int,
    /** The SDK palette color for this location (six hex digits, no `#`). */
    val colorHex: String,
)

@Serializable
data class WidgetProviderSnapshot(
    /** The provider's client id. */
    val id: String,
    val country: String,
    val countryCode: String,
    val region: String,
    val city: String,
    /** Plot coordinates (city centroid, else region centroid); null when unknown. */
    val lat: Double? = null,
    val lon: Double? = null,
    val connectedSinceMillis: Long,
    val colorHex: String,
) {
    val plottable: Boolean get() = lat != null && lon != null
}

/**
 * One fixed-width bucket of bytes and packets moved, per side. The packet
 * counts default to zero so a snapshot written before they existed still
 * decodes (the chart then shows a flat packet line for those buckets).
 */
@Serializable
data class WidgetThroughputBucket(
    /** Bucket start, unix seconds. */
    val start: Long,
    /** This device's own traffic through providers (the "remote" route). */
    val clientEgress: Long = 0,
    val clientIngress: Long = 0,
    /** Traffic relayed for others while providing (the provider counters' local + block routes). */
    val providerEgress: Long = 0,
    val providerIngress: Long = 0,
    /** The same two routes counted in packets, drawn as the chart's second (pink) line. */
    val clientEgressPackets: Long = 0,
    val clientIngressPackets: Long = 0,
    val providerEgressPackets: Long = 0,
    val providerIngressPackets: Long = 0,
)

@Serializable
data class WidgetThroughputSnapshot(
    val bucketSeconds: Long,
    /** Oldest first. Missing buckets mean no traffic. */
    val buckets: List<WidgetThroughputBucket>,
) {
    companion object {
        val EMPTY = WidgetThroughputSnapshot(WidgetThroughputAccumulator.BUCKET_SECONDS, emptyList())
    }
}

/**
 * This device's own traffic today, the client route both ways, by hour of
 * the local day: the overview widget's traffic tile. A new day starts it
 * over, and one written on an earlier day says nothing of today ([asOf]).
 */
@Serializable
data class WidgetTodaySnapshot(
    /** The local day's first moment, unix millis; 0 before anything was counted. */
    val dayStartMillis: Long = 0,
    /** Bytes in each hour of the day so far, the day's first hour first. */
    val hourlyByteCounts: List<Long> = emptyList(),
) {
    val byteCount: Long get() = hourlyByteCounts.sum()

    /** What it says of the local day of [nowMillis]: itself, or nothing when it is an earlier day's. */
    fun asOf(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): WidgetTodaySnapshot =
        if (dayStartMillis == localDayStartMillis(nowMillis, zone)) this else WidgetTodaySnapshot()
}

/** The first moment of the local day of [millis] in [zone], unix millis. */
internal fun localDayStartMillis(millis: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

/**
 * One open contract, un-aggregated: contracts are never paired (a peer's
 * send and receive contracts are many-to-many), as in the contract stacks
 * design.
 */
@Serializable
data class WidgetContractSnapshot(
    val id: String,
    val usedByteCount: Long,
    val totalByteCount: Long,
    val bitRate: Long,
    val hasStream: Boolean,
) {
    val isActive: Boolean get() = 0 < bitRate
}

/** One peer's open client contracts as two independent stacks, newest first. */
@Serializable
data class WidgetContractPeerSnapshot(
    val id: String,
    val send: List<WidgetContractSnapshot>,
    val receive: List<WidgetContractSnapshot>,
    val sendByteCount: Long,
    val receiveByteCount: Long,
    val lastActivityMillis: Long,
) {
    val isActive: Boolean get() = send.any { it.isActive } || receive.any { it.isActive }
    val bitRate: Long get() = send.sumOf { it.bitRate } + receive.sumOf { it.bitRate }
}

/**
 * The dashboard's unpaid data provided line: the network's data in the newest
 * settled SN25 epoch that SN25 did not pay, because a device had no payout
 * wallet. The sdk decides it from the provider status
 * (Sdk.widgetUnpaidDataProvidedForProviderStatus), so there is a line only
 * while there is unpaid data. Data, never an amount.
 */
@Serializable
data class WidgetUnpaidSnapshot(
    /** The settled epoch the figure is for. */
    val epoch: Long,
    val unpaidByteCount: Long,
)

@Serializable
data class WidgetTunnelSnapshot(
    /** 2: throughput buckets carry packet counts next to the byte counts. */
    val version: Int = 2,
    val updatedAtMillis: Long,
    /** The tunnel was up when this was written. */
    val tunnelActive: Boolean,
    val providing: Boolean,
    /** The provide control mode ("auto", "always", "network", "never"); empty when unknown. */
    val provideMode: String = "",
    val location: WidgetLocationSnapshot? = null,
    /** Connected providers in the app's display order (west to east, unplottable last). */
    val providers: List<WidgetProviderSnapshot> = emptyList(),
    val throughput: WidgetThroughputSnapshot = WidgetThroughputSnapshot.EMPTY,
    /** Open client contracts by peer, most relevant first (the SDK's row order). */
    val contracts: List<WidgetContractPeerSnapshot> = emptyList(),
    val today: WidgetTodaySnapshot = WidgetTodaySnapshot(),
    /** The unpaid data provided line, null for none. Account data, like the balance: it shows whatever the tunnel does. */
    val unpaid: WidgetUnpaidSnapshot? = null,
) {
    companion object {
        fun inactive(nowMillis: Long = System.currentTimeMillis()) = WidgetTunnelSnapshot(
            updatedAtMillis = nowMillis,
            tunnelActive = false,
            providing = false,
        )
    }
}

@Serializable
data class WidgetBalanceSnapshot(
    val version: Int = 1,
    val updatedAtMillis: Long,
    val startBalanceByteCount: Long,
    val balanceByteCount: Long,
    val openTransferByteCount: Long,
    val isPro: Boolean,
) {
    /** The app's usage bar "used" segment. */
    val usedByteCount: Long
        get() = (startBalanceByteCount - balanceByteCount - openTransferByteCount).coerceAtLeast(0)
}

/**
 * The compute balance bar as the widgets draw it, from the sdk's own amounts
 * and widths (ComputeBarHost). There is none where the app shows no such bar.
 */
@Serializable
data class WidgetComputeSnapshot(
    val version: Int = 1,
    /** The bar's widths, in ten thousandths; all 0 for an empty bar. */
    val usedPoints: Long,
    val setAsidePoints: Long,
    val availablePoints: Long,
    val usedNanoUsd: Long,
    val setAsideNanoUsd: Long,
    /** Under 0 for a balance that ran under. */
    val availableNanoUsd: Long,
    /** The storage the plan includes, the start of the bar. */
    val storageShown: Boolean = false,
    val storageUsedByteCount: Long = 0,
    val storageIncludedByteCount: Long = 0,
    val storageUsedPoints: Long = 0,
    val storageLeftPoints: Long = 0,
)

/**
 * Folds cumulative packet counters into fixed one-minute buckets, and the
 * client side's bytes into today's hours. Resumed from the persisted
 * snapshot so a tunnel restart does not flatten the chart or the day; the
 * day is the [zone]'s, read on each count so a time zone change follows.
 */
class WidgetThroughputAccumulator(
    resuming: WidgetThroughputSnapshot? = null,
    resumingToday: WidgetTodaySnapshot? = null,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {

    companion object {
        const val BUCKET_SECONDS = 60L
        /** One hour of history. */
        const val BUCKET_COUNT = 60
    }

    private val buckets = ArrayList<WidgetThroughputBucket>()
    private var lastClientEgress: Long? = null
    private var lastClientIngress: Long? = null
    private var lastProviderEgress: Long? = null
    private var lastProviderIngress: Long? = null
    private var lastClientEgressPackets: Long? = null
    private var lastClientIngressPackets: Long? = null
    private var lastProviderEgressPackets: Long? = null
    private var lastProviderIngressPackets: Long? = null

    private var day: WidgetTodaySnapshot = resumingToday ?: WidgetTodaySnapshot()

    init {
        if (resuming != null && resuming.bucketSeconds == BUCKET_SECONDS) {
            buckets.addAll(resuming.buckets.takeLast(BUCKET_COUNT))
        }
    }

    val snapshot: WidgetThroughputSnapshot
        get() = WidgetThroughputSnapshot(BUCKET_SECONDS, buckets.toList())

    val today: WidgetTodaySnapshot
        @Synchronized get() = day

    @Synchronized
    fun recordClient(
        egress: Long,
        ingress: Long,
        egressPackets: Long = 0,
        ingressPackets: Long = 0,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val dEgress = delta(lastClientEgress, egress)
        val dIngress = delta(lastClientIngress, ingress)
        val dEgressPackets = delta(lastClientEgressPackets, egressPackets)
        val dIngressPackets = delta(lastClientIngressPackets, ingressPackets)
        lastClientEgress = egress
        lastClientIngress = ingress
        lastClientEgressPackets = egressPackets
        lastClientIngressPackets = ingressPackets
        if (dEgress <= 0 && dIngress <= 0 && dEgressPackets <= 0 && dIngressPackets <= 0) return
        val index = currentBucketIndex(nowMillis)
        val bucket = buckets[index]
        buckets[index] = bucket.copy(
            clientEgress = bucket.clientEgress + dEgress,
            clientIngress = bucket.clientIngress + dIngress,
            clientEgressPackets = bucket.clientEgressPackets + dEgressPackets,
            clientIngressPackets = bucket.clientIngressPackets + dIngressPackets,
        )
        countToday(dEgress + dIngress, nowMillis)
    }

    /** Adds client bytes to the hour of [nowMillis] in its local day, a new day starting over. */
    private fun countToday(byteCount: Long, nowMillis: Long) {
        if (byteCount <= 0) return
        val zone = zone()
        val dayStartMillis = localDayStartMillis(nowMillis, zone)
        // a day that skips an hour or repeats one (daylight saving) keeps 24 slots
        val hour = Instant.ofEpochMilli(nowMillis).atZone(zone).hour
        val hours = if (day.dayStartMillis == dayStartMillis) day.hourlyByteCounts.toMutableList() else ArrayList()
        while (hours.size <= hour) {
            hours.add(0L)
        }
        hours[hour] += byteCount
        day = WidgetTodaySnapshot(dayStartMillis, hours)
    }

    @Synchronized
    fun recordProvider(
        egress: Long,
        ingress: Long,
        egressPackets: Long = 0,
        ingressPackets: Long = 0,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val dEgress = delta(lastProviderEgress, egress)
        val dIngress = delta(lastProviderIngress, ingress)
        val dEgressPackets = delta(lastProviderEgressPackets, egressPackets)
        val dIngressPackets = delta(lastProviderIngressPackets, ingressPackets)
        lastProviderEgress = egress
        lastProviderIngress = ingress
        lastProviderEgressPackets = egressPackets
        lastProviderIngressPackets = ingressPackets
        if (dEgress <= 0 && dIngress <= 0 && dEgressPackets <= 0 && dIngressPackets <= 0) return
        val index = currentBucketIndex(nowMillis)
        val bucket = buckets[index]
        buckets[index] = bucket.copy(
            providerEgress = bucket.providerEgress + dEgress,
            providerIngress = bucket.providerIngress + dIngress,
            providerEgressPackets = bucket.providerEgressPackets + dEgressPackets,
            providerIngressPackets = bucket.providerIngressPackets + dIngressPackets,
        )
    }

    /**
     * A counter that went backwards is a restarted session: count the new
     * value as the delta. The first observation after a resume is a baseline.
     */
    private fun delta(last: Long?, value: Long): Long {
        if (last == null) return 0
        return if (value < last) value else value - last
    }

    private fun currentBucketIndex(nowMillis: Long): Int {
        val start = (nowMillis / 1000 / BUCKET_SECONDS) * BUCKET_SECONDS
        val last = buckets.lastOrNull()
        if (last != null && (last.start == start || start < last.start)) {
            // a late sample for an older bucket folds into the newest one
            return buckets.size - 1
        }
        buckets.add(WidgetThroughputBucket(start = start))
        while (BUCKET_COUNT < buckets.size) {
            buckets.removeAt(0)
        }
        return buckets.size - 1
    }
}

object WidgetSnapshotStore {

    private const val DIRECTORY = "widgets"
    private const val TUNNEL_FILE = "tunnel.json"
    private const val BALANCE_FILE = "balance.json"
    private const val COMPUTE_FILE = "compute.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun directory(context: Context): File = File(context.filesDir, DIRECTORY)

    /**
     * Bumps on every snapshot the widgets read (tunnel, balance, the logout
     * clear). Account > Widgets follows it to redraw its previews the moment
     * a pinned widget would be reloaded, from the same data.
     */
    private val changeCount = MutableStateFlow(0L)
    val changes: StateFlow<Long> = changeCount.asStateFlow()

    /**
     * The reading the VPN notification's slow content shows, null while it
     * shows none (SlowInternetNotice.slowReading): the dashboard's pill.
     * Held in memory, not written: it comes from the service's dwell in this
     * process, which starts over with the process, so a slow spell must not
     * outlive it on the Home Screen. Apple's is a file (transport-delay.json)
     * because its dwell runs in another process, the extension.
     */
    @Volatile
    var slowInternet: TransportDelayUi? = null

    /** Whether a tunnel snapshot has been written since install or the last logout. */
    fun hasTunnelSnapshot(context: Context): Boolean = File(directory(context), TUNNEL_FILE).exists()

    fun loadTunnel(context: Context): WidgetTunnelSnapshot? =
        load(context, TUNNEL_FILE) { json.decodeFromString<WidgetTunnelSnapshot>(it) }

    fun loadBalance(context: Context): WidgetBalanceSnapshot? =
        load(context, BALANCE_FILE) { json.decodeFromString<WidgetBalanceSnapshot>(it) }

    fun loadCompute(context: Context): WidgetComputeSnapshot? =
        load(context, COMPUTE_FILE) { json.decodeFromString<WidgetComputeSnapshot>(it) }

    fun save(context: Context, snapshot: WidgetTunnelSnapshot): Boolean =
        save(context, TUNNEL_FILE, json.encodeToString(snapshot))

    fun save(context: Context, snapshot: WidgetBalanceSnapshot): Boolean =
        save(context, BALANCE_FILE, json.encodeToString(snapshot))

    /** Null takes the compute balance off the widgets. */
    fun saveCompute(context: Context, snapshot: WidgetComputeSnapshot?): Boolean {
        if (snapshot != null) return save(context, COMPUTE_FILE, json.encodeToString(snapshot))
        val removed = File(directory(context), COMPUTE_FILE).delete()
        if (removed) changeCount.update { it + 1 }
        return removed
    }

    /** Removes the snapshots and the slow reading (logout). */
    fun clear(context: Context) {
        File(directory(context), TUNNEL_FILE).delete()
        File(directory(context), BALANCE_FILE).delete()
        File(directory(context), COMPUTE_FILE).delete()
        slowInternet = null
        changeCount.update { it + 1 }
    }

    private fun <T> load(context: Context, name: String, decode: (String) -> T): T? {
        val file = File(directory(context), name)
        if (!file.exists()) return null
        return runCatching { decode(file.readText()) }.getOrNull()
    }

    private fun save(context: Context, name: String, text: String): Boolean {
        val saved = runCatching {
            val dir = directory(context)
            dir.mkdirs()
            // whole-file, atomic: write next to it and rename over
            val tmp = File(dir, "$name.tmp")
            tmp.writeText(text)
            tmp.renameTo(File(dir, name))
        }.getOrDefault(false)
        if (saved) changeCount.update { it + 1 }
        return saved
    }
}
