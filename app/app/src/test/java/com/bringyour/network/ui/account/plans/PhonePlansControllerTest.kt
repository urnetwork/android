package com.bringyour.network.ui.account.plans

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhonePlansControllerTest {
    private val actions = mutableListOf<String>()
    private val queue = ArrayDeque<() -> Unit>()
    private var present = true
    private val notice = "SDK notice"
    private val terms = PlanDisclosure("plan:grok", 1, 2, "en", "Uses Grok", listOf("Turns"), listOf("Login"))
    private val initial = Plan(PlanProvider.GROK, PlanStatus.NotConnected, "", emptyList(), terms, notice)
    private val shown = PlanSignInShown(true, terms.id, terms.version, terms.revision, terms.locale, notice)
    private var plan = initial
    private var afterAck: () -> Unit = {}
    private val results = mutableListOf<PlanAnswer<Unit>>()
    private val source = object : PhonePlanSource {
        override fun current() = present
        override fun read() = PlansList.Ready(listOf(plan))
        override fun setListener(listener: PlansListener?) = Unit
        override fun acknowledge(shown: PlanDisclosure) {
            actions += "ack ${shown.revision}"
            afterAck()
        }
        override fun signIn(
            provider: PlanProvider,
            replace: Boolean,
            notice: String?,
            scheme: String?,
            session: PlanPhoneSession,
        ) {
            check(scheme == null && notice == this@PhonePlansControllerTest.notice)
            actions += if (replace) "replace" else "connect"
            val presentation = """{"id":"grok","url":"https://provider.example/enter","expires_at_ms":300,"user_code":"SAMPLE"}"""
            check(session.open(presentation).isEmpty())
        }
        override fun cancelSignIn(provider: PlanProvider) {
            actions += "cancel ${provider.id}"
        }
        override fun disconnect(provider: PlanProvider) {
            actions += "remove ${provider.id}"
        }
    }
    private val controller = PhonePlansController(source, null, { 1L }, { error("unregistered") }) { queue.add(it) }
    private val progress: (PlanSignIn) -> Unit = { step ->
        assertTrue(step is PlanSignIn.DeviceCode)
        actions += "present"
    }
    private val answer: (PlanAnswer<Unit>) -> Unit = { results.add(it) }

    private fun display() {
        controller.plans { assertEquals(PlanAnswer.Done(PlansList.Ready(listOf(plan))), it) }
        queue.removeFirst().invoke()
    }

    @Test
    fun anExactDisplayAndCurrentNoticeAreRequiredBeforeAnyAct() {
        display()
        for (bad in listOf(shown.copy(noticeShown = false), shown.copy(grokNotice = "Old"), shown.copy(disclosureRevision = 1))) {
            controller.connect(plan, bad, progress, answer)
            queue.removeFirst().invoke()
        }
        assertTrue(actions.isEmpty())
        assertTrue(results.all { it is PlanAnswer.Refused })
        controller.connect(plan, shown, progress, answer)
        queue.removeFirst().invoke()
        assertEquals(listOf("ack 2", "connect", "present"), actions)
        assertEquals(PlanAnswer.Done(Unit), results.last())
    }

    @Test
    fun aChangeWhileRecordingTheDisclosurePreventsSignIn() {
        display()
        afterAck = { plan = plan.copy(disclosure = terms.copy(revision = 3)) }
        controller.connect(plan, shown, progress, answer)
        queue.removeFirst().invoke()
        assertEquals(listOf("ack 2"), actions)
        assertTrue(results.single() is PlanAnswer.Refused)
    }

    @Test
    fun aCanceledAttemptCannotReopenOrCancelALaterOne() {
        display()
        controller.connect(plan, shown, progress, answer)
        controller.cancelSignIn(PlanProvider.GROK)
        queue.removeFirst().invoke()
        assertTrue(actions.isEmpty())
        controller.connect(plan, shown, progress, answer)
        queue.removeLast().invoke()
        assertTrue(results.all { it is PlanAnswer.Refused })
        queue.removeFirst().invoke()
        controller.connect(plan, shown, progress, answer)
        queue.removeFirst().invoke()
        assertEquals(listOf("cancel grok", "ack 2", "connect", "present"), actions)
    }

    @Test
    fun theConfirmedAccountCannotBeSwappedByALaterRead() {
        val first = plan.copy(account = "First", status = PlanStatus.Active)
        plan = first
        display()
        plan = first.copy(account = "Other")
        display()
        controller.disconnect(first, answer)
        queue.removeFirst().invoke()
        assertTrue(actions.isEmpty())
        assertTrue(results.single() is PlanAnswer.Refused)
        controller.replace(plan, shown, progress, answer)
        queue.removeFirst().invoke()
        assertEquals(listOf("ack 2", "replace", "present"), actions)
        controller.disconnect(plan, answer)
        queue.removeFirst().invoke()
        assertEquals("remove grok", actions.last())
    }

    @Test
    fun missingRegistrationOrReplacedOwnerLeavesThePhoneIdle() {
        val chat = terms.copy(id = "plan:chatgpt")
        plan = initial.copy(provider = PlanProvider.CHATGPT, disclosure = chat, grokNotice = null)
        display()
        controller.connect(plan, PlanSignInShown(false, chat.id, 1, 2, "en"), progress, answer)
        queue.removeFirst().invoke()
        plan = initial
        display()
        controller.connect(plan, shown, progress, answer)
        present = false
        queue.removeFirst().invoke()
        assertTrue(results.all { it is PlanAnswer.Refused })
        assertTrue(actions.isEmpty())
    }
}
