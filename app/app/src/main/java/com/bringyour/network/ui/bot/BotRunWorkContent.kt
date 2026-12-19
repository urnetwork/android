package com.bringyour.network.ui.bot

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.bot.plan.BotWorkPlanContent
import com.bringyour.network.ui.bot.plan.BotWorkPlanLabels
import com.bringyour.network.ui.bot.plan.BotWorkPlanLayout
import com.bringyour.network.ui.bot.plan.BotWorkPlanRequest
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted

/*
 * The session's Work in T1: the thin bar with its busy dot under the session
 * pill, the plan cards' words, and T25 over the run. Every word comes from
 * the strings; the plan's own text (its goal, its steps' titles and notes) a
 * model wrote, and shows as plain text.
 */

/** The bar under the session pill: its busy dot, the bar and its words, and Needs you. It opens the plan. */
@Composable
internal fun BotRunWorkStrip(
    work: BotWorkUi,
    labels: BotWorkLabels,
    opens: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    layout: BotWorkLayout = BotWorkLayout(),
) {
    if (work == BotWorkUi.Hidden) {
        return
    }
    val snapshot = when (work) {
        is BotWorkUi.Current -> work.snapshot
        is BotWorkUi.Closed -> work.last
        else -> null
    }
    val live = work is BotWorkUi.Current
    val activity = snapshot?.activity?.takeIf { live }
    // a guess of the time left only while the run works on its own (Q-UI-88)
    val progress = snapshot?.progress?.let { reported ->
        reported.copy(timeLeftSeconds = reported.timeLeftSeconds?.takeIf {
            live && reported.ended == null && (activity?.needsYou ?: 0) <= 0
        })
    }
    val indicator = progress?.let { BotWorkIndicatorText(it, snapshot.activeBatch()) }
    val words = when {
        indicator != null -> labels.visibleProgress(indicator).ifEmpty { null }
        work is BotWorkUi.Closed && !work.finalStateAvailable -> labels.finalStateUnavailable
        work == BotWorkUi.Failed || (live && snapshot?.progress == null) -> labels.unavailable
        else -> null
    }
    val action = if (opens && snapshot != null) {
        Modifier.clickable(onClickLabel = labels.openPlan, role = Role.Button, onClick = onOpen)
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(layout.cardRadius))
            .then(action)
            .heightIn(min = layout.minimumTarget)
            .padding(horizontal = layout.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(layout.rowPadding),
    ) {
        Box(modifier = Modifier.size(layout.dotDiameter), contentAlignment = Alignment.Center) {
            activity?.let { BotWorkDot(it.displayBusy, layout) }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(layout.spacing)) {
            if (work == BotWorkUi.Loading) {
                Box(modifier = Modifier.clearAndSetSemantics { contentDescription = labels.loading }) {
                    SkeletonLine(layout.trackHeight)
                }
            } else {
                BotWorkTrack(snapshot, indicator?.let(labels.spokenProgress), layout)
            }
            words?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            activity?.let {
                Text(
                    labels.activity(it),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        activity?.needsYou?.takeIf { 0 < it }?.let { count ->
            Text(
                if (activity.displayBusy == BotWorkBusy.Working) {
                    stringResource(R.string.bot_wait_waiting_on_you, count)
                } else {
                    labels.needsYou(count)
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(layout.cardRadius))
                    .background(Amber.copy(alpha = 0.16f))
                    .padding(horizontal = layout.rowPadding, vertical = layout.spacing),
                style = MaterialTheme.typography.labelSmall,
                color = Amber,
                maxLines = 1,
            )
        }
    }
}

/** T25 over the run: the bar's plan as it stands, or a card's goal while it is still the run's goal. */
@Composable
internal fun BotRunPlanContent(
    plan: BotRunPlan,
    labels: BotWorkPlanLabels,
    tiers: BotWorkTierSettings,
    onBack: () -> Unit,
    onSteer: (() -> Unit)? = null,
    evidence: (@Composable (ULong) -> Unit)? = null,
) {
    val live by plan.owner.live.collectAsStateWithLifecycle()
    val current = (live.state as? BotWorkUi.Current)?.snapshot
    val currentPlan = current?.work?.let { BotWorkPlanRef(current.pair, it.goalRevision, current.revision) }
    val target = plan.target
    // never another goal than the one the card showed (an earlier goal's report is not held here)
    val reference = when {
        target == null -> currentPlan
        currentPlan != null && currentPlan.pair == target.pair && currentPlan.goalRevision == target.goalRevision -> currentPlan
        else -> target
    }
    Box(modifier = Modifier.fillMaxSize().background(PageBackground)) {
        BotWorkPlanContent(
            request = BotWorkPlanRequest(plan.owner, reference),
            currentOwner = plan.owner,
            labels = labels,
            onBack = onBack,
            layout = BotWorkPlanLayout(work = BotWorkLayout(tiers = tiers)),
            pages = plan.pages,
            onSteer = onSteer,
            evidence = evidence,
            earlier = target?.goalRevision?.takeIf { current != null && it != currentPlan?.goalRevision },
        )
    }
}

/** A plan card in the run (T26): what changed, or a new goal whole. It opens the plan where it can. */
@Composable
internal fun BotPlanCardRow(
    entry: BotTerminalEntry.Plan,
    labels: BotWorkLabels,
    opens: Boolean,
    onOpen: (BotWorkPlanRef) -> Unit,
    tiers: BotWorkTierSettings,
) {
    BotWorkChangeCard(
        card = entry.card,
        labels = labels,
        modifier = Modifier.padding(vertical = 6.dp),
        onOpenPlan = if (opens) onOpen else null,
        layout = BotWorkLayout(tiers = tiers),
    )
}

/** The Work's words in the app's language. */
@Composable
internal fun rememberBotWorkLabels(): BotWorkLabels {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) {
        val resources = context.resources
        val words = BotWorkWords(resources)
        BotWorkLabels(
            loading = resources.getString(R.string.bot_work_loading),
            unavailable = resources.getString(R.string.bot_work_unavailable),
            finalStateUnavailable = resources.getString(R.string.bot_work_final_unknown),
            openPlan = resources.getString(R.string.bot_work_open_plan),
            visibleProgress = { words.join(botWorkProgressParts(it)) },
            spokenProgress = { words.join(botWorkProgressParts(it)) },
            activity = { words.join(botWorkActivityParts(it)) },
            needsYou = { resources.getString(R.string.bot_work_needs_you, it) },
            change = { words.join(botWorkChangeParts(it)) },
            stepState = words::state,
            stepCounts = { step -> words.join(botWorkStepParts(step)).ifEmpty { null } },
            newGoal = resources.getString(R.string.bot_work_new_goal),
        )
    }
}

/** T25's words in the app's language. */
@Composable
internal fun rememberBotWorkPlanLabels(work: BotWorkLabels): BotWorkPlanLabels {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration, work) {
        val resources = context.resources
        val words = BotWorkWords(resources)
        BotWorkPlanLabels(
            work = work,
            back = resources.getString(R.string.back),
            reported = resources.getString(R.string.bot_work_reported),
            noGoal = resources.getString(R.string.bot_work_no_goal_reported),
            progressUnavailable = resources.getString(R.string.bot_work_progress_unavailable),
            lastObserved = { resources.getString(R.string.bot_work_last_observed, it) },
            additions = { resources.getQuantityString(R.plurals.bot_work_added, it, it) },
            group = { state, count -> resources.getString(R.string.bot_work_group, words.state(state), count) },
            expanded = resources.getString(R.string.expanded),
            collapsed = resources.getString(R.string.collapsed),
        )
    }
}

/** Each part of the Work's words as its string says it, joined the language's way. */
private class BotWorkWords(private val resources: Resources) {
    fun join(parts: List<BotWorkPart>): String =
        parts.map(::word).reduceOrNull { first, rest -> resources.getString(R.string.bot_work_parts, first, rest) }.orEmpty()

    fun state(state: BotWorkStepState): String = resources.getString(
        when (state) {
            BotWorkStepState.Todo -> R.string.bot_work_step_todo
            BotWorkStepState.Doing -> R.string.bot_work_step_doing
            BotWorkStepState.Done -> R.string.bot_work_step_done
            BotWorkStepState.Failed -> R.string.bot_work_step_failed
            BotWorkStepState.Skipped -> R.string.bot_work_step_skipped
            BotWorkStepState.Blocked -> R.string.bot_work_step_blocked
        },
    )

    private fun word(part: BotWorkPart): String = when (part) {
        is BotWorkPart.Of -> resources.getString(R.string.bot_work_of, part.done, part.total)
        is BotWorkPart.Failed -> plural(R.plurals.bot_work_failed, part.count)
        is BotWorkPart.MinutesLeft -> plural(R.plurals.bot_work_minutes_left, part.minutes)
        is BotWorkPart.HoursLeft -> plural(R.plurals.bot_work_hours_left, part.hours)
        is BotWorkPart.Batch -> resources.getString(R.string.bot_work_batch, part.step, part.done, part.total)
        is BotWorkPart.Open -> plural(R.plurals.bot_work_open, part.count)
        is BotWorkPart.DoneInDay -> plural(R.plurals.bot_work_done_24h, part.count)
        BotWorkPart.NoGoal -> resources.getString(R.string.bot_work_no_goal)
        is BotWorkPart.AgentsRunning -> plural(R.plurals.bot_work_agents_running, part.count)
        BotWorkPart.Done -> resources.getString(R.string.bot_work_step_done)
        is BotWorkPart.EndedAt -> resources.getString(
            when (part.end) {
                BotWorkEnd.Stopped -> R.string.bot_work_stopped_at
                BotWorkEnd.Failed -> R.string.bot_work_failed_at
                else -> R.string.bot_work_ended_at
            },
            part.done,
            part.total,
        )
        is BotWorkPart.Busy -> resources.getString(
            when (part.busy) {
                BotWorkBusy.Working -> R.string.bot_work_working
                BotWorkBusy.Waiting, BotWorkBusy.Blocked -> R.string.bot_work_waiting
                BotWorkBusy.Idle -> R.string.bot_work_idle
                BotWorkBusy.Offline -> R.string.bot_work_offline
            },
        )
        is BotWorkPart.Activity -> part.text
        is BotWorkPart.ActiveAgo -> resources.getString(R.string.bot_work_active_ago, ago(part.at.toEpochMilli()))
        is BotWorkPart.SeenAgo -> resources.getString(R.string.bot_work_seen_ago, ago(part.at.toEpochMilli()))
        is BotWorkPart.StepsDone -> plural(R.plurals.bot_work_done_count, part.count.toLong())
        is BotWorkPart.Added -> plural(R.plurals.bot_work_added, part.count.toLong())
        is BotWorkPart.Skipped -> plural(R.plurals.bot_work_skipped, part.count.toLong())
        is BotWorkPart.Blocked -> plural(R.plurals.bot_work_blocked, part.count.toLong())
        BotWorkPart.Updated -> resources.getString(R.string.bot_work_plan_updated)
    }

    // a count past what a plural selects by reads as the most the platform counts
    private fun plural(id: Int, count: Long): String {
        val shown = count.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        return resources.getQuantityString(id, shown, shown)
    }

    // the platform's own words for how long ago, in the app's language
    private fun ago(at: Long): String =
        DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
}
