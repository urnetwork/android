package com.bringyour.network.ui.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.LocalState
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import javax.inject.Inject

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

/** A connected provider's speed check result. */
data class ProviderSpeedResult(
    val providerName: String,
    val latencyMillis: Int,
    val speedMbps: Int,
)

/** A carrier the carrier picker offers. */
data class CarrierChoice(
    val carrierId: String,
    val carrierName: String,
)

/**
 * The advanced provider settings: the connect drawer's Advanced row and its
 * editor. They live in the account's local state (LocalState, sdk
 * advanced_provider_settings.go), and every rule is the sdk's: the setters
 * clamp the counts and move the other one, the summary decides the chips, and
 * a sign-out clears them. The connection sees them through the performance
 * profile, which ConnectViewModel builds with the sdk and builds again on the
 * same change listener.
 *
 * Every sdk call runs off the main thread, one at a time in the order made
 * (one consumer of [sdkWork]), so a quick run of stepper taps lands in order;
 * a stepper step reads the stored count when it runs, so each tap counts. The
 * state is read again, and published on the main thread, whenever the sdk's
 * listener fires (any change in this process, a sign-out), and when the
 * signed-in device changes.
 *
 * The speed check, the carrier list and the exit filter status (the editor's
 * notes on why an exit type cannot be met) are the sdk's next milestone: their
 * state is here, with nothing behind it until those calls land
 * (Device.GetExitFilterStatus and its listener; the speed check and carrier
 * list calls).
 */
@HiltViewModel
class AdvancedSettingsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {

    /** The settings, null until first read. Main thread. */
    var state by mutableStateOf<AdvancedSettingsState?>(null)
        private set

    /**
     * Why the chosen exit type cannot be met, as the sdk will report it
     * (Device.GetExitFilterStatus): "" (it can), "upgrade_required",
     * "no_residential_supply" or "carrier_unsupported". Main thread.
     */
    var exitFilterStatus by mutableStateOf("")
        private set

    /** Whether the speed check can run: once the sdk offers it. */
    var canTestProviders by mutableStateOf(false)
        private set

    var testingProviders by mutableStateOf(false)
        private set

    /** The last speed check's results, one per connected provider. */
    var speedResults by mutableStateOf<List<ProviderSpeedResult>>(listOf())
        private set

    /** The carriers the picker offers besides Any: from the sdk's carrier list. */
    var carriers by mutableStateOf<List<CarrierChoice>>(listOf())
        private set

    // the sdk work, in order, off the main thread
    private val sdkWork = Channel<(LocalState) -> Unit>(Channel.UNLIMITED)

    // main thread
    private var subscribedLocalState: LocalState? = null
    private var advancedSub: Sub? = null

    private val removeDeviceChangeListener: () -> Unit

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (work in sdkWork) {
                val localState = deviceManager.asyncLocalState?.localState ?: continue
                runCatching { work(localState) }
            }
        }
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener {
            viewModelScope.launch(Dispatchers.Main) { subscribe() }
        }
        subscribe()
    }

    // follows the current local state's changes, and reads it
    private fun subscribe() {
        val localState = deviceManager.asyncLocalState?.localState
        if (localState !== subscribedLocalState) {
            advancedSub?.close()
            advancedSub = localState?.addAdvancedProviderSettingsChangeListener {
                reload()
            }
            subscribedLocalState = localState
        }
        reload()
    }

    private fun reload() {
        sdkWork.trySend { localState ->
            val read = read(localState)
            viewModelScope.launch(Dispatchers.Main) {
                state = read
            }
        }
    }

    private fun read(localState: LocalState): AdvancedSettingsState {
        val summary = localState.advancedSummary
        val chips = mutableListOf<AdvancedSummaryChip>()
        for (i in 0 until (summary?.len() ?: 0L)) {
            val item = summary.get(i) ?: continue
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

    // a change, in order; the listener then reloads
    private fun change(work: (LocalState) -> Unit) {
        sdkWork.trySend(work)
    }

    /** One more (or one fewer, with [step] -1) of the fewest providers. */
    fun stepMinProviders(step: Int) = change { localState ->
        localState.setMinProviders(localState.minProviders + step)
    }

    /** One more (or one fewer, with [step] -1) of the most providers. */
    fun stepMaxProviders(step: Int) = change { localState ->
        localState.setMaxProviders(localState.maxProviders + step)
    }

    fun setResidentialOnly(residentialOnly: Boolean) = change { localState ->
        localState.setResidentialOnly(residentialOnly)
    }

    fun setUniqueIp(uniqueIp: Boolean) = change { localState ->
        localState.setUniqueIp(uniqueIp)
    }

    /** One carrier, or any with an empty [carrierId]. */
    fun setCarrier(carrierId: String, carrierName: String) = change { localState ->
        localState.setCarrier(carrierId, carrierName)
    }

    /** Whether [location] can be Fixed IP's backup (an exit, a place, not best available). */
    fun canBeFixedIpBackup(location: ConnectLocation): Boolean = Sdk.canBeFixedIpBackup(location)

    /** Fixed IP's backup, or none with null. */
    fun setFixedIpBackup(location: ConnectLocation?) = change { localState ->
        localState.setFixedIpBackup(location)
    }

    fun resetToDefaults() = change { localState ->
        localState.resetAdvancedToDefaults()
    }

    /**
     * Measures each connected provider with the sdk's speed check, which lands
     * in the sdk's next milestone: until then [canTestProviders] is false and
     * the editor's button is off.
     */
    fun testConnectedProviders() {}

    /** Drops the slow providers the last speed check found: with the speed check. */
    fun removeSlowProviders() {}

    override fun onCleared() {
        removeDeviceChangeListener()
        advancedSub?.close()
        advancedSub = null
        sdkWork.close()
        super.onCleared()
    }
}
