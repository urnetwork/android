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
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.ui.components.decodeIdenticonPng
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.PostQuantumIdentityViewController
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
 * Publishes the device's own public identity key (identicon + canonical
 * hash) and the live providers with an identity-verified e2e session. The
 * state comes from the SDK PostQuantumIdentityViewController, shared by
 * every platform; this view model maps it onto UI types and re-reads on
 * every `providerIdentitiesChanged`.
 *
 * The identicons render in the controller (GetIdenticonPng), on its own
 * goroutine, and decode here on a background dispatcher: never on the main
 * thread, where the render and decode held the input past its deadline
 * (Play Android vitals; factury crash/android A22). A raster shows the
 * placeholder until it is ready.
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

    // an identicon a screen asked for: its key and display dp size
    private class IdenticonAsk(val key: ByteArray, val sizeDp: Int)

    // the identicons the screens asked for, by (key hash, dp size). The
    // controller renders each and tells the listener once ready (update)
    private val identiconAsks = mutableMapOf<String, IdenticonAsk>()

    // the decoded rasters, by (key hash, dp size). Compose state, so a screen
    // that drew the placeholder redraws when its raster lands
    private val identiconImages = mutableStateMapOf<String, ImageBitmap>()

    // (key hash, dp size) taken for a decode, so each raster decodes once
    private val identiconDecodes = mutableSetOf<String>()

    // a new device drops the decodes made for the one before it
    private var identiconGeneration = 0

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
        identiconAsks.clear()
        identiconImages.clear()
        identiconDecodes.clear()
        identiconGeneration += 1
        controllerOwner.setDevice(device)
    }

    private fun openPostQuantumIdentityViewController(
        device: DeviceLocal
    ): PostQuantumIdentityViewController {
        val vc = device.openPostQuantumIdentityViewController()
        postQuantumIdentityVc = vc
        subs.add(vc.addPostQuantumIdentityListener {
            // sdk thread -> main; re-read on every providerIdentitiesChanged
            viewModelScope.launch {
                update()
            }
        })
        // start attaches the device listener and seeds it with the current state
        vc.start()
        update()
        return vc
    }

    private fun closePostQuantumIdentityViewController(
        device: DeviceLocal,
        vc: PostQuantumIdentityViewController,
    ) {
        subs.forEach { it.close() }
        subs.clear()
        vc.stop()
        device.closeViewController(vc)
        if (postQuantumIdentityVc === vc) {
            postQuantumIdentityVc = null
        }
    }

    /**
     * The canonical identicon raster for `key` at `sizeDp`, rendered at 2x
     * (the raster convention shared with every platform), or null until it is
     * ready. Neither renders nor decodes on the calling (main) thread: the
     * first ask queues the render in the controller, which tells the listener
     * once it is ready, and the png then decodes on a background dispatcher.
     * A composable that reads this redraws when the raster lands.
     */
    fun identicon(key: ByteArray, hash: String, sizeDp: Int): ImageBitmap? {
        val cacheKey = "$hash:$sizeDp"
        identiconImages[cacheKey]?.let { return it }
        if (!identiconAsks.containsKey(cacheKey)) {
            identiconAsks[cacheKey] = IdenticonAsk(key, sizeDp)
            // queues the render; the png is here at once only when the
            // controller rendered it for an earlier ask
            postQuantumIdentityVc?.getIdenticonPng(key, (sizeDp * 2).toLong())?.let { png ->
                decodeIdenticons(mapOf(cacheKey to png))
            }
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

    // Decodes the asked rasters the controller has rendered and not yet
    // decoded here. Run at each update, which the controller's notify starts.
    private fun decodeRenderedIdenticons() {
        val vc = postQuantumIdentityVc ?: return
        val pngs = mutableMapOf<String, ByteArray>()
        for ((cacheKey, ask) in identiconAsks) {
            if (identiconDecodes.contains(cacheKey)) {
                continue
            }
            val png = vc.getIdenticonPng(ask.key, (ask.sizeDp * 2).toLong()) ?: continue
            pngs[cacheKey] = png
        }
        decodeIdenticons(pngs)
    }

    // Decodes `pngs` on a background dispatcher, then publishes the rasters
    // and re-reads, so the rows carry them. A raster that fails to decode
    // keeps the placeholder and is not decoded again.
    private fun decodeIdenticons(pngs: Map<String, ByteArray>) {
        val decodePngs = mutableMapOf<String, ByteArray>()
        for ((cacheKey, png) in pngs) {
            if (identiconDecodes.add(cacheKey)) {
                decodePngs[cacheKey] = png
            }
        }
        if (decodePngs.isEmpty()) {
            return
        }
        val generation = identiconGeneration
        viewModelScope.launch {
            val images = withContext(Dispatchers.Default) {
                decodePngs.mapNotNull { (cacheKey, png) ->
                    decodeIdenticonPng(png)?.let { image -> cacheKey to image }
                }
            }
            if (generation != identiconGeneration) {
                return@launch
            }
            identiconImages.putAll(images)
            update()
        }
    }

    private fun update() {
        val vc = postQuantumIdentityVc ?: return

        // the sdk's rows (PostQuantumIdentityRow): the canonical hash with the
        // forms the screens show, and this device's own row with its client id
        ownIdentity = vc.ownIdentity?.let { own ->
            val key = own.publicKey ?: return@let null
            val hash = own.publicKeyHash ?: return@let null
            ProviderIdentityRowUi(
                clientId = own.clientId?.idStr ?: "",
                publicKeyHash = hash,
                displayHash = own.displayHash ?: "",
                groupedHash = own.groupedHash ?: "",
                publicKey = key,
                identicon = identicon(key, hash, PANEL_IDENTICON_SIZE),
                identiconSmall = null,
            )
        }

        val rows = mutableListOf<ProviderIdentityRowUi>()
        val list = vc.providerIdentityRows
        if (list != null) {
            val n = list.len()
            for (i in 0 until n) {
                val identity = list.get(i) ?: continue
                val clientId = identity.clientId?.idStr ?: continue
                val identityKey = identity.publicKey ?: continue
                val keyHash = identity.publicKeyHash ?: continue
                rows.add(
                    ProviderIdentityRowUi(
                        clientId = clientId,
                        publicKeyHash = keyHash,
                        displayHash = identity.displayHash ?: "",
                        groupedHash = identity.groupedHash ?: "",
                        publicKey = identityKey,
                        identicon = identicon(identityKey, keyHash, ROW_IDENTICON_SIZE),
                        identiconSmall = identicon(identityKey, keyHash, DECK_IDENTICON_SIZE),
                        identiconBadge = identicon(identityKey, keyHash, BADGE_IDENTICON_SIZE),
                    )
                )
            }
        }
        providerIdentities = rows

        decodeRenderedIdenticons()
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }
}
