package com.bringyour.network.sidecar

import com.bringyour.network.ui.account.storage.SdkStorageBarSource
import com.bringyour.network.ui.shell.DeviceClockSource
import com.bringyour.network.ui.shell.StorageBarSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * The sidecar seams and what fills them: the host that runs the sdk's
 * Sidecar (android-ui-host), its accessor for the screens' sdk adapters, the
 * migration bar's source over the sdk's Storage() (android-ui-storage), and
 * the device clock's over the sdk's Sidecar;
 * nothing else changes where the screens read them.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SidecarModule {
    @Binds
    abstract fun bindSidecarHost(host: SdkSidecarHost): SidecarHost

    @Binds
    abstract fun bindSidecarSdkAccess(host: SdkSidecarHost): SidecarSdkAccess

    @Binds
    abstract fun bindStorageBarSource(source: SdkStorageBarSource): StorageBarSource

    @Binds
    abstract fun bindDeviceClockSource(source: SdkDeviceClockSource): DeviceClockSource
}
