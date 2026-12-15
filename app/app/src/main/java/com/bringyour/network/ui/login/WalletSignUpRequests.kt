package com.bringyour.network.ui.login

/**
 * A wallet sign-up's signed request (the challenge it signed and its
 * signature; never a key), kept in this process while the sdk can still
 * resend the sign-up with its key (owner decision 6). A create whose outcome
 * was unknown, or that met a busy server, keeps it, and any create screen for
 * the same wallet within the sdk's resume window sends it again unchanged:
 * the wallet is never asked to sign again in that window, and the server
 * answers with what the first copy did. A definitive answer lets it go, and
 * past the window a create is a new sign-up anyway.
 *
 * Safe for concurrent use.
 */
class WalletSignUpRequests {
    /** One wallet's signed request, and when it was first sent. */
    data class Signed(
        val blockchain: String,
        val publicKey: String,
        val message: String,
        val signature: String,
        val firstSentMillis: Long,
    )

    private val stateLock = Any()

    // one slot, as the sdk keeps one waiting sign-up that isn't a recovery phrase's
    private var kept: Signed? = null

    /**
     * Keeps [signed] after a create whose outcome is unknown. A request
     * already kept for the same wallet within [windowMillis] stays: the sdk
     * resends the first one.
     */
    fun keep(signed: Signed, windowMillis: Long) {
        synchronized(stateLock) {
            val current = kept
            if (current != null && current.sameWallet(signed.blockchain, signed.publicKey) &&
                signed.firstSentMillis < current.firstSentMillis + windowMillis
            ) {
                return
            }
            kept = signed
        }
    }

    /** The signed request kept for this wallet within [windowMillis] of its first send, null for none. */
    fun kept(blockchain: String, publicKey: String, nowMillis: Long, windowMillis: Long): Signed? =
        synchronized(stateLock) {
            val current = kept ?: return null
            if (current.firstSentMillis + windowMillis <= nowMillis) {
                kept = null
                return null
            }
            current.takeIf { it.sameWallet(blockchain, publicKey) }
        }

    /** A definitive answer for this wallet's sign-up: nothing is resent. */
    fun clear(blockchain: String, publicKey: String) {
        synchronized(stateLock) {
            if (kept?.sameWallet(blockchain, publicKey) == true) {
                kept = null
            }
        }
    }

    private fun Signed.sameWallet(blockchain: String, publicKey: String) =
        this.blockchain == blockchain && this.publicKey == publicKey

    companion object {
        /** the process's one copy */
        val shared = WalletSignUpRequests()
    }
}
