package com.bringyour.network.ui.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.utils.listToSdkStringList
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.ExtenderSettings
import com.bringyour.sdk.ExtenderViewController
import com.bringyour.sdk.NetworkSpace
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The extender section of the account screen (EXTENDER.md K6, K7, E7): the
 * three edited settings of the space, the legacy private extender behind the
 * advanced expander, the share and import payloads, and the reset.
 *
 * Everything goes through the sdk's `ExtenderViewController`, which is one
 * implementation of the payload, the settings write and the private
 * extender's save for every app. The private extender is a network space
 * value, and its form shows without a device too, so with no controller open
 * it is read and saved on the space by the same sdk rule.
 */
@HiltViewModel
class ExtendersViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider,
    private val changes: ExtenderChanges,
) : ViewModel(), DefaultLifecycleObserver {

    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, ExtenderViewController>(
            open = { openExtenderViewController(it) },
            close = { device, vc -> closeExtenderViewController(device, vc) },
        )

    // what the form shows, read through this view model's controller and the
    // space -- the same reads whether the screen opens or shows again
    private val form = ExtenderFormModel(object : ExtenderFormSource {
        override fun readSettings(): ExtenderSettingsUi? =
            controllerOwner.controller?.let { settingsUi(it.settings) }

        override fun readPrivateExtender(): ExtenderPrivateUi {
            val privateExtender = controllerOwner.controller?.privateExtender
                ?: networkSpace()?.privateExtender
            return ExtenderPrivateUi(
                ip = privateExtender?.ip ?: "",
                secret = privateExtender?.secret ?: "",
            )
        }

        override fun resetExtenders(): ExtenderSettingsUi? =
            controllerOwner.controller?.let { settingsUi(it.resetExtenders()) }

        override fun saveSettings(dnsName: String, gossipUrl: String, hosts: List<String>): ExtenderSettingsUi? =
            controllerOwner.controller?.let { settingsUi(it.setSettings(dnsName, gossipUrl, listToSdkStringList(hosts))) }

        override fun savePrivateExtender(ip: String, secret: String): Boolean {
            val vc = controllerOwner.controller
            if (vc != null) {
                vc.setPrivateExtender(ip, secret)
            } else {
                val space = networkSpace() ?: return false
                space.setPrivateExtender(ip, secret)
            }
            return true
        }

        override fun importShare(text: String, useSettings: Boolean): ExtenderImportUi? =
            controllerOwner.controller?.importShare(text, useSettings)?.let {
                ExtenderImportUi(
                    ok = it.ok,
                    errorKey = it.error,
                    importedCount = it.importedCount.toInt(),
                )
            }
    }, changes)

    /** The effective settings, or null while there is no device to read them from. */
    var settings: ExtenderSettingsUi?
        get() = form.settings
        private set(value) = form.showSettings(value)

    val privateExtender: ExtenderPrivateUi
        get() = form.privateExtender

    /** The change of the extenders that runs now, this screen's or another's. */
    val changing: ExtenderChange?
        get() = changes.running

    /** Whether the form can be edited at all: signed out there is no device. */
    var editable by mutableStateOf(false)
        private set

    private var removeDeviceChangeListener: (() -> Unit)? = null

    init {
        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        // the device is (re)created asynchronously (login, network change) and
        // this view model can be created first, so wire per device every time
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                controllerOwner.setDevice(device)
                form.reloadPrivateExtender()
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
        form.reloadPrivateExtender()
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    /**
     * Reads every field again from the space (ExtenderFormModel). The
     * extenders screen calls this each time it shows: an import on the import
     * screen goes through that screen's own view model, which this one never
     * hears about.
     */
    fun reload() {
        form.reload()
    }

    private fun openExtenderViewController(device: DeviceLocal): ExtenderViewController {
        val vc = device.openExtenderViewController()
        settings = settingsUi(vc.settings)
        editable = true
        return vc
    }

    private fun closeExtenderViewController(device: DeviceLocal, vc: ExtenderViewController) {
        editable = false
        device.closeViewController(vc)
    }

    /**
     * Saves the three settings and shows what they resolved to. An empty field
     * means the derived default, so clearing a box is how a user goes back to
     * it; the sdk restarts the space's network client in place. As every
     * change here it runs off the main thread, one at a time and to its end
     * (ExtenderChanges): [onEnd] hears on the main thread whether it was made,
     * also when the screen has gone.
     */
    fun saveSettings(dnsName: String, gossipUrl: String, hosts: List<String>, onEnd: (Boolean) -> Unit) {
        form.saveSettings(dnsName.trim(), gossipUrl.trim(), hosts, onEnd)
    }

    /**
     * Saves the legacy private extender, which overrides discovery outright,
     * through the sdk's one rule (ExtenderViewController.setPrivateExtender,
     * NetworkSpace.setPrivateExtender with no controller): both fields
     * trimmed, a blank address clears it and hands discovery back, and a save
     * that changes nothing writes nothing. [onEnd] gets false with no space to
     * save on.
     */
    fun savePrivateExtender(ip: String, secret: String, onEnd: (Boolean) -> Unit) {
        form.savePrivateExtender(ip, secret, onEnd)
    }

    /**
     * Resets the extenders of the device's space (EXTENDER.md E7): the hosts
     * and the private extender a user added are removed, everything learned
     * about extenders is cleared, and the space relearns as on a first run.
     * The form shows the defaults the reset leaves, and [onEnd] gets false
     * when there was no device to reset through.
     */
    fun resetExtenders(onEnd: (Boolean) -> Unit) {
        form.reset(onEnd)
    }

    /** The share payload of this space (K7). */
    fun buildShare(includeSettings: Boolean): ExtenderShareUi {
        val vc = controllerOwner.controller ?: return ExtenderShareUi()
        val result = vc.buildShare(includeSettings) ?: return ExtenderShareUi()
        return ExtenderShareUi(
            text = result.text,
            count = result.count.toInt(),
            includesSettings = result.includesSettings,
        )
    }

    /** What a scanned, chosen or pasted payload turns out to be, applying nothing (K7). */
    fun decodeShare(text: String): ExtenderDecodeUi {
        val vc = controllerOwner.controller
            ?: return ExtenderDecodeUi(errorKey = IMPORT_ERROR_INVALID)
        val result = vc.decodeShare(text)
            ?: return ExtenderDecodeUi(errorKey = IMPORT_ERROR_INVALID)
        return ExtenderDecodeUi(
            ok = result.ok,
            errorKey = result.error,
            networkHost = result.networkHost,
            foreignHost = result.foreignHost,
            count = result.count.toInt(),
            hasSettings = result.hasSettings,
            settingsHost = result.settingsHost,
            controlDohUrls = sdkStringListToList(result.controlDohUrls),
        )
    }

    /**
     * Applies a payload (K7). An import with settings replaces the dns name
     * and the gossip url, which the form then shows, and the bootstrap DoH
     * servers, which the extenders screen loads again.
     */
    fun importShare(text: String, useSettings: Boolean, onEnd: (ExtenderImportUi?) -> Unit) {
        form.importShare(text, useSettings, onEnd)
    }

    private fun networkSpace(): NetworkSpace? =
        deviceManager.device?.networkSpace ?: networkSpaceManagerProvider.getNetworkSpace()

    private fun settingsUi(settings: ExtenderSettings?): ExtenderSettingsUi? {
        settings ?: return null
        return ExtenderSettingsUi(
            dnsName = settings.dnsName,
            dnsNameDefault = settings.dnsNameDefault,
            gossipUrl = settings.gossipUrl,
            gossipUrlDefault = settings.gossipUrlDefault,
            hosts = sdkStringListToList(settings.hosts),
            networkHost = settings.networkHost,
        )
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }

    companion object {
        // mirror of Sdk.ExtenderImportErrorInvalid, as a literal so this stays
        // off the native class's initializer
        const val IMPORT_ERROR_INVALID = "import_extenders_invalid"
    }
}
