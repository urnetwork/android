package com.bringyour.network.ui.bot.providers

import com.bringyour.network.sidecar.SidecarHostEvent
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderReviewTest {
    private val revision = "ab".repeat(32)
    private val replacement = "cd".repeat(32)
    private val data = """{
        "can_answer":true,
        "verified_hardware":["Chutes"],
        "providers":[
            {"provider":"engy","state":"in_use","open":false,"revision":0,"count":0,"overrun_nano_usd":0},
            {"provider":"saygm","state":"in_use","open":true,"revision":7,"count":1,"overrun_nano_usd":1950000000,
             "stop_preview":{"policy_revision":"$revision","models":["saygm-glm-5.2-high","saygm-glm-5.2-low"],
             "moves":[{"model":"saygm-glm-5.2-high","destination":"engy"},{"model":"saygm-glm-5.2-low","destination":null}]}}
        ],
        "overruns":[{"charge_id":"00000000-0000-4000-8000-000000000001","provider":3,"provider_slug":"saygm",
            "agent_name":{"text":"build-helper","trust":"plain"},"catalog_id":"deepseek-r2",
            "declared_id":"deepseek-v4.1-flash","binding_budget":"agent_day","amount_nano_usd":2000000000,
            "overrun_nano_usd":1950000000,"settle_time_ms":1797436800000}]
    }"""
    private val preview = StopPreview(
        revision, setOf("saygm-glm-5.2-high", "saygm-glm-5.2-low"),
        listOf(ProviderMove("saygm-glm-5.2-high", "Engy"), ProviderMove("saygm-glm-5.2-low", null)),
    )
    private fun read(json: String = data, personal: Boolean = false): ProviderReview =
        readProviders("binding", personal, { true }, { json }, { error("unexpected cursor") })

    private val review = read()
    private val provider = review.pending().single()

    @Test
    fun aSingleHandleConsumesItsOwnDisplayedPolicyAndNoSupersededRead() {
        val writes = mutableListOf<Pair<String, String>>()
        var wire = data
        var live = true
        lateinit var source: ProviderController
        source = ProviderController("binding", false, { live }, { wire }, { error("unexpected cursor") }) { id, choice ->
            // A change listener may immediately ask for a fresh copy, even before the SDK returns.
            assertNull(source.read())
            writes += id to choice
        }
        val first = checkNotNull(source.read())
        val second = checkNotNull(source.read())
        assertEquals(first, second)
        assertEquals(ProviderOutcome.REFUSED, source.answer(first, "saygm", ProviderChoice.STOP))
        assertEquals(ProviderOutcome.ACCEPTED, source.answer(second, "saygm", ProviderChoice.STOP))
        assertEquals(ProviderOutcome.REFUSED, source.answer(second, "saygm", ProviderChoice.STOP))
        val beforeFailure = checkNotNull(source.read())
        wire = "{}"
        assertNull(source.read())
        assertEquals(ProviderOutcome.REFUSED, source.answer(beforeFailure, "saygm", ProviderChoice.KEEP))
        wire = data.replace("stop_preview", "unavailable")
        val noRoutes = checkNotNull(source.read())
        assertEquals(ProviderOutcome.REFUSED, source.answer(noRoutes, "saygm", ProviderChoice.STOP))
        val beforeSwitch = checkNotNull(source.read())
        live = false
        assertEquals(ProviderOutcome.REFUSED, source.answer(beforeSwitch, "saygm", ProviderChoice.KEEP))
        assertNull(source.read())
        assertEquals(listOf("saygm" to "stop"), writes)
    }

    @Test
    fun aPageCannotConfirmAChangedPolicyOrDispatchTwice() {
        var wire = data
        val writes = mutableListOf<Pair<String, String>>()
        val source = ProviderController("binding", false, { true }, { wire }, { error("unexpected cursor") }) { id, choice ->
            writes += id to choice
        }
        val pages = ProviderPages { work, done -> done(work()) }
        pages.bind(source)
        val first = pages.page as ProviderPage.Current
        wire = data.replace(revision, replacement)
        pages.answer(first, ProviderDecision(first.review, provider, ProviderChoice.STOP))
        val fresh = pages.page as ProviderPage.Current
        assertEquals(ProviderOutcome.REFUSED, fresh.result)
        assertTrue(writes.isEmpty())
        val decision = ProviderDecision(fresh.review, fresh.review.pending().single(), ProviderChoice.STOP)
        pages.answer(fresh, decision)
        pages.answer(fresh, decision)
        assertEquals(ProviderOutcome.ACCEPTED, (pages.page as ProviderPage.Current).result)
        assertEquals(listOf("saygm" to "stop"), writes)
    }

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
    fun repeatedOrStaleHintsNeverSupplyActionsOrACharge() {
        var live = true
        val source = Fake(review)
        val alerts = ProviderAlerts(4, "binding", { live }, source)
        val event = SidecarHostEvent("compute_overrun", mapOf("outcome" to "saygm", "amount" to "invented"), 4)
        assertNull(alerts.receive(event.copy(generation = 3)))
        assertNull(alerts.receive(event.copy(kind = "topic")))
        assertNull(alerts.receive(event.copy(fields = mapOf("outcome" to "unknown"))))
        val alert = checkNotNull(alerts.receive(event))
        assertFalse(alert.offerStop)
        assertNull(alerts.receive(event))
        assertNull(alerts.open(alert, true))
        val target = checkNotNull(alerts.open(alert, false))
        assertEquals(provider, target.row)
        assertNull(target.stop)
        assertNull(alerts.open(alert, false))
        assertTrue(source.sent.isEmpty())
        val member = read(data.replace("can_answer\":true", "can_answer\":false"))
        val previous = member.direct.last()
        assertNull(member.copy(direct = listOf(previous.copy(open = false))).notice(ProviderWake("binding", "saygm")))
        source.latest = member.copy(direct = listOf(previous.copy(revision = 9)))
        val second = checkNotNull(alerts.receive(event))
        assertFalse(second.offerStop)
        live = false
        assertNull(alerts.open(second, false))
        alerts.close()
        live = true
        assertNull(alerts.receive(event))
    }

    @Test
    fun aKeptProviderOffersOneStopPreviewEachUtcDay() {
        val charge = provider.charges.single()
        fun kept(revision: Long, seconds: Long) = review.copy(direct = listOf(provider.copy(
            revision = revision, state = ProviderState.KEPT, open = false, question = false,
            answered = ProviderAnswer("Ana", charge.at.minusSeconds(1)), sinceAnswer = 1,
            charges = listOf(charge.copy(at = charge.at.plusSeconds(seconds), id = "charge-$revision")),
        )))
        val source = Fake(kept(10, 0))
        val event = SidecarHostEvent("compute_overrun", mapOf("outcome" to "saygm"), 5)
        val alerts = ProviderAlerts(5, "binding", { true }, source)
        val first = checkNotNull(alerts.receive(event))
        assertTrue(first.offerStop)
        source.latest = kept(11, 1)
        assertNull(alerts.receive(event))
        source.latest = kept(12, 86400)
        val second = checkNotNull(alerts.receive(event))
        assertNull(alerts.open(first, true))
        val target = checkNotNull(alerts.open(second, true))
        assertEquals(ProviderChoice.STOP, target.stop?.choice)
        assertTrue(source.sent.isEmpty())
        assertNull(alerts.open(second, true))
    }

    @Test
    fun notificationTapsCarryOnlyALiveSingleUseReference() {
        var nonce = 0
        val routes = ProviderRoutes { (++nonce).toString() }
        val notice = checkNotNull(review.notice(ProviderWake("binding", "saygm")))
        val original = ProviderAlert(notice)
        val first = routes.keep(original).single()
        assertEquals("overrun/1", first)
        val again = ProviderAlert(notice.copy(again = true))
        val pair = routes.keep(again)
        assertEquals(listOf("overrun/2", "overrun/3"), pair)
        assertNull(routes.take(first))
        assertNull(routes.take("overrun/saygm"))
        val stop = checkNotNull(routes.take(pair.last()))
        assertTrue(stop.alert === again && stop.stop)
        assertNull(routes.take(pair.first()))
        assertNull(routes.take(pair.last()))
        val retired = routes.keep(original).single()
        routes.clear()
        assertNull(routes.take(retired))
        val member = ProviderAlert(notice.copy(access = ProviderAccess.MEMBER, again = true))
        assertFalse(checkNotNull(routes.take(routes.keep(member).single())).stop)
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
            data.replace(revision, ""),
            data.replace(revision, "xz".repeat(32)),
            data.replace(revision, revision.dropLast(1)),
            data.replace("saygm-glm-5.2-low", "saygm-a-low"),
            data.replace(""""saygm-glm-5.2-high","saygm-glm-5.2-low"""", """"saygm-glm-5.2-low","saygm-glm-5.2-high""""),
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
            second.replace(revision, replacement), second.replace("Chutes", "Unexpected"),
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
