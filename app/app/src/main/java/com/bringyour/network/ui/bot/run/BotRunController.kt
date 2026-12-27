package com.bringyour.network.ui.bot.run

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.BotQuestionPart
import com.bringyour.network.ui.bot.botQuestionParts
import com.bringyour.network.ui.bot.models.NoModelUi
import com.bringyour.network.ui.bot.models.noModelUi
import com.bringyour.network.ui.bot.review.DeliveryVerdict
import com.bringyour.network.ui.bot.review.toVerdict
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.settings.toconfirm.SettingToConfirm
import com.bringyour.network.ui.settings.toconfirm.toUi
import com.bringyour.sdk.SidecarBotRunSnapshot
import com.bringyour.sdk.SidecarBotRunViewController
import com.bringyour.sdk.SidecarRunCard
import com.bringyour.sdk.SidecarRunDeadlineSnapshot
import com.bringyour.sdk.SidecarRunDeadlineViewController
import com.bringyour.sdk.SidecarRunIntent
import com.bringyour.sdk.SidecarRunQuestionsSnapshot
import com.bringyour.sdk.SidecarRunQuestionsViewController
import com.bringyour.sdk.SidecarRunRequestsSnapshot
import com.bringyour.sdk.SidecarRunRequestsViewController
import com.bringyour.sdk.Sub

/** What T1 draws around the transcript: the sdk's SidecarBotRunSnapshot. */
@Immutable
internal data class BotRunUi(
    // of the harness, which is loading while it opens
    val read: PageRead,
    // null for none: the next message starts one
    val session: BotRunSession? = null,
    // null while it is not known
    val model: BotRunModel? = null,
    // of a person who has no model, while no session is open
    val noModel: NoModelUi? = null,
    // what the next session starts with
    val next: BotRunNext = BotRunNext(),
    // null while they are not read
    val agentCount: Long? = null,
    val agentsWait: Boolean = false,
    val balanceNanoUsd: Long? = null,
    val draft: String = "",
    // the composer takes [draft] when this rises, and is ahead of it otherwise
    val draftVersion: Long = 0,
    val draftOverByteCount: Long = 0,
    // the commands that what is typed can become, Sdk.SidecarBotCommand* values
    val commands: List<String> = emptyList(),
    val canSend: Boolean = false,
    // the agent is at work: a message can also wait for all of it, and Stop ends its turn
    val canQueue: Boolean = false,
    val canStop: Boolean = false,
    // the session was cut off and can go on now
    val canGoOn: Boolean = false,
    val sending: Boolean = false,
    val notice: BotRunNotice? = null,
    val modelChange: BotRunModelChange? = null,
    val compact: BotRunCompact? = null,
    val open: BotRunOpen? = null,
    val firstPass: BotRunFirstPass? = null,
    // what became of a job that was stopped and of a message that was taken back
    val acts: BotRunActs = BotRunActs(),
)

@Immutable
internal data class BotRunSession(
    val agentId: String,
    val runId: String,
    val name: String = "",
    // an Sdk.SidecarBotSession* value
    val state: String = "",
    val running: Boolean = false,
    // the app closed while its agent was at work, and nothing went on since
    val cutOff: Boolean = false,
    // it read content from outside
    val tainted: Boolean = false,
    // the task type its model was picked for
    val taskId: String = "",
    // strong or weak as the model was measured, "" where it was not
    val strengthId: String = "",
    val contextTokens: Long = 0,
    // 0 where it is not known, and then there is no percent
    val contextWindow: Long = 0,
    val contextPercent: Long = 0,
    val contextNearFull: Boolean = false,
)

@Immutable
internal data class BotRunModel(
    val name: String,
    val shortName: String,
    // an Sdk.SidecarBotModelSeen* value
    val seen: String = "",
    // an Sdk.SidecarBotHold* value, and the model on this device that can be used instead
    val holdReason: String = "",
    val localModel: String = "",
    // after Stop it may still finish its answer, which the person pays for
    val stopCharged: Boolean = false,
    // the person's own plan that it runs on, "" for none
    val planName: String = "",
)

/** [fallback] is another model that goes on where the first one fails, "" for none. */
@Immutable
internal data class BotRunNext(val fallback: String = "", val singleAttempt: Boolean = false)

/** [id] is an Sdk.SidecarBotNotice* value. */
@Immutable
internal data class BotRunNotice(
    val id: String,
    val text: String = "",
    // an Sdk.SidecarBotFailed* value, "" for a cause this build doesn't know
    val failedId: String = "",
)

@Immutable
internal data class BotRunModelChange(
    // ConfirmModel names it
    val version: Long,
    // an Sdk.SidecarBotModelChange* value
    val state: String,
    val fromModel: String,
    val toModel: String,
    val contextTokens: Long = 0,
    val writeNanoUsd: Long = 0,
    val readNanoUsd: Long = 0,
    val cachedPercent: Long = 0,
    val offline: Boolean = false,
    val failedId: String = "",
)

@Immutable
internal data class BotRunCompact(
    // an Sdk.SidecarBotCompact* value
    val state: String,
    val contextTokens: Long = 0,
    val contextWindow: Long = 0,
    val focus: String = "",
    val failed: Boolean = false,
    val offline: Boolean = false,
    val failedId: String = "",
)

/** A page that a command opens, [id] an Sdk.SidecarBotCommand* value, with what is looked for. */
@Immutable
internal data class BotRunOpen(val id: String, val text: String)

@Immutable
internal data class BotRunFirstPass(val agentId: String, val runId: String)

/** The sdk's controller of T1 around its transcript (SidecarBotRunViewController). */
internal class SdkBotRunController(override val viewController: SidecarBotRunViewController) : KitController<SidecarBotRunSnapshot, BotRunUi> {
    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarBotRunSnapshot? = viewController.snapshot.takeIf { it.version != version }

    override fun version(snapshot: SidecarBotRunSnapshot): Long = snapshot.version

    override fun close() = viewController.close()

    override fun read(snapshot: SidecarBotRunSnapshot, previous: BotRunUi?) = BotRunUi(
        read = snapshot.read.toPage(),
        session = snapshot.session?.let {
            BotRunSession(
                it.agentId, it.runId, it.name, it.state, it.running, it.cutOff, it.tainted, it.taskId, it.strengthId, it.contextTokens, it.contextWindow, it.contextPercent, it.contextNearFull,
            )
        },
        model = snapshot.model?.let { BotRunModel(it.name, it.shortName, it.seen, it.holdReason, it.localModel, it.stopCharged, it.planName) },
        noModel = noModelUi(snapshot.noModel),
        next = snapshot.next?.let { BotRunNext(it.fallback, it.singleAttempt) } ?: BotRunNext(),
        agentCount = if (snapshot.hasAgentCount) snapshot.agentCount else null,
        agentsWait = snapshot.agentsWait,
        balanceNanoUsd = if (snapshot.hasBalance) snapshot.balanceNanoUsd else null,
        draft = snapshot.draft,
        draftVersion = snapshot.draftVersion,
        draftOverByteCount = snapshot.draftOverByteCount,
        commands = snapshot.commands.values(),
        canSend = snapshot.canSend,
        canQueue = snapshot.canQueue,
        canStop = snapshot.canStop,
        canGoOn = snapshot.canGoOn,
        sending = snapshot.sendingMode.isNotEmpty(),
        notice = snapshot.notice?.let { BotRunNotice(it.id, it.text, it.failedId) },
        modelChange = snapshot.modelChange?.let {
            BotRunModelChange(
                it.version, it.state, it.fromModelName.ifEmpty { it.fromModel }, it.toModelName.ifEmpty { it.toModel },
                it.contextTokens, it.writeNanoUsd, it.readNanoUsd, it.cachedPercent, it.offline, it.failedId,
            )
        },
        compact = snapshot.compact?.let { BotRunCompact(it.state, it.contextTokens, it.contextWindow, it.focus, it.failed, it.offline, it.failedId) },
        open = snapshot.open?.let { BotRunOpen(it.id, it.text) },
        firstPass = snapshot.firstPass?.let { BotRunFirstPass(it.agentId, it.runId) },
        acts = botRunActs(snapshot.acts),
    )
}

/** The run's deadline and what it understood (T33): the sdk's SidecarRunDeadlineSnapshot. */
@Immutable
internal data class BotRunDeadlineUi(
    val agentId: String,
    // null while there is none
    val card: BotRunCard? = null,
    // the change under way, an Sdk.SidecarRunAct* value or "": no other can be made
    val act: String = "",
    // the last one that was not made, and why
    val failedAct: String = "",
    val failedReason: String = "",
)

@Immutable
internal data class BotRunCard(
    val runId: String,
    // a change of the deadline names it
    val revision: Long,
    // an Sdk.SidecarRun* phase, "" for one that this build does not know
    val phase: String = "",
    // 0 for no deadline, and who set it, an Sdk.SidecarRunDue* value
    val dueMillis: Long = 0,
    val dueFrom: String = "",
    val readyMillis: Long = 0,
    val overdueMinutes: Long = 0,
    val remainingMinutes: Long = 0,
    val firstCount: Long = 0,
    val firstCheckedCount: Long = 0,
    val laterCount: Long = 0,
    val laterKeptCount: Long = 0,
    val skeletonWorking: Boolean = false,
    val canChangeDue: Boolean = false,
    val canExtend: Boolean = false,
    val canStop: Boolean = false,
    val canReview: Boolean = false,
    val intent: BotRunIntent? = null,
    val movable: List<BotRunStep> = emptyList(),
    val cuts: List<BotRunCut> = emptyList(),
    // the passes that ended, in their order
    val passes: List<BotRunPass> = emptyList(),
    val hosts: List<BotRunHost> = emptyList(),
    // of the hosts together, -1 for none
    val cpuPercent: Long = -1,
)

@Immutable
internal data class BotRunIntent(
    val goal: String = "",
    val ask: String = "",
    val done: String = "",
    // each with what answers it, "" for nothing yet
    val asks: List<Pair<String, String>> = emptyList(),
    val firstPass: List<String> = emptyList(),
    val firstPassMinutes: Long = 0,
    // each with why
    val later: List<Pair<String, String>> = emptyList(),
    // offered beside the ask, each with why
    val offers: List<Pair<String, String>> = emptyList(),
    // each with what the agent takes it to be
    val unclear: List<Pair<String, String>> = emptyList(),
)

@Immutable
internal data class BotRunStep(val id: String, val title: String, val minutes: Long)

@Immutable
internal data class BotRunCut(val id: String, val title: String, val why: String, val canMoveBack: Boolean)

/** [kind] is an Sdk.SidecarRunResult* value. The checks and what the reviewer said are a tool's and a model's words. */
@Immutable
internal data class BotRunPass(val kind: String, val atMillis: Long, val checks: String, val detail: String, val review: String)

@Immutable
internal data class BotRunHost(
    val deviceId: String,
    val name: String,
    val cpuPercent: Long,
    val memoryUsedBytes: Long,
    val memoryBytes: Long,
    val diskUsedBytes: Long,
    val diskBytes: Long,
)

internal class SdkBotRunDeadlineController(
    override val viewController: SidecarRunDeadlineViewController,
) : KitController<SidecarRunDeadlineSnapshot, BotRunDeadlineUi> {
    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarRunDeadlineSnapshot? = viewController.snapshot.takeIf { it.version != version }

    override fun version(snapshot: SidecarRunDeadlineSnapshot): Long = snapshot.version

    override fun close() = viewController.close()

    override fun read(snapshot: SidecarRunDeadlineSnapshot, previous: BotRunDeadlineUi?) =
        BotRunDeadlineUi(snapshot.agentId, snapshot.card?.toUi(), snapshot.act, snapshot.failedAct, snapshot.failedReason)
}

private fun SidecarRunCard.toUi() = BotRunCard(
    runId = runId,
    revision = revision,
    phase = phase,
    dueMillis = dueMillis,
    dueFrom = dueFrom,
    readyMillis = readyMillis,
    overdueMinutes = overdueMinutes,
    remainingMinutes = remainingMinutes,
    firstCount = firstCount,
    firstCheckedCount = firstCheckedCount,
    laterCount = laterCount,
    laterKeptCount = laterKeptCount,
    skeletonWorking = skeletonWorking,
    canChangeDue = canChangeDue,
    canExtend = canExtend,
    canStop = canStop,
    canReview = canReview,
    intent = intent?.toUi(),
    movable = sdkValues(movable.len(), movable::get) { BotRunStep(it.stepId, it.title, it.minutes) },
    cuts = sdkValues(cuts.len(), cuts::get) { BotRunCut(it.stepId, it.title, it.why, it.canMoveBack) },
    passes = sdkValues(results.len(), results::get) { BotRunPass(it.kind, it.atMillis, it.checks, it.detail, it.review) },
    hosts = sdkValues(hosts.len(), hosts::get) {
        BotRunHost(it.deviceId, it.name, it.cpuPercent, it.memoryUsedBytes, it.memoryBytes, it.diskUsedBytes, it.diskBytes)
    },
    cpuPercent = cpuPercent,
)

private fun SidecarRunIntent.toUi() = BotRunIntent(
    goal = goal,
    ask = ask,
    done = done,
    asks = sdkValues(asks.len(), asks::get) { it.text to it.answered },
    firstPass = firstPass.values(),
    firstPassMinutes = firstPassMinutes,
    later = sdkValues(later.len(), later::get) { it.text to it.why },
    offers = sdkValues(also.len(), also::get) { it.text to it.why },
    unclear = sdkValues(unclear.len(), unclear::get) { it.text to it.takes },
)

/** What a run asked the person (T32): the sdk's SidecarRunQuestionsSnapshot, those that wait among those settled. */
@Immutable
internal data class BotRunQuestionsUi(val agentId: String, val questions: List<BotRunQuestion> = emptyList())

@Immutable
internal data class BotRunQuestion(
    val key: String,
    val version: Long,
    // an Sdk.SidecarRunQuestion* state
    val state: String,
    // it read outside content before it asked
    val tainted: Boolean = false,
    // the agent goes on meanwhile with what the answer does not change
    val working: Boolean = false,
    val deadlineMillis: Long = 0,
    val parts: List<BotQuestionPart> = emptyList(),
    // choosing sends it
    val oneTap: Boolean = false,
    val canSend: Boolean = false,
    val canSendRecommended: Boolean = false,
    val failedReason: String = "",
    // what it came to, each with its part's name
    val answers: List<Pair<String, String>> = emptyList(),
    // of one withdrawn
    val why: String = "",
)

internal class SdkBotRunQuestionsController(
    override val viewController: SidecarRunQuestionsViewController,
) : KitController<SidecarRunQuestionsSnapshot, BotRunQuestionsUi> {
    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarRunQuestionsSnapshot? = viewController.snapshot.takeIf { it.version != version }

    override fun version(snapshot: SidecarRunQuestionsSnapshot): Long = snapshot.version

    override fun close() = viewController.close()

    override fun read(snapshot: SidecarRunQuestionsSnapshot, previous: BotRunQuestionsUi?): BotRunQuestionsUi {
        val held = previous?.questions.orEmpty().associateBy { it.key }
        val questions = snapshot.questions
        return BotRunQuestionsUi(
            snapshot.agentId,
            sdkValues(questions.len(), questions::get) { question ->
                held[question.key]?.takeIf { it.version == question.version } ?: run {
                    val answers = question.answers
                    BotRunQuestion(
                        key = question.key,
                        version = question.version,
                        state = question.state,
                        tainted = question.tainted,
                        working = question.working,
                        deadlineMillis = question.deadlineMillis,
                        parts = botQuestionParts(question.parts),
                        oneTap = question.oneTap,
                        canSend = question.canSend,
                        canSendRecommended = question.canSendRecommended,
                        failedReason = question.failedReason,
                        answers = sdkValues(answers.len(), answers::get) { answer ->
                            answer.header to (answer.labels.values() + answer.other).filter(String::isNotBlank).joinToString(", ")
                        },
                        why = question.why,
                    )
                }
            },
        )
    }
}

/** What a run waits for the person to say (its dialogs, T23 among them): the sdk's SidecarRunRequestsSnapshot. */
@Immutable
internal data class BotRunRequestsUi(
    val agentId: String,
    val requests: List<BotRunRequest> = emptyList(),
    // the one line of each disclosure that a web search named, by its id
    val disclosureLines: Map<String, String> = emptyMap(),
)

@Immutable
internal data class BotRunRequest(
    val key: String,
    val version: Long,
    // an Sdk.SidecarRunRequest* kind and an Sdk.SidecarRunPurpose* value
    val kind: String,
    val purpose: String = "",
    // its title, message and options are a tool's, a program's or a model's
    val untrusted: Boolean = false,
    val title: String = "",
    val message: String = "",
    val options: List<BotRunRequestOption> = emptyList(),
    val placeholder: String = "",
    val text: String = "",
    // the name to show of the model that it is about
    val model: String = "",
    val provider: String = "",
    // why a call failed, an Sdk.SidecarThreadFailed* value, and what is known beside it
    val code: String = "",
    val reason: String = "",
    // who can add credit where the person cannot
    val buyer: String = "",
    // the plan at its limit, and when that ends, 0 where the company did not say
    val plan: String = "",
    val resetMillis: Long = 0,
    // whose plan it is, when it is asked again by itself, and its page of what is left; 0 and "" for none
    val planCompany: String = "",
    val retryMillis: Long = 0,
    val usageUrl: String = "",
    // of a provider key that can't be used: which one, what stopped it, and what its provider said
    val providerKey: String = "",
    val providerKeyName: String = "",
    // an Sdk.SidecarRunKeyStop* value
    val providerKeyStop: String = "",
    val providerText: String = "",
    // the call that failed may have cost something already, and a second try costs again
    val maybeCharged: Boolean = false,
    // of a delivery review, null where [message] has the whole of it
    val review: DeliveryVerdict? = null,
    // what the models wait for since a device was removed, each as it holds until then
    val settings: List<SettingToConfirm> = emptyList(),
    val canAlwaysWait: Boolean = false,
    val alwaysWait: Boolean = false,
    val alwaysWaitFailed: Boolean = false,
    // the service to connect, null for one that doesn't read
    val connect: AskedService? = null,
    // null until it is read, which [disclosureRead] tells of
    val disclosure: BotRunDisclosure? = null,
    val disclosureRead: PageRead? = null,
    val canAnswer: Boolean = false,
    val canCancel: Boolean = false,
    val sending: Boolean = false,
    val failedReason: String = "",
)

@Immutable
internal data class BotRunRequestOption(
    // what Choose takes
    val option: String,
    // an Sdk.SidecarRunChoice* value; the words to show are [label] where it is ""
    val choice: String = "",
    // of a paid model, for a million tokens of each kind; null for none
    val price: BotRunModelPrice? = null,
    val label: String = option,
    // of an answer that is a model, a Sdk.SidecarModelTier* value
    val tierId: String = "",
)

@Immutable
internal data class BotRunModelPrice(val model: String, val inputNanoUsd: Long, val cachedInputNanoUsd: Long, val outputNanoUsd: Long)

/** The whole text the person accepts, and what the acknowledgment names it by. */
@Immutable
internal data class BotRunDisclosure(
    val textVersion: Long,
    val textRevision: Long,
    val locale: String,
    val label: String,
    val summary: String,
    val exposed: List<String>,
    val private: List<String>,
    val asks: String,
    // what it is about (disclosureSubject)
    val id: String = "",
)

internal class SdkBotRunRequestsController(
    override val viewController: SidecarRunRequestsViewController,
) : KitController<SidecarRunRequestsSnapshot, BotRunRequestsUi> {
    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarRunRequestsSnapshot? = viewController.snapshot.takeIf { it.version != version }

    override fun version(snapshot: SidecarRunRequestsSnapshot): Long = snapshot.version

    override fun close() = viewController.close()

    override fun read(snapshot: SidecarRunRequestsSnapshot, previous: BotRunRequestsUi?): BotRunRequestsUi {
        val held = previous?.requests.orEmpty().associateBy { it.key }
        val requests = snapshot.requests
        val disclosures = snapshot.disclosures
        return BotRunRequestsUi(
            snapshot.agentId,
            sdkValues(requests.len(), requests::get) { request ->
                held[request.key]?.takeIf { it.version == request.version } ?: run {
                    val options = request.options
                    BotRunRequest(
                        key = request.key,
                        version = request.version,
                        kind = request.kind,
                        purpose = request.purpose,
                        untrusted = request.untrusted,
                        title = request.title,
                        message = request.message,
                        options = sdkValues(options.len(), options::get) {
                            BotRunRequestOption(
                                it.option,
                                it.choice,
                                if (!it.hasPrice) null else {
                                    BotRunModelPrice(it.model, it.inputNanoUsdPerMillion, it.cachedInputNanoUsdPerMillion, it.outputNanoUsdPerMillion)
                                },
                                tierId = it.tierId,
                            )
                        },
                        placeholder = request.placeholder,
                        text = request.text,
                        model = request.modelName.ifEmpty { request.model },
                        provider = request.provider,
                        code = request.code,
                        reason = request.reason,
                        buyer = request.buyer,
                        plan = request.plan,
                        resetMillis = request.resetMillis,
                        planCompany = request.planCompany,
                        retryMillis = request.retryMillis,
                        usageUrl = request.usageUrl,
                        providerKey = request.providerKey,
                        providerKeyName = request.providerKeyName,
                        providerKeyStop = request.providerKeyStop,
                        providerText = request.providerText,
                        maybeCharged = request.maybeCharged,
                        review = request.review?.toVerdict(),
                        settings = request.settings.toUi(),
                        canAlwaysWait = request.canAlwaysWait,
                        alwaysWait = request.alwaysWait,
                        alwaysWaitFailed = request.alwaysWaitFailed,
                        connect = request.connect?.toUi(),
                        disclosure = request.disclosure?.let {
                            BotRunDisclosure(
                                it.textVersion, it.textRevision, it.locale, it.labelText, it.summary, it.exposed.values(), it.private.values(), it.asksText, it.id,
                            )
                        },
                        disclosureRead = request.disclosureRead?.toPage(),
                        canAnswer = request.canAnswer,
                        canCancel = request.canCancel,
                        sending = request.sending,
                        failedReason = request.failedReason,
                    )
                }
            },
            disclosureLines = sdkValues(disclosures.len(), disclosures::get) { it.id to it.summary }.toMap(),
        )
    }
}
