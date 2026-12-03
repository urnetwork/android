package com.bringyour.network.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.ui.leaderboard.SdkProtocolTopClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Account's Leaderboard row's projected rank in the five-tab shell (A1):
 * binds [AccountLeaderboardRankModel] to the device's api (sdk SnTopMe, as
 * the Protocol tab reads it) and to the row, which says when it shows.
 *
 * Nothing happens until the row first shows, which it does only while the
 * sidecar gate is open: with the gate closed the app makes no read it did not
 * make before. From then on it follows the device, so a replaced device
 * drops the former account's rank. Answers arrive on sdk threads and are
 * posted to the main thread.
 */
@HiltViewModel
class AccountLeaderboardRankViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {

    private val model = AccountLeaderboardRankModel(
        post = { block -> viewModelScope.launch { block() } },
    )
    private var removeDeviceChangeListener: (() -> Unit)? = null

    val rank: StateFlow<LeaderboardRowRank> = model.rank

    /** The row shows or leaves: each appearance reads the rank again. */
    fun setShown(shown: Boolean) {
        if (shown && removeDeviceChangeListener == null) {
            // delivers the current device at once
            removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
                viewModelScope.launch {
                    model.setClient(device?.api?.let { SdkProtocolTopClient(it) })
                }
            }
        }
        model.setShown(shown)
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        model.close()
        super.onCleared()
    }
}
