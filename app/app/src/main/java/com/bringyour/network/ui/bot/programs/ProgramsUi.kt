package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarProgramPlace
import com.bringyour.sdk.SidecarProgramRow
import com.bringyour.sdk.SidecarProgramsSnapshot
import com.bringyour.sdk.SidecarProgramsViewController

/** T13, the member's programs (sdk, sidecar_programs_view_controller.go). */
@Immutable
internal data class ProgramsUi(
    val read: PageRead,
    val count: Long,
    // more than a hundred: filters over the rows, which come in pages
    val large: Boolean,
    val groups: List<ProgramGroup>,
    val canSearch: Boolean,
    val search: String,
    val activityId: String,
    val kindId: String,
    val placeId: String,
    val found: Long,
    val rows: KitWindow<ProgramItem>,
    val external: List<ProgramExternal>,
    val partial: Boolean,
    val statusFailed: Boolean,
)

/** Programs under one heading: an Sdk.SidecarProgramSection* or a SidecarProgram* activity id. */
@Immutable
internal data class ProgramGroup(val id: String, val count: Long, val urgent: Boolean)

@Immutable
internal data class ProgramItem(
    override val key: String,
    override val group: String = "",
    // untrusted, as is the source
    val name: String,
    // an Sdk.SidecarProgramKind* value
    val kindId: String = "",
    val source: String = "",
    val favorite: Boolean = false,
    val agentsRunning: Long = 0,
    val agentsTotal: Long = 0,
    val places: List<ProgramPlaceUi> = emptyList(),
    val spendTodayNanoUsd: Long? = null,
    val nextRunAtMillis: Long = 0,
    val schedulePaused: Boolean = false,
    val problemCount: Long = 0,
    val status: WorkStatus,
    val runId: String = "",
    val canSchedule: Boolean = false,
    val canStop: Boolean = false,
    // an Sdk.SidecarProgramAct* value: the one being made, and the one that failed
    val makingId: String = "",
    val failedId: String = "",
    // off until the person keeps a text: a removed device wrote its newest
    val notChecked: Boolean = false,
) : KitRowValue

@Immutable
internal data class ProgramPlaceUi(val kindId: String, val name: String)

/** An agent of no program, seen on one of the member's devices. */
@Immutable
internal data class ProgramExternal(
    val name: String,
    val harness: String = "",
    val model: String = "",
    val running: Boolean = false,
    val place: ProgramPlaceUi? = null,
)

internal fun programsController(controller: SidecarProgramsViewController) =
    object : KitController<SidecarProgramsSnapshot, ProgramsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarProgramsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarProgramsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarProgramsSnapshot, previous: ProgramsUi?): ProgramsUi {
            val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, SidecarProgramRow::toItem)
            return ProgramsUi(
                read = snapshot.read.toPage(),
                count = snapshot.count,
                large = snapshot.size == Sdk.SidecarSizeLarge,
                groups = sdkValues(snapshot.groups.len(), snapshot.groups::get) { ProgramGroup(it.id, it.count, it.urgent) },
                canSearch = snapshot.canSearch,
                search = snapshot.search,
                activityId = snapshot.activityGroup,
                kindId = snapshot.kind,
                placeId = snapshot.place,
                found = snapshot.found,
                rows = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
                external = sdkValues(snapshot.external.len(), snapshot.external::get) {
                    ProgramExternal(it.name, it.harness, it.model, it.running, it.place?.toUi())
                },
                partial = snapshot.partial,
                statusFailed = snapshot.statusFailed,
            )
        }
    }

internal fun SidecarProgramRow.toItem() = ProgramItem(
    key = key,
    group = group,
    name = name,
    kindId = kind,
    source = source,
    favorite = favorite,
    agentsRunning = agentsRunning,
    agentsTotal = agentsTotal,
    places = sdkValues(places.len(), places::get, SidecarProgramPlace::toUi),
    spendTodayNanoUsd = if (hasSpendToday) spendTodayNanoUsd else null,
    nextRunAtMillis = nextRunAtMillis,
    schedulePaused = schedulePaused,
    problemCount = problemCount,
    status = status.toWork(),
    runId = runId,
    canSchedule = canSchedule,
    canStop = canStop,
    makingId = making,
    failedId = failed,
    notChecked = notChecked,
)

internal fun SidecarProgramPlace.toUi() = ProgramPlaceUi(kind, name)
