package com.bringyour.network.ui.settings.networkdisclosures

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkDisclosuresTest {
    private val signer = "9d21c009-5550-4baf-bc52-c24d9fa0877f"
    private val json = """{"policy_version":18446744073709551615,"locale":"fr-CA","disclosures":[
        {"id":"support:urnetwork","version":4294967295,"revision":4294967294,"locale":"fr",
        "label_text":"Service","asks_text":"Avant envoi","summary":"Message partagé",
        "exposed":["Texte","Pièces jointes"],"private":["Clés"]}]}"""
    private val policy get() = readNetworkDisclosurePolicy(json, "fr-CA")

    private class Source(var policy: NetworkDisclosurePolicy) : NetworkDisclosureSource {
        var authorized = true
        var actorCurrent = true
        var policyCurrent = true
        var opens = 0
        val locales = mutableListOf<String>()
        val calls = mutableListOf<Pair<NetworkDisclosurePolicy, NetworkDisclosure>>()
        var outcome = NetworkDisclosureOutcome.Saved
        var afterRead: () -> Unit = {}
        var duringPreflight: () -> Unit = {}
        var afterCall: () -> Unit = {}
        var lostResponse = false
        override fun current() = actorCurrent
        override fun open(locale: String): NetworkDisclosureReview {
            opens++
            locales += locale
            check(authorized)
            val captured = policy
            afterRead()
            return object : NetworkDisclosureReview {
                override val policy = captured
                override fun stillCurrent(): Boolean {
                    duringPreflight()
                    return policyCurrent && authorized && policy === this@Source.policy
                }
                override fun acknowledge(shown: NetworkDisclosure, active: () -> Boolean): NetworkDisclosureOutcome {
                    if (!active()) return NetworkDisclosureOutcome.Refused
                    calls += policy to shown
                    afterCall()
                    if (lostResponse) error("lost response")
                    return outcome
                }
            }
        }
    }

    private fun TestScope.model(source: Source, route: () -> Boolean = { true }, owner: CoroutineScope = this) =
        NetworkDisclosuresModel(owner, StandardTestDispatcher(testScheduler), source, "fr-CA", route)

    private fun TestScope.load(model: NetworkDisclosuresModel): NetworkDisclosuresState.ListPage {
        model.refresh()
        runCurrent()
        return model.state.value as NetworkDisclosuresState.ListPage
    }

    private fun TestScope.select(model: NetworkDisclosuresModel, list: NetworkDisclosuresState.ListPage): NetworkDisclosuresState.Detail {
        model.select(list, list.policy.disclosures.single())
        runCurrent()
        return model.state.value as NetworkDisclosuresState.Detail
    }

    private fun TestScope.prompt(model: NetworkDisclosuresModel, list: NetworkDisclosuresState.ListPage): NetworkDisclosuresState.Detail {
        model.requestConfirmation(select(model, list))
        runCurrent()
        return model.state.value as NetworkDisclosuresState.Detail
    }

    @Test fun settingsTapRequiresTheSameAuthorizedReviewAndNeverAcknowledges() = runTest {
        val source = Source(policy)
        val opening = NetworkDisclosureOpening()
        var change: () -> Unit = {}
        var closes = 0
        assertTrue(opening.observe { changed -> change = changed; AutoCloseable { closes++ } })
        var tap: (() -> Unit)? = null
        source.authorized = false
        val accepted = async {
            opening.awaitTap(source, emptyFlow(), "fr-CA", StandardTestDispatcher(testScheduler),
                NetworkDisclosureSettings(), { true }) { tap = it }
        }
        runCurrent()
        assertNull(tap)
        source.authorized = true
        change()
        runCurrent()
        val oldTap = checkNotNull(tap)
        source.policy = policy
        oldTap()
        runCurrent()
        assertFalse(accepted.isCompleted)
        oldTap()
        runCurrent()
        assertFalse(accepted.isCompleted)
        checkNotNull(tap).invoke()
        runCurrent()
        assertTrue(accepted.await())
        assertTrue(source.calls.isEmpty())
        assertTrue(opening.current())
        assertEquals(0, closes)
        opening.close()
        opening.close()
        assertFalse(opening.current())
        assertEquals(1, closes)
    }

    @Test fun departingSettingsDuringTapDropsTheSelection() = runTest {
        val source = Source(policy)
        val opening = NetworkDisclosureOpening()
        var visible = true
        var tap: (() -> Unit)? = null
        val accepted = async {
            opening.awaitTap(source, emptyFlow(), "fr-CA", StandardTestDispatcher(testScheduler),
                NetworkDisclosureSettings(), { visible }) { tap = it }
        }
        runCurrent()
        source.duringPreflight = { visible = false }
        checkNotNull(tap).invoke()
        runCurrent()
        assertFalse(accepted.await())
        assertTrue(source.calls.isEmpty())
        opening.close()
    }

    @Test fun observerRegistrationStopsAtActorLossAndClosesAcquiredSubscriptions() {
        for (loss in 0..3) {
            val registered = mutableListOf<String>()
            val closed = mutableListOf<String>()
            fun register(name: String): AutoCloseable {
                registered += name
                return AutoCloseable { closed += name }
            }
            val result = runCatching {
                observeNetworkDisclosureChanges({ registered.size < loss }, { register("account") }, { register("policy") })
            }
            assertEquals(listOf("account", "policy").take(loss), registered)
            assertEquals(loss == 3, result.isSuccess)
            result.getOrNull()?.close()
            assertEquals(registered.reversed(), closed)
        }
    }

    @Test fun readsNativePolicyAndWholeSelectedLocalizedText() {
        val row = policy.disclosures.single()
        assertEquals(ULong.MAX_VALUE, policy.version)
        assertEquals("fr", row.locale)
        assertEquals("Avant envoi", row.asksText)
        assertEquals("Message partagé", row.summary)
        assertEquals(listOf("Texte", "Pièces jointes"), row.exposed)
        assertEquals(listOf("Clés"), row.privateLines)
        assertEquals("en", readNetworkDisclosurePolicy(json.replace("\"fr\"", "\"en\""), "fr-CA").disclosures.single().locale)
        for (invalid in listOf(json.replace("fr-CA", "de"), json.replace("\"fr\"", "\"de\""),
            json.replace("4294967295", "4294967296"), json.replace("4294967294", "-1"),
            json.replace("18446744073709551615", "0"), json.replace("Message partagé", ""), json.replace("\"fr\"", "\"fr--bad\""))) {
            assertThrows(Exception::class.java) { readNetworkDisclosurePolicy(invalid, "fr-CA") }
        }
    }

    @Test fun verifiesSignerBeforeDisplayingAttribution() {
        fun withStatement(member: String, taken: Boolean): NetworkDisclosure {
            val value = """{"id":"support:urnetwork","version":4,"member_id":"$member","taken":$taken,"stands":$taken}"""
            return readNetworkDisclosurePolicy(json.replace("\"private\":[", "\"network\":$value,\"private\":["), "fr-CA").disclosures.single()
        }
        val valid = withStatement(signer, true).network!!
        assertTrue(valid.taken)
        assertEquals(signer, valid.memberId)
        assertThrows(Exception::class.java) { withStatement("", true) }
        assertThrows(Exception::class.java) { withStatement("00000000-0000-0000-0000-000000000000", true) }
        assertFalse(withStatement("unverified", false).network!!.taken)
    }

    @Test fun nativeEntitlementRequiredBeforeListOrActions() = runTest {
        val source = Source(policy).apply { authorized = false }
        val model = model(source)
        model.refresh()
        runCurrent()
        assertSame(NetworkDisclosuresState.Unavailable, model.state.value)
        assertTrue(source.calls.isEmpty())
    }

    @Test fun confirmsExactTuplePolicyAndReceiverOnce() = runTest {
        val source = Source(policy)
        val model = model(source)
        val list = load(model)
        val detail = select(model, list)
        model.confirm(detail)
        runCurrent()
        assertTrue(source.calls.isEmpty())
        model.requestConfirmation(detail)
        runCurrent()
        val confirmation = model.state.value as NetworkDisclosuresState.Detail
        model.confirm(confirmation)
        model.confirm(confirmation)
        model.refresh()
        runCurrent()
        val (document, row) = source.calls.single()
        assertSame(list.policy, document)
        assertSame(confirmation.shown, row)
        assertEquals(listOf("support:urnetwork", 4294967295L, 4294967294L, "fr"), listOf(row.id, row.version, row.revision, row.locale))
        assertEquals(listOf("fr-CA"), source.locales)
        assertEquals(NetworkDisclosureOutcome.Saved, (model.state.value as NetworkDisclosuresState.Result).outcome)
    }

    @Test fun cancelAndOldPromptCannotConfirmFreshList() = runTest {
        val source = Source(policy)
        val model = model(source)
        val old = prompt(model, load(model))
        assertTrue(model.back())
        model.confirm(old)
        val newList = load(model)
        model.select(old.list, old.shown)
        model.confirm(old)
        runCurrent()
        assertSame(newList, model.state.value)
        assertTrue(source.calls.isEmpty())
    }

    @Test fun policyChangeWithIdenticalTupleRefusesBeforeAck() = runTest {
        val source = Source(policy)
        val model = model(source)
        val old = prompt(model, load(model))
        source.policy = source.policy.copy(version = 3UL)
        model.confirm(old)
        runCurrent()
        assertEquals(NetworkDisclosureOutcome.Refused, (model.state.value as NetworkDisclosuresState.Result).outcome)
        assertTrue(source.calls.isEmpty())
    }

    @Test fun lostRoleRefusesBeforeCallingAck() = runTest {
        val source = Source(policy)
        val model = model(source)
        val old = prompt(model, load(model))
        source.authorized = false
        model.confirm(old)
        runCurrent()
        assertEquals(NetworkDisclosureOutcome.Refused, (model.state.value as NetworkDisclosuresState.Result).outcome)
        assertTrue(source.calls.isEmpty())
    }

    @Test fun actorLossDuringOpenDropsResult() = runTest {
        val source = Source(policy)
        source.afterRead = { source.actorCurrent = false }
        val model = model(source)
        model.refresh()
        runCurrent()
        assertSame(NetworkDisclosuresState.Unavailable, model.state.value)
    }

    @Test fun retiredRouteAndNewActorCannotReusePrompt() = runTest {
        val source = Source(policy)
        val model = model(source)
        val old = prompt(model, load(model))
        model.confirm(old)
        model.retire()
        val freshModel = model(source)
        load(freshModel)
        freshModel.confirm(old)
        runCurrent()
        assertTrue(source.calls.isEmpty())
        assertSame(NetworkDisclosuresState.Unavailable, model.state.value)
    }

    @Test fun departureBetweenPreflightAndAckPreventsWrite() = runTest {
        var onRoute = true
        val source = Source(policy)
        val model = model(source, { onRoute })
        val old = prompt(model, load(model))
        source.duringPreflight = { onRoute = false }
        model.confirm(old)
        runCurrent()
        assertSame(NetworkDisclosuresState.Unavailable, model.state.value)
        assertTrue(source.calls.isEmpty())
    }

    @Test fun actorChangeAfterAckCannotPublishResultToNewActor() = runTest {
        val source = Source(policy)
        val model = model(source)
        val old = prompt(model, load(model))
        source.afterCall = { source.actorCurrent = false }
        model.confirm(old)
        runCurrent()
        assertEquals(1, source.calls.size)
        assertSame(NetworkDisclosuresState.Unavailable, model.state.value)
    }

    @Test fun uncertainReplyNeedsFreshReadAndExplicitNewConfirmation() = runTest {
        val source = Source(policy).apply { lostResponse = true }
        val model = model(source)
        val old = prompt(model, load(model))
        model.confirm(old)
        runCurrent()
        assertEquals(NetworkDisclosureOutcome.Uncertain, (model.state.value as NetworkDisclosuresState.Result).outcome)
        model.confirm(old)
        assertEquals(1, source.opens)
        assertEquals(1, source.calls.size)
        val newPrompt = prompt(model, load(model))
        model.confirm(old)
        runCurrent()
        assertEquals(1, source.calls.size)
        source.lostResponse = false
        model.confirm(newPrompt)
        runCurrent()
        assertEquals(2, source.opens)
        assertEquals(2, source.calls.size)
    }

    @Test fun freshReadOfAcceptedVersionOffersNoSecondAck() = runTest {
        val source = Source(policy)
        val model = model(source)
        source.outcome = NetworkDisclosureOutcome.Uncertain
        model.confirm(prompt(model, load(model)))
        runCurrent()
        val row = source.policy.disclosures.single()
        val acknowledged = row.copy(network = NetworkAcknowledgment(row.id, row.version, signer, taken = true, stands = true))
        source.policy = source.policy.copy(disclosures = listOf(acknowledged))
        val read = select(model, load(model))
        model.requestConfirmation(read)
        model.confirm(read)
        runCurrent()
        assertSame(read, model.state.value)
        assertEquals(1, source.calls.size)
    }

    @Test fun newerStandingAcknowledgmentPreventsDowngradingButEarlierGraceCanBeUpdated() = runTest {
        val source = Source(policy)
        val row = policy.disclosures.single().copy(version = 4)
        val newer = NetworkAcknowledgment(row.id, 5, signer, taken = true, stands = true)
        source.policy = policy.copy(disclosures = listOf(row.copy(network = newer)))
        val model = model(source)
        val current = select(model, load(model))
        model.requestConfirmation(current)
        model.confirm(current)
        runCurrent()
        assertSame(current, model.state.value)
        assertTrue(source.calls.isEmpty())
        source.policy = policy.copy(disclosures = listOf(row.copy(network = newer.copy(version = 3, inGrace = true))))
        model.confirm(prompt(model, load(model)))
        runCurrent()
        assertEquals(4L, source.calls.single().second.version)
    }

    @Test fun liveNativeRefusalWithdrawsIdleDetailsAndPreventsOldPrompt() = runTest {
        val source = Source(policy)
        val model = model(source)
        val old = prompt(model, load(model))
        source.authorized = false
        model.revalidate()
        runCurrent()
        assertSame(NetworkDisclosuresState.Unavailable, model.state.value)
        model.confirm(old)
        runCurrent()
        assertTrue(source.calls.isEmpty())
    }

    @Test fun notificationBurstAndConfirmedTapNeverOverlapNativeProofs() = runBlocking {
        val executor = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
        val release = CountDownLatch(1)
        try {
            withTimeout(5_000) {
                val source = Source(policy)
                val model = NetworkDisclosuresModel(this, executor, source, "fr-CA") { true }
                model.refresh()
                val list = model.state.first { it is NetworkDisclosuresState.ListPage } as NetworkDisclosuresState.ListPage
                model.select(list, list.policy.disclosures.single())
                val detail = model.state.first { it is NetworkDisclosuresState.Detail } as NetworkDisclosuresState.Detail
                model.requestConfirmation(detail)
                val prompt = model.state.first { it is NetworkDisclosuresState.Detail && it.confirming } as NetworkDisclosuresState.Detail
                val entered = CompletableDeferred<Unit>()
                val calls = AtomicInteger()
                val simultaneous = AtomicInteger()
                val highest = AtomicInteger()
                source.duringPreflight = {
                    highest.accumulateAndGet(simultaneous.incrementAndGet(), ::maxOf)
                    if (calls.incrementAndGet() == 1) {
                        entered.complete(Unit)
                        check(release.await(3, TimeUnit.SECONDS))
                    }
                    simultaneous.decrementAndGet()
                }
                model.revalidate()
                entered.await()
                repeat(20) { model.revalidate() }
                model.confirm(prompt)
                delay(80)
                release.countDown()
                val result = model.state.first { it is NetworkDisclosuresState.Result } as NetworkDisclosuresState.Result
                assertEquals(NetworkDisclosureOutcome.Saved, result.outcome)
                assertEquals(1, highest.get())
                assertEquals(2, calls.get())
                assertEquals(1, source.calls.size)
            }
        } finally {
            release.countDown()
            executor.close()
        }
    }

    @Test fun classifiesOnlyDefiniteNativeRefusalsAsDeclined() {
        assertEquals(NetworkDisclosureOutcome.Refused, networkDisclosureFailure("disclosure_changed: the disclosure changed since it was shown; show its current text again"))
        assertEquals(NetworkDisclosureOutcome.Uncertain, networkDisclosureFailure("network disclosure acknowledgment outcome is uncertain. Reopen the network disclosures to check"))
        assertEquals(NetworkDisclosureOutcome.Uncertain, networkDisclosureFailure("transport failed"))
        assertEquals(NetworkDisclosureOutcome.Uncertain, networkDisclosureFailure(null))
    }
}
