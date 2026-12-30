package com.bringyour.network.ui.bot.run

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.texts
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.approvalPage
import com.bringyour.sdk.SidecarSessionThreadViewController
import com.bringyour.sdk.SidecarThreadRow
import com.bringyour.sdk.SidecarThreadSnapshot
import com.bringyour.sdk.StringList
import com.bringyour.sdk.Sub

/** A run's transcript as T1 draws it: the sdk's SidecarThreadSnapshot. */
@Immutable
internal data class BotThreadUi(
    val read: PageRead,
    // an Sdk.SidecarThread* value: live, reconnecting or recorded
    val follow: String = "",
    val window: KitWindow<BotThreadRow> = KitWindow(emptyList(), KitNewest.Last),
    val texts: Map<String, KitText> = emptyMap(),
    // approvals and dialogs that wait on the person, whole
    val waiting: List<BotThreadRow> = emptyList(),
    val running: Boolean = false,
    val closed: Boolean = false,
    val runNanoUsd: Long = 0,
    // what was sent that the agent has not been given yet
    val queued: List<BotQueuedMessage> = emptyList(),
    // their texts alone, of a device from before that list
    val waitingToGo: List<String> = emptyList(),
    // of a session elsewhere: the Bot's own run has them in BotRunUi
    val acts: BotRunActs = BotRunActs(),
    val olderUnavailable: Boolean = false,
    // the record here has not received all of the run yet
    val incomplete: Boolean = false,
    val output: BotThreadOutput? = null,
    // why nothing follows an agent on another device or in an enclave, "" for none
    val linkErrorId: String = "",
    val can: BotThreadCan = BotThreadCan(),
    val told: BotThreadTold = BotThreadTold(),
    // the session's files open on its own device alone
    val filesElsewhere: Boolean = false,
    // an Sdk.SidecarThreadStopAsking* value, "" where no card tells of a device that was away
    val stopAskingId: String = "",
    // one for each device whose entries here nobody had checked before it was removed
    val notChecked: List<BotThreadNotChecked> = emptyList(),
)

/** What a removed device wrote and none of the person's others had read (SidecarThreadNotChecked). */
@Immutable
internal data class BotThreadNotChecked(val deviceId: String, val deviceName: String, val entryCount: Long = 0)

/** What the person can tell the agent of a thread now. */
@Immutable
internal data class BotThreadCan(
    val prompt: Boolean = false,
    val steer: Boolean = false,
    val stop: Boolean = false,
    val answer: Boolean = false,
    val stopJob: Boolean = false,
    val takeBack: Boolean = false,
)

/** What became of what the person told it: [failed] is an Sdk.SidecarThreadTold* value, and [failedId] an Sdk.SidecarThreadTell* one. */
@Immutable
internal data class BotThreadTold(
    val sending: Boolean = false,
    // how many texts arrived
    val sentCount: Long = 0,
    val stopping: Boolean = false,
    // the dialog whose answer is on its way
    val answeringId: String = "",
    val failed: String = "",
    val failedId: String = "",
    // the dialog of an answer that failed
    val requestId: String = "",
)

/** One row, whose [part] its [kind] names. Its text is in BotThreadUi.texts. */
@Immutable
internal data class BotThreadRow(
    override val key: String,
    val version: Long,
    // an Sdk.SidecarThread* kind
    val kind: String,
    val timeMillis: Long = 0,
    // the text goes on from the row before it
    val continues: Boolean = false,
    val writing: Boolean = false,
    // a person wrote it, not a program, a job or another agent
    val person: Boolean = false,
    // a teammate who may use the session gave it, and who, "" where they have no name here
    val guest: Boolean = false,
    val guestName: String = "",
    // text from outside, which the run read
    val untrusted: Boolean = false,
    // the run that it is of, and what the record keeps of it, "" while there is nothing to erase
    val runId: String = "",
    val entryIds: String = "",
    // an Sdk.SidecarThreadGone* reason for a row with no text
    val gone: String = "",
    // with a gone of hidden, the removed device that erased it
    val goneDevice: String = "",
    // nobody had checked it: said above the thread once, and to a screen reader on the row
    val notChecked: Boolean = false,
    val part: BotThreadPart? = null,
) : KitRowValue

@Immutable
internal sealed interface BotThreadPart

@Immutable
internal data class BotThreadTool(
    val name: String,
    val summary: String = "",
    // an Sdk.SidecarThreadTool* state
    val state: String,
    // -1 when it is not known
    val durationMillis: Long = -1,
    // of the output's beginning, which the row leaves out; -1 when it is not known
    val omittedLineCount: Long = 0,
    val canReadOutput: Boolean = false,
    val diff: BotThreadDiff? = null,
    val search: BotThreadSearch? = null,
    // what became of a parked one once that was decided
    val parkedOutcome: String = "",
    // an Sdk.SidecarThreadNeeds* id: what a parked call waits for, or a failed one was refused for want of; and its path
    val needs: String = "",
    val needsOf: String = "",
    val callId: String = "",
    // of a call that goes on by itself, by which it is stopped
    val jobId: String = "",
    // the email that the call read
    val mail: BotThreadMail? = null,
    // the events that the call was to add and ur did not
    val notAdded: BotThreadNotAdded? = null,
) : BotThreadPart

/** The events that no linked calendar took, by what the agent calls them. Fewer names than [count] where some have none. The [offer] opens their cards, "" for none. */
@Immutable
internal data class BotThreadNotAdded(val count: Long, val titles: List<String> = emptyList(), val offer: String = "")

/** An email that an agent read: the inbox it came to, who sent it and its subject, which are other people's words. */
@Immutable
internal data class BotThreadMail(val address: String, val sender: String, val subject: String)

@Immutable
internal data class BotThreadDiff(val lines: List<BotThreadDiffLine>, val addedCount: Long, val removedCount: Long, val omittedLineCount: Long = 0)

@Immutable
internal data class BotThreadDiffLine(val text: String, val added: Boolean = false, val removed: Boolean = false)

@Immutable
internal data class BotThreadSearch(
    val results: List<BotThreadSearchResult>,
    val nanoUsd: Long = 0,
    val disclosureId: String = "",
    val providerName: String = "",
    // a Sdk.SidecarModelTier* value
    val tierId: String = "",
    // the companies that it was sent on from, which may have read it too
    val passedOver: List<BotThreadSearchPassed> = emptyList(),
)

/** A company that a search went on from. [reasonId] is a Sdk.SidecarThreadSearchPassed*. */
@Immutable
internal data class BotThreadSearchPassed(val providerName: String, val reasonId: String)

/** [url] is an https link that opens when the person asks, or "". */
@Immutable
internal data class BotThreadSearchResult(val title: String, val url: String, val site: String, val excerpt: String = "")

@Immutable
internal data class BotThreadStatus(
    val model: String = "",
    // local, A1, A2, AP or none; "" for not known
    val label: String = "",
    val nanoUsd: Long = 0,
    val runNanoUsd: Long = 0,
    val mentorCount: Long = 0,
    val mentorNanoUsd: Long = 0,
    val attempt: Long = 0,
    // the tier that the call had, a Sdk.SidecarModelTier* value, and who ran it
    val tierId: String = "",
    val providerName: String = "",
    val holder: String = "",
) : BotThreadPart

@Immutable
internal data class BotThreadApproval(
    val approvalId: String,
    // the whole of what is approved, unless it is [shortened], which this screen then can't approve
    val text: String,
    val shortened: Boolean = false,
    // the same in the person's language, as far as this build has words for it
    val page: ApprovalPage = ApprovalPage(),
    val tainted: Boolean = false,
    // "" while it waits, else approved, denied, expired, cancelled or resolved
    val state: String = "",
    // this device's own check decided it, not the person
    val automatic: Boolean = false,
    val note: String = "",
    // the agent goes on meanwhile
    val parked: Boolean = false,
    // a new request took its place
    val changed: Boolean = false,
    // the names of the person's other devices that can answer it, and whether there are more than these
    val devices: List<String> = emptyList(),
    val moreDevices: Boolean = false,
) : BotThreadPart

/**
 * A dialog of the run. One that waits in a session of this device is the
 * requests controller's (BotRunRequest), and one of a session elsewhere is
 * answered by its [requestId].
 */
@Immutable
internal data class BotThreadRequest(
    val requestId: String,
    val title: String,
    val message: String = "",
    val closed: Boolean = false,
    // an Sdk.SidecarRunRequest* kind
    val method: String = "",
    val options: List<String> = emptyList(),
    val placeholder: String = "",
    val deliveryReview: Boolean = false,
    // the call that failed may have cost something already, which [message] doesn't say
    val maybeCharged: Boolean = false,
    // an Sdk.SidecarRunPurpose* value of the harness's own question, and beside each of [options] what it does, an Sdk.SidecarRunChoice* value
    val purpose: String = "",
    val choices: List<String> = emptyList(),
) : BotThreadPart

@Immutable
internal data class BotThreadPlan(
    val goal: String,
    val newGoal: Boolean = false,
    val steps: List<BotThreadPlanStep> = emptyList(),
    val totalStepCount: Long = 0,
    val doneCount: Long = 0,
    val addedCount: Long = 0,
    val failedCount: Long = 0,
    val skippedCount: Long = 0,
    val blockedCount: Long = 0,
    val removedCount: Long = 0,
    // the steps at work at once, 0 for fewer than two
    val togetherCount: Long = 0,
) : BotThreadPart

/** [state] is todo, doing, done, failed, skipped or blocked. */
@Immutable
internal data class BotThreadPlanStep(val id: String, val title: String, val note: String, val state: String)

@Immutable
internal data class BotThreadReview(
    val model: String,
    val nanoUsd: Long,
    val passed: Boolean,
    // none, minor, major or blocker
    val severity: String,
    val reasons: List<BotThreadReviewReason> = emptyList(),
) : BotThreadPart

@Immutable
internal data class BotThreadReviewReason(val criterion: String, val finding: String, val evidence: String)

@Immutable
internal data class BotThreadResult(
    // passed, failed or none
    val check: String,
    val checkDetail: String = "",
    val attempts: List<BotThreadAttempt> = emptyList(),
    val leftOpen: List<BotThreadOpen> = emptyList(),
    val remembered: List<BotThreadMemory> = emptyList(),
    // three tries failed: offer another with a stronger model
    val canRetry: Boolean = false,
) : BotThreadPart

@Immutable
internal data class BotThreadAttempt(val index: Long, val status: String, val nanoUsd: Long)

/** Something the run left open, which T35 has by [id] where [canPreview]. */
@Immutable
internal data class BotThreadOpen(val id: String, val title: String, val why: String, val untrusted: Boolean = false, val canPreview: Boolean = false)

@Immutable
internal data class BotThreadMemory(val id: String, val text: String)

/** [what] is an Sdk.SidecarThreadLine* value, which says what the others hold. */
@Immutable
internal data class BotThreadLine(
    val what: String,
    val text: String = "",
    val detail: String = "",
    val first: Long = 0,
    val second: Long = 0,
    val waitCause: String = "",
    // why a run or a compacting failed, an Sdk.SidecarThreadFailed* value
    val failedId: String = "",
) : BotThreadPart

/** A part of a tool's whole output, [offset] bytes in. */
@Immutable
internal data class BotThreadOutput(
    val key: String,
    val offset: Long,
    // loading, content, failed or empty
    val state: String,
    val text: String = "",
    val nextOffset: Long = 0,
    val byteCount: Long = 0,
    val gone: String = "",
)

/** The sdk's controller of one run's transcript (SidecarSessionThreadViewController). */
internal class SdkBotThreadController(
    override val viewController: SidecarSessionThreadViewController,
) : KitController<SidecarThreadSnapshot, BotThreadUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarThreadSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarThreadSnapshot): Long = snapshot.version

    override fun close() = viewController.close()

    override fun read(snapshot: SidecarThreadSnapshot, previous: BotThreadUi?): BotThreadUi {
        val list = snapshot.list
        val rows = snapshot.rows
        val waiting = snapshot.waiting
        val notChecked = snapshot.notChecked
        return BotThreadUi(
            read = snapshot.read.toPage(),
            follow = snapshot.follow,
            window = list.toWindow(list.rows(previous?.window?.rows, rows::get, ::botThreadRow), KitNewest.Last, snapshot.version),
            texts = snapshot.texts.texts(previous?.texts, list.reset),
            // an approval's whole text crosses once, not again with each word that is written beside it
            waiting = sdkValues(waiting.len(), waiting::get) { previous?.waiting.kept(it.key, it.version) ?: botThreadRow(it) },
            running = snapshot.running,
            closed = snapshot.closed,
            runNanoUsd = snapshot.runNanoUsd,
            queued = botQueued(snapshot.queued),
            waitingToGo = snapshot.steering?.values().orEmpty() + snapshot.followUp?.values().orEmpty(),
            acts = botRunActs(snapshot.acts),
            olderUnavailable = snapshot.olderUnavailable,
            incomplete = snapshot.incomplete,
            output = snapshot.output?.let {
                previous?.output.kept(it.key, it.offset, it.state, it.nextOffset, it.byteCount)
                    ?: BotThreadOutput(it.key, it.offset, it.state, it.text, it.nextOffset, it.byteCount, it.gone)
            },
            linkErrorId = snapshot.linkErrorId,
            can = snapshot.can.let { BotThreadCan(it.prompt, it.steer, it.stop, it.answer, it.stopJob, it.takeBack) },
            told = snapshot.told.let {
                BotThreadTold(it.sending, it.sentCount, it.stopping, it.answeringId, it.failed, it.failedId, it.requestId)
            },
            filesElsewhere = snapshot.filesElsewhere,
            stopAskingId = snapshot.stopAskingId,
            notChecked = sdkValues(notChecked.len(), notChecked::get) { BotThreadNotChecked(it.deviceId, it.deviceName, it.entryCount) },
        )
    }
}

/** The row as it is shown while nothing of it changed, else null. A [version] of 0 says nothing about that. */
internal fun List<BotThreadRow>?.kept(key: String, version: Long): BotThreadRow? =
    if (version == 0L) null else this?.firstOrNull { it.key == key && it.version == version }

/** The part of an output as it is shown while its text is the same, else null: its place and its size say so without the text. */
internal fun BotThreadOutput?.kept(key: String, offset: Long, state: String, nextOffset: Long, byteCount: Long): BotThreadOutput? = this?.takeIf {
    it.state == "content" && state == "content" && it.key == key && it.offset == offset && it.nextOffset == nextOffset && it.byteCount == byteCount
}

internal fun StringList.values(): List<String> = List(len().toInt()) { get(it.toLong()) }

private fun botThreadRow(row: SidecarThreadRow) = BotThreadRow(
    key = row.key,
    version = row.version,
    kind = row.kind,
    timeMillis = row.timeMillis,
    continues = row.continues,
    writing = row.writing,
    person = row.person,
    guest = row.isGuest,
    guestName = row.guestName,
    untrusted = row.untrusted,
    runId = row.runId,
    entryIds = row.entryIds,
    gone = row.gone,
    goneDevice = row.goneDevice,
    notChecked = row.notChecked,
    part = botThreadPart(row),
)

private fun botThreadPart(row: SidecarThreadRow): BotThreadPart? {
    row.tool?.let { tool ->
        return BotThreadTool(
            name = tool.name,
            summary = tool.summary,
            state = tool.state,
            durationMillis = tool.durationMillis,
            omittedLineCount = tool.omittedLineCount,
            canReadOutput = tool.canReadOutput,
            diff = tool.diff?.let { diff ->
                val lines = diff.lines
                BotThreadDiff(
                    sdkValues(lines.len(), lines::get) { BotThreadDiffLine(it.text, it.added, it.removed) },
                    diff.addedCount, diff.removedCount, diff.omittedLineCount,
                )
            },
            search = tool.search?.let { search ->
                val results = search.results
                BotThreadSearch(
                    sdkValues(results.len(), results::get) { BotThreadSearchResult(it.title, it.url, it.site, it.excerpt) },
                    search.nanoUsd, search.disclosureId, search.providerName, search.tierId,
                    sdkValues(search.passedOver.len(), search.passedOver::get) { BotThreadSearchPassed(it.providerName, it.reasonId) },
                )
            },
            parkedOutcome = tool.parkedOutcome,
            needs = tool.needs,
            needsOf = tool.needsOf,
            callId = tool.callId,
            jobId = tool.jobId,
            mail = tool.mail?.let { BotThreadMail(it.address, it.sender, it.subject) },
            notAdded = tool.calendarNotAdded?.let { BotThreadNotAdded(it.count, it.titles.values(), it.offer) },
        )
    }
    row.status?.let {
        return BotThreadStatus(it.model, it.label, it.nanoUsd, it.runNanoUsd, it.mentorCount, it.mentorNanoUsd, it.attempt, it.tierId, it.providerName, it.holderText)
    }
    row.approval?.let {
        return BotThreadApproval(
            it.approvalId, it.text, it.shortened, approvalPage(it), it.tainted, it.state, it.automatic, it.note, it.parked, it.changed,
            devices = it.answerDevices.values(), moreDevices = it.answerDevicesMore,
        )
    }
    row.request?.let {
        return BotThreadRequest(
            it.requestId, it.title, it.message, it.closed, it.method, it.options.values(), it.placeholder,
            deliveryReview = it.isDeliveryReview, maybeCharged = it.maybeCharged, purpose = it.purpose, choices = it.choices.values(),
        )
    }
    row.plan?.let { plan ->
        val steps = plan.steps
        return BotThreadPlan(
            goal = plan.goal,
            newGoal = plan.newGoal,
            steps = sdkValues(steps.len(), steps::get) { BotThreadPlanStep(it.id, it.title, it.note, it.state) },
            totalStepCount = plan.totalStepCount,
            doneCount = plan.doneCount,
            addedCount = plan.addedCount,
            failedCount = plan.failedCount,
            skippedCount = plan.skippedCount,
            blockedCount = plan.blockedCount,
            removedCount = plan.removedCount,
            togetherCount = plan.togetherCount,
        )
    }
    row.review?.let { review ->
        val reasons = review.reasons
        return BotThreadReview(
            review.model, review.nanoUsd, review.passed, review.severity,
            sdkValues(reasons.len(), reasons::get) { BotThreadReviewReason(it.criterion, it.finding, it.evidence) },
        )
    }
    row.result?.let { result ->
        val attempts = result.attempts
        val open = result.leftOpen
        val remembered = result.remembered
        return BotThreadResult(
            check = result.check,
            checkDetail = result.checkDetail,
            attempts = sdkValues(attempts.len(), attempts::get) { BotThreadAttempt(it.index, it.status, it.nanoUsd) },
            leftOpen = sdkValues(open.len(), open::get) { BotThreadOpen(it.id, it.title, it.why, it.untrusted, it.canPreview) },
            remembered = sdkValues(remembered.len(), remembered::get) { BotThreadMemory(it.id, it.text) },
            canRetry = result.canRetry,
        )
    }
    return row.line?.let { BotThreadLine(it.what, it.text, it.detail, it.first, it.second, it.waitCause, it.failedId) }
}
