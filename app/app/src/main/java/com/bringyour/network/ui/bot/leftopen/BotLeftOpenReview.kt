package com.bringyour.network.ui.bot.leftopen

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotAnswerField
import com.bringyour.network.ui.bot.BotQuestionParts
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageStale
import com.bringyour.network.ui.theme.TextPrimary

/**
 * A Finish (T36), a Drop (T37) or a Restore before it is made: what it does
 * and what it takes away, every line of it, what it still needs of the
 * person, and the one button that makes it. The button stays in view, and
 * works only while all of the review is listed.
 */
@Composable
internal fun BotLeftOpenReviewFrame(review: BotLeftOpenReview, actions: BotLeftOpenActions) {
    val verb = stringResource(
        when (review.verb) {
            "drop" -> R.string.bot_thr_drop
            "restore" -> R.string.bot_thr_restore
            else -> botLeftOpenFinish(review.kind)
        },
    )
    val unavailable = stringResource(R.string.sidecar_state_unavailable)
    val words = KitReadWords(
        empty = unavailable,
        failed = stringResource(R.string.something_went_wrong),
        unavailable = unavailable,
        stale = pageStale(review.shown, 0),
    )
    val searchLabel = stringResource(R.string.bot_thr_review_search)
    val content = review.shown.body == KitBody.Content || review.shown.body == KitBody.Empty
    val facts = if (content) reviewFacts(review) else emptyList()
    val kinds = reviewKinds(review.counts)
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(review.query)) }
    KitScreen(
        title = verb,
        onBack = actions::back,
        foot = {
            BotLeftOpenReviewFoot(review, verb, actions, onShowAll = {
                query = TextFieldValue()
                actions.searchReview("", "")
            })
        },
    ) {
        KitWindowList(
            window = review.window.takeIf { content } ?: KitWindow(emptyList(), KitNewest.First),
            failed = words.failed,
            onOlder = actions::loadOlderOfReview,
            onNewer = actions::loadNewerOfReview,
            onFollowing = actions::setAtNewestOfReview,
            head = {
                if (review.untrusted) block("untrusted") { KitChip(stringResource(R.string.bot_thr_untrusted), KitTone.Caution) }
                if (review.title.isNotEmpty()) {
                    block("title") { SelectionContainer { Text(review.title, style = KitType.heading, color = TextPrimary) } }
                }
                if (!content) {
                    read(review.shown, words, onRetry = actions::retryReview, skeletonRows = 4) {}
                } else {
                    if (facts.isNotEmpty()) group("facts") { KitFacts(facts) }
                    if (review.notes.isNotEmpty()) {
                        block("notes") {
                            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) { review.notes.forEach { KitNote(noteWords(it)) } }
                        }
                    }
                    if (review.canSetPractice) block("practice") { BotLeftOpenPractice(review, actions) }
                    if (review.question.isNotEmpty()) {
                        block("question") {
                            BotQuestionParts(review.question, enabled = !review.confirming, onChoose = actions::choose, onOther = actions::setOther)
                        }
                    } else if (review.needId == "answer") {
                        block("answer") {
                            BotAnswerField(review.answer, stringResource(R.string.bot_thr_reply), !review.confirming, actions::setAnswer)
                        }
                    }
                    if (review.canSetAlways || review.canSetClosePull) {
                        group("changes") {
                            if (review.canSetClosePull) {
                                KitRow(
                                    title = stringResource(R.string.bot_thr_close_pull),
                                    end = KitEnd.Switch(review.closePull) { actions.setClosePull(review.version, it) },
                                )
                            }
                            if (review.canSetAlways) {
                                KitRow(
                                    title = stringResource(R.string.bot_thr_always),
                                    end = KitEnd.Switch(review.always) { actions.setAlways(review.version, it) },
                                )
                            }
                        }
                    }
                    if (review.canSearch) {
                        block("search") {
                            KitSearch(
                                query,
                                {
                                    query = it
                                    actions.searchReview(review.filter, it.text)
                                },
                                searchLabel,
                            )
                        }
                        block("kinds") {
                            KitFilters(kinds, setOf(review.filter), onToggle = {
                                actions.searchReview(if (it == review.filter) "" else it, query.text)
                            })
                        }
                    }
                }
            },
        ) { effect -> BotLeftOpenEffectRow(effect) }
    }
}

@Composable
private fun BotLeftOpenPractice(review: BotLeftOpenReview, actions: BotLeftOpenActions) {
    KitChoice(
        options = listOf(
            KitOption("merge", stringResource(R.string.bot_thr_merge)),
            KitOption("pull_request", stringResource(R.string.bot_thr_pull)),
        ),
        selected = review.practice,
        onSelect = { if (it != review.practice) actions.setPractice(review.version, it) },
    )
}

/** Why it can't be made as it is, or what came of the last try, over the button that makes it. */
@Composable
private fun BotLeftOpenReviewFoot(review: BotLeftOpenReview, verb: String, actions: BotLeftOpenActions, onShowAll: () -> Unit) {
    // what was read before stays on the page, and nothing can be confirmed by it
    val content = review.shown.body == KitBody.Content || review.shown.body == KitBody.Empty
    val unread = content && review.shown.retry && !review.confirming
    val said = when {
        review.outcomeId.isNotEmpty() -> stringResource(botLeftOpenFailureWords(review.outcomeId))
        unread -> stringResource(R.string.something_went_wrong)
        else -> blockedWords(review)
    }
    if (said != null) KitNote(said, Modifier.padding(bottom = KitSpace.s).semantics { liveRegion = LiveRegionMode.Polite })
    val action = when {
        // what was shown is not so any more: it is read again before anything can be confirmed
        review.outcomeId == "changed" || review.outcomeId == "refused" || unread ->
            KitAction(stringResource(R.string.retry), onClick = actions::retryReview)
        // all of it is shown before it can be confirmed
        review.query.isNotEmpty() || review.filter.isNotEmpty() -> KitAction(stringResource(R.string.bot_agents_show_all), onClick = onShowAll)
        review.canReviewAnswer -> KitAction(stringResource(R.string.bot_thr_review), onClick = { actions.reviewAnswer(review.version) })
        else -> KitAction(verb, enabled = review.canConfirm, onClick = { actions.confirm(review.version) })
    }
    KitButton(action, KitWeight.Primary, fill = true, busy = review.confirming)
}

@Composable
private fun blockedWords(review: BotLeftOpenReview): String? = when (review.blockedId) {
    "" -> if (review.needId == "practice" && !review.canSetPractice) stringResource(R.string.bot_thr_one_repository) else null
    "answer" -> stringResource(R.string.bot_thr_blocked_answer)
    "no_session" -> stringResource(R.string.bot_thr_blocked_session)
    "run_busy" -> stringResource(R.string.bot_thr_blocked_busy)
    "open_harness" -> stringResource(R.string.bot_thr_blocked_harness, deviceWords(review.blockedText))
    "practice" -> stringResource(if (review.canSetPractice) R.string.bot_thr_blocked_practice else R.string.bot_thr_one_repository)
    "approval" -> stringResource(R.string.bot_thr_blocked_approval)
    "returning" -> stringResource(R.string.bot_thr_blocked_returning, deviceWords(review.blockedText))
    "enclave" -> stringResource(R.string.bot_thr_blocked_enclave, review.blockedText)
    "other_device" -> stringResource(R.string.bot_thr_blocked_other_device, deviceWords(review.blockedText))
    "needs_branch" -> stringResource(R.string.bot_thr_blocked_needs_branch, review.blockedText)
    // merged in the network's storage by the agent alone that left it
    "agent_folder" -> stringResource(R.string.bot_thr_blocked_agent_folder, review.blockedText)
    "changed" -> stringResource(R.string.bot_thr_blocked_changed)
    "unreadable" -> stringResource(R.string.bot_thr_blocked_unreadable)
    "other_first" -> stringResource(R.string.bot_thr_blocked_other_first, review.blockedText)
    else -> stringResource(R.string.sidecar_state_unavailable)
}

/** A device in the middle of a sentence, also one that has no name here. */
@Composable
private fun deviceWords(name: String): String = name.ifEmpty { stringResource(R.string.burner_provider_other_device) }

/** How much a review takes: the conflicts first, then what is committed, or what is lost. */
@Composable
private fun reviewFacts(review: BotLeftOpenReview): List<KitFact> = buildList {
    val counts = review.counts
    fun add(label: String, count: Int, tone: KitTone? = null) {
        if (0 < count) add(KitFact(label, kitCount(count), tone))
    }
    add(stringResource(R.string.bot_thr_conflicts), counts.conflicts, KitTone.Caution)
    if (1 < counts.steps) add(stringResource(R.string.bot_thr_branches), counts.steps)
    add(stringResource(R.string.bot_thr_commit_files), counts.commitFiles)
    add(stringResource(R.string.bot_thr_commits), counts.commits)
    add(stringResource(R.string.bot_thr_files), counts.files)
    add(stringResource(R.string.bot_thr_stashes), counts.stashes)
    if (0 < counts.ignored) {
        add(KitFact(stringResource(R.string.bot_thr_ignored), kitFacts("${counts.ignored}", bytes(counts.ignoredBytes)).orEmpty(), KitTone.Caution))
    }
}

/** The filters over a long review: each kind that is in it, with its count. */
@Composable
private fun reviewKinds(counts: BotLeftOpenCounts): List<KitOption<String>> = listOf(
    Triple("commit_file", R.string.bot_thr_commit_files, counts.commitFiles),
    Triple("commit", R.string.bot_thr_commits, counts.commits),
    Triple("file", R.string.bot_thr_files, counts.files),
    Triple("stash", R.string.bot_thr_stashes, counts.stashes),
    Triple("ignored_file", R.string.bot_thr_ignored, counts.ignored),
).filter { 0 < it.third }.map { (kind, name, count) ->
    KitOption(kind, stringResource(R.string.bot_sessions_group_count, stringResource(name), count))
}

@Composable
private fun bytes(count: Long): String? =
    if (count <= 0) null else Formatter.formatShortFileSize(LocalContext.current, count)

/** A fact of a review, by the core's name for it. One that a newer core gives and this app can't say is not left out. */
@Composable
private fun noteWords(note: BotLeftOpenNote): String = when (note.id) {
    "continue_run" -> stringResource(R.string.bot_thr_note_continue, note.text)
    "default_stands" -> stringResource(R.string.bot_thr_note_stands, note.text)
    "question_dropped" -> stringResource(R.string.bot_thr_note_question_dropped, note.count)
    "fixed" -> stringResource(R.string.bot_thr_note_fixed, note.count)
    "reopened" -> stringResource(R.string.bot_thr_note_reopened)
    "reopened_pull" -> stringResource(R.string.bot_thr_note_reopened_pull)
    // of an open jj change too: its branch and files are jj's, and stay
    "pull_dropped", "change_dropped" -> stringResource(R.string.bot_thr_note_pull_dropped, note.count)
    "pull_open" -> stringResource(R.string.bot_thr_note_pull_open)
    "pull_left" -> stringResource(R.string.bot_thr_note_pull_left, note.text)
    "pull_closes" -> stringResource(R.string.bot_thr_note_pull_closes, note.text)
    "action_dropped" -> stringResource(R.string.bot_thr_note_action_dropped)
    "drop_waits" -> stringResource(R.string.bot_thr_note_waits, deviceWords(note.text))
    "archived" -> stringResource(R.string.bot_thr_note_archived, note.count, deviceWords(note.text))
    "archive_partial" -> stringResource(R.string.bot_thr_note_archive_partial)
    "enclave_ends" -> stringResource(R.string.bot_thr_note_enclave_ends, note.text)
    "stays_open" -> stringResource(R.string.bot_thr_note_stays_open, note.text)
    "restores" -> stringResource(R.string.bot_thr_note_restores, deviceWords(note.text))
    "archive_bytes" -> stringResource(R.string.bot_thr_note_archive_bytes, bytes(note.count) ?: "0")
    "standing" -> stringResource(R.string.bot_thr_note_standing, note.text)
    else -> kitFacts(note.id.replace('_', ' '), note.text).orEmpty()
}

/** One line of what a review does, whole: the person confirms it. */
@Composable
internal fun BotLeftOpenEffectRow(effect: BotLeftOpenEffect) {
    val step = effect.step
    val loss = effect.loss
    when {
        step != null -> KitRow(
            title = step.repository,
            titleLines = KIT_WHOLE,
            supporting = kitFacts(
                stringResource(R.string.bot_thr_step_conflict).takeIf { step.conflict },
                if (step.practice == "pull_request") {
                    stringResource(R.string.bot_thr_step_pull, step.branch, step.target)
                } else if (step.remote.isEmpty()) {
                    stringResource(R.string.bot_thr_step_merge, step.branch, step.target)
                } else {
                    stringResource(R.string.bot_thr_step_push, step.branch, step.target, step.remote)
                },
                step.destination,
                stringResource(R.string.bot_thr_step_update).takeIf { step.update },
                if (step.afterBranch.isEmpty()) null else stringResource(R.string.bot_thr_step_after, step.afterBranch),
                step.where,
                step.session,
            ),
        )
        loss != null -> KitRow(
            title = loss.title,
            titleLines = KIT_WHOLE,
            supporting = kitFacts(
                loss.repository,
                loss.branch,
                loss.worktree,
                loss.deviceName,
                bytes(loss.archiveBytes),
                if (loss.restoreUntilMillis <= 0) null else stringResource(R.string.bot_thr_until, dateOf(loss.restoreUntilMillis)),
            ),
        )
        else -> Column {
            KitRow(title = effect.text, titleLines = KIT_WHOLE, titleStyle = if (effect.kind in EXACT_EFFECTS) KitType.command else KitType.body, supporting = kitFacts(effectWords(effect), effect.about, bytes(effect.byteCount)))
            if (effect.preview.isNotEmpty()) KitCode(effect.preview, Modifier.padding(start = KitSpace.edge, end = KitSpace.edge, bottom = KitSpace.m), words = true)
        }
    }
}

// the lines whose text is a command or a path
private val EXACT_EFFECTS = setOf("check", "command", "commit_file", "file", "ignored_file")

/** What a line's text is. */
@Composable
private fun effectWords(effect: BotLeftOpenEffect): String? {
    val change = when (effect.change) {
        "untracked" -> R.string.bot_thr_change_untracked
        "staged" -> R.string.bot_thr_change_staged
        "unstaged" -> R.string.bot_thr_change_unstaged
        "staged_unstaged" -> R.string.bot_thr_change_partly
        else -> null
    }
    val words = when (effect.kind) {
        "commit_file" -> R.string.bot_thr_effect_commit_file
        "check" -> R.string.bot_thr_effect_check
        "command" -> R.string.bot_thr_effect_command
        "ignored_file" -> R.string.bot_thr_effect_ignored
        "commit" -> R.string.bot_thr_effect_commit
        "stash" -> R.string.bot_thr_effect_stash
        "other" -> R.string.bot_thr_effect_other
        else -> null
    }
    return kitFacts(
        words?.let { stringResource(it) },
        change?.let { stringResource(it) },
        stringResource(R.string.bot_thr_change_deleted).takeIf { effect.deleted },
    )
}
