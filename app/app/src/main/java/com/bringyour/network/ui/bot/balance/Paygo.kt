package com.bringyour.network.ui.bot.balance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.util.Locale

/*
 * Pay as you go (DESIGN-COMPUTE 48.9), over T7. It moves money, so nothing is
 * worked out here: what can be done in this build and by this person, every
 * amount and every outcome are the sdk's.
 */

/** Pay as you go as the plans' controller has it. */
@Immutable
internal data class PaygoPageUi(
    // T7 has its row while it is off too
    val showsOff: Boolean = false,
    // the rule and the limits, which say who bills the credits
    val showsTerms: Boolean = false,
    val open: Boolean = false,
    val read: KitShown = kitShown("loading", "", false),
    // a Sdk.SidecarComputePaygo* value, "" until it was read
    val state: String = "",
    val blockNanoUsd: Long = 0,
    val addedNanoUsd: Long = 0,
    val thresholdNanoUsd: Long = 0,
    val billAtNanoUsd: Long = 0,
    val capNanoUsd: Long = 0,
    val canTurnOn: Boolean = false,
    val canTurnOff: Boolean = false,
    // where else it is set, "" for nowhere to name
    val webId: String = "",
    val reasonId: String = "",
    // why the setup finished last on Stripe's page isn't used, a Sdk.SidecarComputePaygoSetup* value, "" for no such setup
    val setupRefusedId: String = "",
    // what changes it asks for the account's own sign-in first
    val accountSignInFirst: Boolean = false,
    val canOpenBilling: Boolean = false,
    // of the card company's page, a Sdk.SidecarComputeAction* value
    val pageState: String = "",
    val pageErrorId: String = "",
    val ask: PaygoAskUi = PaygoAskUi(),
)

/** The question to turn it on or off, and what came of it. */
@Immutable
internal data class PaygoAskUi(
    // Sdk.SidecarComputePaygoOn or Off, "" for no question
    val kind: String = "",
    val revision: String = "",
    // the limits as the person typed them last, at first as they are: what is sent
    val thresholdText: String = "",
    val billAtText: String = "",
    val capText: String = "",
    // the limit that isn't taken, why, and the amount that the reason is about
    val limitId: String = "",
    val limitReasonId: String = "",
    val limitNanoUsd: Long = 0,
    val state: String = "",
    val errorId: String = "",
)

/** What a person does about pay as you go. Each is the controller's own action. */
internal interface PaygoActions {
    fun openPaygo()
    fun closePaygo()

    /** Asks to turn it on, or to change its limits, or off (Sdk.SidecarComputePaygo*), and with "" takes the question back. */
    fun askPaygo(kind: String)

    /** A limit as the person typed it. */
    fun setPaygoLimit(limitId: String, text: String)

    /** Does what is asked, with the revision that is on the screen. */
    fun sendPaygo(revision: String)
    fun openPaygoWeb()
    fun openBilling()
    fun refresh()
}

/**
 * The words of its state, null for none. The amounts are of this month. The sdk names no price of a block
 * (0) in a store's build, which says how it stands without one.
 */
@Composable
internal fun paygoStateWords(state: String, blockNanoUsd: Long, addedNanoUsd: Long, capNanoUsd: Long, locale: Locale): String? = when (state) {
    Sdk.SidecarComputePaygoOn -> if (blockNanoUsd == 0L) stringResource(
        R.string.site_compute_paygo_usage,
        kitMoney(addedNanoUsd, KitMoney.Balance, locale),
        kitMoney(capNanoUsd, KitMoney.Balance, locale),
    ) else stringResource(
        R.string.compute_paygo_state,
        kitMoney(blockNanoUsd, KitMoney.Balance, locale),
        kitMoney(addedNanoUsd, KitMoney.Balance, locale),
        kitMoney(capNanoUsd, KitMoney.Balance, locale),
    )
    Sdk.SidecarComputePaygoSuspended -> stringResource(R.string.site_compute_paygo_failed)
    Sdk.SidecarComputePaygoOff -> stringResource(R.string.off)
    else -> null
}

/** Whether T7 has a row for it. */
internal fun paygoRowShows(state: String, showsOff: Boolean): Boolean = when (state) {
    Sdk.SidecarComputePaygoOn, Sdk.SidecarComputePaygoSuspended -> true
    Sdk.SidecarComputePaygoOff -> showsOff
    else -> false
}

/** T7's row, which opens the page. */
@Composable
internal fun PaygoRow(paygo: PaygoUi, onOpen: (() -> Unit)?) {
    KitRow(
        stringResource(R.string.compute_tier_paygo),
        supporting = paygoStateWords(paygo.state, paygo.blockNanoUsd, paygo.addedNanoUsd, paygo.capNanoUsd, planLocale()),
        supportingTone = if (paygo.state == Sdk.SidecarComputePaygoSuspended) KitTone.Danger else KitTone.Neutral,
        end = if (onOpen == null) KitEnd.None else KitEnd.Go(),
        onClick = onOpen,
    )
}

/** The state, the limits, and what the sdk says can be done about them here. */
@Composable
internal fun PaygoPage(ui: PaygoPageUi, actions: PaygoActions, host: SidecarHostState, onBack: () -> Unit) {
    val locale = planLocale()
    val words = balanceWords(ui.read, host, empty = "", failed = stringResource(R.string.compute_balance_unread))
    // a phone closes the controller while a browser is in front: the next one hasn't opened it yet
    LaunchedEffect(ui.open) { if (!ui.open) actions.openPaygo() }
    var left by remember { mutableStateOf(false) }
    LifecycleResumeEffect(actions) {
        // what was done on Stripe's page shows only once it is read again
        if (left) actions.refresh()
        onPauseOrDispose { left = true }
    }
    KitScreen(title = stringResource(R.string.compute_tier_paygo), onBack = onBack) {
        KitColumn {
            read(ui.read, words, actions::refresh, skeletonRows = 4) {
                val opening = ui.pageState == Sdk.SidecarComputeActionSending
                val suspended = ui.state == Sdk.SidecarComputePaygoSuspended
                block("state") {
                    paygoStateWords(ui.state, ui.blockNanoUsd, ui.addedNanoUsd, ui.capNanoUsd, locale)?.let {
                        SheetText(it, if (suspended) TextDanger else TextPrimary)
                    }
                }
                if (suspended && ui.canOpenBilling) {
                    block("pay") {
                        KitButton(KitAction(stringResource(R.string.compute_paygo_pay), onClick = actions::openBilling), KitWeight.Primary, fill = true, busy = opening)
                    }
                }
                // the form in front says it itself
                val refused = paygoRefusedWords(ui.setupRefusedId)
                if (refused != 0 && ui.ask.errorId !in setOf(Sdk.SidecarComputePaygoSetupCard, Sdk.SidecarComputePaygoSetupChanged)) {
                    block("refused") { KitNote(stringResource(refused), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, KitTone.Danger) }
                }
                if (ui.showsTerms) {
                    block("rule") { KitNote(stringResource(R.string.site_compute_paygo_rule, kitMoney(ui.blockNanoUsd, KitMoney.Balance, locale))) }
                    group("limits") {
                        LimitRow(R.string.site_compute_paygo_threshold, ui.thresholdNanoUsd, locale)
                        LimitRow(R.string.site_compute_paygo_bill, ui.billAtNanoUsd, locale)
                        LimitRow(R.string.site_compute_paygo_cap, ui.capNanoUsd, locale)
                    }
                }
                if (ui.accountSignInFirst && (ui.canTurnOn || ui.canTurnOff || ui.canOpenBilling)) {
                    block("sign-in") { KitNote(stringResource(R.string.compute_paygo_sign_in)) }
                }
                if (ui.canTurnOn) {
                    block("on") {
                        KitButton(
                            KitAction(stringResource(R.string.site_compute_paygo_setup)) { actions.askPaygo(Sdk.SidecarComputePaygoOn) },
                            if (suspended && ui.canOpenBilling) KitWeight.Secondary else KitWeight.Primary,
                            fill = true,
                        )
                    }
                }
                val web = ui.webId == Sdk.SidecarComputeWebCompute
                if (ui.canTurnOff || web) {
                    group("change") {
                        if (ui.canTurnOff) {
                            WordsRow(stringResource(R.string.site_compute_paygo_stop), onClick = { actions.askPaygo(Sdk.SidecarComputePaygoOff) })
                        }
                        if (web) WordsRow(stringResource(R.string.compute_paygo_on_web), onClick = actions::openPaygoWeb)
                    }
                }
                val reason = paygoReasonWords(ui.reasonId)
                if (reason != 0) block("reason") { KitNote(stringResource(reason)) }
                if (ui.canOpenBilling) {
                    group("billing") {
                        val label = stringResource(R.string.compute_billing_open)
                        KitRow(label, end = if (opening) KitEnd.Busy(label) else KitEnd.Go(), enabled = !opening, onClick = actions::openBilling)
                    }
                }
                if (ui.pageState == Sdk.SidecarComputeActionFailed) {
                    block("page-failed") { KitNote(stringResource(paygoPageWords(ui.pageErrorId)), tone = KitTone.Danger) }
                }
            }
        }
    }
    when (ui.ask.kind) {
        Sdk.SidecarComputePaygoOn -> PaygoOnSheet(ui, actions)
        Sdk.SidecarComputePaygoOff -> PaygoOffSheet(ui.ask, actions)
    }
}

@Composable
private fun LimitRow(label: Int, nanoUsd: Long, locale: Locale) {
    KitRow(stringResource(label), end = KitEnd.Value(kitMoney(nanoUsd, KitMoney.Balance, locale)))
}

/** Takes the question back, but not while it is sent: the sdk keeps it then, and so does the screen. */
private fun PaygoActions.takeBack(ask: PaygoAskUi) {
    if (ask.state != Sdk.SidecarComputeActionSending) askPaygo("")
}

/**
 * The limits, and the way to Stripe's page. This form and that page are the
 * confirmation. It is on once the page behind says so, and never told here.
 */
@Composable
private fun PaygoOnSheet(ui: PaygoPageUi, actions: PaygoActions) {
    val ask = ui.ask
    val locale = planLocale()
    LaunchedEffect(ask.state) { if (ask.state == Sdk.SidecarComputeActionDone) actions.askPaygo("") }
    KitSheet(
        title = stringResource(R.string.compute_tier_paygo),
        onDismiss = { actions.takeBack(ask) },
        foot = {
            KitButton(
                KitAction(stringResource(R.string.site_compute_paygo_setup), enabled = ask.revision.isNotEmpty()) { actions.sendPaygo(ask.revision) },
                KitWeight.Primary,
                fill = true,
                busy = ask.state == Sdk.SidecarComputeActionSending,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
            when (ask.state) {
                Sdk.SidecarComputeActionOpened -> SheetText(stringResource(R.string.compute_paygo_opened))
                Sdk.SidecarComputeActionFailed -> SheetText(stringResource(paygoErrorWords(ask.kind, ask.errorId)), TextDanger)
            }
            LimitField(R.string.site_compute_paygo_threshold, Sdk.SidecarComputePaygoThreshold, ask.thresholdText, ask, actions, locale)
            LimitField(R.string.site_compute_paygo_bill, Sdk.SidecarComputePaygoBillAt, ask.billAtText, ask, actions, locale)
            LimitField(R.string.site_compute_paygo_cap, Sdk.SidecarComputePaygoCap, ask.capText, ask, actions, locale)
            KitNote(stringResource(R.string.site_compute_paygo_blocks, kitMoney(ui.blockNanoUsd, KitMoney.Balance, locale)))
        }
    }
}

/**
 * A limit: the controller's [text] until the person types here. What they type is kept by the controller
 * alone, so a field that is made anew, also after the app was ended, never shows another amount than the
 * one that is sent. Once it is sent, it has what was sent, not what was typed too late to go with it.
 */
@Composable
private fun LimitField(label: Int, limitId: String, text: String, ask: PaygoAskUi, actions: PaygoActions, locale: Locale) {
    var edited by remember(ask.state == Sdk.SidecarComputeActionSending) { mutableStateOf(false) }
    // with the cursor
    var field by remember { mutableStateOf(TextFieldValue(text)) }
    val shown = if (edited || field.text == text) field else TextFieldValue(text)
    val wrong = ask.limitId == limitId
    URTextInput(
        value = shown,
        onValueChange = {
            // several may come before the field is drawn again
            val before = if (edited) field.text else text
            field = it
            // a cursor that moved is no edit
            if (it.text != before) {
                edited = true
                actions.setPaygoLimit(limitId, it.text)
            }
        },
        label = stringResource(label),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        enabled = ask.state != Sdk.SidecarComputeActionSending,
        isValid = !wrong,
        supportingText = if (!wrong) null else paygoLimitWords(ask.limitReasonId).let { words ->
            if (words == R.string.compute_paygo_limit_amount) stringResource(words) else stringResource(words, kitMoney(ask.limitNanoUsd, KitMoney.Balance, locale))
        },
    )
}

/** Whether to turn it off. One that wasn't answered is told neither as off nor as failed, and can be sent again. */
@Composable
private fun PaygoOffSheet(ask: PaygoAskUi, actions: PaygoActions) {
    val sending = ask.state == Sdk.SidecarComputeActionSending
    LaunchedEffect(ask.state) { if (ask.state == Sdk.SidecarComputeActionDone) actions.askPaygo("") }
    KitSheet(
        title = stringResource(R.string.site_compute_paygo_stop),
        onDismiss = { actions.takeBack(ask) },
        foot = {
            KitButtonPair(
                secondary = {
                    KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending) { actions.takeBack(ask) }, KitWeight.Secondary, fill = true)
                },
                primary = {
                    val again = ask.state == Sdk.SidecarComputeActionUnknown
                    KitButton(
                        KitAction(stringResource(if (again) R.string.try_again else R.string.turn_off), enabled = ask.revision.isNotEmpty()) {
                            actions.sendPaygo(ask.revision)
                        },
                        KitWeight.Primary,
                        fill = true,
                        busy = sending,
                    )
                },
            )
        },
    ) {
        when (ask.state) {
            Sdk.SidecarComputeActionUnknown -> SheetText(stringResource(R.string.compute_paygo_off_unknown))
            Sdk.SidecarComputeActionFailed -> SheetText(stringResource(paygoErrorWords(ask.kind, ask.errorId)), TextDanger)
        }
        SheetText(stringResource(R.string.site_compute_paygo_owed))
    }
}

/** Why nothing can be changed, 0 for no reason to name. */
internal fun paygoReasonWords(reasonId: String): Int = when (reasonId) {
    Sdk.SidecarComputeErrorMayNotBuy -> R.string.site_compute_paygo_role
    Sdk.SidecarComputeErrorSalesClosed -> R.string.site_compute_paygo_closed
    else -> 0
}

/** Why the setup finished last isn't used, 0 for no such setup. A later reason is to set it up again too. */
internal fun paygoRefusedWords(setupRefusedId: String): Int = when (setupRefusedId) {
    "" -> 0
    Sdk.SidecarComputePaygoSetupCard -> R.string.site_compute_paygo_refused_card
    else -> R.string.site_compute_paygo_refused_changed
}

/** Why a limit isn't taken. All but the first name an amount. */
internal fun paygoLimitWords(reasonId: String): Int = when (reasonId) {
    Sdk.SidecarComputePaygoLimitMax -> R.string.compute_paygo_limit_max
    Sdk.SidecarComputePaygoLimitStep -> R.string.site_compute_paygo_blocks
    Sdk.SidecarComputePaygoLimitAdded -> R.string.compute_paygo_limit_added
    Sdk.SidecarComputePaygoLimitFirst -> R.string.site_compute_paygo_first
    else -> R.string.compute_paygo_limit_amount
}

/** Why it wasn't turned on, or off. */
internal fun paygoErrorWords(kind: String, errorId: String): Int = when (errorId) {
    Sdk.SidecarComputeErrorOfferChanged -> R.string.compute_paygo_changed
    Sdk.SidecarComputeErrorMayNotBuy -> R.string.site_compute_paygo_role
    Sdk.SidecarComputeErrorSalesClosed -> R.string.site_compute_paygo_closed
    Sdk.SidecarComputeErrorInvoiceUnpaid -> R.string.site_compute_paygo_failed
    Sdk.SidecarComputeErrorGuest -> R.string.compute_pay_guest
    Sdk.SidecarComputeErrorSignInAgain -> R.string.api_error_sign_in_again
    Sdk.SidecarComputePaygoSetupCard, Sdk.SidecarComputePaygoSetupChanged -> paygoRefusedWords(errorId)
    Sdk.SidecarComputeErrorOffline -> R.string.compute_pay_offline
    Sdk.SidecarComputeErrorBusy -> R.string.compute_redeem_rate_limited
    Sdk.SidecarComputeErrorNoBrowser -> R.string.compute_manage_failed
    else -> if (kind == Sdk.SidecarComputePaygoOff) R.string.compute_paygo_off_failed else R.string.compute_paygo_page_failed
}

/** Why the page of the invoices, the card and the plans, or ur.io's, didn't open. */
internal fun paygoPageWords(errorId: String): Int =
    if (errorId == Sdk.SidecarComputeErrorNoCustomer) R.string.compute_billing_none else R.string.compute_manage_failed
