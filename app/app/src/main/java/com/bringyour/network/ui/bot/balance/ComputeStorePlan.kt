package com.bringyour.network.ui.bot.balance

/** The Play product must be the sole monthly subscription for the selected tier. */
internal fun ComputePlans.playOffer(
    tier: String,
    distribution: String?,
    beta: Boolean,
): ComputePlan? {
    if (distribution != "play" || beta || !mayBuy || !salesOpen) return null
    val chosen = plan(tier) ?: return null
    if (chosen.tier != tier || tier !in setOf("mini", "pro", "ultra")) return null
    if (chosen.playProductId != "compute.$tier.monthly") return null
    if (plans.count { it.playProductId == chosen.playProductId } != 1) return null
    if (paid != null) {
        if (paid?.market !in setOf("play", "google_play")) return null
        if (chosen.monthNanoUsd <= (plan(current)?.monthNanoUsd ?: return null)) return null
    }
    return chosen
}

/** Carry the current store's token only to Play's own confirmed replacement flow. */
internal class ComputeStoreSubscription(
    val product: String,
    val account: String?,
    val token: String,
    val pending: Boolean,
)

/** An ambiguous or unowned subscription cannot be replaced. */
internal fun ComputePlans.replacement(
    networkId: String,
    subscriptions: List<ComputeStoreSubscription>,
    expectsPro: Boolean,
): ComputeStoreSubscription? {
    require(networkId.isNotBlank() && networkId == this.networkId)
    val group = subscriptions.filter { it.product == "supporter" || it.product.startsWith("compute.") }
    if (group.isEmpty() && paid == null && !expectsPro) return null
    val old = group.single()
    require(!old.pending && old.token.isNotBlank() && old.account == networkId)
    if (paid != null) {
        require(paid?.market in setOf("play", "google_play"))
        require(old.product == "compute.$current.monthly" && plan(current)?.playProductId == old.product)
    } else {
        require(old.product == "supporter")
    }
    return old
}

internal enum class ComputeStoreResult { CREDITED, CANCELLED, PENDING }
