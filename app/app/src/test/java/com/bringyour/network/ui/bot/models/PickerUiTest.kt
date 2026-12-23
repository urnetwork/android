package com.bringyour.network.ui.bot.models

import org.junit.Assert.assertEquals
import org.junit.Test

class PickerUiTest {
    // PickerViewModel.open gives the page of the same target again only while it is not done
    @Test
    fun aPickerIsDoneOnceItsPickIsSavedOrItsModelChosen() {
        assertEquals(false, PickerUi().isDone)
        assertEquals(true, PickerUi(saved = true).isDone)
        assertEquals(true, PickerUi(chosen = "engy/qwen3.8-27b").isDone)
    }
}
