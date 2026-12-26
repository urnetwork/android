package com.bringyour.network.ui.account.storage

import android.icu.text.ListFormatter
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.setup.waitingTime
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitKeepsScreenOn
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitProgress
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.wallet.BittensorDeviceAuthenticator
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
    fun useMobileData(move: Move) = Unit
    fun pauseSession(move: Move) = Unit
    fun answerRemovedDevice(move: Move, remove: Boolean) = Unit
    fun goOnWithout(move: Move) = Unit
    fun dismissNotice() = Unit
}

/**
 * [page]'s actions, of which the ones that take a yes for the whole storage
 * wait until the device confirmed that the person is there, as at set-up.
 * Whoever closes the prompt finds the page as it was.
 */
internal class ConfirmedMove(
    private val page: StorageMoveActions,
    private val scope: CoroutineScope,
    // asks under this title, or how many folders the yes gives up, 0 for none
    private val confirm: suspend (titleId: Int, folderCount: Int) -> Boolean,
) : StorageMoveActions by page {
    private var asking: Job? = null

    override fun start(move: Move, placeKey: String) = when (move.stepId) {
        Sdk.SidecarStorageMoveStepOffer, Sdk.SidecarStorageMoveStepAsk -> confirmed(R.string.storage_move_title) { page.start(move, placeKey) }
        else -> page.start(move, placeKey)
    }

    override fun goOnWithout(move: Move) = confirmed(R.string.storage_move_lost_go_on, move.left.size) { page.goOnWithout(move) }

    private fun confirmed(titleId: Int, folderCount: Int = 0, act: () -> Unit) {
        if (asking?.isActive == true) return
        asking = scope.launch { if (confirm(titleId, folderCount)) act() }
    }
}

/** Where a move leads, null where the page it is on has no way there. */
internal class StorageMoveLinks(
    // the purchase of the plan, an Sdk.SidecarStorageMovePlan*, which goes on once the settings have moved
    val pay: ((String) -> Unit)? = null,
    val balance: (() -> Unit)? = null,
    // Support, with this text for the person to read and send
    val support: ((String) -> Unit)? = null,
    // the person's other devices, where one is removed
    val devices: (() -> Unit)? = null,
)

/**
 * ST7 to ST16: what moves and where, a clash at a time, how it goes, and what
 * came of it. [planId] is the plan, an Sdk.SidecarStorageMovePlan*, that the
 * page was opened to move the storage to, "" for none.
 */
@Composable
internal fun StorageMoveScreen(viewModel: StorageMoveViewModel, onBack: () -> Unit, links: StorageMoveLinks = StorageMoveLinks(), planId: String = "") {
    val page = viewModel.moves
    val host by viewModel.hostState.collectAsState()
    val ui = page.shown()
    // over a background the page has another controller, which looks too
    val controller = page.controller
    LaunchedEffect(controller) {
        when (planId) {
            Sdk.SidecarStorageMovePlanTeam -> controller?.lookForTeam()
            Sdk.SidecarStorageMovePlanPro -> controller?.lookForPro()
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

            override fun useMobileData(move: Move) {
                page.controller?.useMobileData(move.key)
            }

            override fun pauseSession(move: Move) {
                page.controller?.pauseSession(move.key)
            }

            override fun answerRemovedDevice(move: Move, remove: Boolean) {
                page.controller?.answerRemovedDevice(move.key, remove)
            }

            override fun goOnWithout(move: Move) {
                page.controller?.goOnWithout(move.planVersion)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }
        }
        ConfirmedMove(acts, scope) { titleId, folderCount ->
            BittensorDeviceAuthenticator.authenticate(
                context,
                if (folderCount == 0) context.getString(titleId) else context.resources.getQuantityString(R.plurals.storage_move_left_prompt, folderCount, folderCount),
            )
        }
    }
    StorageMoveFrame(ui, host, actions, onBack, links)
}

private val noRepos = KitWindow<MoveRepo>(emptyList(), KitNewest.First)

// the move to URnetwork says what moves in words before its files move: these steps list nothing
private val stepsWithoutRepos = setOf(
    Sdk.SidecarStorageMoveStepOffer, Sdk.SidecarStorageMoveStepAsk, Sdk.SidecarStorageMoveStepAccount, Sdk.SidecarStorageMoveStepUnpaid,
    Sdk.SidecarStorageMoveStepLost,
)

// no device has sent a file yet
private val stepsBeforeFiles = setOf(Sdk.SidecarStorageMoveStepAccount, Sdk.SidecarStorageMoveStepUnpaid)

/** It works right now, or would but for what it waits for. */
private val Move.runs: Boolean get() = stepId == Sdk.SidecarStorageMoveStepAccount || stepId == Sdk.SidecarStorageMoveStepMoving

private val Move.isForPro: Boolean get() = planId == Sdk.SidecarStorageMovePlanPro

/** Another device moves it, and this page only tells of it. */
private val Move.isThere: Boolean get() = notHereId == Sdk.SidecarStorageMoveNotHereDevice && doneByName.isNotEmpty()

/** The page in its frame, drawn from state alone. */
@Composable
internal fun StorageMoveFrame(
    ui: StorageMoveUi?,
    host: SidecarHostState,
    actions: StorageMoveActions,
    onBack: () -> Unit,
    links: StorageMoveLinks = StorageMoveLinks(),
) {
    val move = ui?.move
    if (move != null && move.runs && move.keepOpen && move.waitsForId.isEmpty()) KitKeepsScreenOn()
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
    val devices = stringResource(R.string.storage_move_devices_title)
    val notes = move?.let { moveNotes(it) }.orEmpty()
    val losses = move?.let { moveLosses(it) }.orEmpty()
    val whole = wholeWords(ui)
    val leftTitle = move?.let { leftTitle(it) }.orEmpty()
    val turnOnTitle = stringResource(R.string.storage_move_turn_on_title)
    val keepOpen = stringResource(R.string.storage_move_offer_keep_open)
    KitScreen(
        title = stringResource(
            when {
                move?.stepId == Sdk.SidecarStorageMoveStepAsk -> R.string.storage_move_ask_title
                move?.stepId != Sdk.SidecarStorageMoveStepOffer -> R.string.storage_move_title
                move.isForPro -> R.string.storage_move_offer_title_pro
                else -> R.string.storage_move_offer_title
            },
        ),
        onBack = onBack,
        foot = moveFoot(ui, placeKey, choiceId, actions, links, onBack),
    ) {
        KitWindowList(
            window = if (ui == null || move == null || move.stepId in stepsWithoutRepos) noRepos else ui.repos,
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
                    } else if (move.stepId == Sdk.SidecarStorageMoveStepOffer) {
                        block("offer") { MoveOffer(move, whole, onRetry = actions::refresh) }
                        if (move.blockedId.isEmpty()) {
                            block("offer-charge") {
                                Text(
                                    stringResource(
                                        if (move.isForPro) R.string.storage_move_offer_nothing_yet else R.string.storage_move_offer_no_charge,
                                        offerAction(move),
                                    ),
                                    style = KitType.body,
                                    color = TextPrimary,
                                )
                            }
                        }
                        support(move, links)
                    } else if (move.stepId == Sdk.SidecarStorageMoveStepAsk) {
                        // the person's second device, whose storage goes nowhere before their yes on it; what they lose with it is part of it
                        if (0 < move.byteCount) {
                            block("ask") { KitMessage(stringResource(R.string.storage_move_ask_body, storageSize(move.byteCount)), inCard = true) }
                        }
                        losses.forEach { text -> block("loss:$text") { KitMessage(text, inCard = true) } }
                        if (move.keepOpen) note(keepOpen)
                        support(move, links)
                    } else {
                        block("state") { MoveState(move) }
                        if (move.stepId == Sdk.SidecarStorageMoveStepLost && move.left.isNotEmpty()) {
                            title(leftTitle, key = "left-title")
                            group("left") { move.left.forEach { LeftRow(it, move) } }
                        }
                        if (move.stepId == Sdk.SidecarStorageMoveStepLost && move.turnOn.isNotEmpty()) turnOn(move, turnOnTitle, links)
                        moveAct(ui, move, actions, links)
                        support(move, links)
                        losses.forEach { text -> block("loss:$text") { KitMessage(text, inCard = true) } }
                        if (1 < move.devices.size && move.stepId !in stepsBeforeFiles) {
                            title(devices, key = "devices-title")
                            group("devices") { move.devices.forEach { DeviceRow(it) } }
                        }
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

/** What the person can do about what the move waits for, or about the device that doesn't come back. */
private fun KitColumnScope.moveAct(ui: StorageMoveUi, move: Move, actions: StorageMoveActions, links: StorageMoveLinks) {
    val idle = ui.actId.isEmpty()
    when {
        move.stepId == Sdk.SidecarStorageMoveStepLost ->
            if (move.blockedId.isEmpty()) block("lost") { GoOnWithout(move, idle, busy = ui.actId == Sdk.SidecarStorageMoveActGoOnWithout, actions) }
        !move.runs -> Unit
        move.canUseMobileData -> block("mobile-data") {
            KitButton(
                KitAction(stringResource(R.string.storage_move_use_mobile_data), enabled = idle) { actions.useMobileData(move) },
                KitWeight.Text,
                busy = ui.actId == Sdk.SidecarStorageMoveActMobileData,
            )
        }
        move.waitsForId == Sdk.SidecarStorageMoveWaitsForCredit && links.balance != null ->
            block("credit") { KitButton(KitAction(stringResource(R.string.compute_add_credit), onClick = links.balance), KitWeight.Secondary) }
        move.waitsForId == Sdk.SidecarStorageMoveWaitsForPayment && links.pay != null -> block("payment") {
            KitButton(KitAction(stringResource(R.string.storage_move_unpaid_action)) { links.pay.invoke(move.planId) }, KitWeight.Secondary)
        }
        move.waitsForId == Sdk.SidecarStorageMoveWaitsForSession -> block("session") {
            KitButton(
                KitAction(stringResource(R.string.storage_move_pause_session), enabled = idle) { actions.pauseSession(move) },
                KitWeight.Text,
                busy = ui.actId == Sdk.SidecarStorageMoveActPauseSession,
            )
        }
        move.waitsForId == Sdk.SidecarStorageMoveWaitsForRemovedDevice -> block("removed") {
            val device = pageName(move.waitsForName)
            KitAttention(
                title = stringResource(R.string.storage_move_removed_title, device),
                body = stringResource(R.string.storage_move_removed_body, device),
                actions = listOf(
                    KitAction(stringResource(R.string.storage_move_removed_remove), danger = true, enabled = idle) { actions.answerRemovedDevice(move, true) },
                    KitAction(stringResource(R.string.storage_move_removed_keep), enabled = idle) { actions.answerRemovedDevice(move, false) },
                ),
            )
        }
    }
}

/** Support, where neither the person nor time can help the move. They read the text there and send it. */
private fun KitColumnScope.support(move: Move, links: StorageMoveLinks) {
    val open = links.support ?: return
    if (move.supportId.isEmpty()) return
    block("support") {
        val device = move.doneByName.ifEmpty { stringResource(R.string.manage_devices_this_device) }
        val text = stringResource(R.string.storage_move_support_text, device, move.supportId)
        KitButton(KitAction(stringResource(R.string.storage_move_support)) { open(text) }, KitWeight.Text)
    }
}

/** The one act of the step it is at. */
private fun moveFoot(
    ui: StorageMoveUi?,
    placeKey: String,
    choiceId: String,
    actions: StorageMoveActions,
    links: StorageMoveLinks,
    onBack: () -> Unit,
): (@Composable ColumnScope.() -> Unit)? {
    val move = ui?.move ?: return null
    val clash = ui.clash
    val waiting = ui.actId.isNotEmpty()
    val pay = links.pay
    return when {
        move.stepId == Sdk.SidecarStorageMoveStepOffer || move.stepId == Sdk.SidecarStorageMoveStepAsk -> if (!move.canStart) null else ({
            KitButtonPair(
                secondary = { KitButton(KitAction(stringResource(R.string.not_now), enabled = !waiting, onClick = onBack), KitWeight.Secondary, fill = true) },
                primary = {
                    KitButton(KitAction(offerAction(move)) { actions.start(move, "") }, KitWeight.Primary, fill = true, busy = waiting)
                },
            )
        })
        move.stepId == Sdk.SidecarStorageMoveStepUnpaid -> if (pay == null) null else ({
            KitButton(KitAction(stringResource(R.string.storage_move_unpaid_action)) { pay(move.planId) }, KitWeight.Primary, fill = true)
        })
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
            val resume = if (move.stepId == Sdk.SidecarStorageMoveStepFailed) R.string.try_again else R.string.templates_resume
            KitButton(KitAction(stringResource(resume)) { actions.resume(move) }, KitWeight.Primary, fill = true, busy = waiting)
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

/** What the offer's button says, which its last line names. */
@Composable
private fun offerAction(move: Move): String = stringResource(
    when {
        move.stepId == Sdk.SidecarStorageMoveStepAsk -> R.string.storage_move_ask_action
        move.isForPro -> R.string.storage_move_title
        else -> R.string.storage_move_offer_action
    },
)

/**
 * What a person says yes to: what moves, how long it takes, what it costs,
 * which devices follow or get full access, and that it doesn't come back.
 * Where it can't move from here, only why.
 */
@Composable
private fun MoveOffer(move: Move, whole: String?, onRetry: () -> Unit) {
    val pro = move.isForPro
    val blocked = blockedWords(move)
    val lines = if (blocked != null) listOfNotNull(offerThere(move), blocked) else offerLines(move, pro)
    KitGroup {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
            verticalArrangement = Arrangement.spacedBy(KitSpace.m),
        ) {
            lines.forEach { Text(it, style = KitType.body, color = TextPrimary) }
            // the yes gives exactly these devices full access, so each of them stands here
            if (blocked == null) {
                move.devices.filter { it.letsIn }.forEach { device ->
                    Column {
                        Text(stringResource(R.string.storage_move_offer_let_in, deviceName(device)), style = KitType.body, color = TextPrimary)
                        if (0 < device.pairedAtMillis) {
                            Text(stringResource(R.string.storage_move_offer_paired, waitingTime(device.pairedAtMillis)), style = KitType.detail, color = TextMuted)
                        }
                    }
                }
                if (move.needsSecond) Text(stringResource(R.string.storage_move_offer_second), style = KitType.body, color = TextPrimary)
                if (whole != null) Text(whole, style = KitType.body, color = TextPrimary)
                Text(stringResource(R.string.storage_move_offer_no_way_back), style = KitType.body, color = TextPrimary)
            }
            if (blocked != null) KitButton(KitAction(stringResource(R.string.retry), onClick = onRetry), KitWeight.Text)
        }
    }
}

/** The offer's lines up to the devices that get full access. */
@Composable
private fun offerLines(move: Move, pro: Boolean): List<String> {
    val size = storageSize(move.byteCount)
    val included = if (move.includedByteCount <= 0L) null else storageSize(move.includedByteCount)
    val time = if (move.remainingMillis <= 0L) null else duration(move.remainingMillis)
    return listOfNotNull(
        when {
            !pro -> stringResource(R.string.storage_move_offer_here, size)
            included == null -> null
            else -> stringResource(R.string.storage_move_offer_here_pro, included, size)
        },
        stringResource(R.string.storage_move_offer_settings),
        when {
            time == null -> stringResource(if (pro) R.string.storage_move_offer_files_pro else R.string.storage_move_offer_files)
            else -> stringResource(if (pro) R.string.storage_move_offer_files_time_pro else R.string.storage_move_offer_files_time, time)
        },
        if (move.keepOpen) stringResource(R.string.storage_move_offer_keep_open) else null,
        if (pro || included == null) null else stringResource(R.string.storage_move_offer_included, included),
        if (move.monthNanoUsd <= 0L) null else {
            stringResource(R.string.storage_move_offer_cost, kitMoney(move.monthNanoUsd, KitMoney.Price, LocalConfiguration.current.locales[0]))
        },
        stringResource(R.string.storage_move_offer_plan_end),
        *move.devices.filter { !it.isThisDevice && it.stateId == Sdk.SidecarStorageMoveDeviceWaiting }
            .map { stringResource(R.string.storage_move_offer_follows, deviceName(it)) }.toTypedArray(),
    )
}

/** The repos that take no changes until all of them has arrived, null for none. */
@Composable
private fun wholeWords(ui: StorageMoveUi?): String? {
    if (ui?.move?.stepId != Sdk.SidecarStorageMoveStepOffer) return null
    val names = ui.repos.rows.filter { it.wholeArrival }.map { repoName(it) }
    return if (names.isEmpty()) null else stringResource(R.string.storage_move_whole_arrival, ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(names))
}

/** Which other device has the storage, where that alone can move it. */
@Composable
private fun offerThere(move: Move): String? = when {
    move.blockedId != Sdk.SidecarStorageMoveBlockedDevice || move.blockedName.isEmpty() -> null
    !move.isForPro -> stringResource(R.string.storage_move_offer_there, pageName(move.blockedName))
    move.includedByteCount <= 0L -> null
    else -> stringResource(R.string.storage_move_offer_there_pro, storageSize(move.includedByteCount), pageName(move.blockedName))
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

/** Why the storage can't move to URnetwork from here, null where it can. */
@Composable
private fun blockedWords(move: Move): String? = when (move.blockedId) {
    "" -> null
    Sdk.SidecarStorageMoveBlockedDevice ->
        if (move.isForPro) stringResource(R.string.storage_move_blocked_device_pro, pageName(move.blockedName), stringResource(R.string.storage_move_to_urnetwork))
        else stringResource(R.string.storage_move_blocked_device, pageName(move.blockedName))
    Sdk.SidecarStorageMoveBlockedOwner -> stringResource(R.string.storage_move_blocked_owner)
    Sdk.SidecarStorageMoveBlockedUpdate -> stringResource(R.string.storage_move_blocked_update, pageName(move.blockedName))
    Sdk.SidecarStorageMoveBlockedLetIn -> stringResource(R.string.storage_move_blocked_let_in, pageName(move.blockedName))
    Sdk.SidecarStorageMoveBlockedRepoAdmin -> stringResource(R.string.storage_move_blocked_repo_admin, pageName(move.blockedName))
    Sdk.SidecarStorageMoveBlockedRoom ->
        if (move.needByteCount <= 0L) stringResource(R.string.storage_move_wait_room)
        else stringResource(R.string.storage_move_blocked_room, storageSize(move.needByteCount))
    Sdk.SidecarStorageMoveBlockedBusy -> stringResource(R.string.storage_move_blocked_busy)
    Sdk.SidecarStorageMoveBlockedConnection -> stringResource(R.string.storage_move_wait_connection)
    Sdk.SidecarStorageMoveBlockedServer -> stringResource(R.string.storage_move_wait_server)
    else -> stringResource(R.string.storage_move_blocked_refused)
}

/** What a move that runs waits for, null for nothing or for what this app doesn't know. */
@Composable
private fun waitWords(move: Move): String? = when (move.waitsForId) {
    Sdk.SidecarStorageMoveWaitsForConnection -> stringResource(R.string.storage_move_wait_connection)
    Sdk.SidecarStorageMoveWaitsForUnmetered ->
        stringResource(R.string.storage_move_wait_unmetered, storageSize((move.byteCount - move.movedByteCount).coerceAtLeast(0)))
    Sdk.SidecarStorageMoveWaitsForRoom ->
        if (move.isThere) stringResource(R.string.storage_move_wait_room_there, pageName(move.doneByName)) else stringResource(R.string.storage_move_wait_room)
    Sdk.SidecarStorageMoveWaitsForApproval -> stringResource(R.string.storage_move_wait_approval)
    Sdk.SidecarStorageMoveWaitsForServer -> stringResource(R.string.storage_move_wait_server)
    Sdk.SidecarStorageMoveWaitsForCredit ->
        stringResource(R.string.storage_move_wait_credit, kitMoney(wholeCents(move.needNanoUsd), KitMoney.Balance, LocalConfiguration.current.locales[0]))
    Sdk.SidecarStorageMoveWaitsForPayment -> stringResource(R.string.storage_move_wait_payment)
    Sdk.SidecarStorageMoveWaitsForSession ->
        if (move.waitsForCount <= 1L) stringResource(R.string.storage_move_wait_session, pageName(move.waitsForName))
        else stringResource(R.string.storage_move_wait_session_more, pageName(move.waitsForName), (move.waitsForCount - 1).toInt())
    Sdk.SidecarStorageMoveWaitsForDevice -> awayWords(move)
    // the removed device has a card of its own
    else -> null
}

/** What is done while files move, null where only a repo's name says it. The last two come on the person's second device. */
@Composable
private fun phaseWords(move: Move): String? = when (move.phaseId) {
    Sdk.SidecarStorageMovePhaseWait -> stringResource(R.string.storage_move_wait_first)
    Sdk.SidecarStorageMovePhaseSwitch -> stringResource(R.string.storage_move_switch)
    Sdk.SidecarStorageMovePhaseTogether -> stringResource(R.string.storage_move_together)
    else -> null
}

/** What is missing, up to the next cent: whoever adds the amount that is said has added enough. */
internal fun wholeCents(nanoUsd: Long): Long = (nanoUsd + NANO_USD_PER_CENT - 1) / NANO_USD_PER_CENT * NANO_USD_PER_CENT

private const val NANO_USD_PER_CENT = 10_000_000L

/** The device that does the moving doesn't answer. A phone goes on only while the app is open on it. */
@Composable
private fun awayWords(move: Move): String = when {
    move.doneByName.isEmpty() -> stringResource(R.string.storage_moving_waits_unnamed)
    move.doneByPhone -> stringResource(R.string.storage_move_open_there, pageName(move.doneByName))
    else -> stringResource(R.string.storage_moving_waits, pageName(move.doneByName))
}

/** Goes on from what has arrived, once the person said yes to what is lost with the device. */
@Composable
private fun GoOnWithout(move: Move, idle: Boolean, busy: Boolean, actions: StorageMoveActions) {
    // of what was asked: another plan asks again
    var asks by rememberSaveable(move.key, move.planVersion) { mutableStateOf(false) }
    if (asks) {
        FoldSafeBasicAlertDialog(onDismissRequest = { asks = false }) {
            GoOnWithoutQuestion(
                move,
                onGoOn = {
                    asks = false
                    actions.goOnWithout(move)
                },
                onDismiss = { asks = false },
            )
        }
    }
    KitButton(KitAction(stringResource(R.string.storage_move_lost_go_on), enabled = idle) { asks = true }, KitWeight.Text, busy = busy)
}

/** The question's inside, apart for a picture. */
@Composable
internal fun GoOnWithoutQuestion(move: Move, onGoOn: () -> Unit, onDismiss: () -> Unit) {
    val device = pageName(move.doneByName)
    if (move.left.isNotEmpty()) {
        // the first yes was given, and the page names what can't be kept
        val title = stringResource(R.string.storage_move_left_ask)
        val body = stringResource(R.string.storage_move_left_body, device)
        KitConfirmContent(
            title = title,
            body = body,
            confirm = KitAction(stringResource(R.string.storage_move_lost_go_on), danger = true, onClick = onGoOn),
            onDismiss = onDismiss,
            request = listOf(title, body, move.left.joinToString("\n") { it.key }).joinToString("\n"),
            cancel = stringResource(R.string.storage_move_lost_wait),
        )
        return
    }
    val heard = waitingTime(move.heardAtMillis)
    val title = stringResource(R.string.storage_move_lost_title, device)
    val body = stringResource(R.string.storage_move_lost_body, device, heard)
    val gone = stringResource(R.string.storage_move_lost_gone, device)
    val changes = if (move.lostChanges) stringResource(R.string.storage_move_lost_changes, heard) else null
    KitConfirmContent(
        title = title,
        body = body,
        confirm = KitAction(stringResource(R.string.storage_move_lost_go_on), danger = true, onClick = onGoOn),
        onDismiss = onDismiss,
        request = listOfNotNull(title, body, gone, changes).joinToString("\n"),
        cancel = stringResource(R.string.storage_move_lost_wait),
    ) {
        KitText(gone, KitType.body, TextDanger, Modifier.padding(bottom = KitSpace.s))
        if (changes != null) KitText(changes, KitType.body, TextPrimary, Modifier.padding(bottom = KitSpace.s))
    }
}

/** Which devices have to be on for a while, or to go, before the move can go on without the one that is lost. */
private fun KitColumnScope.turnOn(move: Move, heading: String, links: StorageMoveLinks) {
    title(heading, key = "turn-on-title")
    block("turn-on-why") { KitMessage(stringResource(R.string.storage_move_turn_on_body, pageName(move.doneByName)), inCard = true) }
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
private fun MoveState(move: Move) {
    val total = storageSize(move.byteCount)
    val moved = kitFacts(
        stringResource(R.string.program_status_progress_count, storageSize(move.movedByteCount), total),
        timeLeft(move),
    ).orEmpty()
    val progress = kitProgress(move.movedByteCount, 0, move.byteCount)
    val dot = if (move.waitsForId.isEmpty() && move.phaseId != Sdk.SidecarStorageMovePhaseWait) KitDot.Working else KitDot.Waiting
    val phase = phaseWords(move)
    when (move.stepId) {
        Sdk.SidecarStorageMoveStepAccount -> KitProgressLines(
            if (move.waitsForId.isEmpty()) KitProgress.Indefinite else null,
            dot,
            stringResource(R.string.storage_move_account),
            activity = waitWords(move),
        )
        Sdk.SidecarStorageMoveStepUnpaid -> KitProgressLines(
            null,
            KitDot.Good,
            if (move.doneByName.isEmpty()) {
                stringResource(R.string.storage_move_unpaid)
            } else {
                stringResource(R.string.storage_move_unpaid_there, pageName(move.doneByName))
            },
        )
        Sdk.SidecarStorageMoveStepLost -> KitProgressLines(progress, KitDot.Waiting, moved, activity = awayWords(move))
        Sdk.SidecarStorageMoveStepMoving -> KitProgressLines(
            progress,
            dot,
            moved,
            activity = when {
                move.waitsForId.isNotEmpty() -> waitWords(move)
                phase != null -> phase
                move.nowRepoName.isEmpty() -> null
                move.nowFreeing && move.from.isHere -> stringResource(R.string.storage_move_freeing_here, pageName(move.nowRepoName))
                move.nowFreeing -> stringResource(R.string.storage_move_freeing, pageName(move.nowRepoName), placeName(move.from))
                else -> stringResource(R.string.storage_move_now, pageName(move.nowRepoName))
            },
        )
        Sdk.SidecarStorageMoveStepFailed -> KitProgressLines(progress, KitDot.Failed, moved, activity = failedWords(move))
        Sdk.SidecarStorageMoveStepDone -> KitProgressLines(
            null,
            KitDot.Good,
            doneWords(storageSize(move.movedByteCount), move.to),
        )
        Sdk.SidecarStorageMoveStepNew, Sdk.SidecarStorageMoveStepReview, Sdk.SidecarStorageMoveStepClash, Sdk.SidecarStorageMoveStepSettings ->
            KitGroup { KitFacts(moveFacts(move)) }
        // and a step this app doesn't know
        else -> KitProgressLines(progress, KitDot.Idle, moved, activity = stringResource(R.string.burner_paused))
    }
}

@Composable
private fun failedWords(move: Move): String = when {
    move.isThere -> stringResource(R.string.storage_move_stopped_there, pageName(move.doneByName))
    move.errorId == MOVE_ERROR_NO_ROOM -> stringResource(R.string.storage_move_no_room)
    move.errorId == MOVE_ERROR_REFUSED -> stringResource(R.string.storage_move_blocked_refused)
    // the core's text is English
    move.reasonId == MOVE_REASON_UPGRADE || move.errorText.isEmpty() -> stringResource(R.string.storage_move_stopped)
    else -> move.errorText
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

/** "about 12 min left"; null while it isn't known. */
@Composable
private fun timeLeft(move: Move): String? =
    if (move.remainingMillis <= 0L) null else stringResource(R.string.program_status_time_left, duration(move.remainingMillis))

/** "12 min", in whole minutes and past ninety of them in hours. */
@Composable
private fun duration(millis: Long): String {
    val minutes = (millis + 59_999) / 60_000
    val measure = if (minutes <= 90) Measure(minutes, MeasureUnit.MINUTE) else Measure((minutes + 30) / 60, MeasureUnit.HOUR)
    return MeasureFormat.getInstance(LocalConfiguration.current.locales[0], MeasureFormat.FormatWidth.SHORT).format(measure)
}

/** What the person is to know at this step, each in its own words. */
@Composable
private fun moveNotes(move: Move): List<String> = listOfNotNull(
    when {
        move.stepId == Sdk.SidecarStorageMoveStepNew && move.canStart -> stringResource(R.string.storage_move_listed_first)
        move.stepId == Sdk.SidecarStorageMoveStepReview -> stringResource(R.string.storage_move_kept_until)
        move.stepId == Sdk.SidecarStorageMoveStepSettings -> stringResource(R.string.storage_move_settings)
        else -> null
    },
    // it says the word "then", so it stands only under what the move waits for
    if (move.closedName.isEmpty() || move.waitsForId.isEmpty()) null else stringResource(R.string.storage_move_closed, pageName(move.closedName)),
    if (move.noRoom && move.errorId != MOVE_ERROR_NO_ROOM) stringResource(R.string.storage_move_no_room) else null,
    when {
        move.stepId != Sdk.SidecarStorageMoveStepFailed || move.reasonId != MOVE_REASON_UPGRADE -> null
        move.isThere -> stringResource(R.string.storage_move_still_works_there, pageName(move.doneByName))
        else -> stringResource(R.string.storage_move_still_works)
    },
    if (move.stepId != Sdk.SidecarStorageMoveStepDone || move.keptByteCount <= 0L) null else {
        stringResource(R.string.storage_move_kept, storageSize(move.keptByteCount))
    },
    whoMoves(move),
    if (move.heardAtMillis <= 0L || move.stepId == Sdk.SidecarStorageMoveStepUnpaid || move.stepId == Sdk.SidecarStorageMoveStepDone) null else {
        stringResource(R.string.storage_move_heard, waitingTime(move.heardAtMillis))
    },
    if (move.stepId == Sdk.SidecarStorageMoveStepLost) blockedWords(move) else null,
    if (move.graceEndsAtMillis == 0L) null else {
        stringResource(R.string.storage_ends_on, storageDay(move.graceEndsAtMillis))
    },
    if (move.readmitCount == 0L) null else stringResource(R.string.storage_move_readmit),
)

/** What the person can still save or has to do again on this device, by name, before and after it changes over. */
@Composable
private fun moveLosses(move: Move): List<String> {
    val before = move.stepId == Sdk.SidecarStorageMoveStepAsk || move.stepId == Sdk.SidecarStorageMoveStepMoving &&
        move.phaseId != Sdk.SidecarStorageMovePhaseSwitch && move.phaseId != Sdk.SidecarStorageMovePhaseTogether
    val list = ListFormatter.getInstance(LocalConfiguration.current.locales[0])
    val after = before || move.stepId == Sdk.SidecarStorageMoveStepDone
    return listOfNotNull(
        if (!before || move.trashNames.isEmpty()) null else stringResource(R.string.storage_move_trash, list.format(move.trashNames.map(::pageName))),
        if (!after || move.reconnectNames.isEmpty()) null else {
            stringResource(R.string.storage_move_reconnect, list.format(move.reconnectNames.map(::pageName)))
        },
        if (!after || move.depositingNames.isEmpty()) null else {
            stringResource(R.string.storage_move_depositing, list.format(move.depositingNames.map(::pageName)))
        },
        if (move.stepId != Sdk.SidecarStorageMoveStepAsk || move.readerNames.isEmpty()) null else {
            stringResource(R.string.storage_move_readers, list.format(move.readerNames.map(::pageName)))
        },
    )
}

/** Which device it runs on, where the page doesn't say so already. */
@Composable
private fun whoMoves(move: Move): String? = when {
    // what it waits for names the device
    move.waitsForId == Sdk.SidecarStorageMoveWaitsForDevice -> null
    move.runs && move.doneByName.isNotEmpty() ->
        stringResource(if (move.doneByPhone) R.string.storage_move_done_by_phone else R.string.storage_move_done_by, pageName(move.doneByName))
    move.runs && move.keepOpen -> stringResource(R.string.storage_export_open_app)
    move.isThere && move.stepId == Sdk.SidecarStorageMoveStepPaused -> stringResource(R.string.storage_move_open_there, pageName(move.doneByName))
    // it says so where it says that it stopped
    move.isThere && move.stepId == Sdk.SidecarStorageMoveStepFailed -> null
    move.stepId in stepsWithoutRepos || move.stepId == Sdk.SidecarStorageMoveStepDone -> null
    move.notHereId.isNotEmpty() -> stringResource(R.string.storage_move_not_here)
    else -> null
}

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
