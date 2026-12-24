package com.bringyour.network.ui.bot.attached

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarAttachedRun
import com.bringyour.sdk.SidecarAttachedRunsSnapshot
import com.bringyour.sdk.SidecarAttachedRunsViewController
import com.bringyour.sdk.SidecarAttachedSend
import com.bringyour.sdk.SidecarAttachedSession
import com.bringyour.sdk.Sub

/** What T19 to T22 draw: the sdk's SidecarAttachedRunsSnapshot. */
@Immutable
internal data class BotAttachedUi(
    val shown: KitShown,
    val updatedAtMillis: Long = 0,
    // the chat's cards
    val open: List<BotAttachedRun> = emptyList(),
    val runCount: Int = 0,
    val needsYouCount: Int = 0,
    val workingCount: Int = 0,
    val queuedCount: Int = 0,
    val endedCount: Int = 0,
    val window: KitWindow<BotAttachedRun>,
    val canSearch: Boolean = false,
    val query: String = "",
    // a SidecarAttachedFilter* value, "" for all
    val filter: String = "",
    val noMatch: Boolean = false,
    // the open one, its texts whole
    val run: BotAttachedRun? = null,
    val send: BotAttachedSend? = null,
)

/** One run in a session of a harness. What it answers, its tool and its prompt are the session's text. */
@Immutable
internal data class BotAttachedRun(
    override val key: String,
    val device: String = "",
    val session: String = "",
    val project: String = "",
    val harness: String = "",
    val model: String = "",
    val effort: String = "",
    val task: String = "",
    val sentMillis: Long = 0,
    // a SidecarAttached* state
    val state: String = "working",
    val position: Int = 0,
    val away: Boolean = false,
    // it starts, or takes words, after the turn that runs
    val afterTurn: Boolean = false,
    val reasonText: String = "",
    val code: String = "",
    val tool: String = "",
    val lastWords: String = "",
    val result: String = "",
    val stopReason: String = "",
    val isCut: Boolean = false,
    val prompt: BotAttachedPrompt? = null,
    val canStop: Boolean = false,
    val canSteer: Boolean = false,
    // "new_session" or "queue" where the person can change that
    val switchTo: String = "",
    // a SidecarAttachedAct* on its way, and the last one that was not taken
    val sending: String = "",
    val failedReason: String = "",
    val unsentText: String = "",
) : KitRowValue {
    val ended: Boolean get() = state == "finished" || state == "failed" || state == "stopped"
}

@Immutable
internal data class BotAttachedPrompt(
    val id: String,
    val text: String,
    val device: String,
    // "answer", "answered", "elsewhere" or "there"
    val state: String,
    val canAnswer: Boolean,
)

/** A task on its way to a session. */
@Immutable
internal data class BotAttachedSend(
    val version: Long,
    // a SidecarAttachedSend* step
    val step: String,
    val task: String = "",
    val model: String = "",
    val sessions: List<BotAttachedSession> = emptyList(),
    // of all of them, listed or not
    val sessionCount: Int = 0,
    val canSearch: Boolean = false,
    val query: String = "",
    val hasMore: Boolean = false,
    val harnesses: List<String> = emptyList(),
    val session: BotAttachedSession? = null,
    // the harness's disclosure, whole; null until it is read
    val disclosure: BotAttachedDisclosure? = null,
    val disclosureShown: KitShown,
    val failedReason: String = "",
    val canResend: Boolean = false,
)

@Immutable
internal data class BotAttachedDisclosure(val summary: String, val exposed: List<String>, val private: List<String>, val asks: String)

@Immutable
internal data class BotAttachedSession(
    val key: String,
    val device: String,
    val project: String,
    val session: String,
    val harness: String,
    val model: String = "",
    val effort: String = "",
    // what it may do without asking, in the harness's words
    val permission: String = "",
    val busy: Boolean = false,
)

/** The sdk's controller of the runs in open harnesses (SidecarAttachedRunsViewController), which decides everything of T19 to T22. */
internal class SdkBotAttachedController(
    override val viewController: SidecarAttachedRunsViewController,
) : KitController<SidecarAttachedRunsSnapshot, BotAttachedUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarAttachedRunsSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarAttachedRunsSnapshot): Long = snapshot.version

    override fun close() = viewController.close()

    override fun read(snapshot: SidecarAttachedRunsSnapshot, previous: BotAttachedUi?): BotAttachedUi {
        val read = snapshot.read
        val open = snapshot.open
        return BotAttachedUi(
            shown = kitShown(read.state, read.stale, read.canRetry),
            updatedAtMillis = read.updatedAtMillis,
            open = sdkValues(open.len(), open::get, ::run),
            runCount = snapshot.runCount.toInt(),
            needsYouCount = snapshot.needsYouCount.toInt(),
            workingCount = snapshot.workingCount.toInt(),
            queuedCount = snapshot.queuedCount.toInt(),
            endedCount = snapshot.endedCount.toInt(),
            window = snapshot.list.toWindow(snapshot.list.rows(previous?.window?.rows, snapshot.rows::get, ::run), KitNewest.First, snapshot.version),
            canSearch = snapshot.canSearch,
            query = snapshot.query,
            filter = snapshot.filter,
            noMatch = snapshot.noMatch,
            run = snapshot.run?.let(::run),
            send = snapshot.send.takeIf { it.step.isNotEmpty() }?.let(::send),
        )
    }

    private fun run(run: SidecarAttachedRun) = BotAttachedRun(
        key = run.key,
        device = run.device,
        session = run.session,
        project = run.project,
        harness = run.harness,
        model = run.modelName,
        effort = run.effort,
        task = run.task,
        sentMillis = run.sentMillis,
        state = run.state,
        position = run.position.toInt(),
        away = run.away,
        afterTurn = run.afterTurn || run.reasonId == "session_turn" || run.steer == "after_turn",
        reasonText = run.reasonText,
        code = run.code,
        tool = run.tool,
        lastWords = run.lastWords,
        result = run.result,
        stopReason = run.stopReason,
        isCut = run.isCut,
        prompt = run.prompt?.let { BotAttachedPrompt(it.id, it.text, it.device, it.state, it.canAnswer) },
        canStop = run.canStop,
        canSteer = run.steer.isNotEmpty(),
        switchTo = run.switchTo,
        sending = run.sending,
        failedReason = run.failedReason,
        unsentText = run.unsentText,
    )

    private fun send(send: SidecarAttachedSend): BotAttachedSend {
        val sessions = send.sessions
        val harnesses = send.harnesses
        val read = send.disclosureRead
        return BotAttachedSend(
            version = send.version,
            step = send.step,
            task = send.task,
            model = send.modelName,
            sessions = sdkValues(sessions.len(), sessions::get, ::session),
            sessionCount = send.sessionCount.toInt(),
            canSearch = send.canSearch,
            query = send.query,
            hasMore = send.hasMore,
            harnesses = sdkValues(harnesses.len(), harnesses::get) { it },
            session = send.session?.let(::session),
            disclosure = send.disclosure?.let {
                val exposed = it.exposed
                val private = it.private
                BotAttachedDisclosure(
                    summary = it.summary,
                    exposed = sdkValues(exposed.len(), exposed::get) { line -> line },
                    private = sdkValues(private.len(), private::get) { line -> line },
                    asks = it.asksText,
                )
            },
            disclosureShown = kitShown(read.state, read.stale, read.canRetry),
            failedReason = send.failedReason,
            canResend = send.canResend,
        )
    }

    private fun session(session: SidecarAttachedSession) = BotAttachedSession(
        session.key, session.device, session.project, session.session, session.harness, session.modelName, session.effort, session.permission, session.busy,
    )
}
