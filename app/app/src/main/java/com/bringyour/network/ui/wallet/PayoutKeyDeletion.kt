package com.bringyour.network.ui.wallet

/** Bound to one warning. Never saved to disk, logged or carried to another prompt. */
internal class PayoutKeyDeletion(
    val networkId: String,
    fingerprint: ByteArray,
    val needsBackup: Boolean,
    val owner: PayoutKeyOwner? = null,
) {
    private val expected = fingerprint.copyOf()

    fun matches(active: String, fingerprint: ByteArray?): Boolean =
        networkId.isNotBlank() && networkId == active && fingerprint != null && expected.contentEquals(fingerprint)
}
