package com.bringyour.network.ui.account.plans

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The plans as read. */
internal sealed interface PlansPart {
    data object Loading : PlansPart

    // the read failed: the sdk's words for a person, "" where it gave none
    data class Failed(val message: String) : PlansPart

    // the sdk offers no Plans() yet: the screen is its coming state
    data object Coming : PlansPart

    data class Ready(val plans: List<Plan>) : PlansPart
}

/** What the person may do to a plan (DESIGN-UI A6). */
internal enum class PlanAct { CONNECT, REPLACE, DISCONNECT }

/** Where one act stands: the screen holds at most one at a time. */
internal sealed interface PlanStep {
    val provider: PlanProvider
    val act: PlanAct

    // Replace and Disconnect ask first; nothing is sent until the person confirms
    data class Confirm(override val provider: PlanProvider, override val act: PlanAct) : PlanStep

    // Grok's notice, before anything else of a sign-in (§30.5's 3)
    data class Notice(
        override val provider: PlanProvider,
        override val act: PlanAct,
        val text: String? = null,
    ) : PlanStep

    // the plan's disclosure, whole, before a sign-in (§30.5's 1, §30.13)
    data class Disclosure(
        override val provider: PlanProvider,
        override val act: PlanAct,
        val disclosure: PlanDisclosure,
        val noticeShown: Boolean,
        val grokNotice: String? = null,
    ) : PlanStep

    // the act is on its way; for a sign-in, how it goes on once the sdk said
    data class Sending(
        override val provider: PlanProvider,
        override val act: PlanAct,
        val signIn: PlanSignIn?,
    ) : PlanStep

    // the act did not take: the refusal's words, shown as the sdk wrote them
    data class Refused(
        override val provider: PlanProvider,
        override val act: PlanAct,
        val code: String,
        val message: String,
    ) : PlanStep
}

/** A6 as the person sees it. */
internal data class PlansUi(
    val plans: PlansPart = PlansPart.Loading,
    val step: PlanStep? = null,
)

/**
 * A6's state machine (DESIGN-UI A6, DESIGN-COMPUTE §30.5, §30.6, §30.10),
 * main-thread confined. ChatGPT and Grok each show Connect, or the account's
 * name, its limit and reset, the switches the person's computers reported
 * for other harnesses, Replace and Disconnect. A sign-in shows Grok's notice
 * first, then the plan's disclosure whole, and nothing is sent before the
 * person goes on past both; Replace and Disconnect ask first. A refusal's
 * words show as the sdk wrote them. [post] brings each answer to the main
 * thread; an answer for an earlier target, or for an act the person left,
 * is dropped.
 */
internal class PlansScreenModel(
    private val post: (() -> Unit) -> Unit,
) {
    var ui by mutableStateOf(PlansUi())
        private set

    private var controller: PlansController? = null
    private var visible = false
    private var generation = 0L
    private var actGeneration = 0L
    private var reading = false
    private var readAgain = false

    /** Told by Plans(): the plans are read again while the screen shows, else at its next appearance. */
    val listener = object : PlansListener {
        override fun onPlansChanged() = post {
            if (visible) read()
        }
    }

    fun setTarget(next: PlansController?) {
        if (next === controller) return
        cancelPendingSignIn()
        controller?.setListener(null)
        generation += 1
        actGeneration += 1
        reading = false
        readAgain = false
        controller = next
        ui = PlansUi()
        next?.setListener(listener)
        if (visible) read()
    }

    fun setVisible(next: Boolean) {
        if (visible == next) return
        visible = next
        if (next) read()
    }

    fun retry() {
        if (ui.plans is PlansPart.Failed) read()
    }

    /** The plan of provider as last read, null while the plans are not Ready. */
    fun plan(provider: PlanProvider): Plan? =
        (ui.plans as? PlansPart.Ready)?.plans?.firstOrNull { it.provider == provider }

    /** Starts a sign-in: Grok's notice first, else the disclosure; nothing is sent yet. */
    fun connect(provider: PlanProvider) {
        val plan = offering(provider, PlanAct.CONNECT) ?: return
        ui = ui.copy(step = firstSignInStep(plan, PlanAct.CONNECT))
    }

    /** Asks before a Replace. */
    fun replace(provider: PlanProvider) {
        offering(provider, PlanAct.REPLACE) ?: return
        ui = ui.copy(step = PlanStep.Confirm(provider, PlanAct.REPLACE))
    }

    /** Asks before a Disconnect. */
    fun disconnect(provider: PlanProvider) {
        offering(provider, PlanAct.DISCONNECT) ?: return
        ui = ui.copy(step = PlanStep.Confirm(provider, PlanAct.DISCONNECT))
    }

    /** The person confirmed: a Disconnect is sent, a Replace goes on to its sign-in's steps. */
    fun confirm() {
        val step = ui.step as? PlanStep.Confirm ?: return
        val plan = stillOffering(step) ?: return
        when (step.act) {
            PlanAct.REPLACE -> ui = ui.copy(step = firstSignInStep(plan, PlanAct.REPLACE))
            PlanAct.DISCONNECT -> sendDisconnect(step.provider)
            PlanAct.CONNECT -> ui = ui.copy(step = null)
        }
    }

    /** The person read Grok's notice and went on: the disclosure shows next, still with nothing sent. */
    fun noticeRead() {
        val step = ui.step as? PlanStep.Notice ?: return
        val plan = stillOffering(step) ?: return
        if (plan.grokNotice != step.text) {
            ui = ui.copy(step = firstSignInStep(plan, step.act))
            return
        }
        ui = ui.copy(step = PlanStep.Disclosure(step.provider, step.act, plan.disclosure, true, step.text))
    }

    /**
     * The person went on past the disclosure: the sign-in is sent, naming the
     * exact text they saw. A disclosure that changed while it showed is
     * shown again instead.
     */
    fun disclosureAccepted() {
        val step = ui.step as? PlanStep.Disclosure ?: return
        val opened = controller ?: return
        val plan = stillOffering(step) ?: return
        if (step.provider == PlanProvider.GROK && (!step.noticeShown || plan.grokNotice != step.grokNotice)) {
            ui = ui.copy(step = firstSignInStep(plan, step.act))
            return
        }
        if (plan.disclosure != step.disclosure) {
            ui = ui.copy(step = step.copy(disclosure = plan.disclosure))
            return
        }
        val disclosure = step.disclosure
        val shown = PlanSignInShown(
            noticeShown = step.noticeShown,
            disclosureId = disclosure.id,
            disclosureVersion = disclosure.version,
            disclosureRevision = disclosure.revision,
            disclosureLocale = disclosure.locale,
            grokNotice = step.grokNotice,
        )
        actGeneration += 1
        val asked = actGeneration
        ui = ui.copy(step = PlanStep.Sending(step.provider, step.act, signIn = null))
        val progress: (PlanSignIn) -> Unit = { signIn ->
            post {
                if (asked != actGeneration) return@post
                val sending = ui.step as? PlanStep.Sending ?: return@post
                ui = ui.copy(step = sending.copy(signIn = signIn))
            }
        }
        val answer: (PlanAnswer<Unit>) -> Unit = { result ->
            post {
                if (asked == actGeneration) finish(step.provider, step.act, result)
            }
        }
        when (step.act) {
            PlanAct.CONNECT -> opened.connect(step.provider, shown, progress, answer)
            PlanAct.REPLACE -> opened.replace(step.provider, shown, progress, answer)
            PlanAct.DISCONNECT -> ui = ui.copy(step = null)
        }
    }

    /**
     * Leaves the act: before anything was sent nothing goes; a sign-in still
     * waiting for the company is stopped. A Disconnect on its way runs to its
     * answer.
     */
    fun cancel() {
        when (val step = ui.step) {
            null -> Unit
            is PlanStep.Sending -> {
                if (step.act == PlanAct.DISCONNECT) return
                actGeneration += 1
                controller?.cancelSignIn(step.provider)
                ui = ui.copy(step = null)
                read()
            }
            else -> ui = ui.copy(step = null)
        }
    }

    fun dismissRefusal() {
        if (ui.step is PlanStep.Refused) ui = ui.copy(step = null)
    }

    fun close() {
        cancelPendingSignIn()
        controller?.setListener(null)
        generation += 1
        actGeneration += 1
        controller = null
        reading = false
        readAgain = false
        ui = PlansUi()
    }

    private fun cancelPendingSignIn() {
        val step = ui.step as? PlanStep.Sending ?: return
        if (step.act == PlanAct.DISCONNECT) return
        actGeneration += 1
        controller?.cancelSignIn(step.provider)
    }

    // the plan, where the screen holds no other act and the plan offers this one
    private fun offering(provider: PlanProvider, act: PlanAct): Plan? {
        if (ui.step != null) return null
        val plan = plan(provider) ?: return null
        return plan.takeIf { act in planActs(it) }
    }

    // the plan, where it still offers the step's act; else the step goes
    private fun stillOffering(step: PlanStep): Plan? {
        val plan = plan(step.provider)?.takeIf { step.act in planActs(it) }
        if (plan == null) ui = ui.copy(step = null)
        return plan
    }

    private fun firstSignInStep(plan: Plan, act: PlanAct): PlanStep = when (plan.provider) {
        PlanProvider.GROK -> PlanStep.Notice(plan.provider, act, plan.grokNotice)
        PlanProvider.CHATGPT -> PlanStep.Disclosure(plan.provider, act, plan.disclosure, noticeShown = false)
    }

    private fun sendDisconnect(provider: PlanProvider) {
        val opened = controller ?: return
        actGeneration += 1
        val asked = actGeneration
        ui = ui.copy(step = PlanStep.Sending(provider, PlanAct.DISCONNECT, signIn = null))
        opened.disconnect(provider) { result ->
            post {
                if (asked == actGeneration) finish(provider, PlanAct.DISCONNECT, result)
            }
        }
    }

    private fun finish(provider: PlanProvider, act: PlanAct, result: PlanAnswer<Unit>) {
        ui = ui.copy(
            step = when (result) {
                is PlanAnswer.Done -> null
                is PlanAnswer.Refused -> PlanStep.Refused(provider, act, result.code, result.message)
            },
        )
        read()
    }

    private fun read() {
        val opened = controller ?: return
        if (reading) {
            // a change during the read: read once more after it
            readAgain = true
            return
        }
        reading = true
        val asked = generation
        if (ui.plans is PlansPart.Failed) ui = ui.copy(plans = PlansPart.Loading)
        opened.plans { answer ->
            post {
                if (asked != generation) return@post
                reading = false
                val plans = when (answer) {
                    is PlanAnswer.Refused -> PlansPart.Failed(answer.message)
                    is PlanAnswer.Done -> when (val list = answer.value) {
                        PlansList.Coming -> PlansPart.Coming
                        is PlansList.Ready -> PlansPart.Ready(list.plans)
                    }
                }
                // A confirmation belongs to the shown login. A disclosure
                // change alone is re-presented before the act is sent.
                val step = ui.step?.takeUnless {
                    val next = (plans as? PlansPart.Ready)?.plans?.singleOrNull { row -> row.provider == it.provider }
                    val previous = plan(it.provider)
                    val changed = next == null || previous == null ||
                        next.account != previous.account || next.status != previous.status
                    changed && (it is PlanStep.Confirm || it is PlanStep.Notice || it is PlanStep.Disclosure)
                }
                ui = ui.copy(plans = plans, step = step)
                if (readAgain) {
                    readAgain = false
                    read()
                }
            }
        }
    }
}
