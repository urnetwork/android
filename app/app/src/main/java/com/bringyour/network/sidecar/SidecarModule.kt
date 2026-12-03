package com.bringyour.network.sidecar

import com.bringyour.network.ui.shell.NoStorageBarSource
import com.bringyour.network.ui.shell.StorageBarSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * The shell's seams and what fills them today. android-ui-host binds its own
 * host in place of UnavailableSidecarHost, and android-ui-storage a bar read
 * from the sdk's Storage() in place of NoStorageBarSource; nothing else
 * changes where the screens read them.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SidecarModule {
    @Binds
    abstract fun bindSidecarHost(host: UnavailableSidecarHost): SidecarHost

    @Binds
    abstract fun bindStorageBarSource(source: NoStorageBarSource): StorageBarSource
}
