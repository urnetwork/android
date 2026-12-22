package com.bringyour.network.ui.balance_codes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.sdk.RedeemedBalanceCode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BalanceCodesViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
): ViewModel() {

    private val _isFetchingBalanceCodes = MutableStateFlow<Boolean>(false)
    val isFetchingBalanceCodes: StateFlow<Boolean> = _isFetchingBalanceCodes.asStateFlow()

    private val _balanceCodes = MutableStateFlow<List<RedeemedBalanceCode>>(emptyList())
    val balanceCodes: StateFlow<List<RedeemedBalanceCode>> = _balanceCodes.asStateFlow()

    private val _errorEvents = Channel<String>(Channel.BUFFERED)
    val errorEvents = _errorEvents.receiveAsFlow()

    private val _displayBottomSheet = MutableStateFlow<Boolean>(false)
    val displayBottonSheet: StateFlow<Boolean> = _displayBottomSheet.asStateFlow()

    val setDisplayBottomSheet: (Boolean) -> Unit = {
        _displayBottomSheet.value = it
    }

    val fetchNetworkBalanceCodes: () -> Unit = {

        if (!_isFetchingBalanceCodes.value) {

            _isFetchingBalanceCodes.value = true

            deviceManager.device?.api?.getNetworkRedeemedBalanceCodes { result, err ->

                // the answer is read here, on its own thread: each field and
                // item is a call over JNI (factury crash/android A12)
                val refusal = if (err == null) result.error else null
                val refused = refusal != null
                val refusalMessage = refusal?.message
                val balanceCodes = if (err != null || refused) null else result.balanceCodes?.let { codes ->
                    (0 until codes.len()).map { i -> codes.get(i) }
                }

                viewModelScope.launch {
                    if (err != null) {
                        _errorEvents.send("Error fetching network balance codes")
                        _isFetchingBalanceCodes.value = false
                        return@launch
                    }

                    if (refused) {
                        _errorEvents.send("Error fetching network balance codes: $refusalMessage")
                        _isFetchingBalanceCodes.value = false
                        return@launch
                    }

                    balanceCodes?.let { _balanceCodes.value = it }
                    _isFetchingBalanceCodes.value = false

                }

            } ?: run {
                viewModelScope.launch {
                    _errorEvents.send("API not found")
                    _isFetchingBalanceCodes.value = false
                }
            }

        }

    }

    init {
        fetchNetworkBalanceCodes()
    }

}