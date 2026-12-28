package com.bringyour.network.ui.account

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.NetworkUserViewController
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.openLiveReadings
import com.bringyour.network.ui.components.LoginMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject


@HiltViewModel
class AccountViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    private val networkSpaceManagerProvider: NetworkSpaceManagerProvider
): ViewModel(), DefaultLifecycleObserver {

    private var networkUserVc: NetworkUserViewController? = null
    private val subs = mutableListOf<com.bringyour.sdk.Sub>()
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, NetworkUserViewController>(
            open = { openNetworkUserViewController(it) },
            close = { device, vc -> closeNetworkUserViewController(device, vc) },
        )

    var loginMode by mutableStateOf<LoginMode>(LoginMode.Guest)
        private set

    val setLoginMode: (LoginMode) -> Unit = { mode ->
        Log.i("AccountViewModel", "setting login mode to $mode")
        loginMode = mode
    }

    private var jwtParsed = false
    private var isGuestNetwork = false

    /**
     * A legacy guest network (GuestAccount) shows the guest mode: no plan for
     * sale, and "create an account" adds a sign-in method to this network.
     */
    /** The account as the sdk holds it, for a decision of the sdk's. Read off the main thread. */
    suspend fun sdkNetworkUser(): com.bringyour.sdk.NetworkUser? {
        val vc = networkUserVc ?: return null
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vc.networkUser }
    }

    val setGuestNetwork: (Boolean) -> Unit = { isGuest ->
        isGuestNetwork = isGuest
        setLoginMode(GuestAccount.loginMode(jwtParsed, isGuestNetwork))
    }

    private val _networkUser = MutableStateFlow<NetworkUserUi?>(null)
    val networkUser: StateFlow<NetworkUserUi?> = _networkUser.asStateFlow()

    // the open controller's readings, off the main thread
    private var readings: ConflatedSnapshot<NetworkUserUi?>? = null

    var clientId by mutableStateOf("")
        private set

    val upgradePlan = {}

    val getCurrentPlan = {}

    val refreshNetworkUser: () -> Unit = {
        networkUserVc?.fetchNetworkUser()
    }

    init {

        val networkSpace = networkSpaceManagerProvider.getNetworkSpace()
        val localState = networkSpace?.asyncLocalState

        localState?.parseByJwt { jwt, success ->
            viewModelScope.launch {
                // a parsed jwt is an account; it is a legacy guest only while
                // the network has no login method (setGuestNetwork). Every
                // account now has a network name (auto-generated for seedphrase
                // accounts until claimed). networkName is a gomobile-bound Go
                // string, so it is never null and can't be tested for one.
                jwtParsed = success
                setLoginMode(GuestAccount.loginMode(jwtParsed, isGuestNetwork))
            }
        }

        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                _networkUser.value = null
                clientId = device?.clientId?.toString() ?: ""
                controllerOwner.setDevice(device)
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    private fun openNetworkUserViewController(device: DeviceLocal): NetworkUserViewController {
        val vc = device.openNetworkUserViewController()
        networkUserVc = vc
        readings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { vc.networkUser?.let { networkUserUi(it) } },
            // null until the controller's fetch: the account shown stays, and
            // another device's is dropped as the device changes
            publish = { if (it != null) _networkUser.value = it },
            subscribe = { request -> subs.add(vc.addNetworkUserListener { request() }) },
            start = { vc.start() },
        )
        return vc
    }

    private fun closeNetworkUserViewController(
        device: DeviceLocal,
        vc: NetworkUserViewController,
    ) {
        readings?.close()
        readings = null
        subs.forEach { it.close() }
        subs.clear()
        vc.stop()
        device.closeViewController(vc)
        if (networkUserVc === vc) {
            networkUserVc = null
        }
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }

}
