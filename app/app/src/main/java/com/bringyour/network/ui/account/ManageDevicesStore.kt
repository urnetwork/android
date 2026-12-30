package com.bringyour.network.ui.account

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.openLiveReadings
import com.bringyour.network.ui.connect.ProFeaturesPromptUi
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.ManageDevicesListener
import com.bringyour.sdk.ManageDevicesSignInRetry
import com.bringyour.sdk.ManageDevicesSnapshot
import com.bringyour.sdk.ManageDevicesViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

private const val TAG = "ManageDevicesStore"

/** One device or hosted proxy of the list. */
data class ManagedDeviceUi(
    val clientId: String,
    // a hosted proxy, else a device
    val proxy: Boolean,
    // the device's name, else its description; may be empty
    val name: String,
    // system and model; may be empty
    val spec: String,
    // the device the app runs on: no Remove
    val thisDevice: Boolean,
    // connected now, so it takes a slot
    val connected: Boolean,
    // of its last sign-in; 0 when unknown
    val lastSeenMillis: Long,
)

/**
 * The warning of a hosted proxy that tried to send email over SMTP port 25
 * (the sdk's ManageDevicesSnapshot.smtpWarning, hosted_smtp_warning.go): the
 * traffic was blocked and the network warned, not suspended; another try from
 * a day after the warning until 30 days after it suspends the network. The sdk
 * decides when it shows. Times in unix milliseconds.
 */
data class HostedSmtpWarningUi(
    val warnMillis: Long,
    val repeatBanStartMillis: Long,
    val repeatBanEndMillis: Long,
)

/**
 * A sign-in the network's client limit refused, with what runs it again: the
 * sign-in's api and network token, and whether the sign-in created the
 * network (MainApplication.offerSignInClientLimit).
 */
data class SignInClientLimit(
    val api: Api,
    val networkJwt: String,
    val newNetwork: Boolean,
    // UR Pro lifts the limit: the refusal's prompt was upgrade
    val offersUpgrade: Boolean,
    // numbers the offers, so a retry answers only its own
    val sequence: Long,
)

/** One read of the controller. */
data class ManageDevicesUi(
    // this device first, then the connected ones, then the latest seen
    val devices: List<ManagedDeviceUi> = emptyList(),
    // the network has too many clients to list them all: these devices are its
    // newest ones, without its providers
    val newestDevicesOnly: Boolean = false,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    // the client a removal is in flight for
    val removingClientId: String? = null,
    // a Sdk.ManageDevicesError constant; empty after a success
    val errorId: String = "",
    // the removals that freed a slot and added this device again
    val addRetryCount: Long = 0,
    // a removal just added this device again: "Connecting this device…", for
    // the time the sdk keeps it (ManageDevicesSnapshot.connectingThisDevice)
    val connectingThisDevice: Boolean = false,
    // the network's Pro features in use, from the same proxies: a
    // Sdk.ProFeaturesPrompt constant, empty for none, and the date it names
    val proFeaturesPrompt: ProFeaturesPromptUi = ProFeaturesPromptUi(),
    // a hosted proxy of the network tried to send email over SMTP port 25:
    // the warning the list shows, from the same proxies; null for none
    val smtpWarning: HostedSmtpWarningUi? = null,
    // the controller holds a window of the rows: more of them after and before it
    val hasMore: Boolean = false,
    val hasBefore: Boolean = false,
    val loadingMore: Boolean = false,
    // a list long enough to be searched, and what it is searched for
    val showsSearch: Boolean = false,
    val search: String = "",
    // a Sdk.ManageDevicesFilter constant
    val filterId: String = Sdk.ManageDevicesFilterAll,
    val totalCount: Int = 0,
    val connectedCount: Int = 0,
    val matchCount: Int = 0,
    // the counts are "over n"
    val countsMore: Boolean = false,
    // a Sdk.ManageDevicesEmpty constant: why there is no row; empty where there is one
    val emptyId: String = "",
) {
    val signInRequired: Boolean get() = errorId == Sdk.ManageDevicesErrorSignInRequired
    val loadFailed: Boolean get() = errorId == Sdk.ManageDevicesErrorLoadFailed
    val loadMoreFailed: Boolean get() = errorId == Sdk.ManageDevicesErrorLoadMoreFailed
    val removeFailed: Boolean get() = errorId == Sdk.ManageDevicesErrorRemoveFailed
    // another person's device, whose removal this one couldn't sign for the Team
    val removeUnsigned: Boolean get() = errorId == Sdk.ManageDevicesErrorRemoveUnsigned
}

/**
 * The device list ("Manage devices"): the network's devices and hosted
 * proxies, each removable, so a user at the client limit frees a slot for
 * this device. Opened from the client limit notice, from a sign-in the limit
 * refused, and from Settings.
 *
 * The sdk's ManageDevicesViewController decides everything: what the list
 * holds and its order, the network credential every request carries (never a
 * client token), adding this device again after a removal (it ends the
 * device's client limit hold, or calls the sign-in's retry), and the network's
 * Pro features in use that the list shows, from the proxies it reads. This
 * store only mirrors the controller's snapshots into compose state, forwards
 * the screen's intents, holds the confirmation a removal waits for, and says
 * when the network's proxies may have changed. Main thread; a snapshot, whose
 * devices are read one field at a time over JNI, is read off it
 * (openLiveReadings; factury crash/android A12).
 */
class ManageDevicesStore private constructor(
    private val open: () -> ManageDevicesViewController?,
    private val release: (ManageDevicesViewController) -> Unit,
    // the network's proxies may have changed: the list removed a hosted
    // proxy, or closed. Main thread.
    private val proxiesMayHaveChanged: () -> Unit,
) {
    var ui by mutableStateOf(ManageDevicesUi())
        private set
    // the removal waiting for the user's answer
    var confirmation by mutableStateOf<ManagedDeviceUi?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: ManageDevicesViewController? = null
    private var listenerSub: Sub? = null
    private var readings: ConflatedSnapshot<ManageDevicesUi>? = null
    // the hosted proxy the user removed here, until the list goes without it
    private var removedProxyId: String? = null
    private var closed = false

    /** Opens, subscribes to and starts the controller the first time; a later call reloads. */
    fun start() {
        if (closed) return
        controller?.let {
            it.refresh()
            return
        }
        val opened = runCatching { open() }
            .onFailure { Log.i(TAG, "open failed: ${it.message}") }
            .getOrNull() ?: return
        controller = opened
        // each reading is of the controller's newest snapshot, not of the one
        // a listener was handed, one at a time: a late one never replaces a
        // newer one. The screen shows its progress until the first
        readings = openLiveReadings(
            scope = scope,
            readContext = Dispatchers.Default,
            read = { manageDevicesUiFromSdk(opened.snapshot) },
            publish = { publish(it) },
            subscribe = { request ->
                listenerSub = opened.addManageDevicesListener(ManageDevicesListener { request() })
            },
            start = { opened.start() },
        )
    }

    fun refresh() {
        if (closed) return
        controller?.refresh()
    }

    /** Every edit of the search; the sdk waits until the typing rests. */
    fun search(text: String) {
        if (closed) return
        controller?.setSearch(text)
    }

    fun filter(filterId: String) {
        if (closed) return
        controller?.setFilter(filterId)
    }

    /** The last rows came into sight, or the person tries again. */
    fun loadMore() {
        if (closed) return
        controller?.loadMore()
    }

    /** The first rows came into sight. */
    fun loadBefore() {
        if (closed) return
        controller?.loadBefore()
    }

    /** A row's Remove: asks first. Never this device, and not while another removal runs. */
    fun requestRemove(device: ManagedDeviceUi) {
        if (closed || device.thisDevice || ui.removingClientId != null) return
        confirmation = device
    }

    /** The user confirmed the removal the dialog presented. */
    fun confirmRemove(device: ManagedDeviceUi) {
        confirmation = null
        val current = controller ?: return
        if (closed) return
        val clientId = try {
            Sdk.parseId(device.clientId)
        } catch (e: Exception) {
            Log.w(TAG, "not a client id", e)
            return
        }
        if (device.proxy) {
            removedProxyId = device.clientId
        }
        // nothing while another removal runs: the sdk refuses it
        current.removeDevice(clientId)
        readings?.request()
    }

    fun cancelRemove() {
        confirmation = null
    }

    /**
     * Drops the listener, then closes the controller. Final. Whatever the
     * list changed, the network's proxies are read again beside it.
     */
    fun close() {
        if (closed) return
        closed = true
        readings?.close()
        readings = null
        scope.cancel()
        listenerSub?.close()
        listenerSub = null
        controller?.let { runCatching { release(it) } }
        controller = null
        confirmation = null
        proxiesMayHaveChanged()
    }

    /** Shows a reading of the controller's snapshot. */
    private fun publish(next: ManageDevicesUi) {
        if (closed) return
        // a hosted proxy this list removed: the network's Pro features in use
        // may have gone with it. A failed removal leaves it listed.
        val removedProxy = removedProxyId?.let { removed ->
            next.loaded && next.removingClientId == null &&
                next.devices.none { it.clientId == removed }
        } == true
        if (next != ui) {
            ui = next
        }
        if (removedProxy) {
            removedProxyId = null
            proxiesMayHaveChanged()
        }
    }

    companion object {
        /**
         * Opened from the signed-in device, which owns the controller: after a
         * removal it ends this device's client limit hold.
         * [proxiesMayHaveChanged] runs after a hosted proxy's removal and when
         * the list closes, on the main thread.
         */
        fun forDevice(device: DeviceLocal, proxiesMayHaveChanged: () -> Unit): ManageDevicesStore = ManageDevicesStore(
            open = { device.openManageDevicesViewController() },
            release = { device.closeManageDevicesViewController(it) },
            proxiesMayHaveChanged = proxiesMayHaveChanged,
        )

        /**
         * Opened for a sign-in the client limit refused: there is no device
         * yet, so every request carries the sign-in's network token, and after
         * a removal [retry] runs the sign-in again, on the main thread. Nothing
         * else reads the network's proxies before the sign-in completes.
         */
        fun forSignIn(api: Api, networkJwt: String, retry: () -> Unit): ManageDevicesStore {
            val mainHandler = Handler(Looper.getMainLooper())
            return ManageDevicesStore(
                open = {
                    Sdk.newSignInManageDevicesViewController(
                        api,
                        networkJwt,
                        ManageDevicesSignInRetry { mainHandler.post { retry() } },
                    )
                },
                release = { it.close() },
                proxiesMayHaveChanged = {},
            )
        }
    }
}

/** Copies the gomobile snapshot into the screen's data. Off the main thread: 7 calls over JNI a device. */
private fun manageDevicesUiFromSdk(snapshot: ManageDevicesSnapshot?): ManageDevicesUi {
    snapshot ?: return ManageDevicesUi()
    val devices = mutableListOf<ManagedDeviceUi>()
    snapshot.devices?.let { list ->
        for (i in 0 until list.len()) {
            val device = list.get(i) ?: continue
            val clientId = device.clientId?.toString()
            if (clientId.isNullOrEmpty()) continue
            devices.add(
                ManagedDeviceUi(
                    clientId = clientId,
                    proxy = device.kind == Sdk.ManagedDeviceKindProxy,
                    name = device.name.orEmpty(),
                    spec = device.spec.orEmpty(),
                    thisDevice = device.thisDevice,
                    connected = device.connected,
                    lastSeenMillis = device.lastSeenTime,
                )
            )
        }
    }
    return ManageDevicesUi(
        devices = devices,
        newestDevicesOnly = snapshot.newestDevicesOnly,
        loaded = snapshot.loaded,
        loading = snapshot.loading,
        removingClientId = snapshot.removingClientId?.toString(),
        errorId = snapshot.errorId.orEmpty(),
        addRetryCount = snapshot.addRetryCount,
        connectingThisDevice = snapshot.connectingThisDevice,
        proFeaturesPrompt = ProFeaturesPromptUi(
            prompt = snapshot.proFeatures?.prompt.orEmpty(),
            endMillis = snapshot.proFeatures?.hostedProxies?.endTime ?: 0L,
        ),
        smtpWarning = snapshot.smtpWarning?.takeIf { it.show }?.let {
            HostedSmtpWarningUi(
                warnMillis = it.warnTime,
                repeatBanStartMillis = it.repeatBanStartTime,
                repeatBanEndMillis = it.repeatBanEndTime,
            )
        },
        hasMore = snapshot.hasMore,
        hasBefore = snapshot.hasBefore,
        loadingMore = snapshot.loadingMore,
        showsSearch = snapshot.showsSearch,
        search = snapshot.search.orEmpty(),
        filterId = snapshot.filterId.orEmpty(),
        totalCount = snapshot.totalCount.toInt(),
        connectedCount = snapshot.connectedCount.toInt(),
        matchCount = snapshot.matchCount.toInt(),
        countsMore = snapshot.countsMore,
        emptyId = snapshot.emptyId.orEmpty(),
    )
}
