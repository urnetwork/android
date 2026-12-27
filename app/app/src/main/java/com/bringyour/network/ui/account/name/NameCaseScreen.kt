package com.bringyour.network.ui.account.name

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBlock
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.pageWritten
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** A case about a name (N5). */
@Composable
internal fun NameCaseScreen(viewModel: NameCaseViewModel, onBack: () -> Unit) =
    NameCaseFrame(viewModel.page.shown(), viewModel, onBack, opened = viewModel.page.controller)

/** The page in its frame, drawn from state alone. [opened] is what holds the typed text: one that was opened anew is given it again. */
@Composable
internal fun NameCaseFrame(ui: NameCaseUi?, actions: NameCaseActions, onBack: () -> Unit, opened: Any? = Unit) {
    var withdrawing by rememberSaveable { mutableStateOf(false) }
    var taking by rememberSaveable { mutableStateOf(false) }
    val text = rememberNameField()
    val links = rememberNameField()
    var accepted by rememberSaveable { mutableStateOf(false) }
    var sent by rememberSaveable { mutableLongStateOf(0) }
    val sentVersion = ui?.sentVersion ?: 0
    LaunchedEffect(sentVersion) {
        if (sent < sentVersion) {
            text.value = TextFieldValue()
            links.value = TextFieldValue()
            accepted = false
        }
        sent = sentVersion
    }
    LaunchedEffect(opened, text.value.text, links.value.text, accepted) { actions.setText(text.value.text, links.value.text, accepted) }

    // the page needs the app's sign-in alone, so no state of a Sidecar is in its words
    val host = SidecarHostState.Online
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = stringResource(R.string.name_case_none), failed = stringResource(R.string.load_failed))
    KitScreen(
        title = if (ui == null || ui.name.isEmpty()) stringResource(R.string.name_title) else stringResource(R.string.name_case_title, pageName(ui.name)),
        onBack = onBack,
        overflow = if (ui?.canWithdraw != true) emptyList() else {
            listOf(KitAction(stringResource(R.string.name_case_withdraw), danger = true, enabled = !ui.working) { withdrawing = true })
        },
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                nameErrorBlock(ui.errorId)
                nameCaseStands(ui, actions) { taking = true }
                nameCaseEntries(ui, actions)
                ui.decision?.let { nameCaseDecided("decision", R.string.name_case_decision, it) }
                ui.appeal?.let { appeal ->
                    nameTitle("appeal:title", R.string.name_case_appeal)
                    group("appeal") { NameCaseSaid(stringResource(nameCaseBy(appeal.byId)), appeal.timeMillis, null, appeal.text, emptyList()) }
                    appeal.decision?.let { nameCaseDecided("appeal:decision", R.string.name_case_decision, it) }
                }
                if (ui.writesId == Sdk.SidecarNameWritesNone) return@read
                val appeals = ui.writesId == Sdk.SidecarNameWritesAppeal
                nameTitle("write:title", if (appeals) R.string.name_case_appeal else R.string.name_case_answer)
                block("write") {
                    KitNote(
                        if (appeals) stringResource(R.string.name_case_appeal_line, pageDate(ui.appealByMillis)) else stringResource(R.string.name_case_answer_line),
                        Modifier.padding(bottom = KitSpace.s),
                    )
                    val wrong = nameErrorWords(ui.textErrorId)
                    NameField(
                        text,
                        stringResource(if (appeals) R.string.name_case_appeal else R.string.name_case_answer),
                        error = wrong.takeIf { ui.textErrorId != Sdk.SidecarNameErrorLink },
                        note = nameLeftOver(ui.leftOver),
                        lines = 8,
                        enabled = !ui.working,
                    )
                    NameField(
                        links,
                        stringResource(R.string.name_links),
                        error = wrong.takeIf { ui.textErrorId == Sdk.SidecarNameErrorLink },
                        note = stringResource(R.string.name_links_line),
                        lines = 4,
                        keyboard = KeyboardType.Uri,
                        enabled = !ui.working,
                    )
                    NameDisclosureBox(accepted, { accepted = it }, enabled = !ui.working)
                    KitButton(
                        KitAction(stringResource(if (appeals) R.string.name_case_send_appeal else R.string.name_case_send_answer), enabled = ui.canSend) { actions.send(ui.writesId) },
                        KitWeight.Primary,
                        Modifier.padding(top = KitSpace.s),
                        fill = true,
                        busy = ui.working,
                    )
                }
            }
        }
    }
    if (withdrawing && ui?.canWithdraw == true) {
        KitConfirm(
            title = stringResource(R.string.name_case_withdraw_title, pageName(ui.name)),
            body = stringResource(R.string.name_case_withdraw_line),
            confirm = KitAction(stringResource(R.string.name_case_withdraw), danger = true, enabled = !ui.working) {
                withdrawing = false
                actions.withdraw()
            },
            onDismiss = { withdrawing = false },
        )
    }
    if (taking && ui?.canTake == true) {
        KitConfirm(
            title = stringResource(R.string.name_case_take_title, pageName(ui.name)),
            body = stringResource(R.string.name_case_take_line),
            confirm = KitAction(stringResource(R.string.name_case_take, pageName(ui.name)), enabled = !ui.working) {
                taking = false
                actions.take()
            },
            onDismiss = { taking = false },
        )
    }
}

/** What went wrong with the last thing asked for. */
internal fun KitColumnScope.nameErrorBlock(errorId: String, atMillis: Long = 0) {
    if (errorId.isNotEmpty()) block("error") { KitMessage(nameErrorWords(errorId, atMillis).orEmpty(), inCard = true) }
}

/** Where it stands, what it is about, and what the claimant shows. */
private fun KitColumnScope.nameCaseStands(ui: NameCaseUi, actions: NameCaseActions, onTake: () -> Unit) {
    block("state") {
        KitText(nameCaseState(ui.stateId, ui.roleId, ui.answerByMillis, ui.decideByMillis).orEmpty(), KitType.body, TextPrimary)
        nameCaseGround(ui)?.let { KitNote(it, Modifier.padding(top = KitSpace.xs)) }
        if (ui.canExtend) {
            KitButton(KitAction(stringResource(R.string.name_case_extend), enabled = !ui.working, onClick = actions::extend), KitWeight.Text)
        }
    }
    if (0 < ui.takeByMillis) block("take") {
        if (ui.canTake) {
            KitButton(KitAction(stringResource(R.string.name_case_take, pageName(ui.name)), enabled = !ui.working, onClick = onTake), KitWeight.Primary, fill = true)
        } else {
            KitMessage(stringResource(R.string.name_case_take_by, pageName(ui.name), pageDate(ui.takeByMillis)), inCard = true)
        }
    }
    if (ui.links.isNotEmpty()) {
        nameTitle("links:title", R.string.name_case_links)
        group("links") { NameLinks(ui.links) }
    }
    if (ui.profileToken.isNotEmpty()) {
        nameTitle("token:title", R.string.name_case_token_title)
        block("token") {
            val copy = rememberKitCopy()
            val title = stringResource(R.string.name_case_token_title)
            KitCode(ui.profileToken)
            KitButton(KitAction(stringResource(R.string.copy)) { copy(title, ui.profileToken, false) }, KitWeight.Text)
            KitNote(stringResource(R.string.name_case_token_line))
        }
    }
}

/** Pages that a side of the case named. Each opens in the person's own browser, and only when they tap it. */
@Composable
private fun NameLinks(links: List<String>) {
    val browser = LocalUriHandler.current
    links.forEach { link -> KitRow(pageAddress(link), titleLines = KIT_WHOLE, onClick = { browser.openNamePage(link) }) }
}

private fun KitColumnScope.nameCaseEntries(ui: NameCaseUi, actions: NameCaseActions) {
    if (ui.sizeId == Sdk.SidecarNameSizeLarge) {
        block("search") { KitListSearch(ui.query, stringResource(R.string.name_case_search), actions::setQuery) }
    }
    ui.entries.forEach { entry ->
        // a short case needs no headings
        if (ui.sizeId != Sdk.SidecarNameSizeSmall && entry.startsStage) nameCaseStage(entry.stageId)?.let { nameTitle("stage:" + entry.id, it) }
        block("entry:" + entry.id) {
            KitGroup {
                NameCaseSaid(
                    stringResource(nameCaseBy(entry.byId)),
                    entry.timeMillis,
                    nameCaseEntry(entry.kindId)?.let { stringResource(it) },
                    entry.text,
                    entry.links,
                )
            }
        }
    }
}

/** Who said it, when, what it was, and their words as they wrote them. */
@Composable
private fun NameCaseSaid(by: String, atMillis: Long, what: String?, text: String, links: List<String>) {
    Column(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
        KitText(kitFacts(by, if (0 < atMillis) pageDate(atMillis, time = true) else null).orEmpty(), KitType.detail, TextMuted)
        if (what != null) KitText(what, KitType.body, TextPrimary, Modifier.padding(top = KitSpace.xs))
        if (text.isNotEmpty()) KitText(pageWritten(text), KitType.body, TextPrimary, Modifier.padding(top = KitSpace.xs))
    }
    if (links.isNotEmpty()) NameLinks(links)
}

private fun KitColumnScope.nameCaseDecided(key: String, title: Int, decision: NameDecisionUi) {
    nameTitle("$key:title", title)
    group(key) {
        Column(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
            if (0 < decision.timeMillis) KitText(pageDate(decision.timeMillis), KitType.detail, TextMuted)
            nameDecision(decision.outcomeId)?.let { KitText(stringResource(it), KitType.body, TextPrimary) }
            if (decision.reason.isNotEmpty()) KitText(pageWritten(decision.reason), KitType.body, TextPrimary, Modifier.padding(top = KitSpace.xs))
            if (0 < decision.moveAtMillis) KitNote(stringResource(R.string.name_case_moves_on, pageDate(decision.moveAtMillis)), Modifier.padding(top = KitSpace.xs), KitTone.Caution)
        }
    }
}
