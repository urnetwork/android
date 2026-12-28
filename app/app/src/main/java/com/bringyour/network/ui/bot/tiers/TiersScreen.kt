package com.bringyour.network.ui.bot.tiers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.models.modelErrorWords
import com.bringyour.network.ui.bot.programs.DisclosureCardText
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitName
import com.bringyour.network.ui.kit.KitNames
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitPillLine
import com.bringyour.network.ui.kit.KitPillSwitch
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.of
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** Who can read your work, from Settings > Models and from the picker: each tier with its switch and its companies. */
@Composable
internal fun TiersScreen(onBack: () -> Unit, viewModel: TiersViewModel = hiltViewModel()) {
    val page = remember(viewModel) { viewModel.open() }
    val host by viewModel.host.collectAsState()
    TiersFrame(page.shown() ?: TiersUi(read = pageReadOf(host)), viewModel, host, onBack)
}

/**
 * The same page over an act that waits for it, once, before the first use of
 * anything off the device. What waits goes on by itself once the page is
 * accepted, here or on another device; [onNotNow] gives the act up. Where
 * what opened this stays, [onAccepted] closes it.
 */
@Composable
internal fun TiersOverAct(onNotNow: () -> Unit, onAccepted: () -> Unit = {}, viewModel: TiersViewModel = hiltViewModel(key = "tiers-over-act")) {
    val page = remember(viewModel) { viewModel.open() }
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    val host by viewModel.host.collectAsState()
    val ui = page.shown() ?: TiersUi(read = pageReadOf(host))
    val closed by rememberUpdatedState(onAccepted)
    LaunchedEffect(ui.accepted) { if (ui.accepted) closed() }
    TiersSheet(ui, viewModel, host, onNotNow)
}

/** The page over its values, with a company's disclosure beside it or over it. */
@Composable
internal fun TiersFrame(ui: TiersUi, actions: TiersActions, host: SidecarHostState, onBack: () -> Unit) {
    val company = ui.company
    val asked = rememberKitAskedPage(remember(ui.tiers, ui.note) { ui.asked })
    KitPanes(
        detail = if (company == null) null else ({ TierCompanyPane(company, actions, host) }),
        onCloseDetail = actions::closeCompany,
    ) {
        KitScreen(
            title = ui.title.ifEmpty { stringResource(R.string.model_tiers_title) },
            onBack = onBack,
            foot = if (!ui.canAccept && !ui.accepting) null else ({ TiersContinue(ui, actions, read = asked.read) }),
        ) {
            KitAskedPage(asked, asks = ui.canAccept) {
                block("page") { TiersContent(ui, actions, host) }
            }
        }
    }
}

/** The page as a sheet, with Not now. A company opens in its place, and Back leads to the page again. */
@Composable
internal fun TiersSheet(ui: TiersUi, actions: TiersActions, host: SidecarHostState, onNotNow: () -> Unit) {
    val company = ui.company
    if (company != null) {
        KitSheet(
            title = tierCompanyWords(company.name, company.kindId),
            onDismiss = actions::closeCompany,
            foot = { KitButton(KitAction(stringResource(R.string.back), onClick = actions::closeCompany), KitWeight.Secondary, fill = true) },
        ) { TierCompanyContent(company, actions, host) }
        return
    }
    val asked = rememberKitAsked(remember(ui.tiers, ui.note) { ui.asked })
    KitSheet(
        title = ui.title.ifEmpty { stringResource(R.string.model_tiers_title) },
        onDismiss = onNotNow,
        asked = asked,
        foot = {
            if (ui.canAccept || ui.accepting) TiersContinue(ui, actions, read = asked.read)
            KitButton(KitAction(stringResource(R.string.not_now), enabled = !ui.accepting, onClick = onNotNow), KitWeight.Text)
        },
    ) { TiersContent(ui, actions, host) }
}

/** What Continue agrees to. */
private val TiersUi.asked: String get() = (tiers.map { it.text } + note).joinToString("\n")

@Composable
private fun ColumnScope.TiersContinue(ui: TiersUi, actions: TiersActions, read: Boolean) {
    KitButton(
        KitAction(stringResource(R.string.continue_txt), enabled = ui.canAccept && read) { actions.accept(ui.textVersion) },
        KitWeight.Primary,
        fill = true,
        busy = ui.accepting,
    )
}

/** The three tiers with a line between them, and under them what a model may read. */
@Composable
private fun TiersContent(ui: TiersUi, actions: TiersActions, host: SidecarHostState) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (ui.changed) KitNote(stringResource(R.string.model_tiers_changed))
        if (ui.errorId.isNotEmpty()) {
            KitMessage(stringResource(modelErrorWords("", ui.errorId)), action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError))
        }
        TierRead(ui.read, host, actions) {
            ui.tiers.forEachIndexed { index, tier ->
                if (0 < index) HorizontalDivider(thickness = KitSpace.hairline, color = MainBorderBase)
                TierBlock(tier, actions)
            }
            if (ui.note.isNotEmpty()) KitText(ui.note, KitType.body, TextPrimary, Modifier.padding(top = KitSpace.m))
        }
    }
}

/** A tier: its pill and its switch, what it means, and who is in it. One that is off keeps its words. */
@Composable
private fun TierBlock(tier: TierUi, actions: TiersActions) {
    val pill = tierPill(tier.tierId) ?: return
    Column(Modifier.fillMaxWidth()) {
        KitPillSwitch(
            pill, stringResource(R.string.model_tiers_switch, pill.text), tier.on, enabled = tier.canChange && !tier.changing,
            onChange = { actions.setTier(tier.tierId, it) },
        )
        KitText(tier.text, KitType.body, TextPrimary)
        val new = stringResource(R.string.model_tiers_new)
        KitNames(
            tier.companies.map { company ->
                KitName(
                    company.key, tierCompanyWords(company.name, company.kindId), if (company.isNew) new else null,
                    if (company.canOpen) ({ actions.openCompany(company.key) }) else null,
                )
            },
        )
        tier.companies.filter { it.offId == Sdk.SidecarModelTierCompanyOffRegion }.forEach {
            KitNote(stringResource(R.string.model_tiers_company_region, pageName(it.name)))
        }
        tierLockWords(tier)?.let { KitNote(it) }
    }
}

/** A company's whole disclosure beside the page, or over it on a phone. */
@Composable
private fun TierCompanyPane(company: TierCompanyPageUi, actions: TiersActions, host: SidecarHostState) {
    KitScreen(title = tierCompanyWords(company.name, company.kindId), onBack = actions::closeCompany) {
        KitColumn { block("company") { TierCompanyContent(company, actions, host) } }
    }
}

@Composable
private fun TierCompanyContent(company: TierCompanyPageUi, actions: TiersActions, host: SidecarHostState) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        tierPill(company.tierId)?.let { KitPillLine(null, it) }
        TierRead(company.read, host, actions) {
            company.text?.let { KitGroup { DisclosureCardText(tierCompanyWords(company.name, company.kindId), it) } }
        }
    }
}

/** What was read, or what stands in its place. */
@Composable
private fun TierRead(read: PageRead, host: SidecarHostState, actions: TiersActions, content: @Composable () -> Unit) {
    val failed = stringResource(R.string.disclosures_failed)
    val words = pageWords(read, host, empty = failed, failed = failed)
    when (read.shown.body) {
        KitBody.Content -> content()
        KitBody.Skeleton -> KitSkeleton(3)
        else -> KitMessage(
            words.of(read.shown.body).orEmpty(),
            action = if (read.shown.retry) KitAction(stringResource(R.string.retry), onClick = actions::refresh) else words.unavailableAction,
        )
    }
}
