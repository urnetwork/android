package com.bringyour.network.ui.burner.actions

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The administrator sees levels alone. Only an explicit decision can copy an authenticated proposal. */
class BurnerGuidedPolicyTest {
    private val row = MailDnsRow("_dmarc.shop.example.", "TXT", "ok")
    private val zone = MailDnsZone("shop.example", "custom", "hidden", "", 1, listOf(row))
    private val token = "0123456789abcdef0123456789abcdef"
    private val open = """{"domain":"shop.example","guided_policy":"preview"}"""
    private val copy = """{"domain":"shop.example","guided_policy":"copy","accepted":true,"challenge":"$token"}"""
    private val result = """{"ok":true,"domain":"shop.example","current":"none","next":"quarantine","""
    private val offer = result + """"challenge":"$token"}"""
    private val record = "v=DMARC1; adkim=s; p=quarantine; rua=mailto:dmarc@example.test; pct=100;"
    private val approved = result + """"record":"$record"}"""

    @Test
    fun approvalCopiesOneExactTxtAndPreservesEveryOtherTag() = runBlocking {
        for (second in listOf(false, true)) {
            fun step(input: String) = if (second) input.replace("quarantine", "reject").replace("none", "quarantine") else input
            val messages = mutableListOf<String>()
            val clipboard = mutableListOf<String>()
            val source = GuidedPolicy(zone, { true }, { 0L }) { request, current ->
                assertTrue(current())
                messages += request
                if (request == open) step(offer) else step(approved)
            }
            val shown = requireNotNull(source.preview())
            assertEquals(step("p=none → p=quarantine"), shown.transition)
            assertEquals(row.owner, shown.owner)
            assertFalse(shown.toString().contains(token))
            assertEquals(listOf(open), messages)
            assertTrue(clipboard.isEmpty())
            assertTrue(source.copy(shown) { clipboard.add(it) })
            assertFalse(source.copy(shown) { clipboard.add(it) })
            assertEquals(listOf(open, copy), messages)
            assertEquals(listOf(step(record)), clipboard)
        }
    }

    @Test
    fun escapingAndTagSpacingDoNotChangeTheCopiedBytes() = runBlocking {
        val line = "v=DMARC1; P = QUARANTINE; ADKIM = S; rua=mailto:test&reports@example.test;"
        val source = GuidedPolicy(zone, { true }, { 0L }) { request, _ ->
            if (request == open) offer else approved.replace(record, line.replace("&", "\\u0026"))
        }
        val copied = mutableListOf<String>()
        val shown = requireNotNull(source.preview())
        assertTrue(source.copy(shown) { copied.add(it) })
        assertEquals(listOf(line), copied)
    }

    @Test
    fun incompleteEvidenceOrAnotherTargetNeverOffersAStep() = runBlocking {
        for (bad in listOf(
            null, "", """{"ok":false,"code":"unavailable"}""", approved,
            offer.replace("shop.", "other."), offer.replace("none", "reject"),
            offer.replace("none", "quarantine"), offer.replace("quarantine", "reject"),
            offer.replace(token, token.uppercase()), offer.replace(token, token.drop(1)),
            offer.replace("true", "false,\"ok\":true"), offer.dropLast(1) + ""","source":"private"}""",
        )) {
            val source = GuidedPolicy(zone, { true }, { 0L }) { request, _ ->
                assertEquals(open, request)
                bad
            }
            assertNull(source.preview())
        }
        for (blocked in listOf(
            zone.copy(kind = "scope"), zone.copy(departed = 1), zone.copy(management = "managed"),
            zone.copy(management = "leaving"), zone.copy(prompt = "ask_admin"), zone.copy(rows = emptyList()),
            zone.copy(rows = listOf(row, row)), zone.copy(rows = listOf(row.copy(type = "CNAME"))),
            zone.copy(rows = listOf(row.copy(owner = "_dmarc.other.example."))),
        )) {
            assertNull(GuidedPolicy(blocked, { true }, { 0L }) { _, _ -> error("ineligible") }.preview())
        }
    }

    @Test
    fun changedOrMalformedRepliesConsumeTheReviewWithoutCopying() = runBlocking {
        for (bad in listOf(
            null, "", offer, approved.replace("shop.", "other."), approved.replace("true", "false"),
            approved.replace("none", "quarantine"), approved.replace("quarantine", "reject"),
            approved.replace(record, ""), approved.replace(record, "v=DMARC1; p=reject"),
            approved.replace(record, "p=quarantine; adkim=s"), approved.replace("DMARC1", "dmarc1"),
            approved.replace("adkim=s;", ""), approved.replace("adkim=s", "adkim=r"),
            approved.replace(record, record.padEnd(256)), approved.replace(record, record + "P=none;"),
            approved.replace(record, "v=DMARC1; p=quarantine;\\nrua=x"),
        )) {
            val source = GuidedPolicy(zone, { true }, { 0L }) { request, _ -> if (request == open) offer else bad }
            val shown = requireNotNull(source.preview())
            repeat(2) { assertFalse(source.copy(shown) { error("malformed answer") }) }
        }
    }

    @Test
    fun withdrawnOnIdleExpiryAndCancellationWithoutInteraction() = runBlocking {
        assertEquals(300_000L, BurnerRecordSettings.default().guidedDisplayMillis)
        for (cancel in listOf(true, false)) {
            var now = 10L
            val source = GuidedPolicy(zone, { true }, { now }, lifetime = 10L) { request, _ ->
                assertEquals(open, request)
                now = 14L
                offer
            }
            val views = mutableListOf<GuidedPolicy.Step?>()
            val stop = CancellationException("left screen")
            try {
                source.present({ views.add(it) }) { left ->
                    assertEquals(6L, left)
                    assertTrue(source.current(requireNotNull(views.single())))
                    if (cancel) throw stop
                    now += left
                    assertFalse(source.current(requireNotNull(views.single())))
                }
                assertFalse(cancel)
            } catch (cancelled: CancellationException) {
                assertTrue(cancelled === stop)
            }
            assertEquals(2, views.size)
            assertNull(views.last())
            assertFalse(source.copy(requireNotNull(views.first())) { error("retired") })
        }
    }

    @Test
    fun latePreviewClickAndReplyNeverReachTheClipboard() = runBlocking {
        var now = 0L
        var until = 10L
        val source = GuidedPolicy(zone, { true }, { now }, lifetime = 10L) { request, active ->
            now = until
            if (request == open) offer else {
                assertFalse(active())
                approved
            }
        }
        assertNull(source.preview())
        val first = requireNotNull(source.preview())
        now = 20L
        assertFalse(source.copy(first) { error("expired click") })
        until = now
        val second = requireNotNull(source.preview())
        until = 30L
        assertFalse(source.copy(second) { error("late reply") })
        until = 29L
        assertNull(source.preview())
    }

    @Test
    fun refreshIdentityLossOrClipboardFailureNeedsANewApproval() = runBlocking {
        var live = true
        var revoke = false
        val source = GuidedPolicy(zone, { live }, { 0L }) { request, _ ->
            if (request == open) offer else {
                if (revoke) live = false
                approved
            }
        }
        val first = requireNotNull(source.preview())
        val second = requireNotNull(source.preview())
        assertFalse(source.copy(first) { error("old review") })
        assertFalse(source.copy(GuidedPolicy.Step(row.owner, "none", "quarantine", 0L)) { error("new identity") })
        revoke = true
        assertFalse(source.copy(second) { error("signed out while checking") })
        assertNull(source.preview())
        live = true
        revoke = false
        assertFalse(source.copy(second) { error("restored") })
        val third = requireNotNull(source.preview())
        assertFalse(source.copy(third) { false })
        assertFalse(source.copy(third) { error("second attempt") })
    }
}
