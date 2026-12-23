package com.bringyour.network.ui.bot.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPickerTest {
    private val own = PickerRow(
        id = "local", name = "Gemma", price = "Local · free", privacy = "on this device", group = "On this device",
        local = true, free = true, own = true, tag = PickerTag(status = "No tag yet"),
        worker = PickerMember("local", "local", true),
    )
    private val pair = own.copy(
        id = "local+mentor:expert", free = false, own = false, acknowledge = true,
        mentor = PickerMember("expert", "none", true, disclosure = "OpenAI sees what it reviews"),
        tag = PickerTag(display = "3.2× · projected", projected = true, recommended = true),
    )

    @Test
    fun onlyDeclaredPairRolesAreSelectable() {
        assertTrue(pair.enabled)
        assertTrue(pair.copy(id = "local+fallback:expert").enabled)
        assertFalse(pair.copy(id = "local+review:expert").enabled)
        assertFalse(pair.copy(id = "local+reviewer:expert").enabled)
        assertFalse(pair.copy(id = "local+mentor:other").enabled)
        assertFalse(pair.copy(mentor = null).enabled)
        assertFalse(pair.copy(wholeTask = true).enabled)
        val managed = own.copy(id = "google-agent", worker = PickerMember("google-agent", "none", true), wholeTask = true)
        assertTrue(managed.enabled)
        assertFalse(managed.copy(id = "google-agent+review:expert").enabled)
        assertFalse(own.copy(wholeTask = true, id = "attached+" + "a".repeat(64)).enabled)
    }

    @Test
    fun everyProjectedBadgeUsesTheDeviceLanguage() {
        val qualified = "3.2× · prognostiziert"
        assertEquals(qualified, pair.badgeText("prognostiziert"))
        val number = pair.copy(tag = pair.tag.copy(display = "3.2×"))
        assertEquals(qualified, number.badgeText("prognostiziert"))
        val measured = number.copy(tag = number.tag.copy(projected = false))
        assertEquals("3.2×", measured.badgeText("prognostiziert"))
        assertEquals("Unavailable", pair.copy(disabled = "Unavailable").badgeText("prognostiziert"))
    }
}
