package com.bringyour.network.ui.bot.limit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.ui.bot.BotRead

/** The limits as read. */
internal sealed interface PlanLimitPart {
    data object Loading : PlanLimitPart

    data object Failed : PlanLimitPart

    // the sdk reports none yet: no card shows
    data object Coming : PlanLimitPart

    data class Ready(val limits: List<PlanLimit>, val alwaysWait: Boolean) : PlanLimitPart
}

/** What the person did that did not take. */
internal enum class PlanLimitAct { CHOOSE, ALWAYS_WAIT }

/** T23's cards as the person sees them. */
internal data class PlanLimitUi(
    val limits: PlanLimitPart = PlanLimitPart.Loading,
    // the limits whose choice is on its way
    val sending: Set<String> = setOf(),
    // the standing answer's change is on its way
    val changingAlwaysWait: Boolean = false,
    val failed: PlanLimitAct? = null,
)

/**
 * T23's state machine (DESIGN-UI T23, DESIGN-COMPUTE §30.9), main-thread
 * confined: each plan's limit that stopped a run is a card with the time it
 * resets and three choices, Wait, a local model, or a paid one with its
 * price. Nothing is sent, so nothing runs or is charged, until the person
 * picks one, and the screen never picks for them. Wait may be kept as their
 * standing answer; a paid model never is. A limit that arrives while the app
 * is away is read at the screen's next appearance. [post] brings each answer
 * to the main thread; an answer for an earlier target is dropped.
 */
internal class PlanLimitScreenModel(
    private val post: (() -> Unit) -> Unit,
) {
    var ui by mutableStateOf(PlanLimitUi())
        private set

    private var controller: PlanLimitController? = null
    private var visible = false
    private var generation = 0L
    private var reading = false
    private var readAgain = false

    /** Told by Plans(): the limits are read again while the screen shows, else at its next appearance. */
    val listener = object : PlanLimitsListener {
        override fun onPlanLimitsChanged() = post {
            if (visible) read()
        }
    }

    fun setTarget(next: PlanLimitController?) {
        if (next === controller) return
        generation += 1
        reading = false
        readAgain = false
        controller = next
        ui = PlanLimitUi()
        if (visible) read()
    }

    fun setVisible(next: Boolean) {
        if (visible == next) return
        visible = next
        if (next) read()
    }

    fun retry() {
        if (ui.limits == PlanLimitPart.Failed) read()
    }

    fun dismissFailure() {
        ui = ui.copy(failed = null)
    }

    /** Whether choice is one the limit offers: wait always, the local or paid model it names. */
    fun offers(limit: PlanLimit, choice: PlanLimitChoice): Boolean = when (choice) {
        PlanLimitChoice.Wait -> true
        is PlanLimitChoice.Local -> limit.localModel.isNotEmpty() && choice.model == limit.localModel
        is PlanLimitChoice.Paid -> limit.paid != null && choice.model == limit.paid.model
    }

    /** Sends the person's pick for the limit's run: one it offers, once. */
    fun choose(id: String, choice: PlanLimitChoice) {
        val opened = controller ?: return
        val ready = ui.limits as? PlanLimitPart.Ready ?: return
        val limit = ready.limits.firstOrNull { it.id == id } ?: return
        if (id in ui.sending || !offers(limit, choice)) return
        val asked = generation
        ui = ui.copy(sending = ui.sending + id, failed = null)
        opened.choose(id, choice) { answer ->
            post {
                if (asked != generation) return@post
                ui = ui.copy(sending = ui.sending - id, failed = if (answer is BotRead.Failed) PlanLimitAct.CHOOSE else ui.failed)
                // an answered limit leaves the list
                read()
            }
        }
    }

    /** Keeps wait as the standing answer, or drops it. */
    fun setAlwaysWait(on: Boolean) {
        val opened = controller ?: return
        val ready = ui.limits as? PlanLimitPart.Ready ?: return
        if (ui.changingAlwaysWait || ready.alwaysWait == on) return
        val asked = generation
        ui = ui.copy(changingAlwaysWait = true, failed = null)
        opened.setAlwaysWait(on) { answer ->
            post {
                if (asked != generation) return@post
                ui = ui.copy(changingAlwaysWait = false, failed = if (answer is BotRead.Failed) PlanLimitAct.ALWAYS_WAIT else ui.failed)
                read()
            }
        }
    }

    fun close() {
        generation += 1
        controller = null
        reading = false
        readAgain = false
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
        if (ui.limits == PlanLimitPart.Failed) ui = ui.copy(limits = PlanLimitPart.Loading)
        opened.limits { answer ->
            post {
                if (asked != generation) return@post
                reading = false
                ui = ui.copy(
                    limits = when (answer) {
                        is BotRead.Failed -> PlanLimitPart.Failed
                        is BotRead.Ok -> when (val list = answer.value) {
                            PlanLimitsList.Coming -> PlanLimitPart.Coming
                            is PlanLimitsList.Ready -> PlanLimitPart.Ready(list.limits, list.alwaysWait)
                        }
                    },
                )
                if (readAgain) {
                    readAgain = false
                    read()
                }
            }
        }
    }
}
