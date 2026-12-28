package com.bringyour.network.ui.bot.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A press on "See plans" while the sidecar is still opening (T63 to T67). */
class PlanAskedTest {
    private var now = 100L
    private val asked = PlanAsked<MutableList<String>> { now }

    private fun opened(): List<String> = mutableListOf<String>().also { asked.take()?.invoke(it) }

    @Test
    fun theLastSheetAskedForOpensOnce() {
        asked.ask { add("plans") }
        asked.ask { add("credits") }
        assertEquals(listOf("credits"), opened())
        assertEquals(emptyList<String>(), opened())
    }

    @Test
    fun aSheetAskedForLongAgoStaysClosed() {
        asked.ask { add("plans") }
        now += PlanAsked.KEPT_MILLIS
        assertEquals(listOf("plans"), opened())
        asked.ask { add("plans") }
        now += PlanAsked.KEPT_MILLIS + 1
        assertNull(asked.take())
        now -= PlanAsked.KEPT_MILLIS
        assertNull(asked.take())
    }
}
