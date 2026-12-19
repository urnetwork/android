package com.bringyour.network.ui.wallet

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PayoutKeyDeletionTest {
    @Test
    fun onlyTheSameSealedKeyOnTheSameNetworkCanBeForgotten() {
        val fingerprint = byteArrayOf(1, 2, 3)
        val review = PayoutKeyDeletion("network", fingerprint, needsBackup = true)
        fingerprint[0] = 4
        assertTrue(review.matches("network", byteArrayOf(1, 2, 3)))
        assertFalse(review.matches("network", fingerprint))
        assertFalse(review.matches("other", byteArrayOf(1, 2, 3)))
        assertFalse(review.matches("network", null))
        assertFalse(review.matches("network", ByteArray(0)))
        assertTrue(review.needsBackup)
    }

    @Test
    fun anAbsentKeyAtConfirmationCannotAuthorizeDeletingANewKey() {
        val absent = PayoutKeyDeletion("network", ByteArray(0), needsBackup = false)
        assertTrue(absent.matches("network", ByteArray(0)))
        assertFalse(absent.matches("network", byteArrayOf(1)))
        assertFalse(absent.matches("network", null))
    }
}
