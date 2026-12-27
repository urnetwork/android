package com.bringyour.network.ui.connect

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The color of the note beside Unique IP's New address: the lines that say the
 * address could not be changed stand out, and one that says where the press
 * is, or that it worked, does not.
 */
class AdvancedNewAddressTest {

    @Test
    fun onlyARefusalStandsOut() {
        val refusals = listOf(
            Sdk.AdvancedNewAddressNoteNone,
            Sdk.AdvancedNewAddressNoteNotConnected,
            Sdk.AdvancedNewAddressNoteChanging,
            Sdk.AdvancedNewAddressNoteChanged,
            Sdk.AdvancedNewAddressNoteRateLimited,
            Sdk.AdvancedNewAddressNoteNoSupply,
            Sdk.AdvancedNewAddressNoteUnconfirmed,
            Sdk.AdvancedNewAddressNoteFailed,
            // a note of a later sdk
            "later",
        ).filter { isAdvancedNewAddressRefusal(it) }
        assertEquals(listOf("rate_limited", "no_supply", "failed"), refusals)
    }
}
