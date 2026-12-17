package com.bringyour.network.ui.login

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A wallet sign-up's signed request, kept in memory while the sdk resends the
 * sign-up with its key (owner decision 6): a create screen for the same
 * wallet in that window sends the first signed request again, never a new
 * signature, and nothing is kept past the window or after a definitive answer.
 */
class WalletSignUpRequestsTest {

    private val window = 240_000L

    // synthetic, in a wallet's format
    private val publicKey = "8Kq3hTn7rP2vWxY5zA4bC6dE9fG1hJ3kL5mN7pQ9rS2"

    private fun signed(signature: String, at: Long) = WalletSignUpRequests.Signed(
        blockchain = "solana",
        publicKey = publicKey,
        message = "Sign in to URnetwork: challenge $signature",
        signature = signature,
        firstSentMillis = at,
    )

    @Test
    fun theFirstSignedRequestIsSentAgainWithinTheWindow() {
        val requests = WalletSignUpRequests()
        requests.keep(signed("first", 1_000), window)
        // a later unknown outcome of the same sign-up keeps the first request
        requests.keep(signed("second", 2_000), window)

        assertEquals(signed("first", 1_000), requests.kept("solana", publicKey, 1_000 + window - 1, window))
    }

    @Test
    fun nothingIsKeptPastTheWindowOrForAnotherWallet() {
        val requests = WalletSignUpRequests()
        requests.keep(signed("first", 1_000), window)

        assertNull(requests.kept("solana", "AnotherWallet111111111111111111111111111111", 2_000, window))
        assertNull(requests.kept("solana", publicKey, 1_000 + window, window))
        assertNull("gone once the window passed", requests.kept("solana", publicKey, 2_000, window))
    }

    @Test
    fun aDefinitiveAnswerLetsItGo() {
        val requests = WalletSignUpRequests()
        requests.keep(signed("first", 1_000), window)

        requests.clear("solana", publicKey)

        assertNull(requests.kept("solana", publicKey, 2_000, window))
    }
}
