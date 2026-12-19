package com.bringyour.network.ui.burner.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only the native history projection for the exact visible DNS rows may appear in B21. */
class BurnerRecordHistoryTest {
    private val now = 1_800_000_000_000L
    private val policy = MailDnsRow("_dmarc.shop.example.", "TXT", "ok")
    private val mx = MailDnsRow("shop.example.", "MX", "ok")
    private val zone = MailDnsZone("shop.example", "custom", "hidden", "", now, listOf(policy, mx))

    private fun event(action: String, row: MailDnsRow = mx, time: Long = now) =
        RecordHistory(row.owner, row.type, action, time)

    @Test
    fun aMemberCanSeeABriefFailureAndRecoveryBesideARepair() {
        val recovered = event("check.ok")
        val repair = event("repair", time = now - 1)
        val wrong = event("check.wrong", time = now - 2)
        val managed = event("step.quarantine", policy, now - 3)
        val current = zone.copy(history = listOf(recovered, repair, wrong, managed))
        assertEquals(listOf(recovered, repair, wrong), current.visibleHistory(false, now))
        assertEquals(current.history, current.visibleHistory(true, now))
        assertTrue(current.copy(departed = now).visibleHistory(true, now).isEmpty())
        assertTrue(zone.visibleHistory(false, now).isEmpty())
    }

    @Test
    fun weakeningIsOnlyVisibleToAnAdministratorForThisCustomPolicyTxt() {
        val warning = event("check.dmarc_weakened", policy)
        val changed = event("check.wrong", policy)
        val current = zone.copy(history = listOf(warning))
        assertTrue(current.visibleHistory(false, now).isEmpty())
        assertEquals(listOf(warning), current.visibleHistory(true, now))
        assertEquals(listOf(changed), zone.copy(history = listOf(changed)).visibleHistory(false, now))
        assertTrue(current.copy(kind = "label").visibleHistory(true, now).isEmpty())
        assertTrue(current.copy(prompt = "ask_admin").visibleHistory(true, now).isEmpty())
        for (row in listOf(mx, policy.copy(type = "CNAME"), policy.copy(owner = "_dmarc.other.example."))) {
            val wrong = zone.copy(rows = listOf(row), history = listOf(event(warning.action, row)))
            assertTrue(wrong.visibleHistory(true, now).isEmpty())
        }
    }

    @Test
    fun missingAmbiguousMalformedOrStaleEventsDoNotProduceLabels() {
        val valid = event("check.missing")
        val current = zone.copy(history = listOf(valid))
        assertTrue(current.copy(rows = listOf(policy)).visibleHistory(true, now).isEmpty())
        assertTrue(current.copy(rows = listOf(mx, mx)).visibleHistory(true, now).isEmpty())
        assertTrue(current.copy(checked = now - 1).visibleHistory(true, now).isEmpty())
        assertTrue(current.copy(history = listOf(valid, event("check.ok"))).visibleHistory(true, now).isEmpty())
        val cutoff = now - 30L * 24 * 60 * 60 * 1_000
        val old = valid.copy(time = cutoff)
        assertEquals(listOf(old), zone.copy(history = listOf(old)).visibleHistory(false, now))
        for (bad in listOf(
            valid.copy(time = 0), valid.copy(time = cutoff - 1), valid.copy(time = now + 1),
            valid.copy(type = "TXT"), valid.copy(owner = "else.example."), event("check"), event("check.OK"),
            event("check.missing.extra"), event("check.raw detail"), event("repair.changed"),
            event("other.none", policy), event("step.secret", policy), event("check.dmarc_weakened", mx),
        )) {
            assertTrue(zone.copy(history = listOf(bad)).visibleHistory(true, now).isEmpty())
        }
    }

    @Test
    fun aBusyRecordCannotDisplaceAnotherRecordsChecksOrAuditHistory() {
        val states = listOf("ok", "propagating", "missing", "wrong", "unreachable", "bogus", "by_design", "note")
        val checks = List(35) { i -> event("check." + states[i % states.size], time = now - 34 + i) }
        val separate = listOf(event("check.wrong", policy), event("repair", time = now - 100))
        val current = zone.copy(history = checks + separate)
        assertEquals(checks.takeLast(32) + separate, current.visibleHistory(false, now))
    }
}
