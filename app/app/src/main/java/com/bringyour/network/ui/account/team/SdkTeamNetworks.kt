package com.bringyour.network.ui.account.team

import com.bringyour.network.MainApplication
import com.bringyour.network.PendingAccountOffer
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarTeam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One sign-in's Team calls. Each carries [api]'s network sign-in, the person's own. */
internal class SdkTeamNetworks(
    private val sidecar: Sidecar,
    private val api: Api,
    private val device: DeviceLocal,
    private val application: MainApplication,
    override val networkId: String,
    private val stillCurrent: () -> Boolean,
) : TeamNetworksController {
    override val current: Boolean get() = stillCurrent()

    override val phraseUnsaved: Boolean
        get() = application.pendingAccounts.offer(networkId) == PendingAccountOffer.ShowRecoveryPhrase

    override suspend fun acceptInvite(requestJson: String): String = call { it.acceptInvite(requestJson) }

    override suspend fun networks(): String = call { it.networks() }

    override suspend fun switchNetwork(requestJson: String): String = call { it.switchNetwork(requestJson) }

    override fun open(byJwt: String): Boolean = application.openNetwork(device, byJwt)

    private suspend fun call(ask: (SidecarTeam) -> String): String {
        check(stillCurrent()) { "the sign-in changed" }
        return withContext(Dispatchers.IO) { ask(sidecar.team().also { it.setApi(api) }) }
    }
}
