package com.bringyour.network.ui.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Whether a row offers "Route locally" is the sdk's rule
// (BlockAction.offersRouteLocal, sdk block_action_row_test.go); these pin what
// the app does with the sdk's answer.
class BlockActionSafetyRuleTest {
    private fun row(
        safetyRule: Boolean,
        offersRouteLocal: Boolean,
        overrideId: String? = null,
        hasRouteOverride: Boolean = false,
        hosts: List<String> = listOf("a.unrecognized.test"),
        ips: List<String> = listOf("192.0.2.1"),
    ) = BlockActionUi(
        id = "row", timeMillis = 1, hosts = hosts, ips = ips,
        matchedHosts = emptyList(), matchedIps = emptyList(),
        hostBaseNames = emptyList(), block = true, local = false,
        hasBlockOverride = false, hasRouteOverride = hasRouteOverride,
        overrideId = overrideId, byteCount = 0,
        safetyRule = safetyRule, offersRouteLocal = offersRouteLocal,
    )

    @Test
    fun theOfferOpensANewRuleWithEveryHostValue() {
        val action = row(safetyRule = true, offersRouteLocal = true)
        val target = routeLocalEditorTarget(action, null)!!
        assertEquals(listOf("a.unrecognized.test", "192.0.2.1"), target.candidates)
        assertEquals(setOf("a.unrecognized.test", "192.0.2.1"), target.selected)
        assertNull(target.ruleId)
        // the sdk's bypass, which carries the allow the offer needs
        assertEquals("bypass", target.mode)
    }

    @Test
    fun noOfferNoEditor() {
        // a safety rule the sdk offers nothing for: routed locally already, a
        // reason no local rule is offered for, an override, or no host value
        val action = row(safetyRule = true, offersRouteLocal = false)
        assertTrue(action.safetyRule)
        assertNull(routeLocalEditorTarget(action, null))
        assertNull(routeLocalEditorTarget(row(safetyRule = false, offersRouteLocal = false), null))
    }

    @Test
    fun projectionKeepsTheSdkReadingThroughRowAndExitRefreshes() {
        var input = listOf(row(safetyRule = true, offersRouteLocal = true))
        var exits: Map<String, Set<String>> = emptyMap()
        val projection = BlockActionsProjection(
            readRows = { input },
            readExits = { exits },
            collapseHosts = { it },
        )
        val first = projection.refreshRows().single()
        assertTrue(first.safetyRule)
        assertTrue(first.offersRouteLocal)

        exits = mapOf("192.0.2.1" to setOf("exit"))
        val ticked = projection.refreshExits().single()
        assertEquals(listOf("exit"), ticked.exitShortIds)
        assertTrue(ticked.safetyRule)
        assertTrue(ticked.offersRouteLocal)

        // a rule now decides the same cluster, and the sdk stops offering
        input = listOf(
            row(safetyRule = true, offersRouteLocal = false, overrideId = "rule", hasRouteOverride = true)
        )
        val decided = projection.refreshRows().single()
        assertTrue(decided.safetyRule)
        assertFalse(decided.offersRouteLocal)
    }
}
