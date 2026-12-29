package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.components.ComputeBarUi
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitHolder
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.widgets.WidgetSnapshotWriter
import com.bringyour.sdk.Api
import com.bringyour.sdk.SidecarComputeBarSnapshot
import com.bringyour.sdk.SidecarComputeBarViewController
import com.bringyour.sdk.SidecarComputeBarViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The compute balance bar's one controller, for whoever is signed in while the
 * shell is open, with or without a Sidecar set up. Closed, there is none, and
 * the widgets forget what it read. Every bar and the widgets draw what it
 * read, and it runs while one of them does. The sdk reads it after the
 * transfer balance and after what this phone does to the balance, so nothing
 * here keeps a clock. Main thread.
 */
@Singleton
class ComputeBarHost @Inject constructor(
    private val deviceManager: DeviceManager,
    private val gate: SidecarAppGate,
    private val access: SidecarSdkAccess,
) {
    internal class Opened(val controller: SidecarComputeBarViewController, val holder: KitHolder<*, ComputeBarUi>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val openedState = MutableStateFlow<Opened?>(null)
    internal val opened get() = openedState

    /** The app's shell is open, which is all that lets a bar show. */
    internal val open get() = gate.open
    private var started = false

    /** Follows who is signed in, and hands [widgets] each reading. */
    fun start(widgets: WidgetSnapshotWriter) {
        if (started) return
        started = true
        val apis = callbackFlow {
            val remove = deviceManager.addDeviceChangeListener { trySend(it?.api) }
            awaitClose(remove)
        }
        scope.launch {
            combine(apis, gate.open, access.teamSignInChanges.onStart { emit(Unit) }, access.sidecar) { api, open, _, sidecar ->
                api.takeIf { open } to sidecar
            }.conflate().collect { (api, sidecar) ->
                follow(api, widgets)
                // off the main thread: it reads who is signed in on that Sidecar
                openedState.value?.controller?.let { withContext(Dispatchers.Default) { it.attachSidecar(sidecar) } }
            }
        }
        scope.launch {
            // also what an earlier run of the app left there. Until it is known whether the shell is open, they stay
            gate.ui.map { it.settled && !it.open }.distinctUntilChanged().collect { closed -> if (closed) widgets.publishCompute(null) }
        }
        scope.launch {
            combine(openedState, widgets.balancePlaced) { opened, placed -> opened?.holder.takeIf { placed } }.collectLatest { holder ->
                holder ?: return@collectLatest
                holder.start()
                try {
                    awaitCancellation()
                } finally {
                    holder.stop()
                }
            }
        }
    }

    private suspend fun follow(api: Api?, widgets: WidgetSnapshotWriter) {
        val now = openedState.value
        if (now != null && withContext(Dispatchers.Default) { now.controller.readsApi(api) }) return
        if (now != null) {
            openedState.value = null
            now.holder.close()
            widgets.publishCompute(null)
        }
        if (api == null) return
        var made: SidecarComputeBarViewController? = null
        try {
            // it starts off; at the shell's close it is closed itself
            withContext(Dispatchers.Default) { made = api.openSidecarComputeBarViewController().apply { setOn(true) } }
        } catch (e: CancellationException) {
            made?.close()
            throw e
        }
        val controller = made ?: return
        val adapted = ComputeBarController(controller) { ui ->
            // a read that was still going when its person left tells no one
            if (openedState.value?.controller === controller) widgets.publishCompute(ui)
        }
        openedState.value = Opened(controller, KitHolder(scope, adapted))
    }
}

/** The bar now, read while this shows on a started screen; null before somebody is signed in, and with the shell closed. */
@Composable
internal fun ComputeBarHost.shown(): ComputeBarUi? {
    val open by open.collectAsState()
    val now by opened.collectAsState()
    if (!open) return null
    return now?.let { it.holder.shown() ?: ComputeBarUi() }
}

private class ComputeBarController(
    private val controller: SidecarComputeBarViewController,
    private val told: (ComputeBarUi) -> Unit,
) : KitController<SidecarComputeBarSnapshot, ComputeBarUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarComputeBarViewListener { changed() })

    // it holds no list, so it is always whole
    override fun snapshotSince(version: Long): SidecarComputeBarSnapshot? = controller.snapshot
    override fun version(snapshot: SidecarComputeBarSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarComputeBarSnapshot, previous: ComputeBarUi?): ComputeBarUi = computeBarUi(snapshot).also(told)
    override fun close() = controller.close()
}

internal fun computeBarUi(snapshot: SidecarComputeBarSnapshot) = ComputeBarUi(
    shown = snapshot.shown,
    read = snapshot.read.let { kitShown(it.state, it.stale, it.canRetry) },
    usedNanoUsd = snapshot.usedNanoUsd,
    sinceDay = snapshot.periodStartDay,
    setAsideNanoUsd = snapshot.setAsideNanoUsd,
    availableNanoUsd = snapshot.availableNanoUsd,
    usedPoints = snapshot.usedPoints,
    setAsidePoints = snapshot.setAsidePoints,
    availablePoints = snapshot.availablePoints,
    storageShown = snapshot.storageShown,
    storageUsedByteCount = snapshot.storageUsedByteCount,
    storageIncludedByteCount = snapshot.storageIncludedByteCount,
    storageUsedPoints = snapshot.storageUsedPoints,
    storageLeftPoints = snapshot.storageLeftPoints,
)
