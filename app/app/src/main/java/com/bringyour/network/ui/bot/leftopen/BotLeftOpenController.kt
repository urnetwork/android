package com.bringyour.network.ui.bot.leftopen

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.BotQuestionPart
import com.bringyour.network.ui.bot.botQuestionParts
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarLeftOpenEffect
import com.bringyour.sdk.SidecarLeftOpenItem
import com.bringyour.sdk.SidecarLeftOpenReview
import com.bringyour.sdk.SidecarLeftOpenRow
import com.bringyour.sdk.SidecarLeftOpenSnapshot
import com.bringyour.sdk.SidecarLeftOpenViewController
import com.bringyour.sdk.StringList
import com.bringyour.sdk.Sub

/** What T1's indicator and T35 to T37 draw: the sdk's SidecarLeftOpenSnapshot. */
@Immutable
internal data class BotLeftOpenUi(
    val shown: KitShown,
    val updatedAtMillis: Long = 0,
    val openCount: Int = 0,
    val questionCount: Int = 0,
    val workCount: Int = 0,
    val problemCount: Int = 0,
    // an Sdk.SidecarLeftOpenKept* value: whether folders with unsaved work are on this device
    val keptId: String = "",
    // the only leave to say that nothing is left behind, which somebody may wipe the device on (owner decision 1273)
    val nothingLeft: Boolean = false,
    // something waits on the person for too long
    val amber: Boolean = false,
    val hasReminder: Boolean = false,
    val waitingCount: Int = 0,
    val closedCount: Int = 0,
    val droppedCount: Int = 0,
    val groups: List<BotLeftOpenGroup> = emptyList(),
    val window: KitWindow<BotLeftOpenRow>,
    // how many Finish all takes
    val finishCount: Int = 0,
    val canSearch: Boolean = false,
    val query: String = "",
    val groupKey: String = "",
    val noMatch: Boolean = false,
    val item: BotLeftOpenItem? = null,
    val opening: Boolean = false,
    val gone: Boolean = false,
    val review: BotLeftOpenReview? = null,
    val outcome: BotLeftOpenOutcome? = null,
)

/** One group of T35, in the list's order. */
@Immutable
internal data class BotLeftOpenGroup(
    val key: String,
    // a SidecarLeftOpen* group kind: "waiting", "repository", "backlog", "others", "closed", "dropped"
    val kind: String,
    val repository: String = "",
    val rowCount: Int = 0,
    val finishCount: Int = 0,
    val canDropAll: Boolean = false,
)

/** One item. Its texts are of agents, folders and hosts. */
@Immutable
internal data class BotLeftOpenRow(
    override val key: String,
    override val group: String,
    // an action names the content that was shown
    val revision: String = "",
    // "question", "work" or "problem"
    val kind: String,
    val state: String = "open",
    val title: String,
    val untrusted: Boolean = false,
    val waitsOnPerson: Boolean = false,
    val amber: Boolean = false,
    val sinceMillis: Long = 0,
    val closedMillis: Long = 0,
    // what closed it: "taken_back" or "started" for an action that the person dropped
    val closedBy: String = "",
    // the person dropped the action, and the device it waits on hasn't confirmed that yet
    val dropUnconfirmed: Boolean = false,
    val restoreUntilMillis: Long = 0,
    val repository: String = "",
    val branch: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val fromName: String = "",
    val runCount: Int = 0,
    val canFinish: Boolean = false,
    val canDrop: Boolean = false,
    val canRestore: Boolean = false,
    val canRecommend: Boolean = false,
    // "privacy" or "editor" for one that is decided on its own page
    val pageId: String = "",
) : KitRowValue

/** One item with all that is known of it. */
@Immutable
internal data class BotLeftOpenItem(
    val row: BotLeftOpenRow,
    val why: String = "",
    val next: String = "",
    val standing: String = "",
    val closed: String = "",
    val worktree: String = "",
    val paths: List<String> = emptyList(),
    val runIds: List<String> = emptyList(),
)

/** What a Finish (T36), a Drop (T37) or a Restore does, before it is made. */
@Immutable
internal data class BotLeftOpenReview(
    // what Confirm and each change name; 0 until it is read
    val version: Long = 0,
    val shown: KitShown,
    // "finish", "drop" or "restore"
    val verb: String,
    val kind: String = "work",
    val title: String = "",
    val untrusted: Boolean = false,
    val notes: List<BotLeftOpenNote> = emptyList(),
    val window: KitWindow<BotLeftOpenEffect>,
    val counts: BotLeftOpenCounts = BotLeftOpenCounts(),
    val canSearch: Boolean = false,
    val query: String = "",
    val filter: String = "",
    // "practice", "answer" or "answers"; "" for none
    val needId: String = "",
    val blockedId: String = "",
    val blockedText: String = "",
    val question: List<BotQuestionPart> = emptyList(),
    val answer: String = "",
    val canReviewAnswer: Boolean = false,
    val canSetPractice: Boolean = false,
    val practice: String = "",
    val canSetAlways: Boolean = false,
    val always: Boolean = false,
    val canSetClosePull: Boolean = false,
    val closePull: Boolean = false,
    val canConfirm: Boolean = false,
    val confirming: Boolean = false,
    // a SidecarLeftOpenOutcome* of the last try
    val outcomeId: String = "",
)

@Immutable
internal data class BotLeftOpenCounts(
    val steps: Int = 0,
    val conflicts: Int = 0,
    val commitFiles: Int = 0,
    val losses: Int = 0,
    val files: Int = 0,
    val commits: Int = 0,
    val stashes: Int = 0,
    val ignored: Int = 0,
    val ignoredBytes: Long = 0,
)

/** A fact of a review by the core's name for it. [text] is a name or words of others. */
@Immutable
internal data class BotLeftOpenNote(val id: String, val text: String = "", val count: Long = 0)

/** One line of what a review does. */
@Immutable
internal data class BotLeftOpenEffect(
    override val key: String,
    // a SidecarLeftOpenEffect* kind
    val kind: String,
    val text: String = "",
    val about: String = "",
    val preview: String = "",
    val byteCount: Long = 0,
    // "untracked", "staged", "unstaged" or "staged_unstaged"
    val change: String = "",
    val deleted: Boolean = false,
    val step: BotLeftOpenStep? = null,
    val loss: BotLeftOpenLoss? = null,
) : KitRowValue

@Immutable
internal data class BotLeftOpenStep(
    val repository: String,
    val branch: String,
    val target: String,
    // "merge" or "pull_request"
    val practice: String,
    val remote: String = "",
    val destination: String = "",
    val where: String = "",
    val session: String = "",
    val update: Boolean = false,
    val conflict: Boolean = false,
    val afterBranch: String = "",
    val standing: Boolean = false,
)

@Immutable
internal data class BotLeftOpenLoss(
    val title: String,
    val repository: String = "",
    val branch: String = "",
    val worktree: String = "",
    val deviceName: String = "",
    val archiveBytes: Long = 0,
    val restoreUntilMillis: Long = 0,
)

/** What came of a decision whose review closed. [number] rises with each one. */
@Immutable
internal data class BotLeftOpenOutcome(val number: Long, val outcomeId: String, val verb: String, val kind: String, val title: String)

/** The sdk's controller of what is left open (SidecarLeftOpenViewController), which decides everything of T35 to T37. */
internal class SdkBotLeftOpenController(
    override val viewController: SidecarLeftOpenViewController,
) : KitController<SidecarLeftOpenSnapshot, BotLeftOpenUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarLeftOpenSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarLeftOpenSnapshot): Long = snapshot.version

    override fun read(snapshot: SidecarLeftOpenSnapshot, previous: BotLeftOpenUi?): BotLeftOpenUi {
        val read = snapshot.read
        val groups = snapshot.groups
        return BotLeftOpenUi(
            shown = kitShown(read.state, read.stale, read.canRetry),
            updatedAtMillis = read.updatedAtMillis,
            openCount = snapshot.openCount.toInt(),
            questionCount = snapshot.questionCount.toInt(),
            workCount = snapshot.workCount.toInt(),
            problemCount = snapshot.problemCount.toInt(),
            keptId = snapshot.keptId,
            nothingLeft = snapshot.nothingLeft,
            amber = snapshot.amber,
            hasReminder = snapshot.hasReminder,
            waitingCount = snapshot.waitingCount.toInt(),
            closedCount = snapshot.closedCount.toInt(),
            droppedCount = snapshot.droppedCount.toInt(),
            groups = sdkValues(groups.len(), groups::get) {
                BotLeftOpenGroup(it.key, it.kind, it.repository, it.rowCount.toInt(), it.finishCount.toInt(), it.canDropAll)
            },
            window = snapshot.list.toWindow(snapshot.list.rows(previous?.window?.rows, snapshot.rows::get, ::row), KitNewest.First, snapshot.version),
            finishCount = snapshot.finishCount.toInt(),
            canSearch = snapshot.canSearch,
            query = snapshot.query,
            groupKey = snapshot.groupKey,
            noMatch = snapshot.noMatch,
            item = snapshot.item?.let(::item),
            opening = snapshot.opening,
            gone = snapshot.gone,
            review = snapshot.review?.let { review(it, previous?.review, snapshot.version) },
            outcome = snapshot.outcome?.let {
                BotLeftOpenOutcome(it.number, it.outcomeId, it.verb, it.kind, it.title)
            },
        )
    }

    private fun row(row: SidecarLeftOpenRow) = BotLeftOpenRow(
        key = row.key,
        group = row.groupKey,
        revision = row.revision,
        kind = row.kind,
        state = row.state,
        title = row.title,
        untrusted = row.untrusted,
        waitsOnPerson = row.waitsOn == "person",
        amber = row.amber,
        sinceMillis = row.sinceMillis,
        closedMillis = row.closedMillis,
        closedBy = row.closedBy,
        dropUnconfirmed = row.dropUnconfirmed,
        restoreUntilMillis = row.restoreUntilMillis,
        repository = row.repository,
        branch = row.branch,
        deviceId = row.deviceId,
        deviceName = row.deviceName,
        fromName = row.fromName,
        runCount = row.runCount.toInt(),
        canFinish = row.canFinish,
        canDrop = row.canDrop,
        canRestore = row.canRestore,
        canRecommend = row.canRecommend,
        pageId = row.pageId,
    )

    private fun item(item: SidecarLeftOpenItem) = BotLeftOpenItem(
        row = row(item.row),
        why = item.why,
        next = item.next,
        standing = item.standing,
        closed = item.closed,
        worktree = item.worktree,
        paths = strings(item.paths),
        runIds = strings(item.runIds),
    )

    private fun strings(list: StringList) = sdkValues(list.len(), list::get) { it }

    private fun review(review: SidecarLeftOpenReview, previous: BotLeftOpenReview?, version: Long): BotLeftOpenReview {
        val read = review.read
        val notes = review.notes
        return BotLeftOpenReview(
            version = review.version,
            shown = kitShown(read.state, read.stale, read.canRetry),
            verb = review.verb,
            kind = review.kind,
            title = review.title,
            untrusted = review.untrusted,
            notes = sdkValues(notes.len(), notes::get) { BotLeftOpenNote(it.id, it.text, it.count) },
            window = review.list.toWindow(review.list.rows(previous?.window?.rows, review.rows::get, ::effect), KitNewest.First, version),
            counts = BotLeftOpenCounts(
                steps = review.stepCount.toInt(),
                conflicts = review.conflictCount.toInt(),
                commitFiles = review.commitFileCount.toInt(),
                losses = review.lossCount.toInt(),
                files = review.fileCount.toInt(),
                commits = review.commitCount.toInt(),
                stashes = review.stashCount.toInt(),
                ignored = review.ignoredCount.toInt(),
                ignoredBytes = review.ignoredBytes,
            ),
            canSearch = review.canSearch,
            query = review.query,
            filter = review.filter,
            needId = review.needId,
            blockedId = review.blockedId,
            blockedText = review.blockedText,
            question = review.question?.let { botQuestionParts(it.parts) }.orEmpty(),
            answer = review.answer,
            canReviewAnswer = review.canReviewAnswer,
            canSetPractice = review.canSetPractice,
            practice = review.practice,
            canSetAlways = review.canSetAlways,
            always = review.always,
            canSetClosePull = review.canSetClosePull,
            closePull = review.closePull,
            canConfirm = review.canConfirm,
            confirming = review.confirming,
            outcomeId = review.outcomeId,
        )
    }

    private fun effect(effect: SidecarLeftOpenEffect) = BotLeftOpenEffect(
        key = effect.key,
        kind = effect.kind,
        text = effect.text,
        about = effect.description,
        preview = effect.preview,
        byteCount = effect.byteCount,
        change = effect.change,
        deleted = effect.deleted,
        step = effect.step?.let {
            BotLeftOpenStep(
                repository = it.repository,
                branch = it.branch,
                target = it.target,
                practice = it.practice,
                remote = it.remote,
                destination = it.destination,
                where = it.where,
                session = it.session,
                update = it.update,
                conflict = it.conflict,
                afterBranch = it.afterBranch,
                standing = it.standing,
            )
        },
        loss = effect.loss?.let {
            BotLeftOpenLoss(it.title, it.repository, it.branch, it.worktree, it.deviceName, it.archiveBytes, it.restoreUntilMillis)
        },
    )

    override fun close() = viewController.close()
}
