package com.bringyour.network.ui.bot.run

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarQueuedMessageList
import com.bringyour.sdk.SidecarRunActs

/*
 * What the person does to one thing inside a run that goes on (T25): one job is
 * stopped, or a message that the agent hasn't read is taken back. Whose they are
 * and what became of the act are the sdk's (sidecar_run_acts.go).
 */

/** What became of the acts: [failed] is an Sdk.SidecarRunAct* act and [failedId] why, "" for none. */
@Immutable
internal data class BotRunActs(
    // the jobs told to stop, and the messages on their way back
    val stopping: List<String> = emptyList(),
    val takingBack: List<String> = emptyList(),
    // how many messages came back, and the last one's text
    val returnedCount: Long = 0,
    val returnedText: String = "",
    val failed: String = "",
    val failedId: String = "",
)

/** A message that the agent hasn't been given. [how] is an Sdk.SidecarThreadSay* value. */
@Immutable
internal data class BotQueuedMessage(val id: String, val how: String, val text: String, val canTakeBack: Boolean = false)

/** The way to stop one job, or that it is being stopped. */
internal class BotJobStop(val stopping: Boolean, val stop: () -> Unit)

internal fun botRunActs(acts: SidecarRunActs) =
    BotRunActs(acts.stoppingJobIds.values(), acts.takingBackIds.values(), acts.returnedCount, acts.returnedText, acts.failed, acts.failedId)

internal fun botQueued(list: SidecarQueuedMessageList) =
    sdkValues(list.len(), list::get) { BotQueuedMessage(it.id, it.how, it.text, it.canTakeBack) }

/** [links] with the way to stop each job of its thread, by [onStop]; null for a thread whose jobs can't be stopped here. */
@Composable
internal fun rememberJobLinks(links: BotThreadLinks, acts: BotRunActs, onStop: ((String) -> Unit)?): BotThreadLinks {
    val shown by rememberUpdatedState(acts)
    val stop by rememberUpdatedState(onStop)
    return remember(links) {
        object : BotThreadLinks by links {
            override fun job(jobId: String): BotJobStop? = stop?.let { stop -> BotJobStop(jobId in shown.stopping) { stop(jobId) } }
        }
    }
}

/** Under a job that waits or runs beside the agent. Nothing is asked: the run goes on without it. */
@Composable
internal fun BotJobStopRow(tool: BotThreadTool, links: BotThreadLinks) {
    if (tool.jobId.isEmpty() || tool.state != Sdk.SidecarThreadToolQueued && tool.state != Sdk.SidecarThreadToolBackground) return
    val job = links.job(tool.jobId) ?: return
    if (job.stopping) KitRow(stringResource(R.string.run_act_stopping)) else KitRow(stringResource(R.string.run_act_stop_job), onClick = job.stop)
}

/** What waits for the agent to read it, over the composer. One that isn't the person's own has no button; a device from before the list tells the [texts] alone. */
@Composable
internal fun BotQueuedMessages(queued: List<BotQueuedMessage>, texts: List<String>, acts: BotRunActs, onTakeBack: ((String) -> Unit)?) {
    if (queued.isEmpty()) {
        for (text in texts) {
            Text(stringResource(R.string.bot_run_waiting_to_go, untrusted(text)), style = KitType.detail, color = TextMuted, maxLines = QUEUED_LINES, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    Column(Modifier.fillMaxWidth().heightIn(max = QUEUE_ROOM).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        Text(stringResource(R.string.run_act_queued), Modifier.semantics { heading() }, style = KitType.detail, color = TextMuted)
        for (message in queued) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(message.text, style = KitType.detail.merge(writtenText), color = TextPrimary, maxLines = QUEUED_LINES, overflow = TextOverflow.Ellipsis)
                    val how = when (message.how) {
                        Sdk.SidecarThreadSaySteer -> R.string.run_act_queued_steer
                        Sdk.SidecarThreadSayFollowUp -> R.string.run_act_queued_follow_up
                        else -> null
                    }
                    if (how != null) Text(stringResource(how), style = KitType.caption, color = TextMuted)
                }
                if (message.canTakeBack && onTakeBack != null) {
                    KitButton(KitAction(stringResource(R.string.run_act_take_back)) { onTakeBack(message.id) }, KitWeight.Text, busy = message.id in acts.takingBack)
                }
            }
        }
    }
}

/** Why the last act did nothing, said once more for each. */
@Composable
internal fun BotActFailed(acts: BotRunActs) {
    val words = actFailedWords(acts) ?: return
    Text(stringResource(words), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = KitType.detail, color = Red)
}

/** Null for no failure. One that this build doesn't know is told as one whose end nobody knows. */
internal fun actFailedWords(acts: BotRunActs): Int? = if (acts.failed.isEmpty()) null else when (acts.failedId) {
    Sdk.SidecarRunActTaken -> R.string.run_act_failed_taken
    Sdk.SidecarRunActOlder -> R.string.run_act_failed_older
    Sdk.SidecarRunActNotSent -> R.string.run_act_failed_not_sent
    Sdk.SidecarRunActRefused -> if (acts.failed == Sdk.SidecarRunActTakeBack) R.string.run_act_failed_refused_message else R.string.run_act_failed_refused_job
    else -> R.string.run_act_failed_unsure
}

private const val QUEUED_LINES = 3
private val QUEUE_ROOM = 176.dp
