package com.bringyour.network

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A new account's sign-in, saved the moment its network was created, before
 * this device finished signing in to it and before a recovery phrase was
 * confirmed saved (owner decision 10). It holds the network's token, never
 * the phrase.
 */
data class PendingAccount(
    // the new network's token (its by-jwt)
    val byJwt: String,
    // the network the token is for, read from the token
    val networkId: String,
    // a recovery-phrase account whose phrase was not yet confirmed saved
    val phraseUnconfirmed: Boolean,
    // this device's client step (auth-client) has not finished
    val clientPending: Boolean,
    val createdAtMillis: Long,
    // false for another network of a person who has an account (MainApplication.switchNetwork)
    val newNetwork: Boolean = true,
)

/** Where a pending account is kept: the platform's secure store. One slot. */
interface PendingAccountStore {
    fun read(): PendingAccount?

    /** false when the store couldn't keep it */
    fun write(account: PendingAccount): Boolean

    fun clear()
}

/** What the app offers for a saved new account. */
sealed class PendingAccountOffer {
    object None : PendingAccountOffer()

    // a saved token without a device client: Finish signing in retries only the client step
    data class FinishSigningIn(val byJwt: String, val newNetwork: Boolean = true) : PendingAccountOffer()

    // signed in, with the phrase never confirmed: Show recovery phrase, through Regenerate
    object ShowRecoveryPhrase : PendingAccountOffer()
}

/**
 * The app's new accounts whose sign-in isn't finished (owner decision 10):
 *
 * - A created network's token is saved at once, wherever the create's
 *   answer arrives and whatever screen shows ([created]); a recovery-phrase
 *   account is marked "phrase not yet confirmed". The phrase itself is never
 *   written anywhere.
 * - With the token saved and no device client (a failed client step, or a
 *   restart before it), the sign-in screens offer Finish signing in, which
 *   repeats only the client step with the saved token ([offer]).
 * - Signed in to the account with its phrase unconfirmed, the app offers
 *   Show recovery phrase, which makes a new phrase through the regenerate
 *   flow, with its warning, since the first one isn't kept.
 * - The client step's success ([clientReady]) and a confirmed phrase
 *   ([phraseConfirmed]) each end their part; a sign-out ends it all.
 *
 * Safe for concurrent use: a create answers on an sdk thread.
 */
class PendingAccounts(
    private val store: PendingAccountStore,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val stateLock = Any()

    /**
     * A network was created with [byJwt]: saved before anything else, so a
     * restart or a closed screen can't lose the account. False when the token
     * names no network, or the store couldn't keep it.
     */
    fun created(byJwt: String, recoveryPhrase: Boolean): Boolean = save(byJwt, recoveryPhrase, newNetwork = true)

    /**
     * The person opens another of their networks, with [byJwt] its sign-in:
     * saved as a created one is, since this device is signed out by then.
     */
    fun opening(byJwt: String): Boolean = save(byJwt, recoveryPhrase = false, newNetwork = false)

    /** Opening the network of [byJwt] failed, and the person was told: only what [opening] saved goes. */
    fun notOpened(byJwt: String) {
        synchronized(stateLock) {
            if (store.read()?.let { it.byJwt == byJwt && !it.newNetwork } == true) store.clear()
        }
    }

    private fun save(byJwt: String, recoveryPhrase: Boolean, newNetwork: Boolean): Boolean {
        val networkId = networkIdOf(byJwt) ?: return false
        synchronized(stateLock) {
            return store.write(
                PendingAccount(
                    byJwt = byJwt,
                    networkId = networkId,
                    phraseUnconfirmed = recoveryPhrase,
                    clientPending = true,
                    createdAtMillis = nowMillis(),
                    newNetwork = newNetwork,
                )
            )
        }
    }

    /** This device's client step finished for the network of [byJwt]. */
    fun clientReady(byJwt: String) {
        val networkId = networkIdOf(byJwt) ?: return
        update(networkId) { it.copy(clientPending = false) }
    }

    /** A recovery phrase of [networkId]'s account was shown and confirmed saved. */
    fun phraseConfirmed(networkId: String) {
        update(networkId) { it.copy(phraseUnconfirmed = false) }
    }

    /** The newest account's recovery phrase was confirmed saved, on its sign-up screen. */
    fun newestPhraseConfirmed() {
        val networkId = synchronized(stateLock) { store.read()?.networkId } ?: return
        phraseConfirmed(networkId)
    }

    /** The user signed out: the saved sign-in is not wanted. */
    fun signedOut() {
        synchronized(stateLock) {
            store.clear()
        }
    }

    /**
     * What to offer: [sessionNetworkId] is the signed-in device's network,
     * null on the sign-in screens, where no device client is.
     */
    fun offer(sessionNetworkId: String?): PendingAccountOffer {
        val account = synchronized(stateLock) { store.read() } ?: return PendingAccountOffer.None
        return when {
            sessionNetworkId == null && account.clientPending -> PendingAccountOffer.FinishSigningIn(account.byJwt, account.newNetwork)
            sessionNetworkId == account.networkId && account.phraseUnconfirmed -> PendingAccountOffer.ShowRecoveryPhrase
            else -> PendingAccountOffer.None
        }
    }

    // changes the saved account of [networkId]; one with nothing left to finish goes
    private fun update(networkId: String, change: (PendingAccount) -> PendingAccount) {
        synchronized(stateLock) {
            val account = store.read() ?: return
            if (account.networkId != networkId) {
                return
            }
            val changed = change(account)
            if (!changed.clientPending && !changed.phraseUnconfirmed) {
                store.clear()
            } else if (changed != account) {
                store.write(changed)
            }
        }
    }

    companion object {
        /**
         * The network a by-jwt is for (its payload's network_id), with no
         * signature check: the server checks the token, this only matches it
         * to a session. Null for a token that isn't one.
         */
        fun networkIdOf(byJwt: String): String? {
            val parts = byJwt.split('.')
            if (parts.size != 3) {
                return null
            }
            return try {
                val payload = Base64.getUrlDecoder().decode(parts[1]).toString(Charsets.UTF_8)
                Json.parseToJsonElement(payload).jsonObject["network_id"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                null
            }
        }
    }
}
