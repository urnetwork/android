package com.bringyour.network.sidecar

import com.bringyour.network.ui.shell.DeviceClockNotice
import com.bringyour.network.ui.shell.DeviceClockSource
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * The shell's wrong clock over the sdk's Sidecar, in every state of the host that keeps one open: a wrong clock is also
 * why a device does not enroll. Read off the main thread, and only while the shell shows it.
 */
@Singleton
class SdkDeviceClockSource @Inject constructor(access: SidecarSdkAccess) : DeviceClockSource {
    override val notice: StateFlow<DeviceClockNotice?> =
        deviceClockNotices(access.sidecar) { it.deviceClock() }
            .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.WhileSubscribed(), null)
}
