package com.bringyour.network.ui.account.name

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBlock
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** Where the page Name leads. */
internal interface NamePageWays {
    /** The form that changes the name. */
    fun edit() = Unit

    /** Claiming a name by a mark, or as one's own. */
    fun rights() = Unit

    fun case(id: String) = Unit

    /** The logins that use an address at [host]. */
    fun addresses(host: String) = Unit
}

/** Account > Profile > Name (N1 to N4). [onRenamed] once the network has another name. */
@Composable
internal fun NamePageScreen(viewModel: NamePageViewModel, ways: NamePageWays, onRenamed: () -> Unit, onBack: () -> Unit) {
    val ui = viewModel.page.shown()
    val hostState by viewModel.hostState.collectAsState()
    val renamedTo by viewModel.renamedTo.collectAsState()
    LaunchedEffect(renamedTo) { if (renamedTo != null) onRenamed() }
    NameBrowser(ui)
    // the browser and the other pages change what stands here
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    NamePageFrame(ui, hostState == SidecarHostState.Online, viewModel, ways, onBack)
}

/** Opens X in the person's own browser, once for each time that the sdk says so, and not again over a rotation. */
@Composable
private fun NameBrowser(ui: NamePageUi?) {
    val browser = LocalUriHandler.current
    var opened by rememberSaveable { mutableLongStateOf(0) }
    val version = ui?.browserUrlVersion ?: 0
    LaunchedEffect(version) {
        if (0 < version && version != opened) browser.openNamePage(ui?.browserUrl.orEmpty())
        opened = version
    }
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun NamePageFrame(ui: NamePageUi?, runsSidecar: Boolean, actions: NamePageActions, ways: NamePageWays, onBack: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf("") }
    // the page needs the app's sign-in alone, so no state of a Sidecar is in its words
    val host = SidecarHostState.Online
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = "", failed = stringResource(R.string.load_failed))
    KitScreen(title = stringResource(R.string.name_title), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                // an open sheet says it itself
                if (ui.stepId.isEmpty() && ui.handOver == null && ui.objection == null) {
                    if (ui.errorId.isNotEmpty()) block("error") {
                        KitMessage(
                            nameErrorWords(ui.errorId, ui.retryAtMillis).orEmpty(),
                            action = KitAction(stringResource(R.string.close), onClick = actions::dismissError),
                            inCard = true,
                        )
                    }
                }
                if (ui.notice != null) nameNotice(ui.notice, ui.working, runsSidecar, actions, ways) else ui.moved?.let { nameMoved(it, ui.cases, ways) }
                nameItself(ui, ways)
                ui.claim?.let { nameClaim(it, ui.working, ways) { asking = ASK_CANCEL } }
                nameClaiming(ui, actions, ways)
                nameAddresses(ui, runsSidecar, ways) { asking = it }
                nameCases(ui.cases, ways)
            }
        }
    }
    if (ui == null) return
    NameQuestion(asking, ui, actions) { asking = "" }
    if (ui.stepId.isNotEmpty()) NameClaimSheet(ui, actions, ways)
    ui.handOver?.let { NameHandOverSheet(it, ui.errorId, ui.retryAtMillis, ui.working, actions) }
    ui.objection?.let { NameObjectionSheet(it, ui.working, actions) }
}

/** Before a claim ends, an address becomes public for good, or stops. */
@Composable
private fun NameQuestion(asking: String, ui: NamePageUi, actions: NamePageActions, onDone: () -> Unit) {
    when (asking) {
        ASK_CANCEL -> ui.claim?.takeIf { it.canCancel }?.let { claim ->
            KitConfirm(
                title = stringResource(R.string.name_claim_cancel_title, pageName(claim.name)),
                body = stringResource(R.string.name_claim_cancel_line),
                confirm = KitAction(stringResource(R.string.name_claim_cancel), danger = true, enabled = !ui.working) {
                    onDone()
                    actions.cancelClaim(claim.id)
                },
                onDismiss = onDone,
            )
        }
        ASK_PUBLISH -> ui.address?.takeIf { it.canPublish }?.let { address ->
            KitConfirm(
                title = stringResource(R.string.name_address_publish_title, pageAddress(address.host)),
                body = stringResource(R.string.name_address_publish_line),
                confirm = KitAction(stringResource(R.string.name_address_publish), enabled = !ui.working) {
                    onDone()
                    actions.publishAddress(address.host)
                },
                onDismiss = onDone,
            )
        }
        ASK_END -> ui.address?.takeIf { it.canEnd }?.let { address ->
            KitConfirm(
                title = stringResource(R.string.name_address_end_title, pageAddress(address.host)),
                body = stringResource(R.string.name_address_end_line),
                confirm = KitAction(stringResource(R.string.name_address_end), danger = true, enabled = !ui.working) {
                    onDone()
                    actions.endAddress(address.host)
                },
                onDismiss = onDone,
            )
        }
    }
}

private const val ASK_CANCEL = "cancel"
private const val ASK_PUBLISH = "publish"
private const val ASK_END = "end"

/** Somebody else claimed the network's name (N4): what happens, what stays, and what the person can do. */
private fun KitColumnScope.nameNotice(notice: NameNoticeUi, working: Boolean, runsSidecar: Boolean, actions: NamePageActions, ways: NamePageWays) {
    block("notice") {
        KitAttention(title = stringResource(R.string.name_notice_title, pageName(notice.name)), actions = emptyList(), body = nameNoticeWords(notice))
    }
    block("notice:stays", KitBlock.Note) {
        KitSectionTitle(stringResource(R.string.name_notice_stays_title))
        KitNote(
            if (notice.labelHost.isEmpty()) stringResource(R.string.name_notice_stays_no_host) else stringResource(R.string.name_notice_stays, pageAddress(notice.labelHost)),
        )
        if (notice.addressHost.isNotEmpty()) {
            KitNote(stringResource(R.string.name_notice_address, pageAddress(notice.addressHost)), Modifier.padding(top = KitSpace.s))
        }
    }
    val hasAddresses = runsSidecar && notice.addressHost.isNotEmpty()
    if (!notice.canHandOver && !notice.canObject && notice.caseId.isEmpty() && !hasAddresses) return
    group("notice:acts") {
        if (notice.canHandOver) {
            KitRow(
                stringResource(R.string.name_notice_pick),
                supporting = stringResource(R.string.name_notice_pick_line, pageName(notice.name)),
                end = KitEnd.Go(),
                enabled = !working,
                onClick = actions::openHandOver,
            )
        }
        if (notice.canObject) {
            KitRow(
                stringResource(R.string.name_notice_object),
                supporting = stringResource(R.string.name_notice_object_line),
                end = KitEnd.Go(),
                enabled = !working,
                onClick = actions::openObjection,
            )
        }
        if (hasAddresses) KitRow(stringResource(R.string.name_addresses), end = KitEnd.Go(), onClick = { ways.addresses(notice.addressHost) })
        if (notice.caseId.isNotEmpty()) KitRow(stringResource(R.string.name_open_case), end = KitEnd.Go(), onClick = { ways.case(notice.caseId) })
    }
}

/** The notice above Account's first row. What can be done stands on its page. */
@Composable
internal fun NameNoticeBanner(notice: NameNoticeUi, modifier: Modifier = Modifier, onOpen: () -> Unit) = KitAttention(
    title = stringResource(R.string.name_notice_title, pageName(notice.name)),
    actions = listOf(KitAction(stringResource(R.string.widget_open), onClick = onOpen)),
    modifier = modifier,
    body = nameNoticeWords(notice),
)

/** What the notice says, on its page and on the banner above Account's rows. */
@Composable
internal fun nameNoticeWords(notice: NameNoticeUi): String = (
    listOf(stringResource(R.string.name_notice_x)) +
        nameNoticeState(notice) +
        listOfNotNull(if (notice.nextName.isEmpty()) null else stringResource(R.string.name_notice_next, pageName(notice.nextName)))
    ).joinToString("\n")

/** The name went to another network. */
private fun KitColumnScope.nameMoved(moved: NameMovedUi, cases: List<NameCaseRowUi>, ways: NamePageWays) {
    val case = cases.firstOrNull { it.name == moved.name }
    block("moved") {
        KitAttention(
            title = stringResource(R.string.name_moved_title, pageName(moved.name), pageDate(moved.movedAtMillis)),
            actions = listOfNotNull(case?.let { KitAction(stringResource(R.string.name_open_case)) { ways.case(it.id) } }),
            body = listOfNotNull(
                if (moved.freeRename) stringResource(R.string.name_moved_free) else null,
                if (case != null) stringResource(R.string.name_moved_appeal) else null,
            ).joinToString("\n").ifEmpty { null },
        )
    }
}

/** A section's name, in words that are read where it is drawn. */
internal fun KitColumnScope.nameTitle(key: String, words: Int) = block(key, KitBlock.Title) { KitSectionTitle(stringResource(words)) }

/** The name, how it is held, and the address that stays with the network whatever its name is. */
private fun KitColumnScope.nameItself(ui: NamePageUi, ways: NamePageWays) {
    group("name") {
        Column(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
            KitText(pageName(ui.name), KitType.heading, TextPrimary)
            when (ui.bindingId) {
                Sdk.SidecarNameBindingX -> KitText(
                    if (ui.handle.isEmpty()) stringResource(R.string.name_claimed_with_x) else stringResource(R.string.name_claimed_with_x_handle, pageName(ui.handle)),
                    KitType.detail,
                    TextMuted,
                )
                Sdk.SidecarNameBindingDecision -> KitText(stringResource(R.string.name_decided), KitType.detail, TextMuted)
            }
        }
        if (ui.canAct) KitRow(stringResource(R.string.edit_network_name), end = KitEnd.Go(), enabled = !ui.working, onClick = ways::edit)
    }
    if (ui.labelHost.isEmpty()) return
    nameTitle("label:title", R.string.name_label_title)
    group("label") {
        val copy = rememberKitCopy()
        val title = stringResource(R.string.name_label_title)
        KitRow(
            pageAddress(ui.labelHost),
            titleLines = KIT_WHOLE,
            end = KitEnd.Act(KitAction(stringResource(R.string.copy)) { copy(title, ui.labelHost, false) }),
            modifier = Modifier.semantics { contentDescription = listOf(title, ui.labelHost).joinToString("\n") },
        )
    }
    block("label:line", KitBlock.Note) { KitNote(stringResource(R.string.name_label_line)) }
}

/** Where one's own claim stands. */
private fun KitColumnScope.nameClaim(claim: NameClaimUi, working: Boolean, ways: NamePageWays, onCancel: () -> Unit) {
    block("claim") {
        KitMessage(listOfNotNull(nameClaimWords(claim), nameReasonWords(claim.reasonId)).joinToString("\n"), inCard = true)
    }
    if (!claim.canCancel && claim.caseId.isEmpty()) return
    group("claim:acts") {
        if (claim.caseId.isNotEmpty()) KitRow(stringResource(R.string.name_open_case), end = KitEnd.Go(), onClick = { ways.case(claim.caseId) })
        if (claim.canCancel) KitRow(stringResource(R.string.name_claim_cancel), danger = true, enabled = !working, onClick = onCancel)
    }
}

/** Claiming a name, and showing the handle that it was claimed with. */
private fun KitColumnScope.nameClaiming(ui: NamePageUi, actions: NamePageActions, ways: NamePageWays) {
    if (ui.canClaim) block("claim:x") {
        KitButton(KitAction(stringResource(R.string.name_claim_x), enabled = !ui.working, onClick = actions::openClaim), KitWeight.Primary, fill = true)
        KitNote(stringResource(R.string.name_claim_x_line), Modifier.padding(top = KitSpace.s))
    }
    if (ui.canAct) {
        group("claim:rights") {
            KitRow(
                stringResource(R.string.name_claim_rights),
                supporting = stringResource(R.string.name_claim_rights_line),
                end = KitEnd.Go(),
                onClick = ways::rights,
            )
        }
    } else {
        block("owner", KitBlock.Note) { KitNote(stringResource(R.string.name_owner_only)) }
    }
    if (ui.canShowHandle) group("handle") {
        KitRow(
            stringResource(R.string.name_show_handle, pageName(ui.handle)),
            supporting = stringResource(R.string.name_show_handle_line),
            end = KitEnd.Switch(ui.showsHandle, onChange = actions::setShowsHandle),
            enabled = !ui.working,
        )
    }
}

/** The public address under the name, and those of earlier names that still work. */
private fun KitColumnScope.nameAddresses(ui: NamePageUi, runsSidecar: Boolean, ways: NamePageWays, onAsk: (String) -> Unit) {
    val address = ui.address
    if (address == null && ui.retiring.isEmpty()) return
    nameTitle("address:title", R.string.name_address_title)
    group("address") {
        if (address != null) {
            KitRow(
                pageAddress(address.host),
                titleLines = KIT_WHOLE,
                supporting = listOfNotNull(nameAddressState(address), if (address.noMail) stringResource(R.string.name_address_no_mail) else null).joinToString("\n"),
            )
            if (address.canPublish) KitRow(stringResource(R.string.name_address_publish), end = KitEnd.Go(), enabled = !ui.working, onClick = { onAsk(ASK_PUBLISH) })
            if (address.canEnd) KitRow(stringResource(R.string.name_address_end), danger = true, enabled = !ui.working, onClick = { onAsk(ASK_END) })
        }
        ui.retiring.forEach { old ->
            KitRow(
                pageAddress(old.host),
                titleLines = KIT_WHOLE,
                supporting = stringResource(R.string.name_address_retiring, pageDate(old.untilMillis)),
            )
            // the logins are in the person's own Sidecar
            if (runsSidecar) KitRow(stringResource(R.string.name_addresses), end = KitEnd.Go(), onClick = { ways.addresses(old.host) })
        }
    }
}

private fun KitColumnScope.nameCases(cases: List<NameCaseRowUi>, ways: NamePageWays) {
    if (cases.isEmpty()) return
    nameTitle("cases:title", R.string.name_cases)
    rows(cases, { "case:" + it.id }) { case ->
        KitRow(
            pageName(case.name),
            titleLines = KIT_WHOLE,
            supporting = listOfNotNull(
                nameCaseKind(case.kindId)?.let { stringResource(it) },
                if (case.waitsForAnswer) {
                    stringResource(R.string.name_case_waits, pageDate(case.answerByMillis))
                } else {
                    nameCaseState(case.stateId, case.roleId, case.answerByMillis)
                },
            ).joinToString("\n"),
            supportingTone = if (case.waitsForAnswer) KitTone.Caution else KitTone.Neutral,
            end = KitEnd.Go(),
            onClick = { ways.case(case.id) },
        )
    }
}
