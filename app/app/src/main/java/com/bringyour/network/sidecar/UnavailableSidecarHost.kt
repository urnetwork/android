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
 * The shell's host: no sidecar runs, so the state is always Off and no event
 * ever comes. It creates no Sidecar and reads nothing. The screens behind the
 * gate draw their coming state from it until android-ui-host binds the host
 * that runs the sdk's Sidecar.
 */
@Singleton
class UnavailableSidecarHost @Inject constructor() : SidecarHost {
    override val state: StateFlow<SidecarHostState> =
        MutableStateFlow<SidecarHostState>(SidecarHostState.Off).asStateFlow()

    override val events: SharedFlow<SidecarHostEvent> =
        MutableSharedFlow<SidecarHostEvent>().asSharedFlow()
}
