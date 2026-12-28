package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarPlanCounts
import com.bringyour.sdk.SidecarPlanItem
import com.bringyour.sdk.SidecarPlanSnapshot
import com.bringyour.sdk.SidecarPlanStep
import com.bringyour.sdk.SidecarPlanViewController

/** T25, a run's plan, and T27, the items of one of its steps (sdk, sidecar_plan_view_controller.go). */
@Immutable
internal data class PlanUi(
    val read: PageRead,
    val status: WorkStatus? = null,
    val hasPlan: Boolean = false,
    // in the order shown, group by group
    val steps: List<PlanStep> = emptyList(),
    val omittedCount: Long = 0,
    val holds: List<PlanHold> = emptyList(),
    val endUnknown: Boolean = false,
    val earlierGoals: List<PlanGoal> = emptyList(),
    val earlier: KitMore = KitMore.End,
    val items: PlanItems? = null,
)

/** One step; its words are the program's own, so untrusted. */
@Immutable
internal data class PlanStep(
    val key: String,
    // the sdk's: the same one is the same step
    val version: Long,
    // Sdk.SidecarPlan* and Sdk.SidecarWorkStep* values
    val groupId: String,
    val stateId: String,
    val number: Int,
    val title: String,
    val note: String = "",
    val after: List<Int> = emptyList(),
    val critical: Boolean = false,
    val blockedBy: String = "",
    val later: Boolean = false,
    val skeleton: Boolean = false,
    val estimateMinutes: Long = 0,
    // null for a step without a number of its own
    val count: PlanStepCount? = null,
    // null for a step without named items
    val items: List<PlanCount>? = null,
)

@Immutable
internal data class PlanStepCount(val finished: Long, val total: Long, val unit: String)

/** How many are in one state, an Sdk.SidecarWorkStep* value. */
@Immutable
internal data class PlanCount(val stateId: String, val count: Long)

/** A call set aside until an approval, or a job that runs on. */
@Immutable
internal data class PlanHold(val key: String, val parked: Boolean, val tool: String, val on: String)

@Immutable
internal data class PlanGoal(val key: String, val goal: String, val closedAtMillis: Long, val counts: List<PlanCount>)

/** The items of the step that is open. */
@Immutable
internal data class PlanItems(
    val stepKey: String,
    val read: PageRead,
    // an Sdk.SidecarWorkStep* value shown alone, "" for all
    val stateId: String,
    val search: String,
    // the whole of those that match, in their order; empty before they are read, and where an older daemon has none
    val cells: List<PlanCell> = emptyList(),
    // the one whose items the window has alone, -1 for all
    val cell: Int = -1,
    val window: KitWindow<PlanItem>,
    // another device runs it and holds the names
    val elsewhere: Boolean,
)

/** A run of a step's items, in the state among them that needs a look first. */
@Immutable
internal data class PlanCell(val stateId: String, val count: Long)

@Immutable
internal data class PlanItem(
    override val key: String,
    val stateId: String,
    val name: String,
    val note: String,
) : KitRowValue

internal fun planController(controller: SidecarPlanViewController) = object : KitController<SidecarPlanSnapshot, PlanUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarPlanSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarPlanSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarPlanSnapshot, previous: PlanUi?): PlanUi {
        // a plan reports often and each report changes a few steps: the others stay the same values
        val held = previous?.steps.orEmpty().associateBy { it.key }
        return PlanUi(
            read = snapshot.read.toPage(),
            status = snapshot.status?.toWork(),
            hasPlan = snapshot.hasPlan,
            steps = sdkValues(snapshot.steps.len(), snapshot.steps::get) { step ->
                held[step.key]?.takeIf { it.version == step.version } ?: step.toUi()
            },
            omittedCount = snapshot.omittedCount,
            holds = sdkValues(snapshot.holds.len(), snapshot.holds::get) { PlanHold(it.key, it.parked, it.tool, it.on) },
            endUnknown = snapshot.endUnknown,
            earlierGoals = sdkValues(snapshot.earlierGoals.len(), snapshot.earlierGoals::get) {
                PlanGoal(it.key, it.goal, it.closedAtMillis, it.counts.toUi())
            },
            earlier = when {
                !snapshot.hasEarlier -> KitMore.End
                snapshot.earlierRead == Sdk.SidecarListFailed -> KitMore.Failed
                snapshot.earlierRead == Sdk.SidecarListLoading -> KitMore.Loading
                else -> KitMore.Ready
            },
            items = snapshot.items?.let {
                val rows = it.list.rows(previous?.items?.window?.rows, it.rows::get, SidecarPlanItem::toUi)
                PlanItems(
                    stepKey = it.stepKey,
                    read = it.read.toPage(),
                    stateId = it.state,
                    search = it.search,
                    cells = sdkValues(it.cells.len(), it.cells::get) { cell -> PlanCell(cell.state, cell.count) },
                    cell = it.cell.toInt(),
                    window = it.list.toWindow(rows, KitNewest.First, snapshot.version),
                    elsewhere = it.elsewhere,
                )
            },
        )
    }
}

private fun SidecarPlanStep.toUi() = PlanStep(
    key = key,
    version = version,
    groupId = group,
    stateId = state,
    number = number.toInt(),
    title = title,
    note = note,
    after = sdkValues(after.len(), after::get) { it.toInt() },
    critical = critical,
    blockedBy = blockedBy,
    later = later,
    skeleton = skeleton,
    estimateMinutes = estimateMinutes,
    count = if (hasCount) PlanStepCount(finished, total, unit) else null,
    items = if (hasItems) items.toUi() else null,
)

private fun SidecarPlanItem.toUi() = PlanItem(key, state, name, note)

// what needs a look first; a state none is in is left out
private fun SidecarPlanCounts.toUi(): List<PlanCount> = listOf(
    PlanCount(Sdk.SidecarWorkStepFailed, failed),
    PlanCount(Sdk.SidecarWorkStepBlocked, blocked),
    PlanCount(Sdk.SidecarWorkStepDoing, doing),
    PlanCount(Sdk.SidecarWorkStepTodo, todo),
    PlanCount(Sdk.SidecarWorkStepDone, done),
    PlanCount(Sdk.SidecarWorkStepSkipped, skipped),
).filter { it.count != 0L }
