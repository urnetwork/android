package com.bringyour.network.sidecar

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * The sidecar seams and what fills them: the host that runs the sdk's Sidecar,
 * and its accessor for the screens' sdk adapters.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SidecarModule {
    @Binds
    abstract fun bindSidecarHost(host: SdkSidecarHost): SidecarHost

    @Binds
    abstract fun bindSidecarSdkAccess(host: SdkSidecarHost): SidecarSdkAccess
}
