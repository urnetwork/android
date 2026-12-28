package com.bringyour.network

import com.bringyour.network.ui.account.name.NameReturns
import com.bringyour.network.ui.login.BrowserSignInStore
import com.bringyour.network.ui.login.SsoOAuthAttempts
import com.bringyour.network.ui.settings.BittensorAddSignInReturns
import com.bringyour.network.ui.settings.BrowserAddSignInReturns
import com.bringyour.network.ui.settings.SsoAddSignInReturns
import com.bringyour.network.ui.shared.viewmodels.PendingSolanaPaymentStore
import com.bringyour.network.ui.wallet.BittensorBridgeReturns
import com.bringyour.network.ui.wallet.SnConsentReturns
import com.bringyour.network.ui.wallet.Top200WalletReturns

/**
 * Clears what the network signing out left outside the sdk's local state
 * (owner decision 2026-10-05: "logout should not cross contaminate other
 * networks. Each network should start fresh"). The sdk's localState.logout()
 * clears the rest: the credentials, the instance, the device identity and the
 * network-scoped stores.
 *
 * - The browser sign-in attempts the app started (Apple and Google, and the
 *   sdk's Microsoft and X attempts). An add attempt outlives the process in
 *   preferences, and its late return would add the sign-in method to the next
 *   network signed in.
 * - The add sheet's returns waiting to be taken (sso, Microsoft or X, and
 *   Bittensor), for the same reason, and X's answer to a claim of the name of
 *   the network that left.
 * - The payout consent's Bittensor return waiting for the Earnings screen: a
 *   consent the network that left signed. The Top 200 spot's return waiting
 *   for its screen, likewise.
 * - The Bittensor wallet session waiting for its bridge return: an add, or a
 *   payout wallet connect, for the network that left.
 * - The Solana payment waiting for its check: a payment of the network that
 *   left, whose notices the next network must not see.
 */
internal fun clearSignedOutNetworkState(
    ssoAttempts: List<SsoOAuthAttempts>,
    browserSignIns: List<BrowserSignInStore>,
    pendingSolanaPayment: PendingSolanaPaymentStore,
    bittensorBridgeReturns: BittensorBridgeReturns,
) {
    ssoAttempts.forEach { it.clear() }
    browserSignIns.forEach { it.clear() }
    SsoAddSignInReturns.take()
    BrowserAddSignInReturns.take()
    BittensorAddSignInReturns.take()
    NameReturns.take()
    SnConsentReturns.take()
    Top200WalletReturns.take()
    bittensorBridgeReturns.cancel()
    pendingSolanaPayment.clear()
}
