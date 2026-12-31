package com.bringyour.network.ui.wallet

import android.content.Context
import com.bringyour.network.DeviceManager
import com.bringyour.network.MainApplication
import com.bringyour.network.ui.account.team.idTextOf
import com.bringyour.sdk.BittensorLocalKeyStore
import com.bringyour.sdk.Sdk
import java.lang.ref.WeakReference
import java.security.MessageDigest

/**
 * Only the local lookup changes. The SDK's flow signs for the real network id.
 * Old network-only files contain no evidence of the original user's identity.
 * Keep them intact. A new Team role or device unlock cannot establish that identity.
 */
internal class PayoutKeyOwner private constructor(
    val networkId: String,
    val storageId: String,
    val current: () -> Boolean,
) {
    companion object {
        fun create(networkId: String?, userId: String?, current: () -> Boolean): PayoutKeyOwner? {
            val network = idTextOf(networkId) ?: return null
            val user = idTextOf(userId) ?: return null
            val bytes = "urnetwork android payout owner v2\u0000$network\u0000$user".toByteArray(Charsets.UTF_8)
            val name = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
            return PayoutKeyOwner(network, "v2.$name", current).takeIf { current() }
        }

        fun active(manager: DeviceManager): PayoutKeyOwner? {
            val generation = manager.deviceGeneration
            // A delayed request may outlive this login. Keep neither the old device nor its JWT alive.
            val device = WeakReference(manager.device ?: return null)
            val signIn = manager.jwtFlow.value ?: return null
            val identity = WeakReference(signIn)
            return create(signIn.networkId?.idStr, signIn.userId?.idStr) {
                manager.deviceGeneration == generation &&
                    device.get()?.let { it === manager.device } == true &&
                    identity.get()?.let { it === manager.jwtFlow.value } == true
            }
        }

        fun active(context: Context, networkId: String): PayoutKeyOwner? {
            val app = context.applicationContext as? MainApplication ?: return null
            return active(app.deviceManager)?.takeIf { it.networkId == idTextOf(networkId) }
        }
    }
}

/** A flow for an earlier sign-in must not read or write even if an SDK callback is still in flight. */
internal class OwnerPayoutKeyStore(
    private val owner: PayoutKeyOwner,
    private val store: BittensorLocalKeyStore,
) : BittensorLocalKeyStore {
    private fun active(networkId: String?): Boolean = idTextOf(networkId) == owner.networkId && owner.current()

    private fun <T> withOwner(networkId: String?, unavailable: T, block: (String) -> T): T {
        if (!active(networkId)) return unavailable
        val result = block(owner.storageId)
        return if (active(networkId)) result else unavailable
    }

    override fun addKey(networkId: String?, mnemonic: String?, address: String?): Boolean =
        withOwner(networkId, false) { store.addKey(it, mnemonic, address) }

    override fun keyPhrase(networkId: String?): String =
        withOwner(networkId, Sdk.BittensorLocalKeyStoreUnavailable) { store.keyPhrase(it) }

    override fun keyAddress(networkId: String?): String =
        withOwner(networkId, Sdk.BittensorLocalKeyStoreUnavailable) { store.keyAddress(it) }

    override fun deleteKey(networkId: String?): Boolean =
        withOwner(networkId, false, store::deleteKey)

    override fun readNote(networkId: String?, name: String?): String =
        withOwner(networkId, "") { store.readNote(it, name) }

    override fun writeNote(networkId: String?, name: String?, value: String?) {
        if (active(networkId)) store.writeNote(owner.storageId, name, value)
    }
}

/**
 * The phrase of [owner]'s key of the network, for what asks by the network alone (the Top 200 spot): [store] keeps it
 * under the owner. With no owner it can't be said whether there is one.
 */
internal fun ownPayoutKeyPhrase(owner: PayoutKeyOwner?, networkId: String?, store: BittensorLocalKeyStore): String =
    if (owner == null) Sdk.BittensorLocalKeyStoreUnavailable else OwnerPayoutKeyStore(owner, store).keyPhrase(networkId)
