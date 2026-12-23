package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The convert screen's amount field beside the sdk's later snapshots
 * (BittensorConvertField), and its words with what each takes. The field
 * decides whether the confirm works, which sends.
 */
class BittensorConvertTest {

    @Test
    fun aSnapshotOfAnEarlierKeyNeverRewritesTheField() {
        var field = BittensorConvertField().typed("1")
        field = field.typed("1.5")
        // the snapshot of the first key arrives after the second
        val late = BittensorConvertUi(amountText = "1", actionEnabled = true)
        field = field.after(late)
        assertEquals("1.5", field.text)
        // its numbers are for another amount, so nothing can be confirmed
        assertFalse(field.matches(late))
        assertTrue(field.matches(late.copy(amountText = "1.5")))
    }

    @Test
    fun theSdksOwnAmountReplacesTheFieldOnce() {
        var field = BittensorConvertField().typed("1.5")
        val max = BittensorConvertUi(amountText = "12.26", amountGeneration = 1)
        field = field.after(max)
        assertEquals("12.26", field.text)
        assertTrue(field.matches(max))
        // the user edits it; a snapshot of the same Max does not put it back
        field = field.typed("12")
        field = field.after(max.copy(version = 2))
        assertEquals("12", field.text)
        // a new form is empty
        field = field.after(BittensorConvertUi(amountText = "", amountGeneration = 2))
        assertEquals("", field.text)
    }

    @Test
    fun anotherControllersFormIsEmpty() {
        val field = BittensorConvertField(text = "12", generation = 3)
        assertEquals(BittensorConvertField(), field.after(BittensorConvertUi()))
    }

    @Test
    fun theAmountIsComparedAsTyped() {
        // the sdk keeps the text byte for byte, a comma or a space too
        val field = BittensorConvertField().typed("1,5")
        assertTrue(field.matches(BittensorConvertUi(amountText = "1,5")))
        assertFalse(field.matches(BittensorConvertUi(amountText = "1.5")))
    }

    @Test
    fun theTextsTakeWhatTheSnapshotSaysTheyTake() {
        val convert = BittensorConvertUi(
            soldText = "2 SN25α",
            receivedText = "0.0056 TAO",
            feeText = "0.24 SN25α",
            remainderText = "3 SN25α",
            errorText = "0.74 SN25α",
        )
        assertEquals(
            SnapshotWords.Line(R.string.bittensor_convert_done_body, listOf("2 SN25α", "0.0056 TAO")),
            bittensorConvertWords("bittensor_convert_done_body", convert),
        )
        assertEquals(
            SnapshotWords.Line(R.string.bittensor_convert_fee_in_alpha, listOf("0.24 SN25α")),
            bittensorConvertWords("bittensor_convert_fee_in_alpha", convert),
        )
        assertEquals(
            SnapshotWords.Line(R.string.bittensor_convert_remainder, listOf("3 SN25α")),
            bittensorConvertWords("bittensor_convert_remainder", convert),
        )
        assertEquals(
            SnapshotWords.Line(R.string.bittensor_convert_error_amount_low, listOf("0.74 SN25α")),
            bittensorConvertWords("bittensor_convert_error_amount_low", convert),
        )
        assertEquals(SnapshotWords.Line(R.string.done), bittensorConvertWords("done", convert))
        assertNull(bittensorConvertWords("", convert))
        assertNull(bittensorConvertWords("bittensor_convert_of_a_later_sdk", convert))
    }
}
