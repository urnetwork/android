package com.bringyour.network.ui.wallet

import com.bringyour.sdk.Api
import com.bringyour.sdk.AuthWalletChallengeArgs
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * The purpose a Seeker holder verify's challenge names (server
 * WalletAuthChallengePurposeSeeker). The server issues it only to the network
 * whose credential asks, and takes it once (POST /account/wallets/verify-seeker).
 */
const val SEEKER_VERIFY_CHALLENGE_PURPOSE = "seeker"

/**
 * Fetches the challenge a Seeker verify signs, on the signed-in api, or null
 * when none was issued. The wallet signs the returned text byte for byte.
 */
suspend fun requestSeekerVerifyChallenge(api: Api): String? {
    val args = AuthWalletChallengeArgs()
    args.blockchain = "solana"
    args.purpose = SEEKER_VERIFY_CHALLENGE_PURPOSE
    return suspendCancellableCoroutine { continuation ->
        api.authWalletChallenge(args) { result, err ->
            if (!continuation.isActive) {
                return@authWalletChallenge
            }
            val message = if (err == null && result?.error == null) result?.messageTemplate else null
            continuation.resume(message?.takeIf { it.isNotBlank() })
        }
    }
}
