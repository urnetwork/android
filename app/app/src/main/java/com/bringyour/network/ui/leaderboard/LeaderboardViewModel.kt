package com.bringyour.network.ui.leaderboard

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.TAG
import com.bringyour.network.openLiveReadings
import com.bringyour.sdk.DataLeaderboardViewController
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SetNetworkRankingPublicArgs
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject

/** A ranked network as the list draws it, plain values: the sdk row's fields are each a call over JNI. */
data class LeaderboardEarnerUi(
    // blank for a network that opted out of the public leaderboard
    val networkId: String,
    val networkName: String,
    val netMiBCount: Float,
    val isPublic: Boolean,
    val containsProfanity: Boolean,
)

/** One reading of the list's controller, made off the main thread (factury crash/android A12). */
private class LeaderboardListReading(
    val load: String,
    val isRefreshing: Boolean,
    val earners: List<LeaderboardEarnerUi>,
)

/** The network's own ranking, read on the answer's thread. */
private class NetworkRankingReading(
    val isPublic: Boolean,
    val rank: Int,
    val netMiBCount: Float,
)

/**
 * The leaderboard's Data tab: the networks that provided the most data, and
 * the network's own ranking with its visibility switch.
 *
 * The list is the sdk's DataLeaderboardViewController's (owner 2026-12-08:
 * "Fix now, through the SDK"): the read and its load state. A failed read
 * used to show as an empty list with no Try again; now it is the failure with
 * Try again while nothing was loaded, and a failed refresh keeps the rows.
 * The ranking read and the visibility switch stay here.
 */
@HiltViewModel
class LeaderboardViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider
): ViewModel() {

    /**
     * Ordered list of top leaderboard earners
     */
    private val _leaderboardEntries = MutableStateFlow<List<LeaderboardEarnerUi>>(emptyList())
    val leaderboardEntries: StateFlow<List<LeaderboardEarnerUi>> = _leaderboardEntries.asStateFlow()

    /** The list's load, the controller's: Sdk.DataLeaderboardLoad*. */
    var listLoad by mutableStateOf<String>(Sdk.DataLeaderboardLoadLoading)
        private set

    /** A read of the list is out: the pull's spinner. */
    var isRefreshingList by mutableStateOf(false)
        private set

    /**
     * The rank of the network in the leaderboard
     */
    var networkRank by mutableIntStateOf(0)
        private set

    /**
     * The string formatted net provided by the network
     */
    var netProvidedFormatted by mutableStateOf("")
        private set

    /**
     * Whether the network is publicly displayed on the leaderboard
     */
    var isNetworkRankingPublic by mutableStateOf(false)
        private set

    private var isSettingNetworkRankingPublic = false

    /**
     * The ranking read is out (pull to refresh)
     */
    var isLoading by mutableStateOf(false)
        private set

    /**
     * Network ID
     */
    var networkId by mutableStateOf<String?>(null)
        private set

    /**
     * Until the first ranking read answers
     */
    var isInitializing by mutableStateOf(true)
        private set

    /**
     * Display error snackbar
     */
    var displayErrorMsg by mutableStateOf(false)
        private set

    val setDisplayErrorMsg: (Boolean) -> Unit = {
        displayErrorMsg = it
    }

    // the list's controller must be closed on the device that opened it, so
    // the owner is tracked across device changes (as PointsLeaderboardViewModel)
    private var listVc: DataLeaderboardViewController? = null
    private var listVcDevice: DeviceLocal? = null
    private var listSub: Sub? = null
    private var listReadings: ConflatedSnapshot<LeaderboardListReading>? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null

    /** Pull to refresh: the list (the controller reads it) and the ranking. */
    fun fetchLeaderboardData() {
        listVc?.refresh()
        fetchRanking()
    }

    /** Try again after the list's read failed with nothing shown. */
    fun retryList() {
        listVc?.refresh()
    }

    private fun fetchRanking() {
        if (isLoading) {
            return
        }

        isLoading = true

        viewModelScope.launch {
            try {

                val rankingResult = getRanking()

                rankingResult.onSuccess { ranking ->
                    // null whenever the server does not populate it -- a
                    // network with no ranking yet, or an api that does not
                    // serve it. The header already renders "-" for rank 0, so
                    // leaving the defaults in place is the right no-data state.
                    if (ranking != null) {
                        isNetworkRankingPublic = ranking.isPublic
                        networkRank = ranking.rank
                        netProvidedFormatted = formatDataProvided(ranking.netMiBCount)
                    }
                }

                if (rankingResult.isFailure) {
                    Log.i(TAG, "the network ranking read failed")
                }

                isLoading = false
                isInitializing = false
            } catch (e: Exception) {
                Log.e(TAG, "Error in fetchLeaderboardData", e)
                setDisplayErrorMsg(true)
                isLoading = false
                isInitializing = false
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun getRanking(): Result<NetworkRankingReading?> {
        return try {
            suspendCancellableCoroutine { continuation ->
                deviceManager.device?.api?.getNetworkLeaderboardRanking { result, error ->
                    if (error != null) {
                        Log.i(TAG, "errorgetRanking: ${error.message}")
                        continuation.resumeWith(Result.failure(error))
                        return@getNetworkLeaderboardRanking
                    }

                    if (result == null) {
                        val nullError = IllegalStateException("Result is null")
                        Log.i(TAG, "error getRanking: result is null")
                        continuation.resumeWith(Result.failure(nullError))
                        return@getNetworkLeaderboardRanking
                    }

                    val ranking = result.networkRanking?.let {
                        NetworkRankingReading(it.leaderboardPublic, it.leaderboardRank.toInt(), it.netMiBCount)
                    }
                    continuation.resumeWith(Result.success(Result.success(ranking)))
                } ?: continuation.resumeWith(Result.failure(IllegalStateException("Device or API is null")))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }

    }

    suspend fun toggleNetworkRankingVisibility() {

        if (isSettingNetworkRankingPublic) {
            return
        }

        isSettingNetworkRankingPublic = true

        val isPublic = !isNetworkRankingPublic

        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                val args = SetNetworkRankingPublicArgs()
                args.isPublic = isPublic
                deviceManager.device?.api?.setNetworkLeaderboardPublic(args) { result, error ->
                    if (error != null) {
                        continuation.resumeWith(Result.failure(error))
                        return@setNetworkLeaderboardPublic
                    }

                    // this callback once never null-checked `result`. Throwing
                    // here aborts the process rather than failing the call,
                    // because the exception cannot cross JNI out of a gomobile
                    // callback.
                    if (result == null) {
                        continuation.resumeWith(
                            Result.failure(IllegalStateException("set leaderboard public: result is null"))
                        )
                        return@setNetworkLeaderboardPublic
                    }

                    val resultError = result.error
                    if (resultError != null) {
                        continuation.resumeWith(
                            Result.failure(IllegalStateException("set leaderboard public: result error: ${resultError.message}"))
                        )
                        return@setNetworkLeaderboardPublic
                    }

                    continuation.resumeWith(Result.success(Unit))
                } ?: continuation.resumeWith(Result.failure(IllegalStateException("Device or API is null")))
            }
        } catch (e: Exception) {
            setDisplayErrorMsg(true)
            isSettingNetworkRankingPublic = false
            return
        }

        isNetworkRankingPublic = isPublic

        // the list shows or hides the network's name: the controller reads it again
        listVc?.refresh()
        isSettingNetworkRankingPublic = false

    }

    val formatDataProvided: (Float) -> String = { mib ->
        val formatter = java.text.NumberFormat.getNumberInstance().apply {
            maximumFractionDigits = 2
        }

        val PiB = 1024f * 1024f * 1024f
        val TiB = 1024f * 1024f
        val GiB = 1024f

        when {
            mib >= PiB -> {
                val pib = mib / PiB
                val formatted = formatter.format(pib)
                "$formatted PiB"
            }
            mib >= TiB -> {
                val tib = mib / TiB
                val formatted = formatter.format(tib)
                "$formatted TiB"
            }
            mib >= GiB -> {
                val gib = mib / GiB
                val formatted = formatter.format(gib)
                "$formatted GiB"
            }
            else -> {
                val formatted = formatter.format(mib)
                "$formatted MiB"
            }
        }
    }

    init {
        // the listener hears the current device at once
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch { attachList(device) }
        }
        fetchRanking()

        val networkSpace = networkSpaceManagerProvider.getNetworkSpace()
        val localState = networkSpace?.asyncLocalState

        localState?.parseByJwt { jwt, success ->
            val id = if (success) jwt?.networkId?.toString() ?: "" else ""
            viewModelScope.launch {
                networkId = id
            }
        }
    }

    /** Opens the list's controller on the signed-in device; another device closes the old one's. */
    private fun attachList(device: DeviceLocal?) {
        if (device === listVcDevice && listVc != null) {
            return
        }
        detachList()
        if (device == null) {
            showList(LeaderboardListReading(Sdk.DataLeaderboardLoadLoading, isRefreshing = false, earners = emptyList()))
            return
        }
        val vc = device.openDataLeaderboardViewController()
        listVc = vc
        listVcDevice = device
        listReadings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readList(vc) },
            publish = { showList(it) },
            subscribe = { request -> listSub = vc.addDataLeaderboardListener { request() } },
            // reads the list unless it is loaded
            start = { vc.start() },
        )
    }

    private fun detachList() {
        listReadings?.close()
        listReadings = null
        listSub?.close()
        listSub = null
        val vc = listVc
        val device = listVcDevice
        listVc = null
        listVcDevice = null
        if (vc != null && device != null) {
            device.closeDataLeaderboardViewController(vc)
        }
    }

    /** Reads the controller's list, off the main thread. */
    private fun readList(vc: DataLeaderboardViewController): LeaderboardListReading {
        val load = vc.load ?: Sdk.DataLeaderboardLoadLoading
        val isRefreshing = vc.isRefreshing
        val earners = mutableListOf<LeaderboardEarnerUi>()
        val list = vc.earners
        if (list != null) {
            for (i in 0 until list.len()) {
                val earner = list.get(i) ?: continue
                earners.add(
                    LeaderboardEarnerUi(
                        networkId = earner.networkId ?: "",
                        networkName = earner.networkName ?: "",
                        netMiBCount = earner.netMiBCount,
                        isPublic = earner.isPublic,
                        containsProfanity = earner.containsProfanity,
                    )
                )
            }
        }
        return LeaderboardListReading(load, isRefreshing, earners)
    }

    /** Mirrors a reading of the list into Compose. */
    private fun showList(reading: LeaderboardListReading) {
        listLoad = reading.load
        isRefreshingList = reading.isRefreshing
        _leaderboardEntries.value = reading.earners
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        detachList()
        super.onCleared()
    }

}
