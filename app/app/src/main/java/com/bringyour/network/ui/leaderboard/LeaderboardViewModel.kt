package com.bringyour.network.ui.leaderboard

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.TAG
import com.bringyour.sdk.DataLeaderboardViewController
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.GetNetworkRankingResult
import com.bringyour.sdk.LeaderboardEarner
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SetNetworkRankingPublicArgs
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject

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
    private val _leaderboardEntries = MutableStateFlow<List<LeaderboardEarner>>(emptyList())
    val leaderboardEntries: StateFlow<List<LeaderboardEarner>> = _leaderboardEntries.asStateFlow()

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

                rankingResult.onSuccess { result ->
                    // `NetworkRanking` is a pointer in the sdk, so it is null
                    // whenever the server does not populate it -- a network
                    // with no ranking yet, or an api that does not serve it.
                    // The header already renders "-" for rank 0, so leaving the
                    // defaults in place is the right no-data state.
                    result.networkRanking?.let { networkRanking ->
                        isNetworkRankingPublic = networkRanking.leaderboardPublic
                        networkRank = networkRanking.leaderboardRank.toInt()
                        netProvidedFormatted = formatDataProvided(networkRanking.netMiBCount)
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
    private suspend fun getRanking(): Result<GetNetworkRankingResult> {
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

                    continuation.resumeWith(Result.success(Result.success(result)))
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
            viewModelScope.launch {
                networkId = if (success) jwt?.networkId?.toString() ?: "" else ""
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
            readList(null)
            return
        }
        val vc = device.openDataLeaderboardViewController()
        listVc = vc
        listVcDevice = device
        listSub = vc.addDataLeaderboardListener {
            // the sdk calls from its own thread; the state is read on main
            viewModelScope.launch {
                if (listVc === vc) {
                    readList(vc)
                }
            }
        }
        readList(vc)
        // reads the list unless it is loaded
        vc.start()
    }

    private fun detachList() {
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

    /** Mirrors the controller's list into Compose; null is signed out. */
    private fun readList(vc: DataLeaderboardViewController?) {
        listLoad = vc?.load ?: Sdk.DataLeaderboardLoadLoading
        isRefreshingList = vc?.isRefreshing ?: false
        val earners = mutableListOf<LeaderboardEarner>()
        val list = vc?.earners
        if (list != null) {
            for (i in 0 until list.len()) {
                list.get(i)?.let { earners.add(it) }
            }
        }
        _leaderboardEntries.value = earners
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        detachList()
        super.onCleared()
    }

}
