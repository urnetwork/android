package com.bringyour.network.ui.bot.tuning

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarModelTuningSnapshot
import com.bringyour.sdk.SidecarTuningInUse
import com.bringyour.sdk.SidecarTuningProgress
import com.bringyour.sdk.SidecarTuningResult
import com.bringyour.sdk.SidecarTuningSend
import com.bringyour.sdk.SidecarTuningSettingList
import com.bringyour.sdk.SidecarTuningSnapshot
import com.bringyour.sdk.SidecarTuningStart

/*
 * The tuning's pages (the core's DESIGN-COMPUTE.md, 55.9 and 55.16) as the sdk's two
 * controllers have them, in plain values read once off the main thread.
 */

/** Settings > Models > Tuning: the models by what pays for them. */
@Immutable
internal data class TuningUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    // a tuning runs in this app, or on the computer that was chosen
    val runsHere: Boolean = true,
    val devices: List<TuningDeviceUi> = emptyList(),
    // the one that was chosen, null for this device
    val device: TuningDeviceUi? = null,
    val query: String = "",
    val groups: List<TuningGroupUi> = emptyList(),
    val rows: List<TuningRowUi> = emptyList(),
    val more: KitMore = KitMore.End,
    val noMatch: Boolean = false,
)

/** Another computer of the person. [status] is a Sdk.SidecarHarness* value. */
@Immutable
internal data class TuningDeviceUi(val key: String, val name: String = "", val status: String = Sdk.SidecarHarnessUnknown)

/** [id] is a Sdk.SidecarTuningGroup* value. */
@Immutable
internal data class TuningGroupUi(val key: String, val id: String, val planName: String = "", val count: Int = 0)

/** [state], [pauseId], [whyNotId] and [staleId] are Sdk.SidecarTuning* values. */
@Immutable
internal data class TuningRowUi(
    val key: String,
    val groupKey: String,
    val name: String,
    val providerName: String = "",
    val state: String = "ready",
    val pays: String = "",
    val pauseId: String = "",
    val untilMillis: Long = 0,
    val runs: Int = 0,
    val likelyAll: Int = 0,
    val whyNotId: String = "",
    val whyNot: String = "",
    val inUseDay: String = "",
    val staleId: String = "",
)

/** One model's page. */
@Immutable
internal data class ModelTuningUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    val name: String = "",
    val fullName: String = "",
    // the computer it is about, null for this device
    val device: TuningDeviceUi? = null,
    // a Sdk.SidecarTuning* state
    val state: String = "ready",
    val whyNotId: String = "",
    val whyNot: String = "",
    val pays: String = "",
    val planName: String = "",
    val inUse: TuningInUseUi? = null,
    val tuningId: String = "",
    val progress: TuningProgressUi? = null,
    val pauseId: String = "",
    val untilMillis: Long = 0,
    val canGoOn: Boolean = false,
    val needsLimit: Boolean = false,
    val goOnLimitText: String = "",
    // it runs while the person is in the app alone
    val pausesAway: Boolean = false,
    val result: TuningResultUi? = null,
    val canForget: Boolean = false,
    // the page's one act at its foot, and a quieter one before it, Sdk.SidecarTuningAct* values or ""
    val firstActId: String = "",
    val secondActId: String = "",
    val start: TuningStartUi? = null,
    // the model that is tuned now, where that is another one
    val busyName: String = "",
    val send: TuningSendUi? = null,
    // the act under way and the last one that wasn't done, Sdk.SidecarTuningAct* values
    val act: String = "",
    val failedAct: String = "",
    val failedReason: String = "",
    val failedDetail: String = "",
    // the app was updated since the tuning paused
    val updated: Boolean = false,
    // what a tuning without a result can still send, null for none
    val unfinished: TuningUnfinishedUi? = null,
)

/** What a tuning measured before a change ended it or an update paused it, which is no verdict. */
@Immutable
internal data class TuningUnfinishedUi(val runs: Int, val canSend: Boolean, val sentDay: String = "")

/** A setting that differs from the release's: a switch, or with [effort] how hard the model thinks. */
@Immutable
internal data class TuningSettingUi(val name: String, val on: Boolean = false, val effort: String = "")

@Immutable
internal data class TuningInUseUi(val tuningId: String, val measuredDay: String, val settings: List<TuningSettingUi>, val staleId: String = "")

/** What was used of the limit is money where [charged], else tries at a run. */
@Immutable
internal data class TuningProgressUi(
    val runs: Int,
    val likelyRuns: Int,
    val likelySeconds: Long,
    val charged: Boolean,
    val used: Long,
    val limit: Long,
    // of the runs that follow
    val likelyNanoUsd: Long = 0,
    val mostNanoUsd: Long = 0,
)

@Immutable
internal data class TuningResultUi(
    val tuningId: String,
    val verdict: String,
    val nothingFound: Boolean = false,
    val carefulLost: Boolean = false,
    val settings: List<TuningSettingUi> = emptyList(),
    val runs: Int = 0,
    val solved: Int = 0,
    val solvedBefore: Int = 0,
    val hasChange: Boolean = false,
    val costPercent: Int = 0,
    val timePercent: Int = 0,
    val careful: TuningCarefulUi? = null,
    val canUse: Boolean = false,
    val canSend: Boolean = false,
    val sentDay: String = "",
)

@Immutable
internal data class TuningCarefulUi(val runs: Int, val solved: Int, val solvedBefore: Int, val rough: Boolean)

@Immutable
internal data class TuningStartUi(
    val read: PageRead,
    val charged: Boolean = false,
    val guess: Boolean = false,
    val likelyRuns: Int = 0,
    val mostRuns: Int = 0,
    val likelyNanoUsd: Long = 0,
    val mostNanoUsd: Long = 0,
    val likelySeconds: Long = 0,
    val limitText: String = "",
    val canStart: Boolean = false,
)

/** What goes to support, whole: the message, and the file's every character. */
@Immutable
internal data class TuningSendUi(
    val read: PageRead,
    val tuningId: String = "",
    val fileName: String = "",
    val fileText: String = "",
    val digest: String = "",
    val message: String = "",
    val text: String = "",
    // the model's name where it may be the person's own word
    val ownName: String = "",
    val withName: Boolean = false,
    val canSend: Boolean = false,
    val asksSecret: Boolean = false,
    val asksNotice: Boolean = false,
    val refusalId: String = "",
    val refusalDetail: String = "",
    val retryAtMillis: Long = 0,
)

internal fun tuningUi(snapshot: SidecarTuningSnapshot, previous: TuningUi?) = TuningUi(
    read = snapshot.read.toPage(),
    runsHere = snapshot.runsHere,
    devices = sdkValues(snapshot.devices.len(), snapshot.devices::get) {
        TuningDeviceUi(it.key, it.name, if (it.key == snapshot.deviceKey && snapshot.unreachable) Sdk.SidecarHarnessNotAnswering else it.status)
    },
    device = deviceUi(snapshot.deviceKey, snapshot.deviceName, snapshot.unreachable),
    query = snapshot.query,
    groups = sdkValues(snapshot.groups.len(), snapshot.groups::get) { TuningGroupUi(it.key, it.groupId, it.planName, it.count.toInt()) },
    rows = snapshot.list.rows(previous?.rows, snapshot.rows::get) {
        TuningRowUi(
            it.key, it.groupKey, it.name, it.providerName, it.state, it.pays, it.pauseId, it.untilMillis, it.runs.toInt(), it.likelyAll.toInt(),
            it.whyNotId, it.whyNot, it.inUseDay, it.staleId,
        )
    },
    more = kitMore(snapshot.list.hasOlder, snapshot.list.older),
    noMatch = snapshot.noMatch,
)

/** The computer a page looks at: ready, until the page stops hearing from it. */
private fun deviceUi(key: String, name: String, unreachable: Boolean): TuningDeviceUi? =
    if (key.isEmpty()) null else TuningDeviceUi(key, name, if (unreachable) Sdk.SidecarHarnessNotAnswering else Sdk.SidecarHarnessReady)

internal fun modelTuningUi(snapshot: SidecarModelTuningSnapshot) = ModelTuningUi(
    read = snapshot.read.toPage(),
    name = snapshot.name,
    fullName = snapshot.fullName,
    device = deviceUi(snapshot.deviceKey, snapshot.deviceName, snapshot.unreachable),
    state = snapshot.state,
    whyNotId = snapshot.whyNotId,
    whyNot = snapshot.whyNot,
    pays = snapshot.pays,
    planName = snapshot.planName,
    inUse = snapshot.inUse?.let(::inUseUi),
    tuningId = snapshot.tuningId,
    progress = snapshot.progress?.let(::progressUi),
    pauseId = snapshot.pauseId,
    untilMillis = snapshot.untilMillis,
    canGoOn = snapshot.canGoOn,
    needsLimit = snapshot.needsLimit,
    goOnLimitText = snapshot.goOnLimitText,
    pausesAway = snapshot.pausesAway,
    result = snapshot.result?.let(::resultUi),
    canForget = snapshot.canForget,
    firstActId = snapshot.firstActId,
    secondActId = snapshot.secondActId,
    start = snapshot.start?.let(::startUi),
    busyName = snapshot.busyName,
    send = snapshot.send?.let(::sendUi),
    act = snapshot.act,
    failedAct = snapshot.failedAct,
    failedReason = snapshot.failedReason,
    failedDetail = snapshot.failedDetail,
    updated = snapshot.updated,
    unfinished = snapshot.unfinished?.let { TuningUnfinishedUi(it.runs.toInt(), it.canSend, it.sentDay) },
)

private fun settingsUi(settings: SidecarTuningSettingList) =
    sdkValues(settings.len(), settings::get) { TuningSettingUi(it.name, it.on, it.effort) }

private fun inUseUi(inUse: SidecarTuningInUse) = TuningInUseUi(inUse.tuningId, inUse.measuredDay, settingsUi(inUse.settings), inUse.staleId)

private fun progressUi(progress: SidecarTuningProgress) = TuningProgressUi(
    progress.runs.toInt(), progress.likelyRuns.toInt(), progress.likelySeconds, progress.charged, progress.used, progress.limit,
    progress.likelyNanoUsd, progress.mostNanoUsd,
)

private fun resultUi(result: SidecarTuningResult) = TuningResultUi(
    tuningId = result.tuningId,
    verdict = result.verdict,
    nothingFound = result.nothingFound,
    carefulLost = result.carefulLost,
    settings = settingsUi(result.settings),
    runs = result.runs.toInt(),
    solved = result.solved.toInt(),
    solvedBefore = result.byBefore.toInt(),
    hasChange = result.hasChange,
    costPercent = result.costPercent.toInt(),
    timePercent = result.timePercent.toInt(),
    careful = result.careful?.let { TuningCarefulUi(it.runs.toInt(), it.solved.toInt(), it.byBefore.toInt(), result.carefulIsRough) },
    canUse = result.canUse,
    canSend = result.canSend,
    sentDay = result.sentDay,
)

private fun startUi(start: SidecarTuningStart) = TuningStartUi(
    read = start.read.toPage(),
    charged = start.charged,
    guess = start.guess,
    likelyRuns = start.likelyRuns.toInt(),
    mostRuns = start.mostRuns.toInt(),
    likelyNanoUsd = start.likelyNanoUsd,
    mostNanoUsd = start.mostNanoUsd,
    likelySeconds = start.likelySeconds,
    limitText = start.limitText,
    canStart = start.canStart,
)

private fun sendUi(send: SidecarTuningSend) = TuningSendUi(
    read = send.read.toPage(),
    tuningId = send.tuningId,
    fileName = send.fileName,
    fileText = send.fileText,
    digest = send.digest,
    message = send.message,
    text = send.text,
    ownName = send.ownName,
    withName = send.withName,
    canSend = send.canSend,
    asksSecret = send.asksSecret,
    asksNotice = send.asksNotice,
    refusalId = send.refusalId,
    refusalDetail = send.refusalDetail,
    retryAtMillis = send.retryAtMillis,
)
