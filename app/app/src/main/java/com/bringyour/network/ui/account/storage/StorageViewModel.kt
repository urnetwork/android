package com.bringyour.network.ui.account.storage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Account › Storage (ST3, ST4). The app's AAR offers no Storage() yet
 * (storage-sdk; AN-16), so the screen's controller is
 * [ComingStorageController]: the screen draws its coming state, and no act
 * reaches the sdk. When the AAR carries Storage(), an adapter over the host's
 * Sidecar (State, Refresh, AddListener, SetCap, SetCacheCap, SetBackup), bound
 * as ConnectedAppsViewModel binds Connected apps, takes its place here, and
 * the shell's [com.bringyour.network.ui.shell.StorageBarSource] reads the same
 * state through migrationBarOf.
 */
@HiltViewModel
class StorageViewModel @Inject constructor(
    host: SidecarHost,
) : ViewModel() {
    internal val model = StorageScreenModel(post = { block -> viewModelScope.launch { block() } })

    // drawn in place of the storage while the sidecar's calls cannot run
    val hostState: StateFlow<SidecarHostState> = host.state

    private val controller: StorageController = ComingStorageController()

    init {
        model.setTarget(controller)
    }

    internal fun setVisible(visible: Boolean) = model.setVisible(visible)

    override fun onCleared() {
        model.close()
        controller.close()
    }
}
