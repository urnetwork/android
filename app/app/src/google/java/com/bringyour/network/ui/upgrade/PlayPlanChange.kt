package com.bringyour.network.ui.upgrade

/** A subscription Play lists for this device's Google account, as plain values. */
data class PlayOwnedPlan(
    val purchaseToken: String,
    val products: List<String>,
    // paid, not pending
    val purchased: Boolean,
    val autoRenewing: Boolean,
    // the network it was bought for (the purchase's obfuscated account id)
    val networkId: String?,
)

/**
 * The purchase token of the plan that a purchase of [productId] replaces, null
 * for none. Only for the change of this network's monthly Play plan to yearly
 * ([changeToYearly]: the sdk's button says so, and the yearly plan is bought):
 * without it Play refuses the yearly plan, as the product is owned already.
 *
 * Never a plan bought for another network, whose Pro would end, nor one that
 * was turned off, which is bought again as it is.
 */
fun playPlanToReplace(
    owned: List<PlayOwnedPlan>,
    productId: String,
    networkId: String,
    changeToYearly: Boolean,
): String? {
    if (!changeToYearly) {
        return null
    }
    return owned.firstOrNull {
        it.purchased && it.autoRenewing && productId in it.products && it.networkId == networkId && it.purchaseToken.isNotEmpty()
    }?.purchaseToken
}
