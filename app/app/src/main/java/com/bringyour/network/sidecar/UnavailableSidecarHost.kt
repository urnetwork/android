package com.bringyour.network.sidecar

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A host that runs no sidecar: the state is always Off, no event ever comes
 * and there is no detail. It creates no Sidecar and reads nothing. The shell
 * bound it until android-ui-host bound [SdkSidecarHost]; a test, or a build
 * that runs no sidecar, can still use it.
 */
@Singleton
class UnavailableSidecarHost @Inject constructor() : SidecarHost {
    override val state: StateFlow<SidecarHostState> =
        MutableStateFlow<SidecarHostState>(SidecarHostState.Off).asStateFlow()

    override val forgets: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()

    override val events: SharedFlow<SidecarHostEvent> =
        MutableSharedFlow<SidecarHostEvent>().asSharedFlow()

    override val detail: StateFlow<SidecarHostDetail> =
        MutableStateFlow(SidecarHostDetail()).asStateFlow()
}
