package com.bringyour.network.ui.bot.agents

import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.review.ApprovalFiles
import com.bringyour.network.ui.bot.review.DeliveryRequest

/*
 * T5, T6 and T8's seam (DESIGN-UI T5, T6, T8; DESIGN-COMPUTE §20.5-§20.8):
 * the sdk's Agents(), the requests that wait for the person's approval
 * (§16.8) and the Harness's runs (§24.10), in the app's own types, so the
 * state machine and its tests load nothing of the sdk.
 */

/** An agent's state as its status writes it (§20.6); offline once the status is older than the core's OfflineAfter. */
internal enum class BotAgentState { WORKING, WAITING, IDLE, BLOCKED, OFFLINE, UNKNOWN }

/** One of the member's agents, as List or Graph has it. Every text is the agent's own, sanitized, never the app's. */
internal data class BotAgent(
    val name: String,
    // the client name of the sidecar it runs on, "" for none
    val host: String,
    val harness: String,
    val model: String,
    // the agent that started it, "" for none
    val parent: String,
    val startedMillis: Long?,
    // a retired agent: Graph lists them only when asked
    val retired: Boolean,
    val state: BotAgentState,
    // when its status was written, null where unknown
    val updatedMillis: Long?,
    val activity: String,
    val task: String,
    // its newest summary, "" for none, and when it was written
    val summary: String,
    val summaryAtMillis: Long?,
    // every text of it is a writer's the core trusts (IC-12)
    val trusted: Boolean,
)

/** List: the member's agents, the person's own card apart. */
internal data class BotAgentsRoster(
    val agents: List<BotAgent>,
    // the person's me, "" where List names none
    val me: String,
    // List answered fewer agents than the member has
    val more: Boolean,
)

/** Who wrote a message, as the core verified it (§20.7). */
internal enum class BotAgentsTrust { PERSON, MEMBER_RUN, UNTRUSTED, SUPPORT, REFUSED }

/** One message of a thread. */
internal data class BotAgentsMessage(
    val thread: String,
    val id: String,
    val seq: Long,
    // message, reply, close or support; an ack never reaches the screen
    val kind: String,
    // the sender: an agent's name, "" for the person or a sender with no name
    val from: String,
    val fromPerson: Boolean,
    // the core verified the sender; an unverified one is marked
    val fromVerified: Boolean,
    // every agent, or an agent's name
    val toAll: Boolean,
    val to: String,
    val subject: String,
    val body: String,
    // its text was held back from this view
    val withheld: Boolean,
    val trust: BotAgentsTrust,
    val createdMillis: Long,
    // not verified for want of the sender's card, which its store did not give: a later read may show it verified
    val senderUnread: Boolean = false,
)

/** One of the person's threads, its messages oldest first. */
internal data class BotAgentsThread(
    val thread: String,
    val toAll: Boolean,
    val closed: Boolean,
    val messages: List<BotAgentsMessage>,
)

/** An agent's request waiting for the person (§16.8), with the decisions this device may make on it now. */
internal data class BotAgentsApproval(
    val approvalId: String,
    // the action's kind, such as git_push or mail_send
    val action: String,
    // the action as the core built it, the agent's words under their untrusted heading: printable, never acted on
    val text: String,
    val raisedMillis: Long?,
    // approve and deny, those this device may decide
    val decisions: Set<String>,
    val review: DeliveryRequest? = null,
    // the person answered it on this device and the answer has not gone out yet: it takes no other
    // decision, and leaves the list once the answer went
    val answerUnsent: Boolean = false,
    // a message to support that names files: approved here only once the person saw each whole
    val files: ApprovalFiles? = null,
)

/** The agents' requests waiting for the person, as they were read last. */
internal data class BotAgentsApprovals(
    val items: List<BotAgentsApproval> = listOf(),
    // some could not be read in time, so the items may lack requests: the screen says that it is still reading
    val unread: Boolean = false,
)

/** One of an agent's runs in the network's history. */
internal data class BotAgentRun(
    val run: String,
    val model: String,
    val firstMillis: Long,
    val lastMillis: Long,
    // its session entries
    val nodeCount: Int,
    // open in this device's Harness now
    val open: Boolean,
    val strength: String = "",
    val harnessSettings: Map<String, String> = emptyMap(),
)

/** An agent's newest summary, or why there is none to show. */
internal sealed interface BotAgentSummary {
    data class Text(val text: String, val atMillis: Long?) : BotAgentSummary

    // Graph lists no summary of it
    data object NoneAvailable : BotAgentSummary

    // its newest summary was written by an untrusted writer's run and held back
    data object Withheld : BotAgentSummary

    // Graph said nothing of its summaries
    data object Unavailable : BotAgentSummary
}

/** One of an agent's threads, with whom where the graph's edges say. */
internal data class BotAgentThreadRow(
    val thread: String,
    val messages: Int,
    val closed: Boolean,
    // the other side: an agent's name, every agent, or "" where the graph names none
    val with: String,
    val withAll: Boolean,
    val latestMillis: Long?,
)

/** Graph with agent: its card, its newest summary, its threads and the agents it started. */
internal data class BotAgentGraph(
    val agent: BotAgent,
    val summary: BotAgentSummary,
    val threads: List<BotAgentThreadRow>,
    val started: List<BotAgent>,
)

/** Told what changed, on any thread; the model posts each to the main thread. */
internal interface BotAgentsListener {
    // a new message of the member's threads
    fun onThreadMessage(message: BotAgentsMessage)

    // the cards, statuses or summaries changed: List and Graph answer anew
    fun onAgentsChanged()

    // the pending approvals may have changed
    fun onApprovalsChanged()

    // the live updates could not be started: nothing is heard until listen(true) succeeds
    fun onLiveFailed()
}

/** Agents() and what T5 and T8 read beside it. Each call answers once, on a worker thread. */
internal interface BotAgentsController {
    fun roster(answer: (BotRead<BotAgentsRoster>) -> Unit)

    /** The member's retired agents, from Graph with retired. */
    fun retired(answer: (BotRead<List<BotAgent>>) -> Unit)

    /** The person's threads, newest first. */
    fun inbox(answer: (BotRead<List<BotAgentsThread>>) -> Unit)

    /** The agents' requests waiting for the person. */
    fun approvals(answer: (BotRead<BotAgentsApprovals>) -> Unit)

    /** Graph with agent; null where the member has no such agent now. */
    fun graph(name: String, answer: (BotRead<BotAgentGraph?>) -> Unit)

    /** The agent's runs, newest first; null where this device's Harness is not open to read them. */
    fun runs(name: String, answer: (BotRead<List<BotAgentRun>?>) -> Unit)

    /** The person's message to one agent, a thread of its own. */
    fun send(to: String, body: String, answer: (BotRead<Unit>) -> Unit)

    /** The person's message to every agent of the member, one thread. */
    fun broadcast(body: String, answer: (BotRead<Unit>) -> Unit)

    fun decide(approvalId: String, decision: String, answer: (BotRead<Unit>) -> Unit)

    /** Hears the live updates while a page shows them, or stops; on again after onLiveFailed, tries once more. */
    fun listen(on: Boolean)

    fun close()
}
