package com.bringyour.network.ui.components.redeemTransferBalanceCode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Typing a code into the redeem sheet (GIFTOFPRIVACY.md 2.6 and 9.1, call 2): the
 * cards print it in groups of four with spaces, and the server accepts it typed
 * that way. Whether Redeem enables is the SDK's rule (Sdk.isBalanceCodeFormatValid,
 * which reads the code as the server reads a typed one, NormalizeBalanceCodeSecret,
 * pinned by the sdk's Go tests): the app hands it the code as typed, with no
 * normalization of its own (owner 2026-12-08: "Fix now, through the SDK").
 */
class BalanceCodeEntryTest {

    @Test
    fun theCodeGoesToTheSdksRuleAsTyped() {
        val seen = mutableListOf<String>()
        isTypedBalanceCodeValid("abcd efgh-ijkl.mnop qrst uvwx yz") { code -> seen.add(code); true }
        assertEquals(listOf("abcd efgh-ijkl.mnop qrst uvwx yz"), seen)
    }

    @Test
    fun theSdksAnswerEnablesRedeem() {
        assertTrue(isTypedBalanceCodeValid("ABCD EFGH IJKL MNOP QRST UVWX YZ") { true })
        assertFalse(isTypedBalanceCodeValid("ABCD EFGH IJKL MNOP QRST UVWX Y") { false })
    }
}
