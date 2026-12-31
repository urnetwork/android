package com.bringyour.network.ui.account.storage

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.setup.waitingTime
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedList
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitKeepsScreenOn
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.KitWindowState
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitEntries
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAskedHead
import com.bringyour.network.ui.kit.rememberKitWindowState
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.wallet.BittensorDeviceAuthenticator
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What the move's page asks for. A press and an answer name what was shown, so one to an older plan does nothing. */
internal interface StorageMoveActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun choose(key: String) = Unit
    fun choosePlace(place: MovePlace) = Unit
    fun press(move: Move, button: StorageButton) = Unit
    fun answer(clash: MoveClash, choiceId: String) = Unit
    fun dismissNotice() = Unit
}

/**
 * [page]'s actions, of which a press that [StorageButton.asksPresence] waits
 * until the device confirmed that the person is there, as at set-up. Whoever
 * closes the prompt finds the page as it was.
 */
internal class ConfirmedMove(
    private val page: StorageMoveActions,
    private val scope: CoroutineScope,
    // asks for a button, and says how many folders its yes gives up, 0 for none
    private val confirm: suspend (button: StorageButton, folderCount: Int) -> Boolean,
) : StorageMoveActions by page {
    private var asking: Job? = null

    override fun press(move: Move, button: StorageButton) {
        if (!button.asksPresence) return page.press(move, button)
        if (asking?.isActive == true) return
        val folderCount = if (button.actionId == Sdk.SidecarStorageActionGoOnWithout) move.left.size else 0
        asking = scope.launch { if (confirm(button, folderCount)) page.press(move, button) }
    }
}

// what the move's page was opened for, beside a plan's id (an Sdk.SidecarStorageMovePlan*)
internal const val MOVE_HOME = "home"
internal const val MOVE_TO_DEVICE = "device"

/**
 * ST7 to ST16: what moves and where, a clash at a time, how it goes, and what
 * came of it. [wanted] is what the page was opened for: the plan, an
 * Sdk.SidecarStorageMovePlan*, to move the storage to, [MOVE_HOME],
 * [MOVE_TO_DEVICE], or "" for the move that stands.
 */
@Composable
internal fun StorageMoveScreen(viewModel: StorageMoveViewModel, onBack: () -> Unit, links: StorageMoveLinks = StorageMoveLinks(), wanted: String = "") {
    val page = viewModel.moves
    val host by viewModel.hostState.collectAsState()
    val ui = page.shown()
    // over a background the page has another controller, which looks too
    val controller = page.controller
    LaunchedEffect(controller) {
        when (wanted) {
            Sdk.SidecarStorageMovePlanTeam -> controller?.lookForTeam()
            Sdk.SidecarStorageMovePlanPro -> controller?.lookForPro()
            MOVE_HOME -> controller?.lookForHome()
            MOVE_TO_DEVICE -> controller?.lookForDevice()
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val actions = remember(viewModel, context) {
        val acts = object : StorageMoveActions {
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

            override fun choosePlace(place: MovePlace) {
                page.controller?.choosePlace(place.key)
            }

            override fun press(move: Move, button: StorageButton) {
                page.controller?.press(move.planVersion, move.key, button.actionId)
            }

            override fun answer(clash: MoveClash, choiceId: String) {
                page.controller?.answer(clash.version, choiceId)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }
        }
        ConfirmedMove(acts, scope) { button, folderCount ->
            val word = storageWord(button.wordId)
            BittensorDeviceAuthenticator.authenticate(
                context,
                when {
                    folderCount != 0 -> context.resources.getQuantityString(R.plurals.storage_move_left_prompt, folderCount, folderCount)
                    else -> context.getString(if (word == 0) R.string.storage_move_title else word)
                },
            )
        }
    }
    // the sdk's press does nothing for the enclave's unlock: it is that one's own controller's
    StorageMoveFrame(
        ui, host, actions, onBack, links,
        enclave = viewModel.enclave.shown(),
        enclaveActions = rememberEnclaveActions(viewModel.enclave),
    )
}

private val noEnclaveActions = object : StorageEnclaveActions {}

private val noRepos = KitWindow<MoveRepo>(emptyList(), KitNewest.First)

// these steps say what moves in words, before a file moves or once a device is lost
private val stepsWithoutRepos = setOf(
    Sdk.SidecarStorageMoveStepOffer, Sdk.SidecarStorageMoveStepAsk, Sdk.SidecarStorageMoveStepAccount, Sdk.SidecarStorageMoveStepUnpaid,
    Sdk.SidecarStorageMoveStepLost,
)

// no device has sent a file yet
private val stepsBeforeFiles = setOf(
    Sdk.SidecarStorageMoveStepOffer, Sdk.SidecarStorageMoveStepAsk, Sdk.SidecarStorageMoveStepAccount, Sdk.SidecarStorageMoveStepUnpaid,
)

// where it goes can still be chosen
private val stepsWithPlaces = setOf(Sdk.SidecarStorageMoveStepOffer, Sdk.SidecarStorageMoveStepNew, Sdk.SidecarStorageMoveStepReview)

/** It works right now, or would but for what it waits for. */
private val Move.runs: Boolean get() = stepId == Sdk.SidecarStorageMoveStepAccount || stepId == Sdk.SidecarStorageMoveStepMoving

/** What meets, and how much room there is, stands in facts where no sentence says it: two storages that become one, and what the person decides on. */
private val Move.hasFacts: Boolean
    get() = when (stepId) {
        Sdk.SidecarStorageMoveStepSettings -> true
        Sdk.SidecarStorageMoveStepNew, Sdk.SidecarStorageMoveStepReview -> directionId == Sdk.SidecarStorageMoveDirectionNone
        else -> false
    }

/** The page in its frame, drawn from state alone. */
@Composable
internal fun StorageMoveFrame(
    ui: StorageMoveUi?,
    host: SidecarHostState,
    actions: StorageMoveActions,
    onBack: () -> Unit,
    links: StorageMoveLinks = StorageMoveLinks(),
    // the enclave that it goes into or comes out of, null until something is known of it
    enclave: StorageEnclaveUi? = null,
    enclaveActions: StorageEnclaveActions = noEnclaveActions,
) {
    val move = ui?.move
    if (move != null && move.runs && move.keepOpen && move.waitsForId.isEmpty()) KitKeepsScreenOn()
    val clash = ui?.clash
    // the choice doesn't outlive what it was made of
    var choiceId by rememberSaveable(move?.key, clash?.version) { mutableStateOf("") }
    // which button was pressed, where two of them are one act of the sdk's
    var pressedId by rememberSaveable(move?.key) { mutableStateOf("") }
    val read = ui?.read ?: pageReadOf(host)
    val unread = stringResource(R.string.storage_unread)
    val words = pageWords(read, host, empty = stringResource(R.string.storage_move_none), failed = unread)
    val notice = ui?.let { storageNotice(it.noticeId, it.noticeText) }
    val which = stringResource(R.string.storage_move_which)
    val where = stringResource(R.string.storage_move_where)
    val devices = stringResource(R.string.storage_move_devices_title)
    val settings = stringResource(R.string.storage_move_settings)
    val graceEnds = move?.graceEndsAtMillis?.takeIf { it != 0L }?.let { stringResource(R.string.storage_ends_on, storageDay(it)) }
    val leftTitle = move?.let { leftTitle(it) }.orEmpty()
    val support = move?.let {
        stringResource(R.string.storage_move_support_text, it.doneByName.ifEmpty { stringResource(R.string.manage_devices_this_device) }, it.supportId)
    }.orEmpty()
    val idle = ui?.actId.isNullOrEmpty()
    val repos = if (ui == null || move == null || move.stepId in stepsWithoutRepos) noRepos else ui.repos
    // a yes to the move waits until the end of what the page says before it was on screen (decision 1156)
    val start = move?.buttons?.firstOrNull { it.actionId == Sdk.SidecarStorageActionStart }?.takeIf { clash == null && read.shown.body == KitBody.Content }
    val asked = if (move == null || start == null) null else rememberKitAskedHead(
        remember(move.planVersion, move.to?.key, move.lines) { "${move.planVersion}\n${move.to?.key}\n${move.lines}" },
        remember(repos) { kitEntries(repos).mapTo(HashSet()) { it.key } },
    )
    val offered = move?.buttons.orEmpty().map {
        when {
            // the enclave's own controller says when it can be unlocked
            it.unlocksEnclave -> it.copy(enabled = it.enabled && enclave?.unlocks == true)
            it === start -> it.copy(enabled = it.enabled && asked?.read == true)
            else -> it
        }
    }
    val unlocks = offered.any { it.unlocksEnclave }
    // its last reading can be a minute old, from before it started again, and Unlock would stay off until the next one
    LaunchedEffect(unlocks) {
        if (unlocks) enclaveActions.refresh()
    }
    val buttons = if (move == null) emptyList() else shownButtons(offered, links, move.planId, support, onLeave = onBack) { button ->
        if (button.unlocksEnclave) {
            enclaveActions.unlock()
        } else {
            pressedId = button.actionId
            actions.press(move, button)
        }
    }
    val busy = { button: StorageButton ->
        if (button.unlocksEnclave) enclave?.isUnlocking == true else !idle && presses(ui?.actId.orEmpty(), button.actionId, pressedId)
    }
    KitScreen(
        title = stringResource(R.string.storage_move_title),
        onBack = onBack,
        foot = when {
            move == null -> null
            clash != null -> ({
                KitButton(
                    KitAction(stringResource(R.string.continue_txt), enabled = choiceId.isNotEmpty()) { actions.answer(clash, choiceId) },
                    KitWeight.Primary,
                    fill = true,
                    busy = !idle,
                )
            })
            else -> moveFoot(move, buttons, idle, busy)
        },
    ) {
        val list = @Composable { state: KitWindowState ->
            KitWindowList(
                window = repos,
                failed = words.failed,
                onOlder = actions::older,
                onNewer = actions::newer,
                state = state,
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
                                        end = KitEnd.Choice(id == choiceId, busy = !idle),
                                        onClick = { choiceId = id },
                                    )
                                }
                            }
                            return@read
                        }
                        storageLines(move.lines, move.from, move.to, barWordId = "storage_move_title")
                        // whatever the move waits for: one that it comes out of can be locked too, and the move then waits for that device
                        if (enclave != null && enclave.says) {
                            block("enclave") {
                                StorageEnclaveLine(enclave, enclaveActions, onMove = null, onMachine = links.cloudMachine, unlocksHere = !unlocks)
                            }
                        }
                        buttons.filter { !it.atFoot }.forEach { shown ->
                            block("button-${shown.button.actionId}") { StorageActButton(shown, idle, busy(shown.button), version = move.planVersion) }
                        }
                        if (move.hasFacts) block("facts") { KitGroup { KitFacts(moveFacts(move)) } }
                        if (move.stepId == Sdk.SidecarStorageMoveStepSettings) note(settings)
                        if (move.stepId in stepsWithPlaces && 1 < move.places.size) {
                            title(where, key = "places-title")
                            group("places") { move.places.forEach { place -> PlaceRow(place, chosen = place.key == move.to?.key, idle) { actions.choosePlace(place) } } }
                        }
                        if (move.stepId == Sdk.SidecarStorageMoveStepLost && move.left.isNotEmpty()) {
                            title(leftTitle, key = "left-title")
                            group("left") { move.left.forEach { LeftRow(it, move) } }
                        }
                        if (move.stepId == Sdk.SidecarStorageMoveStepLost && move.turnOn.isNotEmpty()) turnOn(move, links)
                        if (1 < move.devices.size && move.stepId !in stepsBeforeFiles) {
                            title(devices, key = "devices-title")
                            group("devices") { move.devices.forEach { DeviceRow(it) } }
                        }
                        if (graceEnds != null) note(graceEnds)
                    }
                },
            ) { repo -> RepoRow(repo) }
        }
        if (asked == null) {
            list(rememberKitWindowState())
        } else {
            KitAskedList(asked, asks = start?.enabled == true) { scroll -> list(rememberKitWindowState(scroll)) }
        }
    }
}

/** Whether [actId], what the sdk does now, is what [actionId]'s button asked for. A removed device has two answers. */
private fun presses(actId: String, actionId: String, pressedId: String): Boolean = when (actId) {
    Sdk.SidecarStorageMoveActRemovedDevice -> actionId == pressedId
    else -> actionId == actId
}

private val StorageButton.unlocksEnclave: Boolean get() = actionId == Sdk.SidecarStorageActionUnlockEnclave

private val ShownButton.atFoot: Boolean get() = button.primary || button.actionId == Sdk.SidecarStorageActionLeave

/** The page's one filled button, and what leaves the page beside it. */
private fun moveFoot(move: Move, buttons: List<ShownButton>, idle: Boolean, busy: (StorageButton) -> Boolean): (@Composable ColumnScope.() -> Unit)? {
    val primary = buttons.firstOrNull { it.button.primary }
    val leave = buttons.firstOrNull { it.button.actionId == Sdk.SidecarStorageActionLeave }
    val button = @Composable { shown: ShownButton, weight: KitWeight ->
        StorageActButton(shown, idle, busy(shown.button), version = move.planVersion, fill = true, weight = weight)
    }
    return when {
        primary != null && leave != null -> ({
            KitButtonPair(secondary = { button(leave, KitWeight.Secondary) }, primary = { button(primary, KitWeight.Primary) })
        })
        primary != null -> ({ button(primary, KitWeight.Primary) })
        leave != null -> ({ button(leave, KitWeight.Secondary) })
        else -> null
    }
}

/** A device that could hold the storage. */
@Composable
private fun PlaceRow(place: MovePlace, chosen: Boolean, idle: Boolean, onChoose: () -> Unit) = KitRow(
    title = placeName(place),
    supporting = if (place.heardAtMillis <= 0L) null else stringResource(R.string.storage_move_heard, waitingTime(place.heardAtMillis)),
    end = KitEnd.Choice(chosen, busy = !idle && place.blockedId.isEmpty()),
    enabled = place.blockedId.isEmpty(),
    onClick = onChoose,
    leading = {
        when {
            place.storeId == Sdk.SidecarStorageStoreHosted -> Icon(painterResource(R.drawable.ic_status), contentDescription = null, tint = TextMuted)
            place.enclave -> Icon(Icons.Outlined.Memory, contentDescription = null, tint = TextMuted)
            place.phone -> Icon(Icons.Outlined.Smartphone, contentDescription = null, tint = TextMuted)
            else -> Icon(Icons.Outlined.Computer, contentDescription = null, tint = TextMuted)
        }
    },
)

/** The device in hand, which sentences name in words of their own (storage_move_*_here). */
internal val MovePlace.isHere: Boolean get() = thisDevice || name.isEmpty() && storeId == Sdk.SidecarStorageStoreIsland

@Composable
internal fun placeName(place: MovePlace): String = when {
    place.isHere -> stringResource(R.string.manage_devices_this_device)
    place.name.isNotEmpty() -> pageName(place.name)
    place.storeId == Sdk.SidecarStorageStoreHosted -> stringResource(R.string.app_name)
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
private fun deviceName(device: MoveDevice): String = when {
    device.isThisDevice -> stringResource(R.string.manage_devices_this_device)
    device.name.isEmpty() -> stringResource(R.string.remote_harnesses_unnamed)
    else -> pageName(device.name)
}

/** One device's part of the move, which follows by itself once the first has moved. */
@Composable
private fun DeviceRow(device: MoveDevice) {
    KitRow(
        title = deviceName(device),
        supporting = when (device.stateId) {
            Sdk.SidecarStorageMoveDeviceMoving ->
                stringResource(R.string.storage_move_device_progress, storageSize(device.movedByteCount), storageSize(device.byteCount))
            Sdk.SidecarStorageMoveDeviceWaiting -> stringResource(
                if (device.waitsForId == Sdk.SidecarStorageMoveWaitsForDevice) R.string.storage_move_device_waits else R.string.storage_move_device_waits_payment,
            )
            Sdk.SidecarStorageMoveDeviceMoved -> stringResource(R.string.storage_repo_moved)
            Sdk.SidecarStorageMoveDevicePaused -> stringResource(R.string.burner_paused)
            Sdk.SidecarStorageMoveDeviceFailed -> stringResource(R.string.storage_move_stopped)
            else -> null
        },
    )
}

/** Which devices have to be on for a while, or to go, before the move can go on without the one that is lost. */
private fun KitColumnScope.turnOn(move: Move, links: StorageMoveLinks) {
    block("turn-on-first") { KitMessage(stringResource(R.string.storage_move_turn_on_first), inCard = true) }
    group("turn-on") { move.turnOn.forEach { TurnOnRow(it) } }
    if (links.devices != null) {
        block("turn-on-devices") { KitButton(KitAction(stringResource(R.string.other_device_title), onClick = links.devices), KitWeight.Text) }
    }
}

@Composable
private fun TurnOnRow(device: MoveTurnOn) = KitRow(
    title = if (device.name.isEmpty()) stringResource(R.string.remote_harnesses_unnamed) else pageName(device.name),
    supporting = listOfNotNull(
        if (device.phone) stringResource(R.string.storage_move_turn_on_phone) else null,
        if (device.heardAtMillis <= 0) null else stringResource(R.string.storage_move_heard, waitingTime(device.heardAtMillis)),
    ).joinToString("\n").ifEmpty { null },
)

/** The title over what can't be kept, "" for nothing. */
@Composable
private fun leftTitle(move: Move): String =
    if (move.left.isEmpty()) "" else stringResource(R.string.storage_move_left_title, pageName(move.doneByName))

@Composable
private fun LeftRow(left: MoveLeft, move: Move) = KitRow(
    title = pageName(left.name.ifEmpty { left.key }),
    supporting = if (left.keyless) stringResource(R.string.storage_move_left_keyless, pageName(move.doneByName)) else stringResource(R.string.storage_move_left_broken),
)

@Composable
private fun moveFacts(move: Move): List<KitFact> = buildList {
    add(KitFact(stringResource(R.string.bot_sessions_switch_from), placeName(move.from)))
    move.to?.let { add(KitFact(stringResource(R.string.bot_sessions_switch_to), placeName(it))) }
    add(KitFact(stringResource(R.string.storage_move_size), kitFacts(storageSize(move.byteCount), timeLeft(move)).orEmpty()))
    if (0 <= move.roomByteCount) {
        add(KitFact(stringResource(R.string.storage_move_room), storageSize(move.roomByteCount), if (move.noRoom) KitTone.Danger else null))
    }
}

/** "about 12 min left"; null while it isn't known. */
@Composable
private fun timeLeft(move: Move): String? =
    if (move.remainingMillis <= 0L) null else stringResource(R.string.program_status_time_left, storageDuration(move.remainingMillis))

@Composable
private fun ClashAbout(clash: MoveClash, move: Move) {
    val reason = when (clash.reasonId) {
        "singleton" -> stringResource(R.string.storage_clash_singleton)
        "name" -> stringResource(R.string.storage_clash_name)
        "git" -> stringResource(R.string.storage_clash_git)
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
private fun repoName(repo: MoveRepo): String = repo.name.ifEmpty { stringResource(repoKind(repo.kindId) ?: R.string.storage_kind_files) }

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
        title = repoName(repo),
        supporting = kitFacts(repoKind(repo.kindId)?.let { stringResource(it) }, storageSize(repo.byteCount), repo.text.ifEmpty { null }),
        end = if (state == null) KitEnd.None else KitEnd.Value(stringResource(state)),
    )
}
