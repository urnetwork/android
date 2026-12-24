package com.bringyour.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which name of a ur.io/c link's query is a location, for which the app opens its "connect to a location" sheet. */
class LinkLocationTest {
    @Test
    fun aNameTheAppKnowsIsNeverALocation() {
        for (name in LINK_QUERY_NAMES + listOf("utm_source", "utm_campaign")) {
            assertNull(name, linkLocationName(listOf(name)))
            assertNull(name, linkLocationName(listOf(name.uppercase())))
        }
        // a campaign email's feedback link, whole
        assertNull(linkLocationName(listOf("onboarding", "r", "why", "t")))
        assertNull(linkLocationName(emptyList()))
        assertNull(linkLocationName(listOf("")))
    }

    @Test
    fun anyOtherNameIsTheLocation() {
        assertEquals("Germany", linkLocationName(listOf("Germany")))
        assertEquals("New York", linkLocationName(listOf("New+York=")))
        // with a page to open there, or a referral
        assertEquals("Germany", linkLocationName(listOf("target", "bonus", "Germany")))
    }
}
