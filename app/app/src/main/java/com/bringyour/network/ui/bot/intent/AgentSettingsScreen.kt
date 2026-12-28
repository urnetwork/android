package com.bringyour.network.ui.bot.intent

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.DateFormat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.writtenIn
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlinx.serialization.Serializable

/** The route names nothing of the person's. */
@Serializable
internal data object AgentSettingsRoute

// the deadlines to choose from, in minutes; the one in force is always among them
private val DEFAULT_MINUTES = listOf(15L, 30L, 60L, 120L, 240L, 480L)
private val LONGEST_MINUTES = listOf(60L, 120L, 240L, 480L, 1440L)

private enum class AgentSheet { None, DefaultDeadline, LongestDeadline, Day, Time }

/** T72. */
@Composable
internal fun AgentSettingsScreen(
    onBack: () -> Unit,
    // T34, null while the app has no page of it
    openInstructions: (() -> Unit)? = null,
    openGit: (() -> Unit)? = null,
    openAssistants: (() -> Unit)? = null,
    openFolders: (() -> Unit)? = null,
    viewModel: AgentSettingsViewModel = hiltViewModel(),
) {
    val host by viewModel.host.collectAsState()
    AgentSettingsFrame(viewModel.page.shown() ?: AgentSettingsUi(read = pageReadOf(host)), viewModel, onBack, openInstructions, host, openGit, openAssistants, openFolders)
}

/** T72 over its values: what a run takes where nothing else says, then what is read for work left open. */
@Composable
internal fun AgentSettingsFrame(
    ui: AgentSettingsUi,
    actions: AgentSettingsActions,
    onBack: () -> Unit,
    openInstructions: (() -> Unit)? = null,
    host: SidecarHostState = SidecarHostState.Online,
    openGit: (() -> Unit)? = null,
    openAssistants: (() -> Unit)? = null,
    openFolders: (() -> Unit)? = null,
) {
    val unread = stringResource(R.string.agent_prefs_unavailable)
    val titles = AgentTitles(
        hedge = stringResource(R.string.agent_prefs_hedge),
        busy = stringResource(R.string.agent_prefs_busy),
        folders = stringResource(R.string.agent_prefs_folders),
        standing = stringResource(R.string.agent_prefs_standing),
        hedgeHelp = stringResource(R.string.agent_prefs_hedge_help),
        busyHelp = stringResource(R.string.agent_prefs_busy_help),
        deadlineHelp = stringResource(R.string.agent_prefs_deadline_help),
        foldersHelp = stringResource(R.string.agent_prefs_folders_help),
        update = stringResource(R.string.agent_prefs_update),
        failed = unread,
    )
    val words = listOf(ui.read, ui.digestRead, ui.foldersRead, ui.approvalsRead).map { pageWords(it, host, empty = unread, failed = unread) }
    var sheet by rememberSaveable { mutableStateOf(AgentSheet.None) }
    KitScreen(title = stringResource(R.string.bot_harness_title), onBack = onBack) {
        KitColumn {
            notice(ui, actions)
            read(ui.read.shown, words[0], actions::refresh, skeletonRows = 5) {
                if (openInstructions != null) group("instructions") { InstructionsRow(ui, openInstructions) }
                defaults(ui, actions, titles) { sheet = it }
            }
            // a page of its own, which opens whatever these settings say
            if (openGit != null) group("git") {
                KitRow(stringResource(R.string.git_title), supporting = stringResource(R.string.git_row), end = KitEnd.Go(), onClick = openGit)
            }
            if (openAssistants != null) group("assistants") {
                KitRow(stringResource(R.string.assistants_title), end = KitEnd.Go(), onClick = openAssistants)
            }
            if (openFolders != null) group("given folders") {
                KitRow(stringResource(R.string.given_folders_title), end = KitEnd.Go(), onClick = openFolders)
            }
            // nothing below is known yet, or can be: why, and Retry, stand once
            if (ui.read.isLoading || ui.read.shown.body == KitBody.Unavailable) return@KitColumn
            read(ui.digestRead.shown, words[1], actions::refresh, key = "digest", skeletonRows = 1, inCard = true) {
                group("digest:rows") { DigestRows(ui.digest, actions) { sheet = it } }
            }
            title(titles.folders)
            read(ui.foldersRead.shown, words[2], actions::refresh, key = "folders", inCard = true) {
                rows(ui.folders, { "folder:" + it.path }) { FolderRow(it, actions) }
                more(if (ui.moreFolders) KitMore.Ready else KitMore.End, titles.failed, "folders:more", actions::loadMoreFolders)
            }
            // no picker here can prove that a folder is this member's, so the page says why none is added
            group("add") {
                KitRow(stringResource(R.string.agent_prefs_add), supporting = stringResource(R.string.agent_prefs_no_folders), enabled = false)
            }
            note(titles.foldersHelp)
            // most people have none, so only a read that says so hides the part: one that failed must not pass for "none"
            if (ui.approvals.isEmpty() && ui.approvalsRead.shown.body in setOf(KitBody.Content, KitBody.Empty)) return@KitColumn
            title(titles.standing)
            read(ui.approvalsRead.shown, words[3], actions::refresh, key = "approvals", skeletonRows = 1, inCard = true) {
                rows(ui.approvals, { "approval:" + it.key }) { ApprovalRow(it, actions) }
                more(if (ui.moreApprovals) KitMore.Ready else KitMore.End, titles.failed, "approvals:more", actions::loadMoreApprovals)
            }
        }
    }
    AgentSheets(ui, sheet, actions) { sheet = AgentSheet.None }
    ui.review?.let { AgentReview(it, actions) }
}

private class AgentTitles(
    val hedge: String,
    val busy: String,
    val folders: String,
    val standing: String,
    val hedgeHelp: String,
    val busyHelp: String,
    val deadlineHelp: String,
    val foldersHelp: String,
    val update: String,
    val failed: String,
)

/** What the last change came to: Undo for a while, or why it wasn't kept. */
private fun KitColumnScope.notice(ui: AgentSettingsUi, actions: AgentSettingsActions) {
    if (ui.errorId.isNotEmpty()) {
        block("error") {
            KitMessage(
                stringResource(if (ui.errorId == Sdk.SidecarAgentErrorChanged) R.string.agent_prefs_moved else R.string.models_change_failed),
                action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError),
                inCard = true,
            )
        }
    } else if (ui.undoSetting.isNotEmpty()) {
        block("undo") {
            KitMessage(
                stringResource(R.string.agent_prefs_saved),
                action = KitAction(stringResource(R.string.burner_undo), onClick = actions::undo),
                inCard = true,
            )
        }
    }
}

@Composable
private fun InstructionsRow(ui: AgentSettingsUi, open: () -> Unit) {
    val changed = if (ui.instructionsChangedMillis <= 0) null else {
        stringResource(R.string.agent_prefs_changed) + " " + pageTime(ui.instructionsChangedMillis)
    }
    KitRow(
        stringResource(R.string.agent_prefs_instructions),
        supporting = if (ui.instructionsByteCount == 0L) stringResource(R.string.none) else changed,
        end = KitEnd.Go(),
        onClick = open,
    )
}

private fun KitColumnScope.defaults(ui: AgentSettingsUi, actions: AgentSettingsActions, titles: AgentTitles, choose: (AgentSheet) -> Unit) {
    title(titles.hedge)
    if (ui.hedge.isEmpty()) note(titles.update, "hedge:update") else block("hedge") {
        KitChoice(
            listOf(
                KitOption(Sdk.SidecarAgentHedgeAuto, stringResource(R.string.auto), enabled = ui.canChange),
                KitOption(Sdk.SidecarAgentHedgeOn, stringResource(R.string.on), enabled = ui.canChange),
                KitOption(Sdk.SidecarAgentHedgeOff, stringResource(R.string.off), enabled = ui.canChange),
            ),
            ui.hedge,
            actions::setHedge,
        )
    }
    note(titles.hedgeHelp)
    title(titles.busy)
    if (ui.whenBusy.isEmpty()) note(titles.update, "busy:update") else block("busy") {
        KitChoice(
            listOf(
                KitOption(Sdk.SidecarAgentWhenBusyAuto, stringResource(R.string.auto), enabled = ui.canChange),
                KitOption(Sdk.SidecarAgentWhenBusyNewSession, stringResource(R.string.bot_run_new_session), enabled = ui.canChange),
                KitOption(Sdk.SidecarAgentWhenBusyQueue, stringResource(R.string.bot_run_queue), enabled = ui.canChange),
            ),
            ui.whenBusy,
            actions::setWhenBusy,
        )
    }
    note(titles.busyHelp)
    if (ui.defaultMinutes == 0L) return
    group("deadlines") {
        KitRow(
            stringResource(R.string.bot_deadline_default),
            end = KitEnd.Go(minutesWords(ui.defaultMinutes)),
            enabled = ui.canChange,
            onClick = { choose(AgentSheet.DefaultDeadline) },
        )
        KitRow(
            stringResource(R.string.bot_deadline_maximum),
            end = KitEnd.Go(minutesWords(ui.proposalCapMinutes)),
            enabled = ui.canChange,
            onClick = { choose(AgentSheet.LongestDeadline) },
        )
        KitRow(
            stringResource(R.string.bot_deadline_notify),
            enabled = ui.canChange,
            end = KitEnd.Switch(ui.notifyFirstPass, actions::setNotifyFirstPass),
        )
    }
    note(titles.deadlineHelp)
}

/** "1 hr, 30 min", in the person's language. */
@Composable
internal fun minutesWords(minutes: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(minutes, locale) {
        val parts = listOfNotNull(
            Measure(minutes / 60, MeasureUnit.HOUR).takeIf { 60 <= minutes },
            Measure(minutes % 60, MeasureUnit.MINUTE).takeIf { minutes < 60 || minutes % 60 != 0L },
        )
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).formatMeasures(*parts.toTypedArray())
    }
}

@Composable
private fun DigestRows(digest: AgentDigestUi, actions: AgentSettingsActions, choose: (AgentSheet) -> Unit) {
    KitRow(
        stringResource(R.string.agent_prefs_digest),
        supporting = stringResource(R.string.agent_prefs_digest_help),
        end = KitEnd.Switch(digest.on) { actions.setDigest(digest.copy(on = it)) },
    )
    if (!digest.on) return
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val time = remember(digest.hour, digest.minute, context, locale) {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        LocalTime.of(digest.hour, digest.minute).format(DateTimeFormatter.ofPattern(pattern).writtenIn(locale))
    }
    KitRow(stringResource(R.string.agent_prefs_digest_day), end = KitEnd.Go(dayName(digest.day)), onClick = { choose(AgentSheet.Day) })
    KitRow(stringResource(R.string.agent_prefs_digest_time), end = KitEnd.Go(time), onClick = { choose(AgentSheet.Time) })
}

/** 0 is Sunday. */
@Composable
private fun dayName(day: Int): String =
    DayOfWeek.of(if (day == 0) 7 else day).getDisplayName(TextStyle.FULL_STANDALONE, LocalConfiguration.current.locales[0])

@Composable
private fun FolderRow(folder: AgentFolderUi, actions: AgentSettingsActions) {
    val numbers = NumberFormat.getInstance(LocalConfiguration.current.locales[0])
    KitRow(
        folder.path,
        supporting = kitFacts(
            when (folder.state) {
                Sdk.SidecarAgentFolderReady ->
                    stringResource(R.string.agent_prefs_index_totals, numbers.format(folder.fileCount), numbers.format(folder.repositoryCount))
                Sdk.SidecarAgentFolderIndexing -> stringResource(R.string.agent_prefs_indexing)
                else -> stringResource(R.string.agent_prefs_index_unavailable)
            },
            when (folder.warning) {
                Sdk.SidecarAgentFolderPeriodic -> stringResource(R.string.agent_prefs_index_periodic)
                Sdk.SidecarAgentFolderCache -> stringResource(R.string.agent_prefs_index_cache)
                else -> null
            },
        ),
        end = KitEnd.Act(KitAction(stringResource(R.string.remove)) { actions.askRemoveFolder(folder.path) }),
    )
}

/** How a repository's work finishes. The standing approval is taken back here, and given in a Finish (T36). */
@Composable
private fun ApprovalRow(approval: AgentApprovalUi, actions: AgentSettingsActions) {
    KitRow(
        approval.repository,
        supporting = approvalWords(approval),
        end = if (approval.standing) {
            KitEnd.Act(KitAction(stringResource(R.string.agent_prefs_revoke)) { actions.askRevoke(approval.key) })
        } else {
            KitEnd.Value(stringResource(R.string.off))
        },
    )
}

@Composable
private fun approvalWords(approval: AgentApprovalUi): String = kitFacts(
    "→ " + approval.target,
    stringResource(if (approval.practice == "merge") R.string.agent_prefs_merge else R.string.agent_prefs_pull),
    approval.destination,
).orEmpty()

@Composable
private fun AgentReview(review: AgentReviewUi, actions: AgentSettingsActions) {
    val approval = review.approval
    when (review.kind) {
        Sdk.SidecarAgentReviewHedge -> KitConfirm(
            title = stringResource(R.string.agent_prefs_hedge),
            body = stringResource(R.string.agent_prefs_hedge_help),
            confirm = KitAction(stringResource(R.string.on)) { actions.confirm(review.revision) },
            onDismiss = actions::cancelReview,
        )
        Sdk.SidecarAgentReviewRevoke -> KitConfirm(
            title = stringResource(R.string.agent_prefs_standing),
            body = if (approval == null) "" else kitFacts(approval.repository, approvalWords(approval)).orEmpty(),
            confirm = KitAction(stringResource(R.string.agent_prefs_revoke), danger = true) { actions.confirm(review.revision) },
            onDismiss = actions::cancelReview,
        )
        Sdk.SidecarAgentReviewRemove -> KitConfirm(
            title = stringResource(R.string.remove),
            body = review.path,
            confirm = KitAction(stringResource(R.string.remove), danger = true) { actions.confirm(review.revision) },
            onDismiss = actions::cancelReview,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentSheets(ui: AgentSettingsUi, sheet: AgentSheet, actions: AgentSettingsActions, onDismiss: () -> Unit) {
    when (sheet) {
        AgentSheet.None -> {}
        AgentSheet.DefaultDeadline ->
            MinutesSheet(R.string.bot_deadline_default, DEFAULT_MINUTES, ui.defaultMinutes, onDismiss, actions::setDefaultMinutes)
        AgentSheet.LongestDeadline ->
            MinutesSheet(R.string.bot_deadline_maximum, LONGEST_MINUTES, ui.proposalCapMinutes, onDismiss, actions::setProposalCapMinutes)
        AgentSheet.Day -> KitSheet(title = stringResource(R.string.agent_prefs_day), onDismiss = onDismiss) {
            KitGroup {
                for (day in 0..6) {
                    KitRow(dayName(day), end = KitEnd.Choice(day == ui.digest.day), onClick = {
                        if (day != ui.digest.day) actions.setDigest(ui.digest.copy(day = day))
                        onDismiss()
                    })
                }
            }
        }
        AgentSheet.Time -> {
            val time = rememberTimePickerState(ui.digest.hour, ui.digest.minute, DateFormat.is24HourFormat(LocalContext.current))
            KitSheet(
                title = stringResource(R.string.agent_prefs_digest),
                onDismiss = onDismiss,
                foot = {
                    KitButton(
                        KitAction(stringResource(R.string.save)) {
                            actions.setDigest(ui.digest.copy(hour = time.hour, minute = time.minute))
                            onDismiss()
                        },
                        KitWeight.Primary,
                        fill = true,
                    )
                },
            ) { TimeInput(time) }
        }
    }
}

@Composable
private fun MinutesSheet(title: Int, choices: List<Long>, chosen: Long, onDismiss: () -> Unit, onChoose: (Long) -> Unit) {
    KitSheet(title = stringResource(title), onDismiss = onDismiss) {
        KitGroup {
            (choices + chosen).distinct().sorted().forEach { minutes ->
                KitRow(minutesWords(minutes), end = KitEnd.Choice(minutes == chosen), onClick = {
                    if (minutes != chosen) onChoose(minutes)
                    onDismiss()
                })
            }
        }
    }
}
