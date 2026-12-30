package com.bringyour.network.ui.bot.agents

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.programs.WorkCounts
import com.bringyour.network.ui.bot.programs.toWork
import com.bringyour.network.ui.bot.review.ApprovalFiles
import com.bringyour.network.ui.bot.review.approvalFiles
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.approvalPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarAgentApproval
import com.bringyour.sdk.SidecarAgentApprovalsSnapshot
import com.bringyour.sdk.SidecarAgentApprovalsViewController
import com.bringyour.sdk.SidecarAgentSnapshot
import com.bringyour.sdk.SidecarAgentViewController
import com.bringyour.sdk.SidecarAgentsFeedSnapshot
import com.bringyour.sdk.SidecarAgentsFeedViewController
import com.bringyour.sdk.SidecarFeedAgent
import com.bringyour.sdk.SidecarFeedReply
import com.bringyour.sdk.SidecarFeedRow
import com.bringyour.sdk.StringList
import com.bringyour.sdk.Sub

/** What T5 draws, and T6 in its composer: the sdk's SidecarAgentsFeedSnapshot. */
@Immutable
internal data class BotAgentsUi(
    val agentsShown: KitShown,
    val agents: KitWindow<BotAgent>,
    val activeCount: Int = 0,
    val unlistedCount: Int = 0,
    val showAll: Boolean = false,
    val retiredFailed: Boolean = false,
    val shown: KitShown,
    val updatedAtMillis: Long = 0,
    val window: KitWindow<BotFeedItem>,
    val itemCount: Int = 0,
    val hosts: List<BotFeedHost> = emptyList(),
    val hostName: String = "",
    val query: String = "",
    val liveEnded: Boolean = false,
    // the item that is open, whole
    val open: BotFeedItem? = null,
    val composer: BotFeedComposer = BotFeedComposer(),
)

/** One of the member's agents. Its words are its own. */
@Immutable
internal data class BotAgent(
    // its name
    override val key: String,
    val hostName: String = "",
    // a SidecarAgentState* value
    val state: String,
    val task: String = "",
    val retired: Boolean = false,
    // it was stopped: it reads what waits for it at its next prompt, and a message starts no turn of it
    val stopped: Boolean = false,
) : KitRowValue

@Immutable
internal data class BotFeedHost(val name: String, val count: Int)

/** One item of the feed (SidecarFeedRow): [kind] is a SidecarFeedKind* value. */
@Immutable
internal data class BotFeedItem(
    override val key: String,
    val kind: String,
    val atMillis: Long,
    val agentName: String = "",
    val hostName: String = "",
    val state: String = "",
    val text: String = "",
    val cut: Boolean = false,
    val parentName: String = "",
    // the person wrote its first message
    val person: Boolean = false,
    val verified: Boolean = true,
    val toNames: List<String> = emptyList(),
    val withheld: Boolean = false,
    val closed: Boolean = false,
    val replies: List<BotFeedReply> = emptyList(),
    val replyCount: Int = 0,
) : KitRowValue

@Immutable
internal data class BotFeedReply(
    val key: String,
    val agentName: String,
    val person: Boolean = false,
    val verified: Boolean = true,
    val text: String,
    val cut: Boolean = false,
    val withheld: Boolean = false,
    val atMillis: Long,
)

/** T6: what is written, whom it goes to, and the agents a mention may mean while one is typed. */
@Immutable
internal data class BotFeedComposer(
    // the field takes the draft when draftVersion rises, and is ahead of it otherwise
    val draft: String = "",
    val draftVersion: Long = 0,
    val draftCursor: Int = 0,
    val tooLong: Boolean = false,
    // a SidecarFeedTo* value, and the names it is about
    val recipients: String = "all",
    val names: List<String> = emptyList(),
    val canSend: Boolean = false,
    val sending: Boolean = false,
    // null while no mention is typed
    val mentions: List<BotAgent>? = null,
    val mentionCount: Int = 0,
    val mentionAll: Boolean = false,
    // a SidecarFeedSend* value, and the agents the last message did not reach
    val outcome: String = "",
    val outcomeNames: List<String> = emptyList(),
)

private fun StringList.values(): List<String> = sdkValues(len(), ::get) { it }

private fun agentOf(agent: SidecarFeedAgent) = BotAgent(agent.key, agent.hostName, agent.state, agent.task, agent.retired, agent.stopped)

internal fun feedItemOf(row: SidecarFeedRow): BotFeedItem {
    val replies = row.replies
    return BotFeedItem(
        key = row.key,
        kind = row.kind,
        atMillis = row.atMillis,
        agentName = row.agentName,
        hostName = row.hostName,
        state = row.state,
        text = row.text,
        cut = row.textCut,
        parentName = row.parentName,
        person = row.person,
        verified = row.verified,
        toNames = row.toNames.values(),
        withheld = row.withheld,
        closed = row.closed,
        replies = sdkValues(replies.len(), replies::get, ::replyOf),
        replyCount = row.replyCount.toInt(),
    )
}

private fun replyOf(reply: SidecarFeedReply) =
    BotFeedReply(reply.key, reply.agentName, reply.person, reply.verified, reply.text, reply.textCut, reply.withheld, reply.atMillis)

/** The sdk's feed controller (SidecarAgentsFeedViewController), which decides everything of T5 and T6. */
internal class SdkBotAgentsController(
    override val viewController: SidecarAgentsFeedViewController,
) : KitController<SidecarAgentsFeedSnapshot, BotAgentsUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarAgentsFeedSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarAgentsFeedSnapshot): Long = snapshot.version

    override fun read(snapshot: SidecarAgentsFeedSnapshot, previous: BotAgentsUi?): BotAgentsUi {
        val agentsRead = snapshot.agentsRead
        val read = snapshot.read
        val hosts = snapshot.hosts
        val mentions = snapshot.mentions
        return BotAgentsUi(
            agentsShown = kitShown(agentsRead.state, agentsRead.stale, agentsRead.canRetry),
            agents = snapshot.agentList.toWindow(snapshot.agentList.rows(previous?.agents?.rows, snapshot.agents::get, ::agentOf), KitNewest.First, snapshot.version),
            activeCount = snapshot.activeCount.toInt(),
            unlistedCount = snapshot.unlistedCount.toInt(),
            showAll = snapshot.showAll,
            retiredFailed = snapshot.retiredFailed,
            shown = kitShown(read.state, read.stale, read.canRetry),
            updatedAtMillis = read.updatedAtMillis,
            window = snapshot.list.toWindow(snapshot.list.rows(previous?.window?.rows, snapshot.rows::get, ::feedItemOf), KitNewest.First, snapshot.version),
            itemCount = snapshot.itemCount.toInt(),
            hosts = sdkValues(hosts.len(), hosts::get) { BotFeedHost(it.name, it.count.toInt()) },
            hostName = snapshot.hostName,
            query = snapshot.query,
            liveEnded = snapshot.liveEnded,
            open = snapshot.open?.let(::feedItemOf),
            composer = BotFeedComposer(
                draft = snapshot.draft,
                draftVersion = snapshot.draftVersion,
                draftCursor = snapshot.draftCursor.toInt(),
                tooLong = 0 < snapshot.draftOverByteCount,
                recipients = snapshot.recipients.kind,
                names = snapshot.recipients.names.values(),
                canSend = snapshot.canSend,
                sending = snapshot.sending,
                mentions = if (snapshot.mentioning) sdkValues(mentions.len(), mentions::get, ::agentOf) else null,
                mentionCount = snapshot.mentionCount.toInt(),
                mentionAll = snapshot.mentionAll,
                outcome = snapshot.sendOutcome,
                outcomeNames = snapshot.sendNames.values(),
            ),
        )
    }

    override fun close() = viewController.close()
}

/** What T8 draws: the sdk's SidecarAgentSnapshot. */
@Immutable
internal data class BotAgentUi(
    val shown: KitShown,
    val updatedAtMillis: Long = 0,
    val name: String,
    val facts: BotAgentFacts? = null,
    val summaries: List<BotAgentSummary> = emptyList(),
    val threads: List<BotAgentThread> = emptyList(),
    val threadCount: Int = 0,
    val children: List<BotAgent> = emptyList(),
    val childCount: Int = 0,
    val runsShown: KitShown,
    val runs: List<BotAgentRun> = emptyList(),
    val runCount: Int = 0,
    val canMessage: Boolean = false,
    val threadShown: KitShown? = null,
    val thread: BotFeedItem? = null,
    val end: BotAgentEnd = BotAgentEnd(),
    // null where its session has no switch for the skill library
    val library: BotAgentLibrary? = null,
)

/** End agent: whether it is offered, how it goes and what came of it. The sdk says each; the page works none of it out. */
@Immutable
internal data class BotAgentEnd(
    val canEnd: Boolean = false,
    val ending: Boolean = false,
    // an Sdk.SidecarAgentEnd*
    val outcome: String = "",
    // once it is done: it left the lists, or does so when the network can be reached
    val retired: Boolean = false,
)

/** Whether the agent's session may use the skill library, and why the last change of that was not kept. */
@Immutable
internal data class BotAgentLibrary(
    val on: Boolean,
    // an Sdk.SidecarSkillLibraryError* value or one of those named beside them, with the core's own words
    val errorId: String = "",
    val errorText: String = "",
)

@Immutable
internal data class BotAgentFacts(
    val hostName: String = "",
    val harness: String = "",
    val model: String = "",
    val strength: String = "",
    // its session that is open in this device's harness, "" for none
    val openAgentId: String = "",
    val state: String,
    val activity: String = "",
    // what its run did so far, null where that reports a plan or its device doesn't say
    val counts: WorkCounts? = null,
    val task: String = "",
    val runId: String = "",
    // "" for the person
    val parentName: String = "",
    val retired: Boolean = false,
    // as BotAgent's
    val stopped: Boolean = false,
    val trusted: Boolean = true,
    val startedAtMillis: Long = 0,
)

@Immutable
internal data class BotAgentSummary(val text: String, val atMillis: Long, val withheld: Boolean = false)

@Immutable
internal data class BotAgentThread(
    val key: String,
    val names: List<String> = emptyList(),
    val person: Boolean = false,
    val messageCount: Int = 0,
    val closed: Boolean = false,
    val lastMillis: Long = 0,
)

@Immutable
internal data class BotAgentRun(
    val key: String,
    val model: String = "",
    val lastMillis: Long = 0,
    val entryCount: Int = 0,
    val open: Boolean = false,
)

/** The sdk's controller of one agent (SidecarAgentViewController), which decides everything of T8. */
internal class SdkBotAgentController(
    override val viewController: SidecarAgentViewController,
) : KitController<SidecarAgentSnapshot, BotAgentUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    // its lists are short, so each snapshot has them whole
    override fun snapshotSince(version: Long): SidecarAgentSnapshot? = viewController.snapshot

    override fun version(snapshot: SidecarAgentSnapshot): Long = snapshot.version

    override fun read(snapshot: SidecarAgentSnapshot, previous: BotAgentUi?): BotAgentUi {
        val read = snapshot.read
        val runsRead = snapshot.runsRead
        val threadRead = snapshot.threadRead
        val summaries = snapshot.summaries
        val threads = snapshot.threads
        val children = snapshot.children
        val runs = snapshot.runs
        return BotAgentUi(
            shown = kitShown(read.state, read.stale, read.canRetry),
            updatedAtMillis = read.updatedAtMillis,
            name = snapshot.name,
            facts = snapshot.facts?.let {
                BotAgentFacts(
                    hostName = it.hostName,
                    harness = it.harness,
                    model = it.model,
                    strength = it.strength,
                    openAgentId = it.openAgentId,
                    state = it.state,
                    activity = it.activity,
                    counts = it.counts?.toWork(),
                    task = it.task,
                    runId = it.runId,
                    parentName = it.parentName,
                    retired = it.retired,
                    stopped = it.stopped,
                    trusted = it.trusted,
                    startedAtMillis = it.startedAtMillis,
                )
            },
            summaries = sdkValues(summaries.len(), summaries::get) { BotAgentSummary(it.text, it.atMillis, it.withheld) },
            threads = sdkValues(threads.len(), threads::get) { BotAgentThread(it.key, it.names.values(), it.person, it.messageCount.toInt(), it.closed, it.lastMillis) },
            threadCount = snapshot.threadCount.toInt(),
            children = sdkValues(children.len(), children::get, ::agentOf),
            childCount = snapshot.childCount.toInt(),
            runsShown = kitShown(runsRead.state, runsRead.stale, runsRead.canRetry),
            runs = sdkValues(runs.len(), runs::get) { BotAgentRun(it.key, it.model, it.lastMillis, it.entryCount.toInt(), it.open) },
            runCount = snapshot.runCount.toInt(),
            canMessage = snapshot.canMessage,
            threadShown = if (snapshot.openThreadKey.isEmpty()) null else kitShown(threadRead.state, threadRead.stale, threadRead.canRetry),
            thread = snapshot.thread?.let(::feedItemOf),
            end = BotAgentEnd(snapshot.canEnd, snapshot.ending, snapshot.endOutcome, snapshot.endRetired),
            library = if (snapshot.canSetSkillLibrary) {
                BotAgentLibrary(snapshot.skillLibraryOn, snapshot.skillLibraryErrorId, snapshot.skillLibraryErrorText)
            } else {
                null
            },
        )
    }

    override fun close() = viewController.close()
}

/** What the member's agents ask to be approved: the sdk's SidecarAgentApprovalsSnapshot. */
@Immutable
internal data class BotApprovalsUi(
    val shown: KitShown,
    // the agent whose requests these are, "" for all agents
    val agentId: String = "",
    // the newest first
    val approvals: List<BotApproval> = emptyList(),
    // those that are not shown here among them
    val waitingCount: Int = 0,
    // the last read lacked some of them, so nothing here says that these are all
    val unread: Boolean = false,
)

/** One request, whole: what the person decides on is every word of it. */
@Immutable
internal data class BotApproval(
    val key: String,
    // the request as it is shown, which a decision names
    val version: Long,
    val runId: String = "",
    val atMillis: Long = 0,
    // the whole of it as the decision signs it, in English; its page says it in the person's language where it can
    val text: String,
    // the act that is asked for, as the core names it, and the id of the request for it
    val actionId: String = "",
    val approvalId: String = "",
    val page: ApprovalPage = ApprovalPage(),
    // a message to support's files
    val files: ApprovalFiles? = null,
    // its run read content from outside
    val tainted: Boolean = false,
    // whether it can be approved as it stands, and whether this device takes a yes at all, as while a file wasn't seen yet
    val canApprove: Boolean = false,
    val offersApprove: Boolean = canApprove,
    val canDeny: Boolean = false,
    // nobody waits for it any more, as after its run ended
    val retired: Boolean = false,
    val deciding: Boolean = false,
    // a SidecarApprovalsOutcome* value, and for one that was refused the SidecarVault* or SidecarStorage* that it waits for
    val outcome: String = "",
    val outcomeReasonId: String = "",
    // the names of the person's other devices that can answer it, and whether there are more than these
    val devices: List<String> = emptyList(),
    val moreDevices: Boolean = false,
)

/**
 * Whether a request is decided on the card of what a session asks. A result that did not pass its review has its own
 * card (T71). A teammate's request for a session is asked by nobody here: it is decided in Pending approvals alone,
 * where what a yes gives them stands over Approve.
 */
internal fun isOnBotCard(reviewRunId: String, actionId: String): Boolean =
    reviewRunId.isEmpty() && actionId != Sdk.SidecarApprovalKindAgentRequest

/** The sdk's controller of the agents' requests (SidecarAgentApprovalsViewController). */
internal class SdkBotApprovalsController(
    override val viewController: SidecarAgentApprovalsViewController,
) : KitController<SidecarAgentApprovalsSnapshot, BotApprovalsUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    // few, and each whole
    override fun snapshotSince(version: Long): SidecarAgentApprovalsSnapshot? = viewController.snapshot

    override fun version(snapshot: SidecarAgentApprovalsSnapshot): Long = snapshot.version

    override fun read(snapshot: SidecarAgentApprovalsSnapshot, previous: BotApprovalsUi?): BotApprovalsUi {
        val approvals = snapshot.approvals
        return BotApprovalsUi(
            shown = kitShown(snapshot.read.state, snapshot.read.stale, snapshot.read.canRetry),
            agentId = snapshot.agentId,
            approvals = sdkValues(approvals.len(), approvals::get) { if (isOnBotCard(it.reviewRunId, it.detail.actionId)) approvalOf(it) else null }.filterNotNull(),
            waitingCount = snapshot.waitingCount.toInt(),
            unread = snapshot.requestsUnread,
        )
    }

    private fun approvalOf(approval: SidecarAgentApproval): BotApproval {
        val detail = approval.detail
        return BotApproval(
            key = approval.key,
            version = approval.version,
            runId = approval.runId,
            atMillis = detail.atMillis,
            text = detail.text,
            actionId = detail.actionId,
            approvalId = detail.approvalId,
            // a calendar write's events stand on its own page, so here its text says them
            page = approvalPage(detail).let { if (detail.events.len() == 0L) it else it.copy(worded = false) },
            files = approvalFiles(detail.files),
            tainted = approval.tainted,
            canApprove = detail.canApprove,
            offersApprove = detail.offersApprove,
            canDeny = detail.canDeny,
            retired = detail.retired,
            deciding = approval.decidingId.isNotEmpty(),
            outcome = approval.outcomeId,
            outcomeReasonId = approval.outcomeReasonId,
        )
    }

    override fun close() = viewController.close()
}
