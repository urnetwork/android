package com.bringyour.network.ui.shared.viewmodels

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.openLiveReadings
import com.bringyour.network.ui.components.decodeIdenticonPng
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.PostQuantumIdentityRow
import com.bringyour.sdk.PostQuantumIdentityViewController
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * One identity row: a provider with an established, identity-verified e2e
 * session (the provider identities list and the panel deck), and also the
 * device's own identity on the panel's top row — same shape, same layout.
 * The hash and its grouped forms are the sdk's (PostQuantumIdentityRow).
 */
@Immutable
class ProviderIdentityRowUi(
    val clientId: String,
    // the canonical hash: what a copy puts on the clipboard, never a grouped form
    val publicKeyHash: String,
    // the hash as a row shows it: the first 4 groups, an ellipsis, the last 2
    val displayHash: String,
    // every group of the hash, for the share dialog
    val groupedHash: String,
    // the raw public identity key, which the identicons are asked for by
    val publicKey: ByteArray,
    // list-row size raster (panel size for the own-identity row)
    val identicon: ImageBitmap?,
    // panel-deck size raster
    val identiconSmall: ImageBitmap?,
    // badge-size raster, rendered next to the client id in provider
    // locations to mark a provider with a verified e2e session
    val identiconBadge: ImageBitmap? = null,
) {
    // the identicons derive from the public key, which the hash captures, and
    // are cached per (key hash, size) -- so value equality is the ids, the hash
    // and the identity of the rasters: a raster that lands after the row was
    // first shown changes the row, and an unchanged row stays equal
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ProviderIdentityRowUi) return false
        return clientId == other.clientId &&
            publicKeyHash == other.publicKeyHash &&
            identicon === other.identicon &&
            identiconSmall === other.identiconSmall &&
            identiconBadge === other.identiconBadge
    }

    override fun hashCode(): Int = 31 * clientId.hashCode() + publicKeyHash.hashCode()
}

/**
 * One device's identicons: the rasters the rows and the screens asked for, by
 * (key hash, dp size), rendered by the controller and decoded by the readings,
 * each once. Asked for on any thread, decoded in a reading, off the main one.
 */
private class IdenticonRasters {

    // an identicon asked for: its key and display dp size
    private class Ask(val key: ByteArray, val sizeDp: Int)

    private val asks = ConcurrentHashMap<String, Ask>()
    private val images = ConcurrentHashMap<String, ImageBitmap>()

    // a png that does not decode keeps the placeholder and is not decoded again
    private val undecodable = ConcurrentHashMap.newKeySet<String>()

    /** Asks for a raster; true the first time. */
    fun ask(cacheKey: String, key: ByteArray, sizeDp: Int): Boolean =
        asks.putIfAbsent(cacheKey, Ask(key, sizeDp)) == null

    /**
     * The rasters ready so far. The controller renders each one asked of it,
     * and tells its listener once a png is ready, which asks for a reading.
     */
    fun decodeReady(vc: PostQuantumIdentityViewController): Map<String, ImageBitmap> {
        for ((cacheKey, ask) in asks) {
            if (images.containsKey(cacheKey) || undecodable.contains(cacheKey)) {
                continue
            }
            // rendered at 2x (the raster convention shared with every platform)
            val png = vc.getIdenticonPng(ask.key, (ask.sizeDp * 2).toLong()) ?: continue
            val image = decodeIdenticonPng(png)
            if (image == null) {
                undecodable.add(cacheKey)
            } else {
                images.putIfAbsent(cacheKey, image)
            }
        }
        return HashMap(images)
    }
}

private fun identiconCacheKey(hash: String, sizeDp: Int): String = "$hash:$sizeDp"

/** One reading of the controller: the rows with the rasters ready for them, and every raster ready. */
private class IdentityReading(
    val ownIdentity: ProviderIdentityRowUi?,
    val providerIdentities: List<ProviderIdentityRowUi>,
    val identicons: Map<String, ImageBitmap>,
)

/**
 * Publishes the device's own public identity key (identicon + canonical
 * hash) and the live providers with an identity-verified e2e session. The
 * state comes from the SDK PostQuantumIdentityViewController, shared by
 * every platform; this view model maps it onto UI types and re-reads on
 * every `providerIdentitiesChanged`.
 *
 * The identicons render in the controller (GetIdenticonPng), on its own
 * goroutine, and decode here in a reading: never on the main thread, where the
 * render and decode held the input past its deadline (Play Android vitals;
 * factury crash/android A22). The rows are read there too (A12). A raster
 * shows the placeholder until it is ready.
 */
@HiltViewModel
class PostQuantumIdentityViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel(), DefaultLifecycleObserver {

    companion object {
        // identicon display dp sizes; rasters render at 2x (the canonical
        // convention shared with every platform)
        // the provider-locations trailing badge next to the 11.sp client id:
        // large enough to read as the peer's identicon, small enough to sit
        // inline with a single text line
        const val BADGE_IDENTICON_SIZE = 16
        const val DECK_IDENTICON_SIZE = 28
        const val ROW_IDENTICON_SIZE = 40
        // the panel's own-identity identicon: 2x a list row
        const val PANEL_IDENTICON_SIZE = 80
        // the share dialog identicon: 4x the panel, sized for screenshots
        const val SHARE_IDENTICON_SIZE = 320
    }

    private var removeDeviceChangeListener: (() -> Unit)? = null
    private var postQuantumIdentityVc: PostQuantumIdentityViewController? = null
    private val subs = mutableListOf<Sub>()
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, PostQuantumIdentityViewController>(
            open = { openPostQuantumIdentityViewController(it) },
            close = { device, vc -> closePostQuantumIdentityViewController(device, vc) },
        )

    // the open controller's readings, off the main thread
    private var readings: ConflatedSnapshot<IdentityReading>? = null

    // the device's rasters: another device starts its own
    private var identicons = IdenticonRasters()

    // the decoded rasters, by (key hash, dp size). Compose state, so a screen
    // that drew the placeholder redraws when its raster lands
    private val identiconImages = mutableStateMapOf<String, ImageBitmap>()

    // the device's own identity (key hash + identicon + client id), shaped
    // like a provider identities row so the panel renders it identically
    var ownIdentity by mutableStateOf<ProviderIdentityRowUi?>(null)
        private set

    // providers with an established, identity-verified e2e session
    var providerIdentities by mutableStateOf<List<ProviderIdentityRowUi>>(listOf())
        private set

    init {
        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        // the device is (re)created asynchronously (login, network change) —
        // wire per device, every time, never once at init
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                setupDevice(device)
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    private fun setupDevice(device: DeviceLocal?) {
        ownIdentity = null
        providerIdentities = listOf()
        identicons = IdenticonRasters()
        identiconImages.clear()
        controllerOwner.setDevice(device)
    }

    private fun openPostQuantumIdentityViewController(
        device: DeviceLocal
    ): PostQuantumIdentityViewController {
        val vc = device.openPostQuantumIdentityViewController()
        postQuantumIdentityVc = vc
        val identicons = identicons
        readings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readIdentities(vc, identicons) },
            publish = { publish(it) },
            // re-read on every providerIdentitiesChanged and identicon rendered
            subscribe = { request -> subs.add(vc.addPostQuantumIdentityListener { request() }) },
            // start attaches the device listener and seeds it with the current state
            start = { vc.start() },
        )
        return vc
    }

    private fun closePostQuantumIdentityViewController(
        device: DeviceLocal,
        vc: PostQuantumIdentityViewController,
    ) {
        readings?.close()
        readings = null
        subs.forEach { it.close() }
        subs.clear()
        vc.stop()
        device.closeViewController(vc)
        if (postQuantumIdentityVc === vc) {
            postQuantumIdentityVc = null
        }
    }

    /**
     * The canonical identicon raster for `key` at `sizeDp`, or null until it
     * is ready. Neither renders, reads nor decodes on the calling (main)
     * thread: the first ask requests a reading, which queues the render in the
     * controller and decodes the png once it is there. A composable that reads
     * this redraws when the raster lands.
     */
    fun identicon(key: ByteArray, hash: String, sizeDp: Int): ImageBitmap? {
        val cacheKey = identiconCacheKey(hash, sizeDp)
        identiconImages[cacheKey]?.let { return it }
        if (identicons.ask(cacheKey, key, sizeDp)) {
            readings?.request()
        }
        return null
    }

    /**
     * The canonical identicon png for `key` at `sizeDp` (rendered at 2x), the
     * bytes a share sends, or null until the controller rendered it. Ask
     * `identicon` first: that queues the render.
     */
    fun identiconPng(key: ByteArray, sizeDp: Int): ByteArray? {
        return postQuantumIdentityVc?.getIdenticonPng(key, (sizeDp * 2).toLong())
    }

    /**
     * Reads the sdk's rows (PostQuantumIdentityRow), the canonical hash with
     * the forms the screens show and this device's own row with its client id,
     * and the rasters ready. Off the main thread.
     */
    private fun readIdentities(vc: PostQuantumIdentityViewController, identicons: IdenticonRasters): IdentityReading {
        val own = vc.ownIdentity?.let { readRow(it, emptyClientId = "") }
        val rows = mutableListOf<IdentityRowReading>()
        val list = vc.providerIdentityRows
        if (list != null) {
            for (i in 0 until list.len()) {
                list.get(i)?.let { readRow(it) }?.let { rows.add(it) }
            }
        }
        // every raster a row draws is asked for before the ready ones are decoded
        own?.let { identicons.ask(identiconCacheKey(it.publicKeyHash, PANEL_IDENTICON_SIZE), it.publicKey, PANEL_IDENTICON_SIZE) }
        for (row in rows) {
            for (sizeDp in listOf(ROW_IDENTICON_SIZE, DECK_IDENTICON_SIZE, BADGE_IDENTICON_SIZE)) {
                identicons.ask(identiconCacheKey(row.publicKeyHash, sizeDp), row.publicKey, sizeDp)
            }
        }
        val images = identicons.decodeReady(vc)
        return IdentityReading(
            ownIdentity = own?.toUi(
                identicon = images[identiconCacheKey(own.publicKeyHash, PANEL_IDENTICON_SIZE)],
            ),
            providerIdentities = rows.map { row ->
                row.toUi(
                    identicon = images[identiconCacheKey(row.publicKeyHash, ROW_IDENTICON_SIZE)],
                    identiconSmall = images[identiconCacheKey(row.publicKeyHash, DECK_IDENTICON_SIZE)],
                    identiconBadge = images[identiconCacheKey(row.publicKeyHash, BADGE_IDENTICON_SIZE)],
                )
            },
            identicons = images,
        )
    }

    /** A row without a client id is not one, unless it has [emptyClientId] for it (this device's own). */
    private fun readRow(row: PostQuantumIdentityRow, emptyClientId: String? = null): IdentityRowReading? {
        return IdentityRowReading(
            clientId = row.clientId?.idStr ?: emptyClientId ?: return null,
            publicKey = row.publicKey ?: return null,
            publicKeyHash = row.publicKeyHash ?: return null,
            displayHash = row.displayHash ?: "",
            groupedHash = row.groupedHash ?: "",
        )
    }

    private class IdentityRowReading(
        val clientId: String,
        val publicKey: ByteArray,
        val publicKeyHash: String,
        val displayHash: String,
        val groupedHash: String,
    ) {
        fun toUi(identicon: ImageBitmap?, identiconSmall: ImageBitmap? = null, identiconBadge: ImageBitmap? = null) =
            ProviderIdentityRowUi(
                clientId = clientId,
                publicKeyHash = publicKeyHash,
                displayHash = displayHash,
                groupedHash = groupedHash,
                publicKey = publicKey,
                identicon = identicon,
                identiconSmall = identiconSmall,
                identiconBadge = identiconBadge,
            )
    }

    private fun publish(reading: IdentityReading) {
        identiconImages.putAll(reading.identicons)
        ownIdentity = reading.ownIdentity
        providerIdentities = reading.providerIdentities
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }
}
