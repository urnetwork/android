package com.bringyour.network.sidecar

import com.bringyour.network.BuildConfig

/** Which build this is: the store's test build (app/app/build.gradle's urnetworkBetaTestChannel, QD-1902), or one of a developer's. */
internal object BetaChannel {
    /** On only in the Play testing build the owner's release step makes. A plan can't be bought in it, by the store's rules. */
    val testChannel: Boolean
        get() = BuildConfig.URNETWORK_BETA_TEST_CHANNEL

    /** A debug build has the developer switch, the store's test build never. */
    val developerShellAllowed: Boolean
        get() = BuildConfig.DEBUG && !testChannel
}
