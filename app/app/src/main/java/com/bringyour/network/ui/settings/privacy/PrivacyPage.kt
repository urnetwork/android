package com.bringyour.network.ui.settings.privacy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What the page asks for. An act is of the reading it was made for, and of none after it. */
internal interface PrivacyActions {
    fun retry() = Unit
    fun decide(entry: PrivacyEntry, keep: Boolean, all: Boolean) = Unit
    fun erase(secret: SavedSecret) = Unit
    fun addKey() = Unit
}

/** T40 and T41: the secrets found in runs, the ones that were saved, and this device's approval key. */
@Composable
internal fun PrivacyScreen(model: PrivateScreens = hiltViewModel(), keys: ApprovalKeyViewModel = hiltViewModel(), onBack: () -> Unit) {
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

            override fun remove(key: String) {
                keys.key.controller?.remove(key)
            }
        }
    }
    // back from the phone's settings, where the person turned on what the key needs
    if (approvalKey?.stateId == Sdk.SidecarPresenceKeyNoPasscode) {
        LifecycleResumeEffect(keyActions) {
            keyActions.refresh()
            onPauseOrDispose { }
        }
    }
    PrivacyFrame(reading?.page, reading?.canRegister == true, reading, actions, onBack, host, approvalKey, keyActions)
}

/** The page in its frame. A new [token] is a new reading, which no open question outlives. */
@Composable
internal fun PrivacyFrame(
    ui: PrivacyUi?,
    canAddKey: Boolean,
    token: Any?,
    actions: PrivacyActions,
    onBack: () -> Unit,
    host: SidecarHostState = SidecarHostState.Online,
    // null where the phone keeps no key of its own, as Play's, whose passkey canAddKey offers
    approvalKey: ApprovalKeyUi? = null,
    keyActions: ApprovalKeyActions = object : ApprovalKeyActions {},
) {
    var openKey by rememberSaveable { mutableStateOf("") }
    val entry = ui?.entries?.firstOrNull { it.key == openKey }
    val secret = ui?.saved?.firstOrNull { it.key == openKey }
    KitPanes(
        detail = when {
            entry != null -> ({ EntryPane(entry, actions) { openKey = "" } })
            secret != null -> ({ SecretPane(secret, token, actions) { openKey = "" } })
            else -> null
        },
        onCloseDetail = { openKey = "" },
        list = { PrivacyList(ui, canAddKey, token, openKey, actions, onBack, host, approvalKey, keyActions) { openKey = it } },
    )
}

@Composable
private fun PrivacyList(
    ui: PrivacyUi?,
    canAddKey: Boolean,
    token: Any?,
    openKey: String,
    actions: PrivacyActions,
    onBack: () -> Unit,
    host: SidecarHostState,
    approvalKey: ApprovalKeyUi?,
    keyActions: ApprovalKeyActions,
    onOpen: (String) -> Unit,
) {
    var addingKey by remember(token) { mutableStateOf(false) }
    // the question that is open over the key's part: "" for this phone's own key
    var addingOwnKey by remember(approvalKey?.stateId) { mutableStateOf(false) }
    var removingKey by remember(approvalKey?.stateId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val keyWords = approvalKey?.let { approvalKeyWords(it) }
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
    KitScreen(title = stringResource(R.string.private_title), onBack = onBack) {
        KitColumn {
            when {
                down != null && downWords != null -> read(down.shown, downWords, onRetry = actions::retry) {}
                ui == null -> block("unavailable") { KitMessage(unavailable, action = KitAction(retry, onClick = actions::retry)) }
                ui.busy -> block("reading") { KitSkeleton(4) }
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
                            KitRow(
                                title = secret.label,
                                supporting = pageAddress(secret.destination),
                                end = KitEnd.Go(),
                                selected = secret.key == openKey,
                                onClick = { onOpen(secret.key) },
                            )
                        }
                    }
                    if (canAddKey) {
                        group("key") {
                            KitRow(title = stringResource(R.string.private_add_key), end = KitEnd.Go(), onClick = { addingKey = true })
                        }
                    }
                }
            }
            if (approvalKey != null && keyWords != null) {
                approvalKeySection(
                    approvalKey, keyWords,
                    onRetry = keyActions::refresh,
                    onAdd = { addingOwnKey = true },
                    onRemove = { removingKey = it?.key.orEmpty() },
                    onSetLock = { openLockSettings(context) },
                )
            }
        }
    }
    if (addingOwnKey && approvalKey?.canAdd == true) {
        PrivateConfirm(
            title = stringResource(R.string.private_add_key),
            body = approvalKeyWarning(),
            confirm = KitAction(stringResource(R.string.add)) {
                addingOwnKey = false
                keyActions.add()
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
    if (addingKey) {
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

/** What is still to be done, in full: an earlier copy is never said to be gone. */
@Composable
private fun privacyNotices(ui: PrivacyUi?): List<String> = buildList {
    if (ui == null) return@buildList
    if (ui.deviceOnly) add(stringResource(R.string.private_local))
    if (ui.rewritePending) add(stringResource(R.string.private_copies))
    if (ui.rescanPending) add(stringResource(R.string.private_rescan))
    if (ui.teamDeliveryPending) add(stringResource(R.string.private_team_pending))
}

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
    val keep = KitAction(stringResource(R.string.private_keep), enabled = entry.canKeep) { actions.decide(entry, keep = true, all = false) }
    val redact = KitAction(stringResource(R.string.private_redact), enabled = entry.canRedact) { actions.decide(entry, keep = false, all = false) }
    val all = KitAction(stringResource(R.string.private_redact_all)) { actions.decide(entry, keep = false, all = true) }
    KitScreen(
        title = entryName(entry),
        onBack = onClose,
        overflow = if (entry.canRedactAll) listOf(all) else emptyList(),
        foot = if (!entry.asks) null else {
            {
                when {
                    !entry.canKeep -> KitButton(redact, KitWeight.Primary, fill = true)
                    !entry.canRedact -> KitButton(keep, KitWeight.Secondary, fill = true)
                    else -> KitButtonPair(
                        secondary = { KitButton(keep, KitWeight.Secondary, fill = true) },
                        primary = { KitButton(redact, KitWeight.Primary, fill = true) },
                    )
                }
            }
        },
    ) {
        KitColumn {
            if (entry.recommended) note(recommended + ": " + redact.label, key = "recommended")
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
