package com.bringyour.network.ui.account.name

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** Claiming the handle on X (N2, N3): what X learns first, then X, then what the claim would do. */
@Composable
internal fun NameClaimSheet(ui: NamePageUi, actions: NamePageActions, ways: NamePageWays) {
    val words = nameClaimSheetWords(ui)
    // whoever says yes has had all of it on the screen
    val asked = rememberKitAsked(words.joinToString("\n"))
    KitSheet(
        title = nameClaimSheetTitle(ui),
        onDismiss = actions::closeClaim,
        foot = { NameClaimFoot(ui, asked.read, actions, ways) },
        asked = asked,
    ) { NameClaimWords(ui) }
}

@Composable
internal fun nameClaimSheetTitle(ui: NamePageUi): String = when (ui.stepId) {
    Sdk.SidecarNameStepBrowser -> stringResource(R.string.name_x_browser)
    Sdk.SidecarNameStepChecking -> stringResource(R.string.name_x_checking)
    Sdk.SidecarNameStepOffer, Sdk.SidecarNameStepClaiming -> pageName(ui.offer?.handle.orEmpty())
    else -> stringResource(R.string.name_x_title)
}

/** The sheet's words, in the order in which they stand. */
@Composable
private fun nameClaimSheetWords(ui: NamePageUi): List<String> = when (ui.stepId) {
    Sdk.SidecarNameStepBrowser -> listOf(stringResource(R.string.name_x_browser_line))
    Sdk.SidecarNameStepChecking -> emptyList()
    Sdk.SidecarNameStepOffer, Sdk.SidecarNameStepClaiming -> ui.offer?.let { offer ->
        listOfNotNull(
            nameOfferWords(offer),
            nameReasonWords(offer.reasonId, offer.retryAtMillis),
            if (offer.currentName.isEmpty()) null else stringResource(R.string.name_offer_gives_up, pageName(offer.currentName)),
        )
    }.orEmpty()
    else -> listOf(
        R.string.name_x_learns_title,
        R.string.name_x_learns,
        R.string.name_x_kept_title,
        R.string.name_x_kept,
        R.string.name_x_posts,
        R.string.name_x_moves_title,
        R.string.name_x_moves,
        R.string.name_x_not_yet,
    ).map { stringResource(it) }
}

@Composable
internal fun NameClaimWords(ui: NamePageUi) {
    val words = nameClaimSheetWords(ui)
    when (ui.stepId) {
        Sdk.SidecarNameStepBrowser, Sdk.SidecarNameStepChecking, Sdk.SidecarNameStepOffer, Sdk.SidecarNameStepClaiming ->
            words.forEach { KitText(it, KitType.body, TextPrimary, Modifier.padding(top = KitSpace.s)) }
        else -> {
            val titles = listOf(R.string.name_x_learns_title, R.string.name_x_kept_title, R.string.name_x_moves_title).map { stringResource(it) }
            words.forEach { line ->
                if (line in titles) KitText(line, KitType.body, TextPrimary, Modifier.padding(top = KitSpace.m)) else KitNote(line, Modifier.padding(top = KitSpace.s))
            }
        }
    }
    nameErrorWords(ui.errorId, ui.retryAtMillis)?.let { KitNote(it, Modifier.padding(top = KitSpace.m), KitTone.Danger) }
}

@Composable
internal fun ColumnScope.NameClaimFoot(ui: NamePageUi, read: Boolean, actions: NamePageActions, ways: NamePageWays) {
    val browser = LocalUriHandler.current
    val cancel = KitAction(stringResource(R.string.cancel), enabled = ui.stepId != Sdk.SidecarNameStepClaiming, onClick = actions::closeClaim)
    val offer = ui.offer
    val next = when (ui.stepId) {
        Sdk.SidecarNameStepBrowser -> KitAction(stringResource(R.string.name_x_open_again), enabled = ui.browserUrl.isNotEmpty()) { browser.openNamePage(ui.browserUrl) }
        Sdk.SidecarNameStepChecking -> null
        Sdk.SidecarNameStepOffer, Sdk.SidecarNameStepClaiming -> offer?.takeIf { it.canClaim }?.let {
            val words = if (it.outcomeId == Sdk.SidecarNameOfferPerson) R.string.name_offer_claim_person else R.string.name_offer_claim
            KitAction(stringResource(words, pageName(it.name)), enabled = read && !ui.working) { actions.claim(it.digest) }
        }
        else -> KitAction(stringResource(R.string.name_x_continue), enabled = read && !ui.working, onClick = actions::continueToX)
    }
    val busy = ui.stepId == Sdk.SidecarNameStepOpening || ui.stepId == Sdk.SidecarNameStepClaiming
    if (next == null) {
        KitButton(cancel, KitWeight.Secondary, fill = true)
    } else {
        KitButtonPair(
            secondary = { KitButton(cancel, KitWeight.Secondary, fill = true) },
            primary = { KitButton(next, KitWeight.Primary, fill = true, busy = busy) },
        )
    }
    if (offer?.canClaimByRights == true && ui.stepId == Sdk.SidecarNameStepOffer) {
        KitButton(
            KitAction(stringResource(R.string.name_claim_rights)) {
                actions.closeClaim()
                ways.rights()
            },
            KitWeight.Text,
        )
    }
}

/** The person's network takes another name, and the one that somebody claimed goes to them now (N4). */
@Composable
internal fun NameHandOverSheet(sheet: NameHandOverUi, errorId: String, retryAtMillis: Long, working: Boolean, actions: NamePageActions) {
    val asked = rememberKitAsked(nameHandOverWords(sheet).joinToString("\n"))
    KitSheet(
        title = stringResource(R.string.name_hand_over_title),
        onDismiss = actions::closeHandOver,
        foot = { NameHandOverFoot(sheet, asked.read, working, actions) },
        asked = asked,
    ) { NameHandOverForm(sheet, errorId, retryAtMillis, actions) }
}

@Composable
private fun nameHandOverWords(sheet: NameHandOverUi): List<String> = listOfNotNull(
    stringResource(R.string.name_hand_over_now, pageName(sheet.name)),
    if (0 < sheet.mailUntilMillis) stringResource(R.string.name_hand_over_mail, pageDate(sheet.mailUntilMillis)) else null,
)

@Composable
internal fun NameHandOverForm(sheet: NameHandOverUi, errorId: String, retryAtMillis: Long, actions: NamePageActions) {
    NameTyped(sheet.newName, stringResource(R.string.name_hand_over_field), nameErrorWords(sheet.nameErrorId), actions::setNewName)
    nameHandOverWords(sheet).forEach { KitText(it, KitType.body, TextPrimary, Modifier.padding(top = KitSpace.s)) }
    nameErrorWords(errorId, retryAtMillis)?.let { KitNote(it, Modifier.padding(top = KitSpace.m), KitTone.Danger) }
}

@Composable
internal fun NameHandOverFoot(sheet: NameHandOverUi, read: Boolean, working: Boolean, actions: NamePageActions) = KitButtonPair(
    secondary = { KitButton(KitAction(stringResource(R.string.cancel), enabled = !working, onClick = actions::closeHandOver), KitWeight.Secondary, fill = true) },
    primary = {
        KitButton(
            KitAction(stringResource(R.string.name_hand_over_send, pageName(sheet.name)), danger = true, enabled = sheet.canSend && read) { actions.handOver(sheet.digest) },
            KitWeight.Primary,
            fill = true,
            busy = working || sheet.checking,
        )
    },
)

/** The person says no to somebody's claim: the change stops, and a person decides (N4). */
@Composable
internal fun NameObjectionSheet(sheet: NameObjectionUi, working: Boolean, actions: NamePageActions) = KitSheet(
    title = stringResource(R.string.name_object_title, pageName(sheet.name)),
    onDismiss = actions::closeObjection,
    foot = { NameObjectionFoot(sheet, working, actions) },
) { NameObjectionForm(sheet, working, actions) }

@Composable
internal fun NameObjectionForm(sheet: NameObjectionUi, working: Boolean, actions: NamePageActions) {
    val text = rememberNameField()
    val links = rememberNameField()
    var accepted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(text.value.text, links.value.text, accepted) { actions.setObjection(text.value.text, links.value.text, accepted) }
    KitText(stringResource(R.string.name_object_line), KitType.body, TextPrimary, Modifier.padding(vertical = KitSpace.s))
    NameField(text, stringResource(R.string.name_object_text), note = nameLeftOver(sheet.leftOver), lines = 6, enabled = !working)
    NameField(links, stringResource(R.string.name_links), note = stringResource(R.string.name_links_line), lines = 4, keyboard = KeyboardType.Uri, enabled = !working)
    NameDisclosureBox(accepted, { accepted = it }, enabled = !working)
    nameErrorWords(sheet.errorId)?.let { KitNote(it, Modifier.padding(top = KitSpace.s), KitTone.Danger) }
}

@Composable
internal fun NameObjectionFoot(sheet: NameObjectionUi, working: Boolean, actions: NamePageActions) = KitButtonPair(
    secondary = { KitButton(KitAction(stringResource(R.string.cancel), enabled = !working, onClick = actions::closeObjection), KitWeight.Secondary, fill = true) },
    primary = { KitButton(KitAction(stringResource(R.string.name_object_send), enabled = sheet.canSend, onClick = actions::sendObjection), KitWeight.Primary, fill = true, busy = working) },
)
