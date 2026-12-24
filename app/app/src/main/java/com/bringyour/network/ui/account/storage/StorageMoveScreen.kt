package com.bringyour.network.ui.account.storage

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What the move's page asks for. A yes and an answer name what was shown, so one to an older plan does nothing. */
internal interface StorageMoveActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun choose(key: String) = Unit
    fun start(move: Move, placeKey: String) = Unit
    fun answer(clash: MoveClash, choiceId: String) = Unit
    fun pause(move: Move) = Unit
    fun resume(move: Move) = Unit
    fun dismissNotice() = Unit
}

/** ST7 to ST16: what moves and where, a clash at a time, how it goes, and what came of it. */
@Composable
internal fun StorageMoveScreen(viewModel: StorageMoveViewModel, onBack: () -> Unit) {
    val page = viewModel.moves
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : StorageMoveActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun newer() {
                page.controller?.loadNewer()
            }

            override fun choose(key: String) {
                page.controller?.choose(key)
            }

            override fun start(move: Move, placeKey: String) {
                page.controller?.startMove(move.planVersion, placeKey)
            }

            override fun answer(clash: MoveClash, choiceId: String) {
                page.controller?.answer(clash.version, choiceId)
            }

            override fun pause(move: Move) {
                page.controller?.pause(move.key)
            }

            override fun resume(move: Move) {
                page.controller?.resume(move.key)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }
        }
    }
    StorageMoveFrame(page.shown(), host, actions, onBack)
}

private val noRepos = KitWindow<MoveRepo>(emptyList(), KitNewest.First)

/** The page in its frame, drawn from state alone. */
@Composable
internal fun StorageMoveFrame(ui: StorageMoveUi?, host: SidecarHostState, actions: StorageMoveActions, onBack: () -> Unit) {
    val move = ui?.move
    val clash = ui?.clash
    // neither choice outlives what it was made of
    var placeKey by rememberSaveable(move?.key, move?.to?.key) { mutableStateOf(move?.to?.key ?: move?.places?.singleOrNull()?.key.orEmpty()) }
    var choiceId by rememberSaveable(move?.key, clash?.version) { mutableStateOf("") }
    val read = ui?.read ?: pageReadOf(host)
    val unread = stringResource(R.string.storage_unread)
    val words = pageWords(read, host, empty = stringResource(R.string.storage_move_none), failed = unread)
    val notice = ui?.let { storageNotice(it.noticeId, it.noticeText) }
    val which = stringResource(R.string.storage_move_which)
    val where = stringResource(R.string.storage_move_where)
    val notes = move?.let { moveNotes(it) }.orEmpty()
    KitScreen(
        title = stringResource(R.string.storage_move_title),
        onBack = onBack,
        foot = moveFoot(ui, placeKey, choiceId, actions),
    ) {
        KitWindowList(
            window = ui?.repos ?: noRepos,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            head = {
                if (notice != null) {
                    block("notice") {
                        KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                    }
                }
                read(read.shown, words, onRetry = actions::refresh) {
                    if (move == null) return@read
                    if (1 < ui.moves.size) {
                        title(which, key = "moves-title")
                        group("moves") {
                            ui.moves.forEach { choice ->
                                KitRow(
                                    title = moveWords(choice.from, choice.to),
                                    supporting = storageSize(choice.byteCount),
                                    end = KitEnd.Choice(choice.key == move.key),
                                    onClick = { actions.choose(choice.key) },
                                )
                            }
                        }
                    }
                    if (clash != null) {
                        block("clash") { ClashAbout(clash, move) }
                        group("choices") {
                            clash.choiceIds.forEach { id ->
                                KitRow(
                                    title = choiceWords(id),
                                    supporting = choiceMeans(id, clash, move),
                                    end = KitEnd.Choice(id == choiceId),
                                    enabled = ui.actId.isEmpty(),
                                    onClick = { choiceId = id },
                                )
                            }
                        }
                    } else {
                        block("state") { MoveState(move) }
                        if (move.canStart && 1 < move.places.size) {
                            title(where, key = "places-title")
                            group("places") {
                                move.places.forEach { place ->
                                    KitRow(
                                        title = placeName(place),
                                        end = KitEnd.Choice(place.key == placeKey),
                                        enabled = ui.actId.isEmpty(),
                                        onClick = { placeKey = place.key },
                                    )
                                }
                            }
                        }
                    }
                    notes.forEach { note(it) }
                }
            },
        ) { repo -> RepoRow(repo) }
    }
}

/** The one act of the step it is at. */
private fun moveFoot(ui: StorageMoveUi?, placeKey: String, choiceId: String, actions: StorageMoveActions): (@Composable ColumnScope.() -> Unit)? {
    val move = ui?.move ?: return null
    val clash = ui.clash
    val waiting = ui.actId.isNotEmpty()
    return when {
        clash != null -> ({
            KitButton(
                KitAction(stringResource(R.string.continue_txt), enabled = choiceId.isNotEmpty()) { actions.answer(clash, choiceId) },
                KitWeight.Primary,
                fill = true,
                busy = waiting,
            )
        })
        move.canStart -> ({
            KitButton(
                KitAction(stringResource(R.string.migration_bar_move), enabled = move.to != null || placeKey.isNotEmpty()) { actions.start(move, placeKey) },
                KitWeight.Primary,
                fill = true,
                busy = waiting,
            )
        })
        move.canResume -> ({
            KitButton(KitAction(stringResource(R.string.templates_resume)) { actions.resume(move) }, KitWeight.Primary, fill = true, busy = waiting)
        })
        move.canPause -> ({
            KitButton(KitAction(stringResource(R.string.storage_move_pause)) { actions.pause(move) }, KitWeight.Secondary, fill = true, busy = waiting)
        })
        else -> null
    }
}

/** The device in hand, which sentences name in words of their own (storage_move_*_here). */
private val MovePlace.isHere: Boolean get() = name.isEmpty() && storeId == Sdk.SidecarStorageStoreIsland

@Composable
private fun placeName(place: MovePlace): String = when {
    place.isHere -> stringResource(R.string.manage_devices_this_device)
    place.name.isNotEmpty() -> pageName(place.name)
    place.storeId == Sdk.SidecarStorageStoreHosted -> stringResource(R.string.storage_hosted)
    place.storeId == Sdk.SidecarStorageStoreExport -> stringResource(R.string.storage_move_from_export)
    else -> stringResource(R.string.storage_indexer)
}

@Composable
private fun moveWords(from: MovePlace, to: MovePlace?): String = when {
    to == null -> placeName(from)
    from.isHere -> stringResource(R.string.storage_move_from_here, placeName(to))
    to.isHere -> stringResource(R.string.storage_move_to_here, placeName(from))
    else -> stringResource(R.string.storage_move_from_to, placeName(from), placeName(to))
}

@Composable
private fun MoveState(move: Move) {
    val total = storageSize(move.byteCount)
    val moved = kitFacts(
        stringResource(R.string.program_status_progress_count, storageSize(move.movedByteCount), total),
        timeLeft(move),
    ).orEmpty()
    val progress = kitProgress(move.movedByteCount, 0, move.byteCount)
    when (move.stepId) {
        Sdk.SidecarStorageMoveStepMoving -> KitProgressLines(
            progress,
            if (move.waits) KitDot.Waiting else KitDot.Working,
            moved,
            activity = when {
                move.waits -> stringResource(R.string.storage_export_waits, pageName(move.doneByName))
                move.nowRepoName.isEmpty() -> null
                move.nowFreeing && move.from.isHere -> stringResource(R.string.storage_move_freeing_here, pageName(move.nowRepoName))
                move.nowFreeing -> stringResource(R.string.storage_move_freeing, pageName(move.nowRepoName), placeName(move.from))
                else -> stringResource(R.string.storage_move_now, pageName(move.nowRepoName))
            },
        )
        Sdk.SidecarStorageMoveStepPaused -> KitProgressLines(progress, KitDot.Idle, moved, activity = stringResource(R.string.burner_paused))
        Sdk.SidecarStorageMoveStepFailed ->
            KitProgressLines(progress, KitDot.Failed, moved, activity = move.errorText.ifEmpty { stringResource(R.string.storage_move_stopped) })
        Sdk.SidecarStorageMoveStepDone -> KitProgressLines(
            null,
            KitDot.Good,
            doneWords(storageSize(move.movedByteCount), move.to),
        )
        else -> KitGroup { KitFacts(moveFacts(move)) }
    }
}

@Composable
private fun doneWords(moved: String, to: MovePlace?): String =
    if (to?.isHere == true) {
        stringResource(R.string.storage_move_done_here, moved)
    } else {
        stringResource(R.string.storage_move_done, moved, to?.let { placeName(it) } ?: stringResource(R.string.storage_hosted))
    }

@Composable
private fun moveFacts(move: Move): List<KitFact> = buildList {
    add(KitFact(stringResource(R.string.bot_sessions_switch_from), placeName(move.from)))
    move.to?.let { add(KitFact(stringResource(R.string.bot_sessions_switch_to), placeName(it))) }
    add(KitFact(stringResource(R.string.storage_move_size), kitFacts(storageSize(move.byteCount), timeLeft(move)).orEmpty()))
    if (0 <= move.roomByteCount) {
        add(KitFact(stringResource(R.string.storage_move_room), storageSize(move.roomByteCount), if (move.noRoom) KitTone.Danger else null))
    }
}

/** "about 12 min left", in whole minutes and past ninety of them in hours; null while it isn't known. */
@Composable
private fun timeLeft(move: Move): String? {
    if (move.remainingMillis <= 0L) return null
    val minutes = (move.remainingMillis + 59_999) / 60_000
    val measure = if (minutes <= 90) Measure(minutes, MeasureUnit.MINUTE) else Measure((minutes + 30) / 60, MeasureUnit.HOUR)
    val locale = LocalConfiguration.current.locales[0]
    return stringResource(R.string.program_status_time_left, MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).format(measure))
}

/** What the person is to know at this step, each in its own words. */
@Composable
private fun moveNotes(move: Move): List<String> =
    // nothing moves from a phone, so nothing else about a move holds there
    if (move.notHereId == Sdk.SidecarStorageMoveNotHerePhone) listOf(stringResource(R.string.storage_move_not_on_phone)) else stepNotes(move)

@Composable
private fun stepNotes(move: Move): List<String> = listOfNotNull(
    when {
        move.stepId == Sdk.SidecarStorageMoveStepNew && move.canStart -> stringResource(R.string.storage_move_listed_first)
        move.stepId == Sdk.SidecarStorageMoveStepReview -> stringResource(R.string.storage_move_kept_until)
        move.stepId == Sdk.SidecarStorageMoveStepSettings -> stringResource(R.string.storage_move_settings)
        else -> null
    },
    if (move.noRoom) stringResource(R.string.storage_move_no_room) else null,
    when {
        move.doneByName.isNotEmpty() && move.waits -> stringResource(R.string.storage_export_waits, pageName(move.doneByName))
        move.doneByName.isNotEmpty() -> stringResource(R.string.storage_move_done_by, pageName(move.doneByName))
        move.notHereId.isNotEmpty() -> stringResource(R.string.storage_move_not_here)
        move.canPause -> stringResource(R.string.storage_export_open_app)
        else -> null
    },
    if (move.graceEndsAtMillis == 0L) null else {
        stringResource(R.string.storage_ends_on, storageDay(move.graceEndsAtMillis))
    },
    if (move.readmitCount == 0L) null else stringResource(R.string.storage_move_readmit),
)

@Composable
private fun ClashAbout(clash: MoveClash, move: Move) {
    val reason = when (clash.reasonId) {
        "singleton" -> stringResource(R.string.storage_clash_singleton)
        "name" -> stringResource(R.string.storage_clash_name)
        "no_admin" -> stringResource(R.string.storage_clash_no_admin)
        "mismatch" -> stringResource(R.string.storage_clash_mismatch)
        "no_room" -> stringResource(R.string.storage_move_no_room)
        else -> stringResource(R.string.storage_clash_changed)
    }
    val facts = listOfNotNull(
        KitFact(stringResource(R.string.storage_clash_choice), stringResource(R.string.program_status_progress_count, kitCount(clash.number), kitCount(clash.count))),
        KitFact(repoKind(clash.kindId)?.let { stringResource(it) } ?: stringResource(R.string.storage_kind_files), clash.repoName),
        KitFact(placeName(move.from), storageSize(clash.byteCount)),
        KitFact(stringResource(R.string.approval_field_reason), reason),
    )
    KitGroup { KitFacts(facts) }
}

@Composable
private fun choiceWords(choiceId: String): String = when (choiceId) {
    Sdk.SidecarMigrationKeepBoth -> stringResource(R.string.storage_clash_keep_both)
    Sdk.SidecarMigrationMerge -> stringResource(R.string.agent_prefs_merge)
    Sdk.SidecarMigrationSkip -> stringResource(R.string.skip)
    Sdk.SidecarMigrationRetry -> stringResource(R.string.try_again)
    else -> choiceId
}

@Composable
private fun choiceMeans(choiceId: String, clash: MoveClash, move: Move): String? = when (choiceId) {
    Sdk.SidecarMigrationKeepBoth -> stringResource(R.string.storage_clash_keep_both_as, pageName(clash.keepBothName))
    Sdk.SidecarMigrationMerge -> stringResource(
        when (clash.kindId) {
            "general" -> R.string.storage_merge_files
            "mailbox" -> R.string.storage_merge_mail
            "listeners" -> R.string.storage_merge_lists
            "config" -> R.string.storage_merge_settings
            "mailcfg" -> R.string.storage_merge_addresses
            else -> R.string.storage_merge_entries
        },
    )
    Sdk.SidecarMigrationSkip ->
        if (move.from.isHere) stringResource(R.string.storage_clash_skip_means_here) else stringResource(R.string.storage_clash_skip_means, placeName(move.from))
    else -> null
}

/** What a repo is, where the person has a word for it. */
@StringRes
private fun repoKind(kindId: String): Int? = when (kindId) {
    "general" -> R.string.storage_kind_files
    "record", "team_record", "vault" -> R.string.storage_kind_record
    "config" -> R.string.settings
    "directory" -> R.string.storage_kind_directory
    "mailcfg" -> R.string.bot_agent_addresses
    "mailbox" -> R.string.storage_kind_mail
    "secret" -> R.string.storage_kind_secret
    "agents", "agent" -> R.string.bot_agents_title
    "listeners" -> R.string.storage_kind_listeners
    else -> null
}

@Composable
private fun RepoRow(repo: MoveRepo) {
    val state = when (repo.stateId) {
        Sdk.SidecarStorageMoveRepoMoving -> R.string.storage_repo_moving
        Sdk.SidecarStorageMoveRepoFreeing -> R.string.storage_repo_checked
        Sdk.SidecarStorageMoveRepoMoved -> R.string.storage_repo_moved
        Sdk.SidecarStorageMoveRepoSkipped -> R.string.storage_repo_stays
        Sdk.SidecarStorageMoveRepoClash -> R.string.other_device_review
        Sdk.SidecarStorageMoveRepoReview -> R.string.bot_work_waiting
        Sdk.SidecarStorageMoveRepoElsewhere -> R.string.storage_repo_elsewhere
        else -> null
    }
    KitRow(
        title = repo.name.ifEmpty { stringResource(repoKind(repo.kindId) ?: R.string.storage_kind_files) },
        supporting = kitFacts(repoKind(repo.kindId)?.let { stringResource(it) }, storageSize(repo.byteCount), repo.text.ifEmpty { null }),
        end = if (state == null) KitEnd.None else KitEnd.Value(stringResource(state)),
    )
}
