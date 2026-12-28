package com.bringyour.network.sidecar

import com.bringyour.network.ui.shell.DeviceClockSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * The sidecar seams and what fills them: the host that runs the sdk's Sidecar,
 * its accessor for the screens' sdk adapters, and the device clock's source
 * over the sdk's Sidecar.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SidecarModule {
    @Binds
    abstract fun bindSidecarHost(host: SdkSidecarHost): SidecarHost

    @Binds
    abstract fun bindSidecarSdkAccess(host: SdkSidecarHost): SidecarSdkAccess

    @Binds
    abstract fun bindDeviceClockSource(source: SdkDeviceClockSource): DeviceClockSource
}
