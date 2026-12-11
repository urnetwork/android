package com.bringyour.network.ui.settings.approvals

import org.junit.Assert.*
import org.junit.Test

class PendingApprovalInventoryTest {
    private val id = "00000000-1111-2222-3333-000000000021"
    private val member = "00000000-1111-2222-3333-000000000022"
    private val device = "00000000-1111-2222-3333-000000000023"
    private fun group(status: String, vararg rows: String) =
        """{"status":"$status","items":[${rows.joinToString(",")}]}"""
    private val unavailable = group("unavailable")
    private val absent = group("not_applicable")
    private fun read(authority: String, record: String = unavailable, directory: String = unavailable) =
        pendingApprovalInventory("""{"authority":$authority,"record":$record,"directory":$directory}""")

    @Test fun verifiedAuthorityWithoutAnAdmissionCanBeShownWithPartialCoverage() {
        val card = """{"approval_id":"$id","kind":"admissions_near_cap","position":18446744073709551615,
            "details_status":"unavailable","decisions":["deny"]}"""
        val inventory = read(group("complete", card), directory = absent)
        val shown = inventory.authority!!.single()
        assertEquals(id, shown.id)
        assertEquals(ULong.MAX_VALUE, shown.position)
        assertEquals(listOf("deny"), shown.offered)
        assertTrue(shown.detailsUnavailable)
        assertEquals(DirectoryCoverage.NotApplicable, inventory.directory)
    }

    @Test fun authorityCanBeEmptyOrUnavailableIndependentlyOfDirectory() {
        val empty = read(group("complete"))
        assertEquals(emptyList<PendingApproval>(), empty.authority)
        assertEquals(DirectoryCoverage.Unavailable, empty.directory)
        val missing = read(unavailable, directory = absent)
        assertNull(missing.authority)
        assertEquals(DirectoryCoverage.NotApplicable, missing.directory)
    }

    @Test fun exactAdmissionIncludesSubjectOfferSafetyNumberAndProposal() {
        val number = "01234".repeat(12)
        val encoded = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        val card = """{"kind":"admission","approval_id":"$id","member_id":"$member","sidecar_id":"$device",
            "proposal_id":"$encoded","safety_number":"$number","raised_millis":25,"decisions":["approve","deny"]}"""
        val row = read(group("complete", card)).authority!!.single()
        assertEquals("00".repeat(32), row.proposal)
        assertEquals(25L, row.raisedMillis)
        assertEquals(List(3) { List(4) { "01234" }.joinToString(" ") }.joinToString("\n"), row.number)
        assertEquals(member, row.member)
        assertEquals(device, row.device)
        assertEquals(listOf("approve", "deny"), row.offered)
        assertNull(read(group("complete", card.replace(number, "0123"))).authority!!.single().number)
    }

    @Test fun partialUnknownOrContradictorySourcesNeverBecomeCleanEmptyQueues() {
        val row = """{"approval_id":"$id","kind":"admission","decisions":[]}"""
        listOf(
            { read(group("unavailable", row)) }, { read(group("complete", row, row)) },
            { read(group("complete"), record = group("complete")) },
            { read(group("complete"), record = group("unavailable", row)) },
            { read(group("complete"), directory = group("not_applicable", row)) },
            { read(group("unknown")) }, { read(group("complete"), directory = group("unknown")) },
            { read("""{"status":"complete"}""") },
            { pendingApprovalInventory("""{"authority":${group("complete")}}""") },
        ).forEach { invalid -> assertTrue(runCatching { invalid() }.isFailure) }
    }
}
