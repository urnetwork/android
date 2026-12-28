package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Int64List
import com.bringyour.sdk.SidecarProgramFinish
import com.bringyour.sdk.SidecarProgramReviewLink
import com.bringyour.sdk.SidecarProgramScheduleForm
import com.bringyour.sdk.SidecarProgramScheduleSnapshot
import com.bringyour.sdk.SidecarProgramScheduleTerms
import com.bringyour.sdk.SidecarProgramScheduleViewController

/** T18, when a program runs by itself, and what for (sdk, sidecar_program_schedule_view_controller.go). */
@Immutable
internal data class ScheduleUi(
    // untrusted
    val name: String,
    val read: PageRead,
    val form: ScheduleForm? = null,
    // the kind of the last name or branch typed that was not one, "" for none
    val badEntryId: String = "",
    val review: ReviewUi = ReviewUi(),
    val terms: ScheduleTerms? = null,
)

/** When a schedule runs, in its own zone. Ids are Sdk.SidecarSchedule* values. */
@Immutable
internal data class ScheduleTime(
    // "" for a time the controls can't show
    val everyId: String,
    val hour: Int,
    val minute: Int,
    // of mon to sun
    val days: List<String>,
    // YYYY-MM-DD, "" for none yet
    val date: String,
    val hours: Int,
    val hasDue: Boolean,
    val dueHour: Int,
    val dueMinute: Int,
    val dueMinutes: Int,
    val zone: String,
)

@Immutable
internal data class ScheduleForm(
    val time: ScheduleTime,
    val runner: String,
    val runners: List<ScheduleRunner>,
    val catchUpMinutes: Long,
    val pauseMinutes: Long,
    val reach: ScheduleReach,
    val allowsFinish: Boolean,
    val finishes: List<ScheduleFinish>,
    val runBudget: String,
    val monthBudget: String,
    // it is changed, and what it reaches and costs now could not be read
    val reachUnread: Boolean,
    // Sdk.SidecarSchedule* values: what it still needs
    val problemIds: List<String>,
    // the lengths of time offered: hours, then minutes
    val hourChoices: List<Long>,
    val dueChoices: List<Long>,
    val catchUpChoices: List<Long>,
    val pauseChoices: List<Long>,
)

/** A device a schedule could run on; [unfitId] is an Sdk.SidecarRunner* value, "" where it can. */
@Immutable
internal data class ScheduleRunner(val key: String, val name: String, val unfitId: String)

/** What a run may use and reach. */
@Immutable
internal data class ScheduleReach(
    val tools: List<String>,
    val recipients: List<String>,
    val domains: List<String>,
    val sites: List<String>,
)

/** A branch a run may finish; [practiceId] is an Sdk.SidecarFinish* value. */
@Immutable
internal data class ScheduleFinish(
    val key: String,
    val repository: String,
    val branch: String,
    val target: String,
    val remote: String,
    val destination: String,
    val practiceId: String,
)

/** The schedule as it will be approved, held in the sdk to what was asked. */
@Immutable
internal data class ScheduleTerms(
    val narrows: Boolean,
    // what it allows that is not allowed now, in the daemon's words
    val widens: List<String>,
    val agents: List<ReviewerTerms>,
    val time: ScheduleTime?,
    val runnerName: String,
    val catchUpMinutes: Long,
    val pauseMinutes: Long,
    val reach: ScheduleReach,
    val calendars: List<ScheduleLink>,
    val connections: List<ScheduleLink>,
    val finishes: List<ScheduleFinish>,
    val runBudgetNanoUsd: Long,
    val monthBudgetNanoUsd: Long,
    // null where there is no cheaper time to wait for
    val cheapest: ScheduleCheapest?,
    val template: ScheduleTemplate?,
)

@Immutable
internal data class ScheduleCheapest(val on: Boolean, val seconds: Long, val savesNanoUsd: Long)

/** A calendar or a connection a run may use. */
@Immutable
internal data class ScheduleLink(val label: String, val link: String, val target: String, val methods: List<String>)

@Immutable
internal data class ScheduleTemplate(
    val id: String,
    val version: String,
    val repository: String,
    val prefix: String,
    val files: List<String>,
    // "" for no drafts
    val draftModel: String,
    val draftLabel: String,
    val draftNanoUsd: Long,
)

internal fun scheduleController(controller: SidecarProgramScheduleViewController) =
    object : KitController<SidecarProgramScheduleSnapshot, ScheduleUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarProgramScheduleSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarProgramScheduleSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarProgramScheduleSnapshot, previous: ScheduleUi?) = ScheduleUi(
            name = snapshot.programName,
            read = snapshot.read.toPage(),
            form = snapshot.form?.toUi(),
            badEntryId = snapshot.badEntry,
            review = snapshot.review.toUi(),
            terms = snapshot.terms?.toUi(),
        )
    }

internal fun SidecarProgramScheduleForm.toTime() = ScheduleTime(
    everyId = every,
    hour = hour.toInt(),
    minute = minute.toInt(),
    days = days.strings(),
    date = date,
    hours = hours.toInt(),
    hasDue = hasDue,
    dueHour = dueHour.toInt(),
    dueMinute = dueMinute.toInt(),
    dueMinutes = dueMinutes.toInt(),
    zone = timeZone,
)

private fun SidecarProgramScheduleForm.toUi() = ScheduleForm(
    time = toTime(),
    runner = runner,
    runners = sdkValues(runners.len(), runners::get) { ScheduleRunner(it.key, it.name, it.unfit) },
    catchUpMinutes = catchUpMinutes,
    pauseMinutes = pauseMinutes,
    reach = ScheduleReach(tools.strings(), recipients.strings(), domains.strings(), sites.strings()),
    allowsFinish = allowsFinish,
    finishes = sdkValues(finishes.len(), finishes::get, SidecarProgramFinish::toUi),
    runBudget = runBudget,
    monthBudget = monthBudget,
    reachUnread = reachUnread,
    problemIds = problems.strings(),
    hourChoices = hourChoices.values(),
    dueChoices = dueChoices.values(),
    catchUpChoices = catchUpChoices.values(),
    pauseChoices = pauseChoices.values(),
)

internal fun Int64List.values(): List<Long> = sdkValues(len(), this::get) { it }

private fun SidecarProgramFinish.toUi() = ScheduleFinish(key, repository, branch, target, remote, destination, practice)

private fun SidecarProgramScheduleTerms.toUi() = ScheduleTerms(
    narrows = narrows,
    widens = widens.strings(),
    agents = sdkValues(agents.len(), agents::get) { it.toUi() },
    time = `when`?.toTime()?.copy(zone = timeZone),
    runnerName = runnerName,
    catchUpMinutes = catchUpMinutes,
    pauseMinutes = pauseMinutes,
    reach = ScheduleReach(tools.strings(), recipients.strings(), domains.strings(), sites.strings()),
    calendars = sdkValues(calendars.len(), calendars::get, SidecarProgramReviewLink::toUi),
    connections = sdkValues(connections.len(), connections::get, SidecarProgramReviewLink::toUi),
    finishes = sdkValues(finishes.len(), finishes::get, SidecarProgramFinish::toUi),
    runBudgetNanoUsd = runBudgetNanoUsd,
    monthBudgetNanoUsd = monthBudgetNanoUsd,
    cheapest = if (hasCheapest) ScheduleCheapest(cheapest, cheapestSeconds, cheapestSavesNanoUsd) else null,
    template = template?.let {
        ScheduleTemplate(it.id, it.version, it.repository, it.prefix, it.files.strings(), it.draftModel, it.draftLabel, it.draftNanoUsd)
    },
)

private fun SidecarProgramReviewLink.toUi() = ScheduleLink(label, link, target, methods.strings())
