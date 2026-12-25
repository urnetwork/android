package com.bringyour.network.ui.bot.models

import com.bringyour.network.R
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

    @Test
    fun aPhoneThatCouldNotBeCheckedIsNotSaidToRunNoModel() {
        assertEquals(R.string.models_local_none_unread, modelLocalNoneWords("unread"))
        assertEquals(R.string.models_local_none, modelLocalNoneWords("unsupported"))
        assertEquals(R.string.models_local_none, modelLocalNoneWords("engine_missing"))
        assertEquals(R.string.models_pull_absent, modelFileErrorWords("download_absent"))
    }

    // T4: a cause that this build doesn't know is said as one that couldn't be read
    @Test
    fun whyAPersonHasNoModel() {
        assertEquals(R.string.model_none_yet, noModelWords("none_yet"))
        assertEquals(R.string.model_none_network_rules, noModelWords("network_rules"))
        assertEquals(R.string.model_none_own_settings, noModelWords("own_settings"))
        assertEquals(R.string.model_none_unread, noModelWords("unread"))
        assertEquals(R.string.model_none_unread, noModelWords("later"))
    }

    // T62: the places are read over again only where a rule's own codes at their end are others
    @Test
    fun thePlacesAreHeldUntilARulesOwnCodesChange() {
        val today = listOf("EU/EEA", "DE", "FR", "GB")
        val held = today + listOf("SU", "YU")
        for ((places, named, same) in listOf(
            Triple(held, 2, true),
            // both rules name both codes, and more places than there are here
            Triple(held, 9, true),
            Triple(today + listOf("AN", "YU"), 2, false),
            Triple(today + listOf("SU", "AN"), 2, false),
            Triple(today + "SU", 1, false),
            Triple(today, 0, false),
        )) {
            assertEquals("$places", if (same) held else null, heldPlaces(held, places.size, { places[it.toInt()] }, named))
        }
        assertEquals(null, heldPlaces(null, 0, { error("nothing to read") }, 0))
        assertEquals(today, heldPlaces(today, today.size, { error("only the end is read") }, 0))
    }
}
