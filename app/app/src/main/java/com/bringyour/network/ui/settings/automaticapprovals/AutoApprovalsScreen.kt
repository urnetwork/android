package com.bringyour.network.ui.settings.automaticapprovals

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.approvals.approvalTitle
import com.bringyour.network.ui.settings.approvals.unnamedApprovalAct
import com.bringyour.network.ui.settings.disclosures.asked
import com.bringyour.network.ui.settings.disclosures.disclosure
import com.bringyour.network.ui.settings.disclosures.disclosureWords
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
}

/** Settings > Automatic approvals: whether this device's check may approve for the person, and what it approved. */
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
        }
    }
    AutoApprovalsFrame(page.shown(), host, actions, onBack)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun AutoApprovalsFrame(ui: AutoApprovalsUi?, host: SidecarHostState, actions: AutoApprovalsActions, onBack: () -> Unit) {
    val review = ui?.review
    KitPanes(
        detail = if (review == null) null else ({ AutoApprovalReviewPane(review, ui.saving, actions) }),
        onCloseDetail = actions::cancelReview,
        list = { AutoApprovalsPage(ui, host, actions, onBack) },
    )
}

@Composable
private fun AutoApprovalsPage(ui: AutoApprovalsUi?, host: SidecarHostState, actions: AutoApprovalsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = "", failed = stringResource(R.string.auto_approvals_failed))
    val history = ui?.historyRead ?: pageReadOf(host)
    val historyWords = pageWords(
        read = history,
        host = host,
        empty = stringResource(R.string.auto_approvals_none),
        failed = stringResource(R.string.auto_approvals_history_failed),
    )
    val historyTitle = stringResource(R.string.auto_approvals_history)
    val partial = stringResource(R.string.auto_approvals_history_partial)
    val today = ui?.todayCount?.takeIf { 0 < it }?.let { stringResource(R.string.auto_approvals_today, it) }
    val notice = when (ui?.noticeId) {
        Sdk.SidecarAutoApprovalsNoticeChanged -> stringResource(R.string.settings_auto_approval_review_changed)
        Sdk.SidecarAutoApprovalsNoticeCheck -> stringResource(R.string.settings_auto_approval_check_result)
        else -> null
    }
    val refused = if (ui?.networkRefuses == true) stringResource(R.string.auto_approvals_network_refuses) else null
    val options = autoApprovalModes(ui)
    KitScreen(title = stringResource(R.string.settings_auto_approval_title), onBack = onBack) {
        KitWindowList(
            window = ui?.history ?: noneApproved,
            failed = historyWords.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            head = {
                notice?.let { note(it, key = "notice") }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                    block("mode") { KitChoice(options, ui?.shownMode.orEmpty(), actions::choose) }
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
        ) { row -> AutoApprovedItem(row) }
    }
}

private val noneApproved = KitWindow<AutoApproved>(emptyList(), KitNewest.First)

// the choice moves with the person's tap, before its change is saved
private val AutoApprovalsUi.shownMode: String get() = changingToId.ifEmpty { modeId }

@Composable
private fun autoApprovalModes(ui: AutoApprovalsUi?): List<KitOption<String>> = listOf(
    KitOption(
        Sdk.SidecarAutoApprovalAsk,
        stringResource(R.string.settings_auto_approval_ask),
        detail = stringResource(R.string.auto_approvals_ask_detail),
        enabled = ui?.canChange == true,
    ),
    KitOption(
        Sdk.SidecarAutoApprovalAuto,
        stringResource(R.string.auto),
        detail = stringResource(if (ui?.autoOffered == true) R.string.auto_approvals_auto_detail else R.string.auto_approvals_not_offered),
        enabled = ui?.canChange == true && ui.autoOffered,
    ),
)

@Composable
private fun AutoApprovedItem(row: AutoApproved) {
    KitRow(
        title = approvalTitle(Sdk.SidecarApprovalKindRequest, row.actionId),
        supporting = kitFacts(
            unnamedApprovalAct(Sdk.SidecarApprovalKindRequest, row.actionId),
            pageTime(row.atMillis),
            row.deviceName,
            row.reviewText,
        ),
    )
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
