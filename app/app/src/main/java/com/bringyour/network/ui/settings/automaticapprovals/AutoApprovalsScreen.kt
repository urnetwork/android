package com.bringyour.network.ui.settings.automaticapprovals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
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
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.settings.approvals.ApprovalNotes
import com.bringyour.network.ui.settings.approvals.approvalSentence
import com.bringyour.network.ui.settings.approvals.unnamedApprovalAct
import com.bringyour.network.ui.settings.disclosures.asked
import com.bringyour.network.ui.settings.disclosures.disclosure
import com.bringyour.network.ui.settings.disclosures.disclosureWords
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** What Automatic approvals asks for. Save names the review it stands under. */
internal interface AutoApprovalsActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun choose(modeId: String) = Unit
    fun cancelReview() = Unit
    fun save(review: AutoApprovalReview) = Unit
    fun disclosures() = Unit
    fun getCheck() = Unit
    fun cancelGetCheck() = Unit
    fun mark(key: String) = Unit
    fun dismissNotice() = Unit
}

/** Settings > Automatic approvals: whether this device's check may approve for the person, and what it decided. */
@Composable
internal fun AutoApprovalsScreen(viewModel: AutoApprovalsViewModel, onBack: () -> Unit, openDisclosures: () -> Unit) {
    val page = viewModel.approvals
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel, openDisclosures) {
        object : AutoApprovalsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun newer() {
                page.controller?.loadNewer()
            }

            override fun choose(modeId: String) {
                page.controller?.setMode(modeId)
            }

            override fun cancelReview() {
                page.controller?.cancelReview()
            }

            override fun save(review: AutoApprovalReview) {
                page.controller?.save(review.version)
            }

            override fun disclosures() = openDisclosures()

            override fun getCheck() {
                page.controller?.getCheck()
            }

            override fun cancelGetCheck() {
                page.controller?.cancelGetCheck()
            }

            override fun mark(key: String) {
                page.controller?.markShouldHaveAsked(key)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }
        }
    }
    AutoApprovalsFrame(page.shown(), host, actions, onBack)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun AutoApprovalsFrame(ui: AutoApprovalsUi?, host: SidecarHostState, actions: AutoApprovalsActions, onBack: () -> Unit) {
    val review = ui?.review
    var openKey by rememberSaveable { mutableStateOf("") }
    // one that the list has no more closes with it
    val open = ui?.history?.rows?.firstOrNull { it.key == openKey }
    val close = {
        openKey = ""
        // what is said of a mark is about the one that was open
        if (ui?.noticeId == Sdk.SidecarAutoApprovalsNoticeMarkFailed) actions.dismissNotice()
    }
    KitPanes(
        detail = when {
            review != null -> ({ AutoApprovalReviewPane(review, ui.saving, actions) })
            open != null -> ({ AutoDecisionPane(open, ui.noticeId, actions, close) })
            else -> null
        },
        onCloseDetail = { if (review != null) actions.cancelReview() else close() },
        list = { AutoApprovalsPage(ui, host, actions, onBack, open?.key) { openKey = it } },
    )
}

@Composable
private fun AutoApprovalsPage(
    ui: AutoApprovalsUi?,
    host: SidecarHostState,
    actions: AutoApprovalsActions,
    onBack: () -> Unit,
    openKey: String?,
    onOpen: (String) -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = "", failed = stringResource(R.string.auto_approvals_failed))
    val history = ui?.historyRead ?: pageReadOf(host)
    val historyWords = pageWords(
        read = history,
        host = host,
        empty = stringResource(R.string.auto_approvals_none_decided),
        failed = stringResource(R.string.auto_approvals_history_failed),
    )
    val historyTitle = stringResource(R.string.auto_approvals_decided)
    val partial = stringResource(R.string.auto_approvals_history_partial)
    val today = kitFacts(
        ui?.todayCount?.takeIf { 0 <= it }?.let { stringResource(R.string.auto_approvals_today_approved, it) },
        ui?.todayAskedCount?.takeIf { 0 <= it }?.let { stringResource(R.string.auto_approvals_today_asked, it) },
    )
    val notice = when (ui?.noticeId) {
        Sdk.SidecarAutoApprovalsNoticeChanged -> stringResource(R.string.settings_auto_approval_review_changed)
        Sdk.SidecarAutoApprovalsNoticeCheck -> stringResource(R.string.settings_auto_approval_check_result)
        // with its request open it is said there
        Sdk.SidecarAutoApprovalsNoticeMarkFailed -> if (openKey == null) stringResource(R.string.auto_approvals_mark_failed) else null
        else -> null
    }
    val refused = if (ui?.networkRefuses == true) stringResource(R.string.auto_approvals_network_refuses) else null
    val options = autoApprovalModes(ui)
    val check = ui?.check ?: SafetyCheckUi()
    val elsewhere = stringResource(R.string.auto_approvals_check_other_devices)
        .takeIf { check.stateId == Sdk.SidecarSafetyCheckNone && ui?.shownMode == Sdk.SidecarAutoApprovalAuto }
    KitScreen(title = stringResource(R.string.settings_auto_approval_title), onBack = onBack) {
        KitWindowList(
            window = ui?.history ?: noneApproved,
            failed = historyWords.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            head = {
                notice?.let { note(it, key = "notice") }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                    // before the choice, so that nobody turns on what can't work here
                    if (check.isSaid) block("check") { SafetyCheckPart(check, actions) }
                    block("mode") { KitChoice(options, ui?.shownMode.orEmpty(), actions::choose, busy = ui?.saves == true) }
                    elsewhere?.let { note(it, key = "elsewhere") }
                    refused?.let { note(it, key = "refused") }
                }
                // one failure is said once
                if (read.shown.body == KitBody.Content) {
                    title(historyTitle, key = "history-title")
                    today?.let { note(it, key = "today") }
                    read(history.shown, historyWords, onRetry = actions::refresh, key = "history", inCard = true) {}
                    if (history.shown.body == KitBody.Content && ui?.historyComplete == false) note(partial, key = "partial")
                }
            },
        ) { row -> AutoApprovedItem(row, selected = row.key == openKey) { onOpen(row.key) } }
    }
}

private val noneApproved = KitWindow<AutoApproved>(emptyList(), KitNewest.First)

// the choice moves with the person's tap, before its change is saved
private val AutoApprovalsUi.shownMode: String get() = changingToId.ifEmpty { modeId }

private val AutoApprovalsUi.saves: Boolean get() = saving || changingToId.isNotEmpty()

@Composable
private fun autoApprovalModes(ui: AutoApprovalsUi?): List<KitOption<String>> = listOf(
    KitOption(
        Sdk.SidecarAutoApprovalAsk,
        stringResource(R.string.settings_auto_approval_ask),
        detail = stringResource(R.string.auto_approvals_ask_detail),
        // one that is off only while the choice is saved doesn't look it
        enabled = ui?.canChange == true || ui?.saves == true,
    ),
    KitOption(
        Sdk.SidecarAutoApprovalAuto,
        stringResource(R.string.auto),
        detail = stringResource(if (ui?.autoOffered == true) R.string.auto_approvals_auto_detail else R.string.auto_approvals_not_offered),
        enabled = (ui?.canChange == true || ui?.saves == true) && ui.autoOffered,
    ),
)

// a state of a newer sdk has no words here
private val SafetyCheckUi.isSaid: Boolean
    get() = stateId in setOf(
        Sdk.SidecarSafetyCheckReady, Sdk.SidecarSafetyCheckNeeded, Sdk.SidecarSafetyCheckGetting, Sdk.SidecarSafetyCheckFailed, Sdk.SidecarSafetyCheckNone,
    )

/** Whether the check runs on this device, how far its download is, or why it can't. */
@Composable
private fun SafetyCheckPart(check: SafetyCheckUi, actions: AutoApprovalsActions) {
    val size = storageSize(check.byteCount)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        when (check.stateId) {
            Sdk.SidecarSafetyCheckReady -> {
                KitText(stringResource(R.string.auto_approvals_check_ready), KitType.body, TextPrimary)
                if (check.modelName.isNotEmpty()) {
                    KitNote(stringResource(R.string.auto_approvals_check_model, pageName(check.modelName), pageName(check.publisherName), pageName(check.licenseName)))
                }
            }
            Sdk.SidecarSafetyCheckNeeded -> KitText(stringResource(R.string.auto_approvals_check_needed, size), KitType.body, TextPrimary)
            Sdk.SidecarSafetyCheckGetting -> KitProgressLines(
                kitProgress(check.doneByteCount, 0, check.byteCount), KitDot.Working,
                stringResource(R.string.auto_approvals_check_getting, storageSize(check.doneByteCount), size),
            )
            Sdk.SidecarSafetyCheckFailed -> KitText(stringResource(R.string.auto_approvals_check_failed), KitType.body, TextPrimary)
            else -> KitText(stringResource(R.string.auto_approvals_check_none), KitType.body, TextPrimary)
        }
        safetyCheckReason(check.reasonId)?.let { KitNote(stringResource(it)) }
        if (check.canGet) {
            val words = if (check.stateId == Sdk.SidecarSafetyCheckFailed) R.string.try_again else R.string.auto_approvals_check_get
            KitButton(KitAction(stringResource(words), onClick = actions::getCheck), KitWeight.Secondary)
        }
        if (check.canCancel) KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::cancelGetCheck), KitWeight.Secondary)
    }
}

/** Why the check isn't on this device. A browser's reason is never a phone's. */
internal fun safetyCheckReason(reasonId: String): Int? = when (reasonId) {
    Sdk.SidecarSafetyCheckReasonMemory -> R.string.auto_approvals_check_reason_memory
    Sdk.SidecarSafetyCheckReasonDevice -> R.string.auto_approvals_check_reason_device
    Sdk.SidecarSafetyCheckReasonNoApprovals -> R.string.auto_approvals_check_reason_no_approvals
    Sdk.SidecarSafetyCheckReasonOff -> R.string.auto_approvals_check_reason_off
    Sdk.SidecarSafetyCheckReasonOffline -> R.string.auto_approvals_check_reason_offline
    Sdk.SidecarSafetyCheckReasonSpace -> R.string.auto_approvals_check_reason_space
    Sdk.SidecarSafetyCheckReasonChanged -> R.string.auto_approvals_check_reason_changed
    Sdk.SidecarSafetyCheckReasonAbsent -> R.string.auto_approvals_check_reason_absent
    Sdk.SidecarSafetyCheckReasonEngine -> R.string.auto_approvals_check_reason_engine
    else -> null
}

/** What was approved, or asked, and where it went. */
@Composable
private fun decisionTitle(row: AutoApproved): String {
    val approved = row.outcomeId == Sdk.SidecarAutoApprovalApproved
    if (row.kindId == Sdk.SidecarAutoApprovalKindSupport) {
        return stringResource(if (approved) R.string.auto_approvals_did_support else R.string.auto_approvals_asked_support)
    }
    val words = when (row.kindId) {
        Sdk.SidecarAutoApprovalKindAddress -> if (approved) R.string.auto_approvals_did_address else R.string.auto_approvals_asked_address
        Sdk.SidecarAutoApprovalKindEnclave -> if (approved) R.string.auto_approvals_did_enclave else R.string.auto_approvals_asked_enclave
        Sdk.SidecarAutoApprovalKindCalendar -> if (approved) R.string.auto_approvals_did_calendar else R.string.auto_approvals_asked_calendar
        Sdk.SidecarAutoApprovalKindService -> if (approved) R.string.auto_approvals_did_service else R.string.auto_approvals_asked_service
        else -> null
    }
    if (words == null || row.place.isEmpty()) {
        return stringResource(if (approved) R.string.auto_approvals_did_other else R.string.auto_approvals_asked_other)
    }
    return stringResource(words, if (row.kindId == Sdk.SidecarAutoApprovalKindAddress) pageAddress(row.place) else pageName(row.place))
}

@Composable
private fun decisionLine(row: AutoApproved): String? = kitFacts(
    unnamedApprovalAct(Sdk.SidecarApprovalKindRequest, row.actionId),
    pageTime(row.atMillis),
    row.deviceName,
    row.reviewText,
)

@Composable
private fun AutoApprovedItem(row: AutoApproved, selected: Boolean, onOpen: () -> Unit) {
    val reason = row.reasons.firstOrNull()?.takeIf { row.outcomeId == Sdk.SidecarAutoApprovalAsked }?.let { approvalSentence(it) ?: it.text }
    KitRow(title = decisionTitle(row), supporting = kitFacts(decisionLine(row), reason), selected = selected, onClick = onOpen)
}

/** One decision whole, and the person's word that they should have been asked, which only makes the check stricter. */
@Composable
private fun AutoDecisionPane(row: AutoApproved, noticeId: String, actions: AutoApprovalsActions, onBack: () -> Unit) {
    val title = decisionTitle(row)
    val line = kitFacts(decisionLine(row), row.modelText)
    val marked = stringResource(R.string.auto_approvals_marked)
    val failed = stringResource(R.string.auto_approvals_mark_failed)
    val mark = stringResource(R.string.auto_approvals_mark)
    val detail = stringResource(R.string.auto_approvals_mark_detail)
    KitScreen(title = stringResource(R.string.auto_approvals_decided), onBack = onBack) {
        KitColumn {
            title(title, key = "title")
            line?.let { note(it, key = "line") }
            if (row.reasons.isNotEmpty()) {
                block("reasons") { Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) { ApprovalNotes(row.reasons) } }
            }
            if (0 < row.markedAtMillis) {
                note(marked, key = "marked")
            } else if (row.canMark) {
                block("mark") { KitButton(KitAction(mark) { actions.mark(row.key) }, KitWeight.Secondary) }
                note(detail, key = "mark-detail")
                if (noticeId == Sdk.SidecarAutoApprovalsNoticeMarkFailed) note(failed, key = "mark-failed", tone = KitTone.Danger)
            }
        }
    }
}

/** The change to Automatic: its disclosure whole, over the button that turns it on. */
@Composable
private fun AutoApprovalReviewPane(review: AutoApprovalReview, saving: Boolean, actions: AutoApprovalsActions) {
    val words = disclosureWords(review.disclosure)
    val first = stringResource(R.string.auto_approvals_read_first)
    val asked = rememberKitAskedPage(remember(review.disclosure) { review.disclosure.asked })
    KitScreen(
        title = stringResource(R.string.auto_approvals_turn_on),
        onBack = actions::cancelReview,
        foot = {
            KitButton(
                if (review.canSave) {
                    KitAction(stringResource(R.string.compute_auto_renew_turn_on), enabled = asked.read) { actions.save(review) }
                } else {
                    KitAction(stringResource(R.string.settings_auto_approval_review), onClick = actions::disclosures)
                },
                KitWeight.Primary,
                fill = true,
                busy = saving,
            )
        },
    ) {
        KitAskedPage(asked, asks = review.canSave) {
            if (!review.canSave) note(first, key = "read-first")
            disclosure(review.disclosure, words)
        }
    }
}
