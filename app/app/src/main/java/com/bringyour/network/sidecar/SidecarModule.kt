package com.bringyour.network.sidecar

import com.bringyour.network.ui.shell.NoStorageBarSource
import com.bringyour.network.ui.shell.StorageBarSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * The sidecar seams and what fills them: the host that runs the sdk's
 * Sidecar (android-ui-host), its accessor for the screens' sdk adapters, and
 * the migration bar's source, which answers none until android-ui-storage
 * reads the sdk's Storage(); nothing else changes where the screens read them.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SidecarModule {
    @Binds
    abstract fun bindSidecarHost(host: SdkSidecarHost): SidecarHost

    @Binds
    abstract fun bindSidecarSdkAccess(host: SdkSidecarHost): SidecarSdkAccess

    @Binds
    abstract fun bindStorageBarSource(source: NoStorageBarSource): StorageBarSource
}
