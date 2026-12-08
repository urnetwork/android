package com.bringyour.network.ui.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.ui.connect.providerlocations.providerPlaceLabel
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.LocalState
import com.bringyour.sdk.ProviderSpeedCheckViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * One chip of the connect drawer's Advanced row: an item of the sdk's summary
 * of the advanced provider settings that differ from their defaults
 * (LocalState.GetAdvancedSummary), in the editor's order. The row renders it
 * with the app's strings; a kind it does not know shows no chip.
 */
data class AdvancedSummaryChip(
    // one of Sdk.AdvancedSummaryKind*
    val kind: String,
    val minProviders: Int,
    val maxProviders: Int,
    // the excluded places
    val count: Int,
    val carrierName: String,
)

/** The advanced provider settings as the sdk's local state has them. */
data class AdvancedSettingsState(
    val minProviders: Int,
    val maxProviders: Int,
    val minProvidersLowerBound: Int,
    val minProvidersUpperBound: Int,
    val maxProvidersLowerBound: Int,
    val maxProvidersUpperBound: Int,
    val residentialOnly: Boolean,
    val uniqueIp: Boolean,
    // "" for any carrier
    val carrierId: String,
    val carrierName: String,
    // Fixed IP's backup, null for none
    val fixedIpBackup: ConnectLocation?,
    val chips: List<AdvancedSummaryChip>,
)

/**
 * A provider's state in the speed check (sdk ProviderSpeedState*): waiting
 * until the test reaches it (and again, with its latency, until its
 * download), testing its latency, testing its speed, done, or no answer to
 * any ping.
 */
enum class ProviderSpeedRowState {
    WAITING,
    TESTING_LATENCY,
    TESTING_SPEED,
    DONE,
    NO_ANSWER,
}

/** The row state of an sdk ProviderSpeedState* value; an unknown one waits. */
fun providerSpeedRowState(state: String?): ProviderSpeedRowState = when (state) {
    Sdk.ProviderSpeedStateTestingLatency -> ProviderSpeedRowState.TESTING_LATENCY
    Sdk.ProviderSpeedStateTestingSpeed -> ProviderSpeedRowState.TESTING_SPEED
    Sdk.ProviderSpeedStateDone -> ProviderSpeedRowState.DONE
    Sdk.ProviderSpeedStateNoAnswer -> ProviderSpeedRowState.NO_ANSWER
    else -> ProviderSpeedRowState.WAITING
}

/**
 * A connected provider's speed check row (sdk ProviderSpeedResult): the
 * provider, named as the provider list names it, its state in the test, its
 * latency and speed as they are measured, and once the test is done whether
 * it is slow compared with the rest.
 */
data class ProviderSpeedRow(
    // the row's ClientId, which a remove names
    val clientId: String,
    // where it is, as the provider list says it; empty when unknown
    val place: String,
    val state: ProviderSpeedRowState,
    val latencyMillis: Int?,
    val speedMbps: Int?,
    val slow: Boolean,
    // how far the measure being taken has come, 0 to 1 (the sdk's
    // LatencyProgress and SpeedProgress)
    val latencyProgress: Float = 0f,
    val speedProgress: Float = 0f,
)

/** The measure a speed check takes of a provider: its latency, then its speed. */
enum class SpeedMetric { LATENCY, SPEED }

/**
 * A speed check row's one indicator, at its right edge (owner, 2026-12-07:
 * "a single progress spinner. when any meausrement is in progress, show the
 * spinner for that measurement. when there is no active measurement and a
 * pending value, show the indefinite spinner"): a ring filling from 0 to 1
 * while a measure is taken, the indeterminate spinner while a running test
 * has yet to take one of its values, and nothing otherwise.
 */
sealed interface SpeedRowIndicator {
    data class Measuring(val metric: SpeedMetric, val progress: Float) : SpeedRowIndicator
    data object Queued : SpeedRowIndicator
    data object None : SpeedRowIndicator
}

/** The indicator of [row], with a test [running] or not. */
fun speedRowIndicator(row: ProviderSpeedRow, running: Boolean): SpeedRowIndicator = when {
    row.state == ProviderSpeedRowState.TESTING_LATENCY ->
        SpeedRowIndicator.Measuring(SpeedMetric.LATENCY, row.latencyProgress.coerceIn(0f, 1f))
    row.state == ProviderSpeedRowState.TESTING_SPEED ->
        SpeedRowIndicator.Measuring(SpeedMetric.SPEED, row.speedProgress.coerceIn(0f, 1f))
    running && row.state == ProviderSpeedRowState.WAITING && (row.latencyMillis == null || row.speedMbps == null) ->
        SpeedRowIndicator.Queued
    else -> SpeedRowIndicator.None
}

/**
 * The tone of a speed check row's values line: the warning color for a
 * provider that answered no ping or tested slow, the faint one for values
 * never measured with no test running, and the secondary one otherwise.
 */
enum class SpeedLineTone { NORMAL, FAINT, WARNING }

/** The values line's tone of [row], with a test [running] or not. */
fun speedLineTone(row: ProviderSpeedRow, running: Boolean): SpeedLineTone = when {
    row.state == ProviderSpeedRowState.NO_ANSWER -> SpeedLineTone.WARNING
    row.state == ProviderSpeedRowState.DONE && row.slow -> SpeedLineTone.WARNING
    !running && row.latencyMillis == null && row.speedMbps == null &&
        row.state != ProviderSpeedRowState.TESTING_LATENCY && row.state != ProviderSpeedRowState.TESTING_SPEED ->
        SpeedLineTone.FAINT
    else -> SpeedLineTone.NORMAL
}

/**
 * The speed check as its view controller has it: a row for every connected
 * provider from the start, in the sdk's order, which never changes while a
 * test runs.
 */
data class ProviderSpeedCheckState(
    // whether the device is connected: with no connection there is nothing to
    // test (the sdk's GetConnected; a disconnect ends a test)
    val connected: Boolean,
    val running: Boolean,
    // whether a test has completed
    val tested: Boolean,
    val rows: List<ProviderSpeedRow>,
    val hasSlowProviders: Boolean,
)

/** A carrier the carrier picker offers: from the sdk's carrier list. */
data class CarrierChoice(
    val carrierId: String,
    val carrierName: String,
    val providerCount: Int,
)

/**
 * The advanced provider settings: the connect drawer's Advanced row and its
 * editor. They live in the account's local state (LocalState, sdk
 * advanced_provider_settings.go), and every rule is the sdk's: the setters
 * clamp the counts and move the other one, the summary decides the chips, the
 * speed check decides which providers are slow, and a sign-out clears them.
 * The connection sees them through the performance profile, which
 * ConnectViewModel builds with the sdk and builds again on the same change
 * listener.
 *
 * Every sdk call runs off the main thread, one at a time in the order made
 * (one consumer of [sdkWork]), so a quick run of stepper taps lands in order;
 * a stepper step reads the stored count when it runs, so each tap counts.
 * What the sdk reads is published on the main thread: the settings again
 * whenever the sdk's listener fires (any change in this process, a sign-out)
 * and when the signed-in device changes; the exit filter status
 * (Device.GetExitFilterStatus) as the device reports it; the speed check's
 * state while the editor holds its view controller ([openSpeedCheck] to
 * [closeSpeedCheck]); and the carriers the carrier picker asked for
 * (Api.FindProviderCarriers), the latest ask's only.
 */
@HiltViewModel
class AdvancedSettingsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {

    /** The settings, null until first read. Main thread. */
    var state by mutableStateOf<AdvancedSettingsState?>(null)
        private set

    /**
     * Why the chosen exit type or carrier cannot be met, as the device reports
     * it (Device.GetExitFilterStatus): Sdk.ExitFilterStatusNone, or
     * ExitFilterStatusUpgradeRequired, ExitFilterStatusNoResidentialSupply or
     * ExitFilterStatusCarrierUnsupported. Main thread.
     */
    var exitFilterStatus by mutableStateOf(Sdk.ExitFilterStatusNone)
        private set

    /** The speed check, null while the editor does not hold it. Main thread. */
    var speedCheck by mutableStateOf<ProviderSpeedCheckState?>(null)
        private set

    /** The carriers of the last carrier list asked for, besides Any. Main thread. */
    var carriers by mutableStateOf<List<CarrierChoice>>(listOf())
        private set

    // the sdk work, in order, off the main thread
    private val sdkWork = Channel<() -> Unit>(Channel.UNLIMITED)

    // main thread
    private var subscribedLocalState: LocalState? = null
    private var advancedSub: Sub? = null
    private var subscribedDevice: DeviceLocal? = null
    private var exitFilterSub: Sub? = null
    private var speedCheckDevice: DeviceLocal? = null
    private var speedCheckVc: ProviderSpeedCheckViewController? = null
    private var speedCheckSub: Sub? = null
    private var carriersRequest = 0

    private val removeDeviceChangeListener: () -> Unit

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (work in sdkWork) {
                runCatching { work() }
            }
        }
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener {
            viewModelScope.launch(Dispatchers.Main) { subscribe() }
        }
        subscribe()
    }

    // follows the current local state's and device's changes, and reads them
    private fun subscribe() {
        val localState = deviceManager.asyncLocalState?.localState
        if (localState !== subscribedLocalState) {
            advancedSub?.close()
            advancedSub = localState?.addAdvancedProviderSettingsChangeListener {
                reload()
            }
            subscribedLocalState = localState
        }
        val device = deviceManager.device
        if (device !== subscribedDevice) {
            exitFilterSub?.close()
            exitFilterSub = device?.addExitFilterStatusChangeListener { status ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (subscribedDevice === device) {
                        exitFilterStatus = status
                    }
                }
            }
            subscribedDevice = device
            exitFilterStatus = Sdk.ExitFilterStatusNone
            if (device != null) {
                sdkWork.trySend {
                    val status = device.exitFilterStatus
                    viewModelScope.launch(Dispatchers.Main) {
                        if (subscribedDevice === device) {
                            exitFilterStatus = status
                        }
                    }
                }
            }
            // the speed check is of one device's connection
            if (speedCheckVc != null) {
                closeSpeedCheck()
                openSpeedCheck()
            }
        }
        reload()
    }

    private fun reload() {
        withLocalState { localState ->
            val read = read(localState)
            viewModelScope.launch(Dispatchers.Main) {
                state = read
            }
        }
    }

    // work on the current local state, in order, off the main thread
    private fun withLocalState(work: (LocalState) -> Unit) {
        sdkWork.trySend {
            deviceManager.asyncLocalState?.localState?.let(work)
        }
    }

    private fun read(localState: LocalState): AdvancedSettingsState {
        val summary = localState.advancedSummary
        val chips = mutableListOf<AdvancedSummaryChip>()
        for (i in 0 until (summary?.len() ?: 0L)) {
            val item = summary?.get(i) ?: continue
            chips.add(
                AdvancedSummaryChip(
                    kind = item.kind,
                    minProviders = item.minProviders.toInt(),
                    maxProviders = item.maxProviders.toInt(),
                    count = item.count.toInt(),
                    carrierName = item.carrierName,
                )
            )
        }
        return AdvancedSettingsState(
            minProviders = localState.minProviders.toInt(),
            maxProviders = localState.maxProviders.toInt(),
            minProvidersLowerBound = localState.minProvidersLowerBound.toInt(),
            minProvidersUpperBound = localState.minProvidersUpperBound.toInt(),
            maxProvidersLowerBound = localState.maxProvidersLowerBound.toInt(),
            maxProvidersUpperBound = localState.maxProvidersUpperBound.toInt(),
            residentialOnly = localState.residentialOnly,
            uniqueIp = localState.uniqueIp,
            carrierId = localState.carrierId,
            carrierName = localState.carrierName,
            fixedIpBackup = localState.fixedIpBackup,
            chips = chips,
        )
    }

    /** One more (or one fewer, with [step] -1) of the fewest providers. */
    fun stepMinProviders(step: Int) = withLocalState { localState ->
        localState.setMinProviders(localState.minProviders + step)
    }

    /** One more (or one fewer, with [step] -1) of the most providers. */
    fun stepMaxProviders(step: Int) = withLocalState { localState ->
        localState.setMaxProviders(localState.maxProviders + step)
    }

    fun setResidentialOnly(residentialOnly: Boolean) = withLocalState { localState ->
        localState.setResidentialOnly(residentialOnly)
    }

    fun setUniqueIp(uniqueIp: Boolean) = withLocalState { localState ->
        localState.setUniqueIp(uniqueIp)
    }

    /** One carrier, or any with an empty [carrierId]. */
    fun setCarrier(carrierId: String, carrierName: String) = withLocalState { localState ->
        localState.setCarrier(carrierId, carrierName)
    }

    /** Whether [location] can be Fixed IP's backup (an exit, a place, not best available). */
    fun canBeFixedIpBackup(location: ConnectLocation): Boolean = Sdk.canBeFixedIpBackup(location)

    /** Fixed IP's backup, or none with null. */
    fun setFixedIpBackup(location: ConnectLocation?) = withLocalState { localState ->
        localState.setFixedIpBackup(location)
    }

    fun resetToDefaults() = withLocalState { localState ->
        localState.resetAdvancedToDefaults()
    }

    /**
     * Asks for the carriers where a connection to [location] would draw (best
     * available for null). A later ask replaces an earlier one's answer.
     */
    fun loadCarriers(location: ConnectLocation?) {
        val api = deviceManager.networkSpace?.api ?: return
        val request = ++carriersRequest
        carriers = listOf()
        api.findProviderCarriers(Sdk.findProviderCarriersArgsForLocation(location)) { result, err ->
            val list = result?.carriers
            val found = mutableListOf<CarrierChoice>()
            if (err == null) {
                for (i in 0 until (list?.len() ?: 0L)) {
                    val carrier = list?.get(i) ?: continue
                    found.add(
                        CarrierChoice(
                            carrierId = carrier.carrierId,
                            carrierName = carrier.name,
                            providerCount = carrier.providerCount.toInt(),
                        )
                    )
                }
            }
            viewModelScope.launch(Dispatchers.Main) {
                if (request == carriersRequest) {
                    carriers = found
                }
            }
        }
    }

    /**
     * Holds the speed check's view controller for the editor
     * (Device.OpenProviderSpeedCheckViewController), and follows it.
     */
    fun openSpeedCheck() {
        if (speedCheckVc != null) {
            return
        }
        val device = deviceManager.device ?: return
        val vc = device.openProviderSpeedCheckViewController() ?: return
        speedCheckDevice = device
        speedCheckVc = vc
        speedCheckSub = vc.addListener {
            reloadSpeedCheck(vc)
        }
        vc.start()
        reloadSpeedCheck(vc)
    }

    /** Lets the speed check's view controller go, as the editor closes. */
    fun closeSpeedCheck() {
        val vc = speedCheckVc ?: return
        val device = speedCheckDevice
        speedCheckSub?.close()
        speedCheckSub = null
        speedCheckVc = null
        speedCheckDevice = null
        speedCheck = null
        vc.stop()
        device?.closeViewController(vc)
    }

    // the speed check's state again: its listener is a signal only
    private fun reloadSpeedCheck(vc: ProviderSpeedCheckViewController) {
        sdkWork.trySend {
            // the rows in the sdk's order, as they are
            val results = vc.results
            val rows = mutableListOf<ProviderSpeedRow>()
            for (i in 0 until (results?.len() ?: 0L)) {
                val result = results?.get(i) ?: continue
                rows.add(
                    ProviderSpeedRow(
                        clientId = result.clientId?.idStr ?: continue,
                        place = providerPlaceLabel(
                            city = result.city.orEmpty(),
                            region = result.region.orEmpty(),
                            country = result.country.orEmpty(),
                        ),
                        state = providerSpeedRowState(result.state),
                        latencyMillis = if (result.hasLatency) result.latencyMillis.roundToInt() else null,
                        // bits per second over a million: Mbps
                        speedMbps = if (result.hasSpeed) (result.speedBytesPerSecond * 8 / 1e6).roundToInt() else null,
                        slow = result.slow,
                        latencyProgress = result.latencyProgress.toFloat(),
                        speedProgress = result.speedProgress.toFloat(),
                    )
                )
            }
            val read = ProviderSpeedCheckState(
                connected = vc.connected,
                running = vc.running,
                tested = vc.tested,
                rows = rows,
                hasSlowProviders = vc.hasSlowProviders,
            )
            viewModelScope.launch(Dispatchers.Main) {
                if (speedCheckVc === vc) {
                    speedCheck = read
                }
            }
        }
    }

    /** Measures each connected provider: the speed check's Test connected providers. */
    fun testConnectedProviders() {
        val vc = speedCheckVc ?: return
        sdkWork.trySend { vc.testConnectedProviders() }
    }

    /**
     * Stops the running test: the speed check's Stop testing (owner,
     * 2026-12-07: "There needs to be a way to stop testing").
     */
    fun stopSpeedCheck() {
        val vc = speedCheckVc ?: return
        sdkWork.trySend { vc.stopTest() }
    }

    /** Disconnects the providers the speed check found slow. */
    fun removeSlowProviders() {
        val vc = speedCheckVc ?: return
        sdkWork.trySend { vc.removeSlowProviders() }
    }

    /**
     * Disconnects one provider, a row's swipe-to-reveal remove: the sdk drops
     * its row at once and skips the rest of its test.
     */
    fun removeSpeedCheckProvider(clientId: String) {
        val vc = speedCheckVc ?: return
        sdkWork.trySend { vc.removeProvider(clientId) }
    }

    override fun onCleared() {
        closeSpeedCheck()
        removeDeviceChangeListener()
        advancedSub?.close()
        advancedSub = null
        exitFilterSub?.close()
        exitFilterSub = null
        sdkWork.close()
        super.onCleared()
    }
}
