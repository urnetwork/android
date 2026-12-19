package com.bringyour.network.ui.burner.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic native replies exercise the same one-visit review and copy path as the signed-in screen. */
class BurnerMailPolicyTest {
    private val host = "mta-sts.shop.example"
    private val owner = "mta-sts.team.root.example."
    private val alias = MailDnsRow(host + ".", "CNAME", "missing", want = owner)
    private val marker = MailDnsRow("_" + host + ".", "CNAME", "missing", want = "_" + owner)
    private val zone = MailDnsZone("shop.example", "custom", "fix", "", 1, listOf(alias, marker))
    private val addresses = listOf(
        MailDnsRow(alias.owner, "A", "missing", want = "192.0.2.11"),
        MailDnsRow(alias.owner, "AAAA", "missing", want = "2001:db8::11"),
    )
    private val strictZone = zone.copy(rows = addresses + marker)
    private val challenge = "deaf00112233445566778899aabbccdd"
    private val disclosure = "Weak mode points this host into URnetwork's zone by CNAME. CAA discovery " +
        "follows the CNAME, so URnetwork could publish a CAA record there admitting its own certificate authority " +
        "account and obtain certificates for this host."
    private val approved = """{"ok":true,"domain":"shop.example","state":"approved","host":"$host","owner":"$owner"}"""
    private val strict = approved.replace("approved", "strict")
    private val review = approved.replace("approved", "review").dropLast(1) +
        ""","challenge":"$challenge","disclosure":"$disclosure"}"""
    private val preview = """{"domain":"shop.example","mail_policy":"preview"}"""
    private val accept = """{"domain":"shop.example","mail_policy":"accept","accepted":true,"host":"$host","owner":"$owner","challenge":"$challenge"}"""

    @Test
    fun onlyTheVisibleHostCanBeApprovedOnceAndDelegationNeedsAnotherRead() = runBlocking {
        val sent = mutableListOf<String>()
        var answer = review
        val check = MailPolicyCheck(zone, { true }) { request, visible ->
            assertTrue(visible())
            sent += request
            answer
        }
        val shown = requireNotNull(check.preview())
        assertEquals(listOf(preview), sent)
        assertEquals(host, shown.host)
        assertEquals(owner, shown.owner)
        assertFalse(shown.ready)
        assertFalse(shown.toString().contains(challenge))
        assertFalse(zone.canCopy(alias, shown))
        assertFalse(check.recheck(zone))
        assertFalse(check.accept(check.View(host, owner, "review")))
        answer = approved
        assertTrue(check.accept(shown))
        assertFalse(check.accept(shown))
        assertFalse(check.recheck(zone))
        assertEquals(listOf(preview, accept), sent)
        val fresh = requireNotNull(check.preview())
        assertTrue(fresh.ready)
        assertFalse(check.accept(fresh))
        assertTrue(zone.canCopy(alias, fresh))
        assertFalse(zone.copy().canCopy(alias, fresh))
        assertFalse(zone.canCopy(alias, check.View(host, owner, "approved")))
        assertFalse(check.recheck(zone.copy()))
        assertTrue(check.recheck(zone))
        val copy = MailDomainChange(true, zone.domain, records = zone.rows)
        assertTrue(check.permits(copy))
        assertFalse(check.permits(copy.copy(records = listOf(alias.copy(want = "other.example."), marker))))
        assertFalse(check.permits(copy.copy(domain = "else.example")))
        answer = review
        assertFalse(check.recheck(zone))
        assertFalse(check.permits(copy))
        assertFalse(zone.canCopy(alias, fresh))
        assertEquals(listOf(preview, accept, preview, preview, preview), sent)
    }

    @Test
    fun pausedReplacedOrSupersededViewsCannotSendTheChallenge() = runBlocking {
        var live = true
        val sent = mutableListOf<String>()
        val check = MailPolicyCheck(zone, { live }) { message, _ -> sent += message; review }
        val before = requireNotNull(check.preview())
        val now = requireNotNull(check.preview())
        assertFalse(check.accept(before))
        val another = MailPolicyCheck(zone, { true }) { _, _ -> review }
        requireNotNull(another.preview())
        assertFalse(another.accept(now))
        live = false
        assertFalse(check.accept(now))
        live = true
        assertFalse(check.accept(now))
        assertEquals(listOf(preview, preview), sent)
        val lost = MailPolicyCheck(zone, { live }) { message, visible ->
            if (message == accept) live = false
            if (visible()) review else approved
        }
        assertFalse(lost.accept(requireNotNull(lost.preview())))
        assertNull(lost.preview())
    }

    @Test
    fun equalVersionRefreshWithdrawsTheOldReviewAndTheNewReadCanCopy() = runBlocking {
        val initial = MailRecordRead(MailDnsSnapshot(9, listOf(zone), emptyList(), false))
        var publication = initial
        var sent = 0
        val stale = MailPolicyCheck(zone, { publication === initial }) { _, _ ->
            sent++
            review
        }
        val shown = requireNotNull(stale.preview())
        val replacement = zone.copy()
        val next = MailRecordRead(MailDnsSnapshot(9, listOf(replacement), emptyList(), false))
        assertEquals(initial.snapshot, next.snapshot)
        publication = next
        assertFalse(stale.accept(shown))
        assertEquals(1, sent)
        val latest = MailPolicyCheck(replacement, { publication === next }) { _, _ -> approved }
        val proof = requireNotNull(latest.preview())
        assertTrue(replacement.canCopy(alias, proof))
        assertTrue(latest.recheck(replacement))
        val copy = MailDomainChange(true, zone.domain, records = replacement.rows)
        assertTrue(latest.permits(copy))
        publication = MailRecordRead(next.snapshot)
        assertFalse(latest.permits(copy))
    }

    @Test
    fun neverSubstituteAnOldReaderAnotherOwnerOrAnotherMode() = runBlocking {
        for (bad in listOf(
            null, "", """{"ok":true,"domain":"shop.example"}""", strict,
            review.replace("shop.example", "other.example"),
            review.replace(host, host + "."),
            review.replace("team.root", "wrong.root"),
            review.replace("review", "approved"),
            review.replace(challenge, challenge.uppercase()),
            review.replace(challenge, challenge.dropLast(1)),
            review.replace(disclosure, "Approve"),
            review.replace("true", "false"),
            review.replace("true", "false,\"ok\":true"),
            approved.replace("approved", "pending"),
            approved.dropLast(1) + ""","challenge":""}""",
        )) {
            val check = MailPolicyCheck(zone, { true }) { _, _ -> bad }
            assertNull(check.preview())
            assertFalse(check.recheck(zone))
            val refused = MailPolicyCheck(zone, { true }) { message, _ -> if (message == preview) review else bad }
            val view = requireNotNull(refused.preview())
            assertFalse(refused.accept(view))
            assertFalse(refused.accept(view))
        }
        for (stale in listOf(zone.copy(departed = 1), zone.copy(prompt = "ask_admin"), zone.copy(kind = "label"))) {
            val denied = MailPolicyCheck(stale, { true }) { _, _ -> error("not a current custom administrator") }
            assertNull(denied.preview())
        }
    }

    @Test
    fun strictNeedsBothCurrentAddressesAndNeverOffersWeakApproval() = runBlocking {
        val check = MailPolicyCheck(strictZone, { true }) { message, _ ->
            assertEquals(preview, message)
            strict
        }
        val shown = requireNotNull(check.preview())
        assertTrue(shown.ready)
        assertFalse(check.accept(shown))
        assertTrue(check.recheck(strictZone))
        assertTrue(check.permits(MailDomainChange(true, zone.domain, records = strictZone.rows)))
        assertFalse(check.permits(MailDomainChange(true, zone.domain, records = zone.rows)))
        for (wrong in listOf(
            addresses.drop(1) + marker, addresses + marker + alias, addresses,
            addresses.map { it.copy(want = "") } + marker, addresses + marker.copy(want = "_other.example."),
        )) {
            val stale = MailPolicyCheck(strictZone.copy(rows = wrong), { true }) { _, _ -> strict }
            assertNull(stale.preview())
        }
        val mismatch = MailPolicyCheck(strictZone, { true }) { _, _ -> approved }
        assertNull(mismatch.preview())
    }

    @Test
    fun cleanupMxAndDmarcRemainIndependentOfTheDelegation() {
        assertTrue(zone.copy(departed = 10).canCopy(alias, null))
        assertFalse(zone.canCopy(alias, null))
        val mx = MailDnsRow("shop.example.", "MX", "missing", want = "10 mx.team.root.example.")
        val dmarc = MailDnsRow("_dmarc.shop.example.", "TXT", "missing", want = "v=DMARC1; p=none")
        val independent = zone.copy(rows = zone.rows + mx + dmarc)
        assertTrue(independent.canCopy(mx, null))
        assertTrue(independent.canCopy(dmarc, null))
        assertFalse(independent.copy(prompt = "ask_admin").canCopy(dmarc, null))
        for (action in MailDomainAction.entries) {
            val delegate = action == MailDomainAction.Delegate || action == MailDomainAction.DelegateDelivery
            assertEquals(delegate, action.delegates)
            assertFalse(domainRequest(zone.domain, action).contains("mail_policy"))
        }
    }
}
