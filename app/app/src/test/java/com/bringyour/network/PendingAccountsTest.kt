package com.bringyour.network

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A new account's sign-in, saved the moment its network was created (owner
 * decision 10). Before, an instant account whose phrase screen was closed, or
 * whose app restarted before the client step, was lost: its token was in the
 * local state with no device client, so the app opened on the sign-in
 * screens with no way back in. Now the token is saved at once, marked "phrase
 * not yet confirmed" (never the phrase), and the app offers Finish signing
 * in without a device client and Show recovery phrase once signed in.
 *
 * The store is in memory here; the app's is the Keystore-sealed file.
 */
class PendingAccountsTest {

    private class MemoryStore : PendingAccountStore {
        var account: PendingAccount? = null
        val writes = mutableListOf<PendingAccount>()

        override fun read(): PendingAccount? = account

        override fun write(account: PendingAccount): Boolean {
            this.account = account
            writes += account
            return true
        }

        override fun clear() {
            account = null
        }
    }

    // a synthetic network token: its payload names the network, unsigned
    private fun byJwt(networkId: String): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"none"}""".toByteArray())
        val payload = encoder.encodeToString("""{"network_id":"$networkId","network_name":"synthetic"}""".toByteArray())
        return "$header.$payload.c2lnbmF0dXJl"
    }

    private val network = "0193f2a4-0000-7000-8000-00000000a001"
    private val other = "0193f2a4-0000-7000-8000-00000000b002"

    @Test
    fun anInstantAccountIsSavedMarkedAndNeverWithItsPhrase() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }

        assertTrue(accounts.created(byJwt(network), recoveryPhrase = true))

        val saved = store.account!!
        assertEquals(byJwt(network), saved.byJwt)
        assertEquals(network, saved.networkId)
        assertTrue(saved.phraseUnconfirmed)
        assertTrue(saved.clientPending)
        // the saved record has no field a phrase could go in
        assertEquals(
            listOf("byJwt", "clientPending", "createdAtMillis", "networkId", "newNetwork", "phraseUnconfirmed"),
            PendingAccount::class.java.declaredFields
                .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
                .map { it.name }
                .sorted(),
        )
    }

    @Test
    fun withoutADeviceClientTheSignInScreensOfferFinishSigningIn() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }
        accounts.created(byJwt(network), recoveryPhrase = true)

        // a restart before the client step: the sign-in screens, no session
        assertEquals(PendingAccountOffer.FinishSigningIn(byJwt(network)), accounts.offer(sessionNetworkId = null))
    }

    @Test
    fun anotherNetworkOfThePersonIsFinishedAsNoNewAccount() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }

        assertTrue(accounts.opening(byJwt(other)))

        // the app stopped between the sign-out and the sign-in: the other network is still on offer
        val finish = PendingAccountOffer.FinishSigningIn(byJwt(other), newNetwork = false)
        assertEquals(finish, PendingAccounts(store).offer(sessionNetworkId = null))
        accounts.clientReady(byJwt(other))
        assertNull(store.account)
        assertFalse("text that names no network opens none", accounts.opening("not a token"))
    }

    @Test
    fun anotherNetworkThatFailedToOpenIsForgottenAndANewAccountIsNot() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }

        assertTrue(accounts.opening(byJwt(other)))
        accounts.notOpened(byJwt(other))
        assertNull(store.account)

        assertTrue(accounts.created(byJwt(other), recoveryPhrase = false))
        accounts.notOpened(byJwt(other))
        assertEquals(PendingAccountOffer.FinishSigningIn(byJwt(other)), accounts.offer(sessionNetworkId = null))
    }

    @Test
    fun signedInWithThePhraseUnconfirmedOffersShowRecoveryPhrase() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }
        accounts.created(byJwt(network), recoveryPhrase = true)

        accounts.clientReady(byJwt(network))

        assertEquals(PendingAccountOffer.ShowRecoveryPhrase, accounts.offer(network))
        assertEquals("another account signed in is offered nothing", PendingAccountOffer.None, accounts.offer(other))
        assertEquals(PendingAccountOffer.None, accounts.offer(sessionNetworkId = null))

        accounts.phraseConfirmed(network)

        assertNull("nothing left to finish: the saved sign-in goes", store.account)
        assertEquals(PendingAccountOffer.None, accounts.offer(network))
    }

    @Test
    fun anotherSignUpIsDoneOnceItsClientStepIs() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }
        accounts.created(byJwt(network), recoveryPhrase = false)

        accounts.clientReady(byJwt(other))
        assertTrue("another network's client step changes nothing", store.account!!.clientPending)

        accounts.clientReady(byJwt(network))
        assertNull(store.account)
    }

    @Test
    fun thePhraseConfirmedOnTheSignUpScreenEndsItsMark() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }
        accounts.created(byJwt(network), recoveryPhrase = true)

        accounts.newestPhraseConfirmed()

        assertFalse(store.account!!.phraseUnconfirmed)
        assertTrue(store.account!!.clientPending)
    }

    @Test
    fun aSignOutDropsTheSavedSignIn() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }
        accounts.created(byJwt(network), recoveryPhrase = true)

        accounts.signedOut()

        assertNull(store.account)
    }

    @Test
    fun aTokenThatNamesNoNetworkIsNotSaved() {
        val store = MemoryStore()
        val accounts = PendingAccounts(store) { 1_000L }

        assertFalse(accounts.created("not-a-token", recoveryPhrase = true))
        assertNull(store.account)
        assertEquals(network, PendingAccounts.networkIdOf(byJwt(network)))
    }
}
