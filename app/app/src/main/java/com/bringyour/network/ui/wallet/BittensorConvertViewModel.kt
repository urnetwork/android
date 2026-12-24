package com.bringyour.network.ui.wallet

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.sdk.BittensorConvertViewController
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The sdk's controller for one device. */
private class SdkBittensorConvert(
    val controller: BittensorConvertViewController,
    onChange: (BittensorConvertUi) -> Unit,
) : SnapshotController<BittensorConvertUi> {

    private val sub: Sub? = controller.addListener { snapshot ->
        snapshot?.let { onChange(bittensorConvertUi(it)) }
    }

    override fun read(): BittensorConvertUi = bittensorConvertUi(controller.getSnapshot())

    override fun close() {
        sub?.close()
        controller.close()
    }
}

/**
 * The convert screen's sdk controller, open as long as the screen is. A
 * conversion that was sent goes on without it: the next screen's controller
 * picks it up, also after the app was closed.
 */
@HiltViewModel
class BittensorConvertViewModel @Inject constructor(
    @ApplicationContext context: Context,
    deviceManager: DeviceManager,
) : ViewModel() {

    private val converts = DeviceSnapshots<DeviceLocal, SdkBittensorConvert, BittensorConvertUi>(
        empty = BittensorConvertUi(),
        versionOf = { it.version },
        open = { device, onChange ->
            SdkBittensorConvert(
                Sdk.newBittensorConvertViewController(device, AndroidBittensorLocalKeyStore.shared(context)),
                onChange,
            )
        },
        // not the view model's scope: a read may outlive it, and is dropped then
        inBackground = { read -> Dispatchers.Default.asExecutor().execute(read) },
    )

    internal val convert: StateFlow<BittensorConvertUi> = converts.state

    private val sdkConvert: BittensorConvertViewController?
        get() = converts.controller?.controller

    /** The amount field. Compose state, written on the main thread, so a key typed is never lost to a later frame. */
    var amountField by mutableStateOf(BittensorConvertField())
        private set

    private val removeDeviceChangeListener: () -> Unit =
        deviceManager.addDeviceChangeListener { device -> converts.setDevice(device) }

    init {
        viewModelScope.launch {
            convert.collect { amountField = amountField.after(it) }
        }
    }

    /** The field's text, as typed. Main thread. */
    fun setAmount(text: String) {
        amountField = amountField.typed(text)
        sdkConvert?.setAmount(text)
    }

    fun useMax() {
        sdkConvert?.useMax()
    }

    /** The one confirm: it sends the amount in the field. A second call does nothing. */
    fun confirm() {
        // a key typed as the button was pressed: the numbers were for another amount
        if (amountField.matches(convert.value)) {
            sdkConvert?.confirm()
        }
    }

    /** Back to an empty form after a conversion ended. */
    fun startOver() {
        sdkConvert?.startOver()
    }

    /** Try again, and the screen's return to the front. */
    fun checkNow() {
        sdkConvert?.checkNow()
    }

    override fun onCleared() {
        removeDeviceChangeListener()
        converts.setDevice(null)
    }
}
