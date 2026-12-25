package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.amplifiers.NewAgentChoices

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.ui.bot.models.modelsGlobMatch
import com.bringyour.network.ui.bot.review.ApprovalFiles
import com.bringyour.network.ui.bot.review.DeliveryRequest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The price of switching this run, without a transcript or prompt. */
@Serializable
internal data class BotModelSwitch(
    val from: String,
    val to: String,
    @SerialName("context_tokens") val tokens: Long,
    @SerialName("cached_percent") val cached: Int,
    @SerialName("write_nano_usd") val write: Long,
    @SerialName("read_nano_usd") val read: Long,
)


/**
 * What the Bot's run screen (T1) asks of one open Sidecar: this device's
 * Harness (the sdk's sidecar_harness.go, opened with NewHarness), the
 * person's models (Models().Settings and Catalog), the member's agents
 * (Agents().List), the balance (Compute().Balance), the approvals
 * (GetApprovals()), the disclosures and the session's Work (Harness.Work).
 * Every call returns at once and answers once, on any thread;
 * [BotRunScreenModel] posts each answer to the main thread.
 *
 * Nothing here names a `com.bringyour.sdk` type, so a JVM test drives the
 * screen over a fake with a scripted model.
 */
internal interface BotRunController {
    // this sidecar's id: whose sessions these are. Another id is another
    // sign-in's, and nothing of one may show in the other
    val owner: String

    // opens this device's Harness (workspace in the app's cache, mobile, in
    // the foreground or not), its events to the listener. Once per controller
    fun openHarness(foreground: Boolean, answer: (BotRead<Unit>) -> Unit)

    // the app came to the foreground or left it (Harness.SetForeground)
    fun setForeground(foreground: Boolean)

    // the Harness's agents: the session pill's name and context share
    fun runCard(agentId: String, answer: (BotRead<BotDeadlineCard>) -> Unit) = answer(BotRead.Failed(""))

    fun changeDeadline(action: BotDeadlineAction, answer: (BotRead<Unit>) -> Unit) = answer(BotRead.Failed(""))

    fun harnessAgents(answer: (BotRead<List<BotHarnessAgent>>) -> Unit)

    // starts an agent on the model: its id
    fun newAgent(model: String, task: String, answer: (BotRead<String>) -> Unit)

    fun newAgent(model: String, task: String, options: NewAgentChoices, answer: (BotRead<String>) -> Unit) {
        if (options == NewAgentChoices()) newAgent(model, task, answer) else answer(BotRead.Failed(""))
    }

    // the person's text as a new run, refused while the agent runs
    fun prompt(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit)

    // delivered after the current turn, before the next model request
    fun steer(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit)

    // delivered when the agent has no more work, before the run ends
    fun followUp(agentId: String, text: String, answer: (BotRead<Unit>) -> Unit)

    // ends the agent's turn: its run settles aborted
    fun abort(agentId: String)

    fun modelSwitchCost(agentId: String, model: String, answer: (BotRead<BotModelSwitch>) -> Unit)

    fun setModel(agentId: String, model: String, answer: (BotRead<Unit>) -> Unit)

    // compacts the session's context now, with the person's focus, "" for none
    fun compact(agentId: String, focus: String, answer: (BotRead<Unit>) -> Unit)

    // the person's answer to a ui_request: never an acknowledgment, which is
    // ackDisclosureShown's alone
    fun respondUi(requestId: String, answer: BotUiAnswer, done: (BotRead<Unit>) -> Unit)

    // the person's models: the default, what the policy allows, and the
    // catalog's entries
    fun models(answer: (BotRead<BotModels>) -> Unit)

    // the member's agents as Agents().List marks them
    fun memberAgents(answer: (BotRead<BotAgentCount>) -> Unit)

    fun balance(answer: (BotRead<BotBalance>) -> Unit)

    // the approvals this device holds, for whether it may decide one
    fun pendingApprovals(answer: (BotRead<List<BotPendingApproval>>) -> Unit)

    // approve or deny, one the item offers this device
    fun decide(approvalId: String, decision: String, answer: (SidecarAnswer) -> Unit)

    // the disclosures in the app's language, as the newest verified policy has them
    fun disclosures(answer: (BotRead<List<BotDisclosure>>) -> Unit)

    // the person acknowledged exactly this text after it showed in full
    fun ackDisclosureShown(disclosure: BotDisclosure, answer: (SidecarAnswer) -> Unit)

    // the Work of one of this Harness's agents in its run (Harness.Work(agent, run)): the session's bar, busy
    // dot and plan, read while this Sidecar's sign-in and member enrollment hold. Null where it can't be read
    fun work(pair: BotWorkPair, answer: (BotRunWorkSource?) -> Unit)

    // ends its listeners; a call already made still answers
    fun close()
}

/** What an open controller tells its screen, on any thread. */
internal interface BotRunListener {
    // one of the Harness's §7.6 events, as JSON
    fun onEvent(json: String)

    // the models, the member's agents, the approvals or the disclosures changed
    fun onModelsChanged()
    fun onAgentsChanged()
    fun onApprovalsChanged()
    fun onDisclosuresChanged()
}

/** A read's value, or why there is none, as the sdk wrote it. */
internal sealed interface BotRead<out T> {
    data class Ok<T>(val value: T) : BotRead<T>

    data class Failed(val message: String) : BotRead<Nothing>
}

/** One agent of this device's Harness, as Agents() names it. */
internal data class BotHarnessAgent(
    val agent: String,
    val name: String,
    val model: String,
    val run: String,
    val running: Boolean,
    // read untrusted content, so its sends wait for the person
    val tainted: Boolean,
    // 0 where the sdk gave none
    val contextTokens: Long,
    val contextWindow: Long,
    val task: String = "",
    val strength: String = "",
    val harnessSettings: Map<String, String> = emptyMap(),
)

/** None of these display names may be passed to the inference agent API. */
internal fun String.isAttachedModel() = startsWith("harness/") || startsWith("harness:") || startsWith("attached+")

internal enum class AttachedHold { REVIEW, TEAM, TEE_ONLY, REFUSED }

/** Scoped to one current model and session. Choosing the displayed local model never submits the draft. */
internal data class BotAttachedHold(
    val model: String,
    val agent: String?,
    val reason: AttachedHold,
    val local: String?,
)

/** One model as the catalog lists it. */
internal data class BotModelEntry(
    // the canonical name at the model's default effort, and every name it answers
    val name: String,
    val names: List<String>,
    val alias: String,
    val provider: String,
    // none, AP, A1, A2 or local
    val label: String,
    val efforts: List<String>,
    val contextWindow: Long,
    // why it cannot be used now, "" where it can
    val unavailable: String,
    // the summary line of its disclosure in the signed policy, "" for none
    val disclosureLine: String,
    val strength: String = "",
    val measured: Boolean = false,
    val localReady: Boolean = false,
    val attached: Boolean = false,
    val refusedBy: String = "",
) {
    fun answers(model: String): Boolean = model.isNotEmpty() && (model == name || model == alias || model in names)

    // a glob of the person's allow takes it where it matches one of its
    // canonical names, as the core's gate matches it (harnessModelsGlobMatch);
    // the alias is not one, so an alias in allow takes nothing
    fun allowedBy(glob: String): Boolean =
        (names + name).any { it.isNotEmpty() && modelsGlobMatch(glob, it) }
}

/** The person's models (Models().Settings with the catalog). */
internal data class BotModels(
    // the default canonical name, "" for none
    val defaultModel: String,
    // the globs the person allows: null for every model, empty for none (the models key's allow)
    val allow: List<String>?,
    val teeOnly: Boolean,
    val entries: List<BotModelEntry>,
    val picks: Map<String, String> = emptyMap(),
    val recommended: String = "",
    val teamFloor: Boolean = false,
    val unreadable: Boolean = false,
) {
    fun entry(model: String): BotModelEntry? = entries.firstOrNull { it.answers(model) }

    // what /model offers: the usable entries the person allows, tee_only a floor of AP as the core's gate keeps it
    val choices: List<BotModelEntry>
        get() = entries.filter { entry ->
            !unreadable && !entry.attached && entry.unavailable.isEmpty() && (allow == null || allow.any(entry::allowedBy)) &&
                (!teeOnly || entry.label == LABEL_AP || entry.label == LABEL_A1 || entry.label == LABEL_A2 || entry.label == LABEL_LOCAL)
        }

    /** Only a local model this host has installed and recommends can be offered as an alternative. */
    fun localOffer(): String? {
        if (recommended.isEmpty()) return null
        return choices.singleOrNull {
            it.localReady && it.label == LABEL_LOCAL && it.name == recommended
        }?.name
    }

    companion object {
        const val LABEL_NONE = "none"
        const val LABEL_AP = "AP"
        const val LABEL_A1 = "A1"
        const val LABEL_A2 = "A2"
        const val LABEL_LOCAL = "local"
    }
}

/** The agent pill (Q-UI-12 as Agents().List marks it until AN-14). */
internal data class BotAgentCount(
    // the member's agents not retired whose status is fresh (not offline)
    val active: Int,
    // one of them waits on the person
    val waiting: Boolean,
)

/** The wallet pill. */
internal data class BotBalance(val balanceNanoUsd: Long)

/** An approval this device holds, as GetPending lists it. */
internal data class BotPendingApproval(
    val approvalId: String,
    val kind: String,
    val text: String,
    // approve, deny or revoke: what this device may decide
    val decisions: Set<String>,
    val review: DeliveryRequest? = null,
    // the person answered it on this device and the answer has not gone out yet: it takes no other decision
    val answerUnsent: Boolean = false,
    // a message to support that names files: approved here only once the person saw each whole
    val files: ApprovalFiles? = null,
)

/** A disclosure as Disclosures() has it in the app's language. */
internal data class BotDisclosure(
    val id: String,
    val version: Long,
    val revision: Long,
    val locale: String,
    val summary: String,
    val exposedLines: List<String>,
    val privateLines: List<String>,
    // the version the person acknowledged, 0 for none
    val acknowledged: Long,
)

/** An answer to a ui_request (the sdk's RespondUi JSON). */
internal data class BotUiAnswer(
    val value: String? = null,
    val confirmed: Boolean? = null,
    val cancelled: Boolean = false,
)
