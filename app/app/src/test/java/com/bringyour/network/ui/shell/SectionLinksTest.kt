package com.bringyour.network.ui.shell

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A section waits until it is taken, once, and nothing of its link waits with
 * it. Which addresses mean a section is the sdk's rule, a stand-in's here
 * (sidecar_shell_rules_test.go).
 */
class SectionLinksTest {
    private val sectionOf: (String) -> String = { if ("/app/" in it) it.substringAfter("/app/").substringBefore('?') else "" }

    @After
    fun forget() {
        SectionLinks.take()
    }

    @Test
    fun aSectionIsTakenOnce() {
        assertTrue(SectionLinks.deliver("https://ur.io/app/burner?email=someone", sectionOf))
        assertEquals("open_burner", SectionLinks.waiting.value)
        assertEquals("open_burner", SectionLinks.take())
        assertNull(SectionLinks.take())
        assertNull(SectionLinks.waiting.value)
    }

    @Test
    fun theLatestSectionWaits() {
        SectionLinks.deliver("https://ur.io/app/burner", sectionOf)
        SectionLinks.deliver("https://ur.io/app/bot", sectionOf)
        assertEquals("open_bot", SectionLinks.take())
    }

    @Test
    fun anotherLinkIsLeftToTheOthersAndForgetsNothing() {
        SectionLinks.deliver("https://ur.io/app/support", sectionOf)
        assertFalse(SectionLinks.deliver("https://ur.io/c?onboarding=connect", sectionOf))
        assertEquals("open_support", SectionLinks.waiting.value)
    }
}
