package com.bringyour.network.ui.settings.privacy

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitCount
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitTier
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.LocalSetUp
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import androidx.compose.ui.res.pluralStringResource
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseRoute

/** What the page asks for. An act is of the reading it was made for, and of none after it. */
internal interface PrivacyActions {
    fun retry() = Unit
    fun decide(entry: PrivacyEntry, keep: Boolean, all: Boolean) = Unit
    fun erase(secret: SavedSecret) = Unit
    fun addKey() = Unit

    /** Shows the rows with [text] of one section. Saying the same again does nothing. */
    fun narrow(text: String, sectionId: String) = Unit
}

/** T40 and T41: the secrets found in runs, the ones that were saved, and this device's approval key. */
@Composable
internal fun PrivacyScreen(
    model: PrivateScreens = hiltViewModel(),
    keys: ApprovalKeyViewModel = hiltViewModel(),
    save: SecretSaveViewModel = hiltViewModel(),
    onErase: (RecordEraseRoute) -> Unit = {},
    openConnectedServices: () -> Unit = {},
    onBack: () -> Unit,
) {
    LifecycleResumeEffect(model) {
        model.show()
        onPauseOrDispose { model.hide() }
    }
    val displayed by model.reading.collectAsStateWithLifecycle()
    val reading = displayed
    val actions = remember(model, reading) {
        object : PrivacyActions {
            override fun retry() = model.show()

            override fun decide(entry: PrivacyEntry, keep: Boolean, all: Boolean) {
                if (reading != null) model.decide(reading, entry.index, keep, all)
            }

            override fun erase(secret: SavedSecret) {
                if (reading != null) model.erase(reading, secret.index)
            }

            override fun addKey() {
                if (reading != null) model.register(reading)
            }

            override fun narrow(text: String, sectionId: String) {
                if (reading != null) model.narrow(reading, text, sectionId)
            }
        }
    }
    val host by keys.hostState.collectAsStateWithLifecycle()
    val ownKey by keys.own.collectAsStateWithLifecycle()
    val approvalKey = keys.key.shown() ?: noApprovalKeyHere.takeIf { ownKey == Sdk.SidecarPresenceKeyUnsupported }
    val keyActions = remember(keys) {
        object : ApprovalKeyActions {
            override fun refresh() {
                keys.key.controller?.refresh()
            }

            override fun add() {
                keys.key.controller?.add()
            }

            override fun addWithoutRecoveryCode() {
                keys.key.controller?.addWithoutRecoveryCode()
            }

            override fun remove(key: String) {
                keys.key.controller?.remove(key)
            }
        }
    }
    // back from the phone's settings, where the person turned on what the key needs, or from the page that made their code
    if (approvalKey?.stateId == Sdk.SidecarPresenceKeyNoPasscode || approvalKey?.asksRecoveryCode == true) {
        LifecycleResumeEffect(keyActions) {
            keyActions.refresh()
            onPauseOrDispose { }
        }
    }
    val passkeyEnd by model.passkeyEnd.collectAsStateWithLifecycle()
    val offline by keys.phoneOffline.collectAsStateWithLifecycle()
    val passkeys = Passkeys(keys.asksPasskeyFirst, reading?.canRegister, passkeyEnd, offline)
    PrivacyFrame(
        reading?.page, reading, actions, onBack, host, approvalKey, passkeys, keyActions,
        onMakeCode = LocalSetUp.current ?: {}, onErase = onErase, onSaveSecret = save::open,
    )
    // the page under it reads again once it is saved
    SecretSaveDialog(save, openConnectedServices, onSaved = actions::retry)
}

/** The page in its frame. A new [token] is a new reading, which no open question outlives. */
@Composable
internal fun PrivacyFrame(
    ui: PrivacyUi?,
    token: Any?,
    actions: PrivacyActions,
    onBack: () -> Unit,
    host: SidecarHostState = SidecarHostState.Online,
    // null until it is known
    approvalKey: ApprovalKeyUi? = null,
    passkeys: Passkeys = Passkeys(),
    keyActions: ApprovalKeyActions = object : ApprovalKeyActions {},
    onMakeCode: () -> Unit = {},
    // the page that asks before it erases from the record
    onErase: (RecordEraseRoute) -> Unit = {},
    // opens the sheet that saves one secret, null where this frame can't
    onSaveSecret: (() -> Unit)? = null,
) {
    var openKey by rememberSaveable { mutableStateOf("") }
    // the long list that is open, an Sdk.SidecarPrivacySection*, "" for none
    var chosenList by rememberSaveable { mutableStateOf("") }
    val openList = if (ui?.split == true) chosenList else ""
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var sectionId by rememberSaveable { mutableStateOf("") }
    // a new reading starts whole, so what is looked for is said again
    LaunchedEffect(token, query.text, sectionId) { actions.narrow(query.text, sectionId) }
    fun show(list: String) {
        chosenList = list
        query = TextFieldValue()
        sectionId = ""
    }
    BackHandler(enabled = openList.isNotEmpty()) { show("") }
    val entry = ui?.entries?.firstOrNull { it.key == openKey }
    val secret = ui?.saved?.firstOrNull { it.key == openKey }
    val flag = ui?.teamFlags?.firstOrNull { teamFlagKey(it) == openKey }
    KitPanes(
        detail = when {
            entry != null -> ({ EntryPane(entry, actions) { openKey = "" } })
            secret != null -> ({ SecretPane(secret, token, actions) { openKey = "" } })
            flag != null -> ({ TeamFlagPane(flag, onErase) { openKey = "" } })
            else -> null
        },
        onCloseDetail = { openKey = "" },
        list = {
            if (ui == null || openList.isEmpty()) {
                PrivacyList(ui, token, openKey, actions, onBack, ::show, host, approvalKey, passkeys, keyActions, onMakeCode, onSaveSecret, { onErase(RecordEraseRoute()) }) { openKey = it }
            } else {
                PrivacyLongList(
                    ui, openList, query, { query = it }, sectionId, { sectionId = it },
                    openKey, onBack = { show("") }, onOpen = { openKey = it },
                )
            }
        },
    )
}

@Composable
private fun PrivacyList(
    ui: PrivacyUi?,
    token: Any?,
    openKey: String,
    actions: PrivacyActions,
    onBack: () -> Unit,
    onOpenList: (String) -> Unit,
    host: SidecarHostState,
    approvalKey: ApprovalKeyUi?,
    passkeys: Passkeys,
    keyActions: ApprovalKeyActions,
    onMakeCode: () -> Unit,
    onSaveSecret: (() -> Unit)?,
    onErase: () -> Unit,
    onOpen: (String) -> Unit,
) {
    // a question that was asked before the recovery code was asked for is no yes to going without one
    val codeFirst = approvalKey?.asksRecoveryCode == true
    var addingKey by remember(token, codeFirst) { mutableStateOf(false) }
    // the question that is open over the key's part: "" for this phone's own key
    var addingOwnKey by remember(approvalKey?.stateId, codeFirst) { mutableStateOf(false) }
    var removingKey by remember(approvalKey?.stateId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val offer = approvalKey?.let { approvalKeyOffer(it.stateId, passkeys) }
    val keyWords = approvalKey?.let { approvalKeyWords(it, offer) }
    val unavailable = stringResource(R.string.sidecar_state_unavailable)
    val retry = stringResource(R.string.retry)
    // why there is no sidecar here, in the words that every page of its has
    val down = if (ui == null && !sidecarSurfaceShows(host)) pageReadOf(host) else null
    val downWords = down?.let { pageWords(it, host, empty = unavailable, failed = unavailable) }
    val notices = privacyNotices(ui)
    val redacted = stringResource(R.string.private_redacted)
    val saved = stringResource(R.string.private_saved)
    val noEntries = stringResource(R.string.private_none)
    val noSaved = stringResource(R.string.private_saved_none)
    val flags = teamFlagsSection(ui?.takeUnless { it.busy }?.teamFlags.orEmpty(), ui?.teamFlagMoreCount ?: 0, openKey) { onOpen(teamFlagKey(it)) }
    val saveSecret = stringResource(R.string.private_save_title)
    val questions = ui?.questionCount?.takeIf { 0 < it }?.let { stringResource(R.string.private_questions, it) }
    KitScreen(title = stringResource(R.string.private_title), onBack = onBack) {
        KitColumn {
            when {
                down != null && downWords != null -> read(down.shown, downWords, onRetry = actions::retry) {}
                ui == null -> block("unavailable") { KitMessage(unavailable, action = KitAction(retry, onClick = actions::retry)) }
                ui.busy -> block("reading") { KitSkeleton(4) }
                ui.split -> {
                    notices.forEach { note(it) }
                    group("lists") {
                        ListRow(redacted, if (ui.listUnavailable) unavailable else questions, ui.entryCount, !ui.listUnavailable) {
                            onOpenList(Sdk.SidecarPrivacySectionDecided)
                        }
                        ListRow(saved, if (ui.savedUnavailable) unavailable else null, ui.savedCount, !ui.savedUnavailable) {
                            onOpenList(Sdk.SidecarPrivacySectionSaved)
                        }
                        if (onSaveSecret != null) KitRow(saveSecret, end = KitEnd.Go(), onClick = onSaveSecret)
                    }
                }
                else -> {
                    notices.forEach { note(it) }
                    title(redacted, key = "entries-title")
                    if (ui.listUnavailable || ui.entries.isEmpty()) {
                        block("entries") { KitMessage(if (ui.listUnavailable) unavailable else noEntries, inCard = true) }
                    } else {
                        rows(ui.entries, key = { "entry:" + it.key }) { EntryRow(it, it.key == openKey) { onOpen(it.key) } }
                    }
                    title(saved, key = "saved-title")
                    if (ui.savedUnavailable || ui.saved.isEmpty()) {
                        block("saved") { KitMessage(if (ui.savedUnavailable) unavailable else noSaved, inCard = true) }
                    } else {
                        rows(ui.saved, key = { "saved:" + it.key }) { secret ->
                            SavedRow(secret, pageAddress(secret.destination), secret.key == openKey) { onOpen(secret.key) }
                        }
                    }
                    if (onSaveSecret != null) {
                        group("save-secret") { KitRow(saveSecret, end = KitEnd.Go(), onClick = onSaveSecret) }
                    }
                }
            }
            // whatever the lists above came to: the record is another thing
            group("record-erase") { KitRow(stringResource(R.string.record_erase_title), end = KitEnd.Go(), onClick = onErase) }
            if (approvalKey != null && keyWords != null) {
                approvalKeySection(
                    approvalKey, offer, keyWords,
                    onRetry = keyActions::refresh,
                    onPasskey = { addingKey = true },
                    onAdd = { addingOwnKey = true },
                    onRemove = { removingKey = it?.key.orEmpty() },
                    onSetLock = { openLockSettings(context) },
                    onMakeCode = onMakeCode,
                )
            }
            flags()
        }
    }
    if (addingOwnKey && approvalKey?.canAdd == true && offer?.lock == true) {
        PrivateConfirm(
            title = stringResource(R.string.private_add_key),
            body = approvalKeyWarning(),
            confirm = KitAction(stringResource(R.string.add)) {
                addingOwnKey = false
                if (codeFirst) keyActions.addWithoutRecoveryCode() else keyActions.add()
            },
            onDismiss = { addingOwnKey = false },
        )
    }
    val removing = removingKey
    if (removing != null && approvalKey?.canRemove == true) {
        val device = approvalKey.others.firstOrNull { it.key == removing }?.deviceName.orEmpty()
        PrivateConfirm(
            title = stringResource(R.string.approval_key_remove),
            body = listOf(pageName(device), stringResource(R.string.approval_key_remove_body)).filter(String::isNotEmpty).joinToString("\n"),
            confirm = KitAction(stringResource(R.string.approval_event_remove), danger = true) {
                removingKey = null
                keyActions.remove(removing)
            },
            onDismiss = { removingKey = null },
        )
    }
    if (addingKey && offer?.passkey == true) {
        PrivateConfirm(
            title = stringResource(R.string.private_add_key),
            body = stringResource(R.string.private_add_key_confirm),
            confirm = KitAction(stringResource(R.string.add)) {
                addingKey = false
                actions.addKey()
            },
            onDismiss = { addingKey = false },
        )
    }
}

/**
 * One of the two lists on a page of its own (T40, T41): in groups past twelve
 * rows, with a search and, over what was redacted, a filter past a hundred.
 */
@Composable
private fun PrivacyLongList(
    ui: PrivacyUi,
    list: String,
    query: TextFieldValue,
    onQuery: (TextFieldValue) -> Unit,
    sectionId: String,
    onSection: (String) -> Unit,
    openKey: String,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val isSaved = list == Sdk.SidecarPrivacySectionSaved
    val redacted = stringResource(R.string.private_redacted)
    val saved = stringResource(R.string.private_saved)
    val needsYou = stringResource(R.string.programs_group_needs_you)
    val kept = stringResource(R.string.private_kept)
    val search = stringResource(R.string.burner_search_title)
    val total = if (isSaved) ui.savedCount else ui.entryCount
    val shownCount = if (isSaved) ui.saved.size else ui.entries.size
    val none = stringResource(
        when {
            0 < total -> R.string.private_no_matches
            isSaved -> R.string.private_saved_none
            else -> R.string.private_none
        },
    )
    val states = listOf(
        KitCount(Sdk.SidecarPrivacySectionQuestions, needsYou, ui.questionCount, KitTone.Caution),
        KitCount(Sdk.SidecarPrivacySectionDecided, redacted, ui.decidedCount, KitTone.Good),
        KitCount(Sdk.SidecarPrivacySectionKept, kept, ui.keptCount),
    )
    val entries = states.map { state ->
        KitSection(state.key, state.label, ui.entries.filter { it.sectionId == state.key }, urgent = state.key == Sdk.SidecarPrivacySectionQuestions)
    }
    val secrets = ui.saved.groupBy { it.destination }.map { (destination, held) -> KitSection("to:$destination", pageAddress(destination), held) }
    val folds = rememberKitFolds(total)
    KitScreen(title = if (isSaved) saved else redacted, onBack = onBack) {
        KitColumn {
            if (folds.tier == KitTier.Large) {
                block("search") { KitSearch(query, onQuery, search) }
                if (!isSaved) {
                    counts(states.filter { 0 < it.count }, setOf(sectionId)) { onSection(if (it == sectionId) "" else it) }
                }
            }
            when {
                shownCount == 0 -> block("none") { KitMessage(none, inCard = true) }
                isSaved -> sections(secrets, folds, key = { "saved:" + it.key }, selected = { it.key == openKey }) { secret ->
                    SavedRow(secret, null, secret.key == openKey) { onOpen(secret.key) }
                }
                else -> sections(entries, folds, key = { "entry:" + it.key }, selected = { it.key == openKey }) { entry ->
                    EntryRow(entry, entry.key == openKey) { onOpen(entry.key) }
                }
            }
        }
    }
}

/** One of the two lists, with how many it holds. */
@Composable
private fun ListRow(name: String, supporting: String?, count: Int, opens: Boolean, onOpen: () -> Unit) {
    val held = remember(count) { if (count == 0) null else NumberFormat.getIntegerInstance().format(count) }
    KitRow(title = name, supporting = supporting, end = if (opens) KitEnd.Go(held) else KitEnd.None, onClick = if (opens) onOpen else null)
}

@Composable
private fun SavedRow(secret: SavedSecret, supporting: String?, selected: Boolean, onOpen: () -> Unit) {
    KitRow(title = secret.label, supporting = supporting, end = KitEnd.Go(), selected = selected, onClick = onOpen)
}

/** What is still to be done, in full: an earlier copy is never said to be gone. */
@Composable
internal fun privacyNotices(ui: PrivacyUi?): List<String> = buildList {
    if (ui == null) return@buildList
    addAll(redactedWords(ui))
    privacyNote(ui.noteId)?.let { add(it) }
    if (ui.deviceOnly) add(stringResource(R.string.private_local))
    if (ui.rewritePending) add(stringResource(R.string.private_copies))
    if (ui.rescanPending) add(stringResource(R.string.private_rescan))
    if (ui.teamDeliveryPending) add(stringResource(R.string.private_team_pending))
    if (0 < ui.teamNoticeCount) add(pluralStringResource(R.plurals.private_team_told, ui.teamNoticeCount, ui.teamNoticeCount))
    if (0 < ui.teamFlagCount) add(pluralStringResource(R.plurals.private_team_flagged, ui.teamFlagCount, ui.teamFlagCount))
}

/** What a redaction leaves as it is, by its id (T39). */
@Composable
internal fun privacyNote(noteId: String): String? =
    if (noteId == Sdk.SidecarPrivacyNoteCommits) stringResource(R.string.private_commits) else null

@Composable
private fun entryName(entry: PrivacyEntry): String = entry.kind.ifEmpty { stringResource(R.string.private_secret) }

@Composable
private fun EntryRow(entry: PrivacyEntry, selected: Boolean, onOpen: () -> Unit) {
    KitRow(
        title = kitFacts(entryName(entry), entry.tail).orEmpty(),
        supporting = kitFacts(entry.place, entry.run, entry.firstSeenMillis.takeIf { it != 0L }?.let { pageTime(it) }),
        end = when {
            entry.asks -> KitEnd.Chip(stringResource(R.string.other_device_review), KitTone.Caution)
            entry.kept -> KitEnd.Go(stringResource(R.string.private_kept))
            else -> KitEnd.Go()
        },
        selected = selected,
        onClick = onOpen,
    )
}

/** One secret that was found: where, who may have a copy, and the decision. */
@Composable
private fun EntryPane(entry: PrivacyEntry, actions: PrivacyActions, onClose: () -> Unit) {
    val facts = entryFacts(entry)
    val copies = stringResource(R.string.private_recipients)
    val rotate = stringResource(R.string.private_sent)
    val recommended = stringResource(R.string.private_recommended)
    val leaves = privacyNote(entry.noteId)
    val keep = KitAction(stringResource(R.string.private_keep), enabled = entry.canKeep) { actions.decide(entry, keep = true, all = false) }
    val redact = KitAction(stringResource(R.string.private_redact), enabled = entry.canRedact) { actions.decide(entry, keep = false, all = false) }
    val all = KitAction(stringResource(R.string.private_redact_all)) { actions.decide(entry, keep = false, all = true) }
    KitScreen(
        title = entryName(entry),
        onBack = onClose,
        overflow = if (entry.canRedactAll) listOf(all) else emptyList(),
        foot = when {
            entry.asks -> ({
                KitButtonPair(
                    secondary = { KitButton(keep, KitWeight.Secondary, fill = true) },
                    primary = { KitButton(redact, KitWeight.Primary, fill = true) },
                )
            })
            entry.kept -> ({ KitButton(redact, KitWeight.Secondary, fill = true) })
            else -> null
        },
    ) {
        KitColumn {
            if (entry.recommended) note(recommended + ": " + redact.label, key = "recommended")
            if (leaves != null) note(leaves, key = "leaves")
            group("facts") { KitFacts(facts) }
            if (entry.copies.isNotEmpty()) {
                title(copies, key = "copies-title")
                rows(entry.copies.withIndex().toList(), key = { "copy:" + it.index }) { (_, copy) ->
                    KitRow(
                        title = kitFacts(*copy.who.toTypedArray()).orEmpty(),
                        supporting = kitFacts(
                            protectionWords(copy.label, whole = true),
                            copy.label.takeIf { it in TEE_LEVELS },
                            if (copy.atMillis == 0L) null else pageTime(copy.atMillis),
                        ),
                    )
                }
                if (entry.copies.any { it.rotate }) note(rotate, key = "rotate")
            }
        }
    }
}

@Composable
private fun entryFacts(entry: PrivacyEntry): List<KitFact> = buildList {
    if (entry.tail.isNotEmpty()) add(KitFact(stringResource(R.string.private_ends_with), pageAddress(entry.tail)))
    if (entry.maskedContext.isNotEmpty()) add(KitFact(stringResource(R.string.private_context), entry.maskedContext))
    if (entry.place.isNotEmpty()) add(KitFact(stringResource(R.string.private_found_in), entry.place))
    if (entry.run.isNotEmpty()) add(KitFact(stringResource(R.string.bot_wait_holds_run), entry.run))
    if (entry.firstSeenMillis != 0L) add(KitFact(stringResource(R.string.private_found_at), pageTime(entry.firstSeenMillis)))
    val decision = when {
        entry.asks -> null
        entry.kept -> stringResource(R.string.private_kept)
        else -> stringResource(R.string.private_redacted)
    }
    val decided = entry.decidedMillis.takeIf { it != 0L }?.let { pageTime(it) }
    if (decision != null) add(KitFact(stringResource(R.string.private_decision), kitFacts(decision, entry.decidedBy, decided).orEmpty()))
}

/** A secret the person saved: where it is used, and erasing it. */
@Composable
private fun SecretPane(secret: SavedSecret, token: Any?, actions: PrivacyActions, onClose: () -> Unit) {
    var erasing by remember(token, secret.key) { mutableStateOf(false) }
    val erase = stringResource(R.string.private_erase)
    val times = kitFacts(
        stringResource(R.string.private_saved_at, pageTime(secret.firstSeenMillis)),
        secret.lastUsedMillis.takeIf { it != 0L }?.let { stringResource(R.string.private_used_at, pageTime(it)) },
    ).orEmpty()
    KitScreen(
        title = secret.label,
        onBack = onClose,
        foot = if (!secret.canErase) null else {
            { KitButton(KitAction(erase, danger = true) { erasing = true }, KitWeight.Secondary, fill = true) }
        },
    ) {
        KitColumn {
            group("facts") { KitFacts(listOf(KitFact(stringResource(R.string.bridge_destination), pageAddress(secret.destination)))) }
            note(times, key = "times")
        }
    }
    if (erasing && secret.canErase) {
        PrivateConfirm(
            title = stringResource(R.string.private_erase_check),
            body = secret.label + "\n" + secret.destination,
            confirm = KitAction(erase, danger = true) {
                erasing = false
                actions.erase(secret)
            },
            onDismiss = { erasing = false },
        )
    }
}

/** A question over this page, which a screenshot or a recording leaves out. */
@Composable
internal fun PrivateConfirm(title: String, body: String, confirm: KitAction, onDismiss: () -> Unit) {
    FoldSafeBasicAlertDialog(onDismissRequest = onDismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        KitConfirmContent(title, body, confirm, onDismiss)
    }
}
