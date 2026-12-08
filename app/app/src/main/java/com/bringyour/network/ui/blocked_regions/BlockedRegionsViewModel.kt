package com.bringyour.network.ui.blocked_regions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.sdk.BlockedLocation
import com.bringyour.sdk.BlockedLocationsSnapshot
import com.bringyour.sdk.BlockedLocationsViewController
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.Id
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * A blocked-locations request that failed, shown once as a snackbar on the
 * blocked locations screen: the sdk's error (BlockedLocationsSnapshot.error).
 */
sealed class BlockedRegionsNotice {
    object LoadFailed : BlockedRegionsNotice()
    data class BlockFailed(val locationName: String) : BlockedRegionsNotice()
    data class UnblockFailed(val locationName: String) : BlockedRegionsNotice()
}

/**
 * The blocked locations screen, drawn from the sdk's
 * BlockedLocationsViewController: the network's blocked locations, the
 * countries a block can add (every provider country not blocked yet, matched
 * by the sheet's search, whatever the location list's search or post-quantum
 * filter), and the blocks and unblocks with their errors. The view model only
 * publishes the controller's snapshot.
 */
@HiltViewModel
class BlockedRegionsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
): ViewModel() {

    private var controller: BlockedLocationsViewController? = null
    private var controllerSub: Sub? = null

    private val _blockedRegions = MutableStateFlow<List<BlockedLocation>>(emptyList())
    val blockedRegions: StateFlow<List<BlockedLocation>> = _blockedRegions.asStateFlow()

    private val _isFetchingLocations = MutableStateFlow(false)
    val isFetchingLocations: StateFlow<Boolean> = _isFetchingLocations.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    // the last failed request, until the screen has shown it
    private val _notice = MutableStateFlow<BlockedRegionsNotice?>(null)
    val notice: StateFlow<BlockedRegionsNotice?> = _notice.asStateFlow()

    // the countries a block can add, and what their list says over them
    // (LocationsFeedNotice*)
    private val _candidates = MutableStateFlow<List<ConnectLocation>>(emptyList())
    val candidates: StateFlow<List<ConnectLocation>> = _candidates.asStateFlow()

    private val _candidatesNotice = MutableStateFlow(Sdk.LocationsFeedNoticeLoading)
    val candidatesNotice: StateFlow<String> = _candidatesNotice.asStateFlow()

    val clearNotice: () -> Unit = {
        _notice.value = null
        controller?.clearError()
    }

    private val _displayBottomSheet = MutableStateFlow<Boolean>(false)
    val displayBottonSheet: StateFlow<Boolean> = _displayBottomSheet.asStateFlow()

    val setDisplayBottomSheet: (Boolean) -> Unit = {
        _displayBottomSheet.value = it
    }

    val fetchBlockedRegions: () -> Unit = {
        controller?.refresh()
    }

    val setCandidateQuery: (String) -> Unit = { query ->
        controller?.setCandidateQuery(query)
    }

    val blockLocation: (ConnectLocation) -> Unit = { location ->
        controller?.block(location)
    }

    val unblockLocation: (Id) -> Unit = { id ->
        blockedRegions.value
            .find { it.locationId.cmp(id).toInt() == 0 }
            ?.let { controller?.unblock(it) }
    }

    private fun publish(snapshot: BlockedLocationsSnapshot) {
        val blocked = snapshot.blockedLocations
        _blockedRegions.value = if (blocked == null) listOf() else (0 until blocked.len()).map { blocked.get(it) }
        _isFetchingLocations.value = snapshot.blockedState == Sdk.BlockedLocationsStateLoading
        _isProcessing.value = snapshot.processing
        val candidates = snapshot.candidates
        _candidates.value = if (candidates == null) listOf() else (0 until candidates.len()).map { candidates.get(it) }
        _candidatesNotice.value = snapshot.candidatesNotice
        _notice.value = when (snapshot.error) {
            Sdk.BlockedLocationsErrorLoadFailed -> BlockedRegionsNotice.LoadFailed
            Sdk.BlockedLocationsErrorBlockFailed -> BlockedRegionsNotice.BlockFailed(snapshot.errorLocationName)
            Sdk.BlockedLocationsErrorUnblockFailed -> BlockedRegionsNotice.UnblockFailed(snapshot.errorLocationName)
            else -> null
        }
    }

    init {
        val vc = deviceManager.device?.api?.openBlockedLocationsViewController()
        controller = vc
        if (vc == null) {
            // no api: nothing can load
            _notice.value = BlockedRegionsNotice.LoadFailed
            _candidatesNotice.value = Sdk.LocationsFeedNoticeFailed
        } else {
            controllerSub = vc.addBlockedLocationsListener {
                viewModelScope.launch {
                    if (controller === vc) {
                        vc.snapshot?.let { publish(it) }
                    }
                }
            }
            vc.start()
        }
    }

    override fun onCleared() {
        controllerSub?.close()
        controllerSub = null
        controller?.close()
        controller = null
        super.onCleared()
    }

}
