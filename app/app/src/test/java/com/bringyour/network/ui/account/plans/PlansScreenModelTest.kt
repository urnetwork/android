package com.bringyour.network.ui.account.plans

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A6 over a fake Plans(): every call is recorded and answered by the test,
 * and every answer reaches the model through the posted queue, as the main
 * thread would run it. Nothing here loads the sdk.
 */
class PlansScreenModelTest {

    private class FakePlans : PlansController {
        val calls = mutableListOf<String>()
        var told: PlansListener? = null
        private val plansAnswers = ArrayDeque<(PlanAnswer<PlansList>) -> Unit>()
        private val progresses = ArrayDeque<(PlanSignIn) -> Unit>()
        private val actAnswers = ArrayDeque<(PlanAnswer<Unit>) -> Unit>()

        override fun plans(answer: (PlanAnswer<PlansList>) -> Unit) {
            calls += "plans"
            plansAnswers.addLast(answer)
        }

        override fun connect(
            plan: Plan,
            shown: PlanSignInShown,
            progress: (PlanSignIn) -> Unit,
            answer: (PlanAnswer<Unit>) -> Unit,
        ) {
            calls += "connect:${plan.provider.id}:$shown"
            progresses.addLast(progress)
            actAnswers.addLast(answer)
        }

        override fun replace(
            plan: Plan,
            shown: PlanSignInShown,
            progress: (PlanSignIn) -> Unit,
            answer: (PlanAnswer<Unit>) -> Unit,
        ) {
            calls += "replace:${plan.provider.id}:$shown"
            progresses.addLast(progress)
            actAnswers.addLast(answer)
        }

        override fun disconnect(plan: Plan, answer: (PlanAnswer<Unit>) -> Unit) {
            calls += "disconnect:${plan.provider.id}"
            actAnswers.addLast(answer)
        }

        override fun cancelSignIn(provider: PlanProvider) {
            calls += "cancel:${provider.id}"
        }

        override fun setListener(listener: PlansListener?) {
            told = listener
        }

        override fun close() {
            calls += "close"
        }

        fun waitingPlans(): Int = plansAnswers.size

        fun answerPlans(read: PlanAnswer<PlansList>) = plansAnswers.removeFirst()(read)

        fun progress(signIn: PlanSignIn) = progresses.first()(signIn)

        fun answerAct(read: PlanAnswer<Unit>) {
            if (progresses.isNotEmpty()) progresses.removeFirst()
            actAnswers.removeFirst()(read)
        }
    }

    private val posted = ArrayDeque<() -> Unit>()
    private val model = PlansScreenModel(post = { posted += it })
    private val plans = FakePlans()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private fun disclosure(provider: PlanProvider, version: Long = 1) = PlanDisclosure(
        id = "plan:${provider.id}",
        version = version,
        revision = 0,
        locale = "en",
        summary = "Uses your own plan from your own devices.",
        exposed = listOf("Everything in the conversation goes to the company."),
        privateLines = listOf("URnetwork's servers never see your login."),
    )

    private fun plan(
        provider: PlanProvider,
        status: PlanStatus,
        account: String = "",
        gateway: List<PlanGatewaySwitch> = listOf(),
        version: Long = 1,
    ) = Plan(provider, status, account, gateway, disclosure(provider, version))

    private val chatgptNew = plan(PlanProvider.CHATGPT, PlanStatus.NotConnected)
    private val grokNew = plan(PlanProvider.GROK, PlanStatus.NotConnected)
    private val chatgptActive = plan(PlanProvider.CHATGPT, PlanStatus.Active, account = "person@example.com")
    private val grokActive = plan(PlanProvider.GROK, PlanStatus.Active, account = "@person")

    private fun shown(vararg list: Plan) {
        model.setTarget(plans)
        model.setVisible(true)
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(list.toList())))
        drain()
    }

    private fun shownWord(provider: PlanProvider, noticeShown: Boolean, version: Long = 1) =
        PlanSignInShown(noticeShown, "plan:${provider.id}", version, 0, "en")

    @Test
    fun theCurrentSdkNoticeMustBeReadBeforeContinuing() {
        shown(grokNew.copy(grokNotice = "First"))
        model.connect(PlanProvider.GROK)
        model.noticeRead()
        plans.told!!.onPlansChanged()
        drain()
        assertEquals(1, plans.waitingPlans())
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(listOf(grokNew.copy(grokNotice = "Second")))))
        drain()
        model.disclosureAccepted()
        assertEquals(PlanStep.Notice(PlanProvider.GROK, PlanAct.CONNECT, "Second"), model.ui.step)
        assertEquals(listOf("plans", "plans"), plans.calls)
        model.noticeRead()
        model.disclosureAccepted()
        val latest = shownWord(PlanProvider.GROK, true).copy(grokNotice = "Second")
        assertEquals("connect:grok:$latest", plans.calls.last())
    }

    @Test
    fun theDisplayedLoginCannotBeReplacedUnderAnOpenDisconnectDialog() {
        shown(chatgptActive)
        model.disconnect(PlanProvider.CHATGPT)
        plans.told!!.onPlansChanged()
        drain()
        assertEquals(1, plans.waitingPlans())
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(listOf(chatgptActive.copy(account = "Another")))))
        drain()
        assertNull(model.ui.step)
        model.confirm()
        assertEquals(listOf("plans", "plans"), plans.calls)
    }

    @Test
    fun grokShowsItsNoticeBeforeAnythingElseAndSendsNothingUntilThePersonGoesOnPastBoth() {
        shown(chatgptNew, grokNew)
        model.connect(PlanProvider.GROK)
        assertEquals(PlanStep.Notice(PlanProvider.GROK, PlanAct.CONNECT), model.ui.step)
        assertEquals(listOf("plans"), plans.calls)
        model.noticeRead()
        assertEquals(
            PlanStep.Disclosure(PlanProvider.GROK, PlanAct.CONNECT, disclosure(PlanProvider.GROK), noticeShown = true),
            model.ui.step,
        )
        // the disclosure shows whole, and still nothing has gone
        assertEquals(listOf("plans"), plans.calls)
        model.disclosureAccepted()
        assertEquals("connect:grok:${shownWord(PlanProvider.GROK, noticeShown = true)}", plans.calls.last())
        assertEquals(PlanStep.Sending(PlanProvider.GROK, PlanAct.CONNECT, signIn = null), model.ui.step)
    }

    @Test
    fun chatgptShowsTheDisclosureBeforeConnectAndHasNoNotice() {
        shown(chatgptNew, grokNew)
        model.connect(PlanProvider.CHATGPT)
        assertEquals(
            PlanStep.Disclosure(PlanProvider.CHATGPT, PlanAct.CONNECT, disclosure(PlanProvider.CHATGPT), noticeShown = false),
            model.ui.step,
        )
        // a notice step that is not this one's is ignored
        model.noticeRead()
        assertEquals(listOf("plans"), plans.calls)
        model.disclosureAccepted()
        assertEquals(listOf("plans", "connect:chatgpt:${shownWord(PlanProvider.CHATGPT, noticeShown = false)}"), plans.calls)
    }

    @Test
    fun leavingBeforeTheDisclosureIsAcceptedSendsNothing() {
        shown(chatgptNew, grokNew)
        model.connect(PlanProvider.GROK)
        model.cancel()
        assertNull(model.ui.step)
        model.connect(PlanProvider.GROK)
        model.noticeRead()
        model.cancel()
        assertNull(model.ui.step)
        model.connect(PlanProvider.CHATGPT)
        model.cancel()
        assertNull(model.ui.step)
        // a step that is not showing cannot be answered
        model.disclosureAccepted()
        model.confirm()
        assertEquals(listOf("plans"), plans.calls)
    }

    @Test
    fun aDisclosureThatChangedWhileItShowedIsShownAgainBeforeAnySignIn() {
        shown(chatgptNew, grokNew)
        model.connect(PlanProvider.CHATGPT)
        plans.told!!.onPlansChanged()
        drain()
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(listOf(plan(PlanProvider.CHATGPT, PlanStatus.NotConnected, version = 2), grokNew))))
        drain()
        model.disclosureAccepted()
        // the newer text is on the screen now, and nothing went
        assertEquals(
            PlanStep.Disclosure(PlanProvider.CHATGPT, PlanAct.CONNECT, disclosure(PlanProvider.CHATGPT, version = 2), noticeShown = false),
            model.ui.step,
        )
        assertEquals(listOf("plans", "plans"), plans.calls)
        model.disclosureAccepted()
        assertEquals("connect:chatgpt:${shownWord(PlanProvider.CHATGPT, noticeShown = false, version = 2)}", plans.calls.last())
    }

    @Test
    fun aSignInShowsHowItGoesOnAndReadsThePlansAgainOnceDone() {
        shown(chatgptNew, grokNew)
        model.connect(PlanProvider.GROK)
        model.noticeRead()
        model.disclosureAccepted()
        val code = PlanSignIn.DeviceCode(code = "ABCD-EFGH", address = "example.com/device", expiresAtMillis = 1_797_000_900_000)
        plans.progress(code)
        drain()
        assertEquals(PlanStep.Sending(PlanProvider.GROK, PlanAct.CONNECT, code), model.ui.step)
        plans.answerAct(PlanAnswer.Done(Unit))
        drain()
        assertNull(model.ui.step)
        assertEquals("plans", plans.calls.last())
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(listOf(chatgptNew, grokActive))))
        drain()
        assertEquals(grokActive, model.plan(PlanProvider.GROK))

        model.connect(PlanProvider.CHATGPT)
        model.disclosureAccepted()
        plans.progress(PlanSignIn.Browser)
        drain()
        assertEquals(PlanStep.Sending(PlanProvider.CHATGPT, PlanAct.CONNECT, PlanSignIn.Browser), model.ui.step)
    }

    @Test
    fun leavingASignInStopsItAndDropsItsLateAnswer() {
        shown(chatgptNew, grokNew)
        model.connect(PlanProvider.CHATGPT)
        model.disclosureAccepted()
        plans.progress(PlanSignIn.Browser)
        drain()
        model.cancel()
        assertNull(model.ui.step)
        assertEquals("cancel:chatgpt", plans.calls[plans.calls.size - 2])
        assertEquals("plans", plans.calls.last())
        // the sdk's answer for the sign-in the person left shows nothing
        plans.answerAct(PlanAnswer.Refused("cancelled", "The sign-in was stopped."))
        drain()
        assertNull(model.ui.step)
    }

    @Test
    fun replaceAsksFirstThenGoesThroughTheSignInsSteps() {
        shown(chatgptActive, grokActive)
        model.replace(PlanProvider.GROK)
        assertEquals(PlanStep.Confirm(PlanProvider.GROK, PlanAct.REPLACE), model.ui.step)
        assertEquals(listOf("plans"), plans.calls)
        model.cancel()
        assertNull(model.ui.step)

        model.replace(PlanProvider.GROK)
        model.confirm()
        assertEquals(PlanStep.Notice(PlanProvider.GROK, PlanAct.REPLACE), model.ui.step)
        model.noticeRead()
        model.disclosureAccepted()
        assertEquals(listOf("plans", "replace:grok:${shownWord(PlanProvider.GROK, noticeShown = true)}"), plans.calls)

        plans.answerAct(PlanAnswer.Done(Unit))
        drain()
        model.replace(PlanProvider.CHATGPT)
        model.confirm()
        assertEquals(
            PlanStep.Disclosure(PlanProvider.CHATGPT, PlanAct.REPLACE, disclosure(PlanProvider.CHATGPT), noticeShown = false),
            model.ui.step,
        )
    }

    @Test
    fun disconnectAsksFirstAndIsSentOnlyOnConfirm() {
        shown(chatgptActive, grokNew)
        model.disconnect(PlanProvider.CHATGPT)
        assertEquals(PlanStep.Confirm(PlanProvider.CHATGPT, PlanAct.DISCONNECT), model.ui.step)
        assertEquals(listOf("plans"), plans.calls)
        model.confirm()
        assertEquals(listOf("plans", "disconnect:chatgpt"), plans.calls)
        assertEquals(PlanStep.Sending(PlanProvider.CHATGPT, PlanAct.DISCONNECT, signIn = null), model.ui.step)
        // a Disconnect on its way runs to its answer
        model.cancel()
        assertEquals(PlanStep.Sending(PlanProvider.CHATGPT, PlanAct.DISCONNECT, signIn = null), model.ui.step)
        plans.answerAct(PlanAnswer.Done(Unit))
        drain()
        assertNull(model.ui.step)
        assertEquals("plans", plans.calls.last())
    }

    @Test
    fun aRefusalsWordsShowAsTheSdkWroteThem() {
        shown(chatgptNew, grokNew)
        model.connect(PlanProvider.GROK)
        model.noticeRead()
        model.disclosureAccepted()
        plans.answerAct(PlanAnswer.Refused("plan_not_allowed", "xAI does not let this Grok plan's tier sign in here."))
        drain()
        assertEquals(
            PlanStep.Refused(
                PlanProvider.GROK,
                PlanAct.CONNECT,
                "plan_not_allowed",
                "xAI does not let this Grok plan's tier sign in here.",
            ),
            model.ui.step,
        )
        // no other act starts over a refusal still showing
        model.connect(PlanProvider.CHATGPT)
        assertTrue(model.ui.step is PlanStep.Refused)
        model.dismissRefusal()
        assertNull(model.ui.step)
    }

    @Test
    fun onlyTheActsAPlanOffersStart() {
        val off = plan(PlanProvider.CHATGPT, PlanStatus.Off)
        val waiting = plan(PlanProvider.GROK, PlanStatus.WaitingForCopy, account = "@person")
        shown(off, waiting)
        // a plan the policy turned off, with no login here, offers nothing
        model.connect(PlanProvider.CHATGPT)
        model.replace(PlanProvider.CHATGPT)
        model.disconnect(PlanProvider.CHATGPT)
        assertNull(model.ui.step)
        // a device waiting for its copy may sign in here, and has nothing yet to replace or end
        model.replace(PlanProvider.GROK)
        model.disconnect(PlanProvider.GROK)
        assertNull(model.ui.step)
        model.connect(PlanProvider.GROK)
        assertEquals(PlanStep.Notice(PlanProvider.GROK, PlanAct.CONNECT), model.ui.step)
        assertEquals(listOf("plans"), plans.calls)
    }

    @Test
    fun anActWhosePlanChangedUnderItGoesWithoutSending() {
        shown(chatgptActive, grokNew)
        model.disconnect(PlanProvider.CHATGPT)
        // another device ended the login meanwhile
        plans.told!!.onPlansChanged()
        drain()
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(listOf(chatgptNew, grokNew))))
        drain()
        model.confirm()
        assertNull(model.ui.step)
        assertEquals(listOf("plans", "plans"), plans.calls)
    }

    @Test
    fun comingDrawsNoPlansAndStartsNoAct() {
        model.setTarget(ComingPlansController())
        model.setVisible(true)
        drain()
        assertEquals(PlansPart.Coming, model.ui.plans)
        model.connect(PlanProvider.CHATGPT)
        model.replace(PlanProvider.GROK)
        model.disconnect(PlanProvider.GROK)
        assertNull(model.ui.step)
        assertNull(model.plan(PlanProvider.CHATGPT))
    }

    @Test
    fun theComingControllerRefusesEveryActWithoutReachingTheSdk() {
        val coming = ComingPlansController()
        val answers = mutableListOf<PlanAnswer<Unit>>()
        val shown = shownWord(PlanProvider.GROK, noticeShown = true)
        coming.connect(grokNew, shown, progress = { error("no sign-in starts") }) { answers += it }
        coming.replace(chatgptActive, shown, progress = { error("no sign-in starts") }) { answers += it }
        coming.disconnect(chatgptActive) { answers += it }
        assertEquals(List(3) { PlanAnswer.Refused(PLANS_NOT_BUILT, "") }, answers)
    }

    @Test
    fun aFailedReadSaysSoAndIsReadAgainOnRetry() {
        model.setTarget(plans)
        model.setVisible(true)
        plans.answerPlans(PlanAnswer.Refused("closed", "The sidecar is closed."))
        drain()
        assertEquals(PlansPart.Failed("The sidecar is closed."), model.ui.plans)
        model.retry()
        assertEquals(PlansPart.Loading, model.ui.plans)
        assertEquals(listOf("plans", "plans"), plans.calls)
    }

    @Test
    fun theListenerReadsAgainWhileTheScreenShowsAndOnceMoreAfterAReadInFlight() {
        shown(chatgptNew, grokNew)
        plans.told!!.onPlansChanged()
        plans.told!!.onPlansChanged()
        drain()
        // one read on its way, and one more after it
        assertEquals(1, plans.waitingPlans())
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(listOf(chatgptActive, grokNew))))
        drain()
        assertEquals(1, plans.waitingPlans())
        model.setVisible(false)
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(listOf(chatgptActive, grokNew))))
        drain()
        plans.told!!.onPlansChanged()
        drain()
        assertEquals(0, plans.waitingPlans())
        assertEquals(listOf("plans", "plans", "plans"), plans.calls)
    }

    @Test
    fun answersForAnEarlierTargetAreDropped() {
        model.setTarget(plans)
        model.setVisible(true)
        val next = FakePlans()
        model.setTarget(next)
        assertNull(plans.told)
        plans.answerPlans(PlanAnswer.Done(PlansList.Ready(listOf(chatgptActive))))
        drain()
        assertEquals(PlansPart.Loading, model.ui.plans)
        next.answerPlans(PlanAnswer.Done(PlansList.Coming))
        drain()
        assertEquals(PlansPart.Coming, model.ui.plans)
    }

    @Test
    fun anActNotYetSentLeavesWithThePlansItWasFor() {
        shown(chatgptActive, grokNew)
        model.replace(PlanProvider.CHATGPT)
        plans.told!!.onPlansChanged()
        drain()
        plans.answerPlans(PlanAnswer.Refused("closed", ""))
        drain()
        assertNull(model.ui.step)
    }

    @Test
    fun noStateOfTheScreenCanHoldALoginsToken() {
        // the seam's and the screen's types: none has a field a token or a
        // secret could be kept in, so none can show or log one
        val types = listOf(
            Plan::class.java,
            PlanStatus.Limited::class.java,
            PlanGatewaySwitch::class.java,
            PlanDisclosure::class.java,
            PlanSignIn.DeviceCode::class.java,
            PlanSignIn.ChangeAccount::class.java,
            PlanSignInShown::class.java,
            PlanAnswer.Done::class.java,
            PlanAnswer.Refused::class.java,
            PlansList.Ready::class.java,
            PlansPart.Ready::class.java,
            PlansPart.Failed::class.java,
            PlanStep.Confirm::class.java,
            PlanStep.Notice::class.java,
            PlanStep.Disclosure::class.java,
            PlanStep.Sending::class.java,
            PlanStep.Refused::class.java,
            PlansUi::class.java,
        )
        val secret = Regex("token|secret|refresh|bearer|password|credential|cookie|key", RegexOption.IGNORE_CASE)
        for (type in types) {
            for (field in type.declaredFields) {
                assertTrue("${type.simpleName}.${field.name}", !secret.containsMatchIn(field.name))
            }
        }
        // and a whole sign-in's states read as the person's words and names alone
        shown(chatgptNew, grokNew)
        model.connect(PlanProvider.GROK)
        val seen = mutableListOf(model.ui.toString())
        model.noticeRead()
        seen += model.ui.toString()
        model.disclosureAccepted()
        plans.progress(PlanSignIn.DeviceCode("ABCD-EFGH", "example.com/device", 1_797_000_900_000))
        drain()
        seen += model.ui.toString()
        assertTrue(seen.none { secret.containsMatchIn(it) })
    }
}
