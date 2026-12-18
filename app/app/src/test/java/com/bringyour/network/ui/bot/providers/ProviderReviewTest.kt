package com.bringyour.network.ui.bot.providers

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderReviewTest {
    private val data = """{
        "can_answer":true,
        "verified_hardware":["Chutes"],
        "providers":[
            {"provider":"engy","state":"in_use","open":false,"revision":0,"count":0,"overrun_nano_usd":0},
            {"provider":"saygm","state":"in_use","open":true,"revision":7,"count":1,"overrun_nano_usd":1950000000,
             "stop_preview":{"policy_revision":"policy-1","models":["saygm-glm-5.2-high","saygm-glm-5.2-low"],
             "moves":[{"model":"saygm-glm-5.2-high","destination":"engy"},{"model":"saygm-glm-5.2-low","destination":null}]}}
        ],
        "overruns":[{"charge_id":"00000000-0000-4000-8000-000000000001","provider":3,"provider_slug":"saygm",
            "agent_name":{"text":"build-helper","trust":"plain"},"catalog_id":"deepseek-r2",
            "declared_id":"deepseek-v4.1-flash","binding_budget":"agent_day","amount_nano_usd":2000000000,
            "overrun_nano_usd":1950000000,"settle_time_ms":1797436800000}]
    }"""
    private val preview = StopPreview(
        "policy-1", setOf("saygm-glm-5.2-high", "saygm-glm-5.2-low"),
        listOf(ProviderMove("saygm-glm-5.2-high", "Engy"), ProviderMove("saygm-glm-5.2-low", null)),
    )
    private fun read(json: String = data, personal: Boolean = false): ProviderReview =
        readProviders("binding", personal, { true }, { json }, { error("unexpected cursor") })

    private val review = read()
    private val provider = review.pending().single()

    private class Fake(var latest: ProviderReview?) : ProviderSource {
        val sent = mutableListOf<Pair<String, String>>()
        override fun read() = latest
        override fun answer(before: ProviderReview, id: String, choice: ProviderChoice): ProviderOutcome {
            check(before == latest)
            sent.add(id to choice.wire)
            return ProviderOutcome.ACCEPTED
        }
    }

    @Test
    fun chargesStayWholeAndAReplacementDoesNotConcealTheDeclaredModel() {
        val row = provider.charges.single()
        assertEquals("saygm", review.ordered().first().id)
        assertEquals(listOf("Chutes"), review.verifiedHardware)
        assertEquals("build-helper", row.agent)
        assertEquals("deepseek-r2", row.served)
        assertEquals("deepseek-v4.1-flash", row.declared)
        assertEquals("$2.00", providerMoney(row.chargedNanoUsd, Locale.US))
        assertEquals("$1.95", providerMoney(row.overNanoUsd, Locale.US))
        assertEquals("$0.05", providerMoney(row.reservedNanoUsd, Locale.US))
        assertEquals("$0.000000001", providerMoney(1, Locale.US))
        val marked = read(data.replace("plain", "marked"))
        assertNull(marked.pending().single().charges.single().agent)
    }

    @Test
    fun ownerAndPersonalAnswersRequireOneExactConfirmedChoice() {
        for (access in listOf(ProviderAccess.NETWORK_ADMIN, ProviderAccess.PERSONAL)) {
            val current = read(personal = access == ProviderAccess.PERSONAL)
            assertEquals(access, current.access)
            val source = Fake(current)
            val choice = ProviderDecision(current, provider, ProviderChoice.KEEP)
            assertTrue(source.sent.isEmpty())
            assertEquals(ProviderOutcome.ACCEPTED, choice.confirmed(source) { true })
            assertEquals(ProviderOutcome.REFUSED, choice.confirmed(source) { true })
            assertEquals(listOf("saygm" to "keep"), source.sent)
        }
        val member = read(data.replace("can_answer\":true", "can_answer\":false"))
        assertTrue(member.pending().isEmpty())
        assertNull(member.ordered().last().impact)
        assertTrue(member.direct.all { it.choices(member.access).isEmpty() })
        assertEquals(ProviderAccess.MEMBER, member.notice(ProviderWake("binding", "saygm"))?.access)
        assertNull(member.notice(ProviderWake("other", "saygm")))
        assertTrue(runCatching { readProviders("binding", false, { false }, { data }, { "" }) }.isFailure)
    }

    @Test
    fun missingModelDispositionsStillPermitKeepButNeverStop() {
        assertEquals(preview, provider.impact)
        for (invalid in listOf(
            data.replace("stop_preview", "other_preview"),
            data.replace("policy-1", ""),
            data.replace(",\"destination\":null", ""),
            data.replace(""""destination":"engy"""", """"destination":"unknown""""),
            data.replace(""""destination":"engy"""", """"destination":"saygm""""),
            data.replace("saygm-glm-5.2-low", "saygm-glm-5.2-high"),
            data.replace("saygm-glm-5.2-low", "engy-glm-5.2-low"),
            data.replace("saygm-glm-5.2-low", "saygm-glm-5.2"),
            data.replace(""""model":"saygm-glm-5.2-low"""", """"model":"saygm-glm-5.2-high""""),
        )) {
            val row = read(invalid).pending().single()
            assertNull(row.impact)
            assertEquals(listOf(ProviderChoice.KEEP), row.choices(ProviderAccess.NETWORK_ADMIN))
        }
    }

    @Test
    fun stopRequiresAllModelsExactlyOnceAndFreshDestinations() {
        val first = preview.moves.first()
        for (impact in listOf(
            null,
            preview.copy(moves = emptyList()),
            preview.copy(moves = listOf(first)),
            preview.copy(moves = listOf(first, first)),
            preview.copy(moves = preview.moves + ProviderMove("extra", "Engy")),
            preview.copy(moves = listOf(first.copy(destination = " "), preview.moves.last())),
            preview.copy(moves = listOf(first.copy(destination = "SayGM"), preview.moves.last())),
            preview.copy(policyRevision = ""),
        )) {
            assertFalse(ProviderChoice.STOP in provider.copy(impact = impact).choices(review.access))
        }
        for (change in listOf(
            provider.copy(revision = provider.revision + 1),
            provider.copy(impact = preview.copy(policyRevision = "updated")),
            provider.copy(impact = preview.copy(moves = listOf(first.copy(destination = null), preview.moves.last()))),
        )) {
            val changed = Fake(review.copy(direct = listOf(change)))
            val choice = ProviderDecision(review, provider, ProviderChoice.STOP)
            assertEquals(ProviderOutcome.REFUSED, choice.confirmed(changed) { true })
            assertTrue(changed.sent.isEmpty())
        }
        val source = Fake(review)
        assertEquals(ProviderOutcome.ACCEPTED, ProviderDecision(review, provider, ProviderChoice.STOP).confirmed(source) { true })
        assertEquals(listOf("saygm" to "stop"), source.sent)
    }

    @Test
    fun stoppedResumePausedAndOtherAdministratorAnswerSurviveReload() {
        val answer = """"open":false,"revision":8,"answer_time_ms":1797436790000,"answered_by_name":{"text":"Ana","trust":"plain"}"""
        fun answered(state: String) = read(
            data.replace(""""in_use","open":true,"revision":7""", """"$state",$answer"""),
        )
        val stopped = answered("stopped")
        val row = stopped.direct.last()
        assertEquals(listOf(ProviderChoice.RESUME), row.choices(stopped.access))
        val source = Fake(stopped)
        val old = ProviderDecision(review, provider, ProviderChoice.KEEP)
        assertEquals(ProviderOutcome.ALREADY_ANSWERED, old.confirmed(source) { true })
        assertTrue(source.sent.isEmpty())
        val resume = ProviderDecision(stopped, row, ProviderChoice.RESUME)
        assertEquals(ProviderOutcome.ACCEPTED, resume.confirmed(source) { true })
        assertEquals(listOf("saygm" to "resume"), source.sent)
        val paused = read(data.replace(""""in_use","open":true""", """"paused","open":true"""))
        assertEquals(listOf(ProviderChoice.KEEP, ProviderChoice.STOP), paused.pending().single().choices(paused.access))
        val kept = answered("kept")
        assertTrue(kept.pending().isEmpty())
        assertEquals(listOf(ProviderChoice.STOP), kept.direct.last().choices(kept.access))
        assertNull(kept.notice(ProviderWake("binding", "saygm")))
        val later = kept.copy(direct = listOf(kept.direct.last().copy(sinceAnswer = 3)))
        assertTrue(checkNotNull(later.notice(ProviderWake("binding", "saygm"))).again)
    }

    @Test
    fun cursorMustNotRepeatChangeRevisionDuplicateOrCrossBindings() {
        val page = data.trimEnd().dropLast(1) + ""","next_cursor":"next"}"""
        val second = data.replace("000000000001", "000000000002")
        val joined = readProviders("binding", false, { true }, { page }, {
            assertEquals("""{"cursor":"next"}""", it)
            second
        })
        assertEquals(2, joined.pending().single().charges.size)
        for (bad in listOf(
            page, data, second.replace("\"revision\":7", "\"revision\":8"), second.replace("saygm", "unknown"),
            second.replace("policy-1", "policy-2"), second.replace("Chutes", "Unexpected"),
        )) {
            assertTrue(runCatching { readProviders("binding", false, { true }, { page }, { bad }) }.isFailure)
        }
        var live = true
        assertTrue(runCatching {
            readProviders("binding", false, { live }, { page }, {
                live = false
                second
            })
        }.isFailure)
    }

    @Test
    fun aDeviceSwitchCancelsHeldReadsAndConfirmedButUndispatchedWrites() {
        val queue = mutableListOf<() -> Unit>()
        val pages = ProviderPages { work, completion -> queue.add { completion(work()) } }
        val source = Fake(review)
        pages.bind(source)
        queue.removeAt(0).invoke()
        val current = pages.page as ProviderPage.Current
        pages.answer(current, ProviderDecision(current.review, provider, ProviderChoice.STOP))
        pages.bind(null)
        queue.removeAt(0).invoke()
        assertEquals(ProviderPage.Loading, pages.page)
        assertTrue(source.sent.isEmpty())
    }
}
