package com.bringyour.network.ui.bot.balance

import com.bringyour.network.ui.account.cloud.sdkCloudListingCallback
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarCloudSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/** Copy the small local result inside its callback and recheck this visit on the original worker. */
internal suspend fun connectedEnclavePrices(
    device: Sidecar,
    indexer: Boolean,
    shape: String,
    verify: () -> Unit,
): List<ComputeConnected> {
    verify()
    val answer = CompletableDeferred<String?>()
    val offersJson = try {
        val spec = SidecarCloudSpec().apply {
            kind = if (indexer) "indexer_enclave" else "agents_enclave"
            size = shape
            diskByteCount = 0L
        }
        val setup = device.cloudSetup() ?: return emptyList()
        verify()
        setup.enclaveOffers(spec, sdkCloudListingCallback { answer.complete(it) })
        answer.await()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } finally {
        answer.cancel()
    }
    verify()
    return connectedPrices(offersJson, shape)
}
