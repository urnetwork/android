package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.ui.bot.BotHarnessAgent
import com.bringyour.network.ui.bot.BotModels
import com.bringyour.network.ui.bot.BotRead

/**
 * What the Bot's sessions (T9), Switch (T10) and harnesses (T2) read and do
 * (DESIGN-UI T2, T9, T10), with no sdk class in it: [BotSessionListScreenModel]
 * and its JVM tests run over a fake. The sdk's adapter
 * (BotSessionListViewModel) reads through the Harness the run screen (T1)
 * opened on the open Sidecar (BotHarnessHolder), never one of its own, and
 * answers null where T1 has opened none: opening a Harness makes it the
 * Sidecar's foreground one, which is T1's to do.
 *
 * Every answer comes on a worker thread.
 */
internal interface BotSessionListController {
    /** This device's Sidecar id: a run whose device is this one last ran here. */
    val device: String

    /** Harness.Runs("{}"): every session newest first, null where no Harness is open on this device. */
    fun runs(answer: (BotRead<List<BotSessionRun>?>) -> Unit)

    /** Harness.Agents(): the agents of this device's Harness, null where none is open. */
    fun agents(answer: (BotRead<List<BotHarnessAgent>?>) -> Unit)

    /** Models().Settings with Models().Catalog: what T10 offers where the old model can't run here. */
    fun models(answer: (BotRead<BotModels>) -> Unit)

    /** Harness.ContinuePlan(spec): T10's state for [spec], nothing started; null where no Harness is open. */
    fun continuePlan(spec: BotSessionSpec, answer: (BotRead<BotSessionPlan?>) -> Unit)

    /**
     * Harness.Continue(spec), the person's Switch after the plan for [spec]
     * was shown: the new run and the agent of this device's Harness that
     * runs it, null where no Harness is open.
     */
    fun continueRun(spec: BotSessionSpec, answer: (BotRead<BotSessionContinued?>) -> Unit)

    /** A separate link for this exact held run, never a management connection. */
    fun join(run: String, holder: String): BotSessionLink? = null

    /** No answer comes after this; what is under way is dropped. */
    fun close()
}

/** One session as Runs lists it: a run and the conversation it carries on. */
internal data class BotSessionRun(
    val runId: String,
    // the agent that wrote it, and its registered name ("" for none), as the record keeps them
    val agentId: String?,
    val agentLabel: String,
    val model: String,
    // the device that wrote it last: an agents' enclave is one of the member's devices
    val device: String,
    // the run it continues: a run and its continuations are one conversation
    val continues: String?,
    val firstMillis: Long,
    val lastMillis: Long,
    // open in this device's Harness now
    val open: Boolean,
    val claim: BotSessionClaim = BotSessionClaim.Unknown,
) {
    // a session's ids and names stay out of logs and crash reports
    override fun toString(): String = "BotSessionRun"
}

/** What a Switch asks: a continue of [runId] from its tip, on [model] ("" keeps the run's). */
internal data class BotSessionSpec(val runId: String, val model: String = "") {
    override fun toString(): String = "BotSessionSpec"
}

/** ContinuePlan's answer as T10 shows it. */
internal data class BotSessionPlan(
    val runId: String,
    // the device it last ran on
    val writer: String,
    // the model the new run takes, and the old run's where they differ
    val model: String,
    val previousModel: String,
    // this device's catalog names the old run's model
    val previousModelHere: Boolean,
    // what carries over: the taint, and the private and limited-use marks
    val tainted: Boolean,
    val privateMark: Boolean,
    val limitedUse: Boolean,
    // the path was cut above a node this device does not hold
    val cut: Boolean,
    // the run is live (its agent at work), or its liveness could not be read: a continue is refused either way
    val live: Boolean,
    val liveUnknown: Boolean,
) {
    override fun toString(): String = "BotSessionPlan"
}

/** A Switch that started: the new run, and the agent of this device's Harness running it where Agents() named one. */
internal data class BotSessionContinued(val runId: String, val agentId: String?) {
    override fun toString(): String = "BotSessionContinued"
}
