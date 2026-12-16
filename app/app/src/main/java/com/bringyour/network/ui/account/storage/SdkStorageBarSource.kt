package com.bringyour.network.ui.account.storage

import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.shell.MigrationBar
import com.bringyour.network.ui.shell.StorageBarSource
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The shell's migration bar (ST1) over the sdk's Storage(): while the host's
 * Sidecar runs, a [SdkStorageController] over it feeds a [StorageBarReader];
 * otherwise, and whenever the state cannot be read, no bar. The Sidecar
 * changes at each open and close (a background, a sign-out, another network,
 * the gate), and each change takes a fresh controller, so a bar never
 * outlives the Sidecar it was read from.
 */
@Singleton
class SdkStorageBarSource @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) : StorageBarSource {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val worker = Executors.newSingleThreadExecutor()
    private val barFlow = MutableStateFlow<MigrationBar>(MigrationBar.None)
    override val bar: StateFlow<MigrationBar> = barFlow.asStateFlow()

    private val reader = StorageBarReader(
        post = { block -> scope.launch { block() } },
        publish = { barFlow.value = it },
    )
    private var controller: SdkStorageController? = null

    init {
        scope.launch {
            combine(host.state, access.sidecar) { state, sidecar -> sidecar.takeIf { sidecarSurfaceRuns(state) } }
                .distinctUntilChanged { old, new -> old === new }
                .collect { sidecar ->
                    val previous = controller
                    val next = sidecar?.let { SdkStorageController(it, worker) }
                    controller = next
                    reader.setTarget(next)
                    previous?.close()
                }
        }
    }
}
