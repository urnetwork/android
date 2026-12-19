package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows
import java.util.Locale

/** T7's limits, a settings object rather than constants (QD-702). */
internal data class ComputeScreenSettings(
    // the longest promotion code the field takes
    val redeemCodeMaxCharCount: Int,
    // the longest text an auto-renew amount's field takes
    val amountMaxCharCount: Int,
    // the most auto-renew's T (the balance a top-up starts under) and L (its monthly limit) may be: the ledger's
    // balance cap (ComputeLedgerSettings.BalanceCapNanoUsd), past which AutoRenew is refused bad_request; the
    // ledger's default, mirrored here until the sdk answers the network's own (AN-100)
    val thresholdMaxNanoUsd: Long,
    // the most credits one top-up (P) may buy: the ledger's largest Stripe pack, mirrored as above (AN-100)
    val thresholdPackMaxCredits: Long,
) {
    companion object {
        fun default() = ComputeScreenSettings(
            redeemCodeMaxCharCount = 64,
            amountMaxCharCount = 12,
            thresholdMaxNanoUsd = computeCreditsNanoUsd(10_000),
            thresholdPackMaxCredits = 500,
        )
    }
}

/** One part of the screen, read on its own. */
internal sealed interface ComputePart<out T> {
    data object Loading : ComputePart<Nothing>

    // the api's refusal code, or "" for a failure
    data class Failed(val code: String) : ComputePart<Nothing>

    data class Ready<T>(val value: T) : ComputePart<T>
}

/** Which spend the totals and breakdowns show: the recent days the view holds, or since the first charge. */
internal enum class ComputeWindow { RECENT, ALL }

/** A sheet over T7. */
internal sealed interface ComputeSheet {
    // Add credit: Stripe's packs and plans; Checkout's url opens in a Custom Tab
    data class AddCredit(
        val packs: ComputePart<List<ComputePack>> = ComputePart.Loading,
        // turn the threshold mode on with the purchase
        val threshold: Boolean = false,
        // auto-renew could not turn on, or change, without a card the person saved for it
        val cardRequired: Boolean = false,
        // the amounts threshold turns on at with the card paid with: the person's, or the network's in force
        val amounts: ComputeThresholdAmounts? = null,
        val opening: Boolean = false,
        // the refusal's code, "" for a failure
        val error: String? = null,
    ) : ComputeSheet

    // auto-renew's amounts (§9.8's T, P and L), as the person types them in the locale's numbers
    data class AutoRenew(
        val below: String,
        val pack: String,
        val limit: String,
        // auto-renew is off: saving turns it on at the amounts
        val turningOn: Boolean,
        // the fields against their bounds, as they read now
        val check: ComputeAmountsCheck,
        val saving: Boolean = false,
        // the refusal's code, "" for a failure
        val error: String? = null,
    ) : ComputeSheet

    // Redeem code
    data class Redeem(
        val code: String = "",
        val redeeming: Boolean = false,
        val error: String? = null,
    ) : ComputeSheet
}

/** What an act came to, in a line under the balance. */
internal sealed interface ComputeNotice {
    data class Redeemed(val redemption: ComputeRedemption) : ComputeNotice

    // an act refused with the api's code, or failed ("")
    data class Refused(val act: ComputeAct, val code: String) : ComputeNotice
}

internal enum class ComputeAct { AUTO_RENEW, MONTHLY, ACCEPT }

/** T7 as the person sees it. */
internal data class ComputeUi(
    // the sidecar does not run: the host's state, whose words show
    val host: SidecarHostState? = null,
    val account: ComputePart<ComputeAccount> = ComputePart.Loading,
    val spendByModel: ComputePart<ComputeSpend> = ComputePart.Loading,
    val spendByAgent: ComputePart<ComputeSpend> = ComputePart.Loading,
    val terms: ComputePart<ComputeTerms> = ComputePart.Loading,
    val window: ComputeWindow = ComputeWindow.RECENT,
    val sheet: ComputeSheet? = null,
    val notice: ComputeNotice? = null,
    val changingAutoRenew: Boolean = false,
    val recurringControls: Boolean = false,
    val accepting: Boolean = false,
    // Checkout's url, to open once in a Custom Tab
    val openUrl: String? = null,
)

/**
 * T7's state machine (DESIGN-UI T7, DESIGN-COMPUTE §15.4), main-thread
 * confined: the balance, auto-renew and its amounts, Add credit and Redeem
 * for one who may buy, the spend view for the days the sdk answers or since
 * the first charge, and the web search clause for an Owner or Admin. [post]
 * brings each answer to the main thread; an answer for an earlier target is
 * dropped.
 *
 * The screen reads everything each time it shows, and again after each act
 * of the person's. The SDK's change listener refreshes the current balance
 * while the screen is open, including after a top-up from another device.
 */
internal class ComputeScreenModel(
    private val post: (() -> Unit) -> Unit,
    private val settings: ComputeScreenSettings,
) {
    var ui by mutableStateOf(ComputeUi())
        private set

    private var controller: ComputeController? = null
    private var visible = false
    // counts up at each new target: an answer of an earlier one is dropped
    private var generation = 0L
    private val reading = mutableSetOf<Read>()
    // asked again while on its way: its answer may predate an act, so it is read once more after
    private val readAgain = mutableSetOf<Read>()

    private enum class Read { BALANCE, SPEND_MODEL, SPEND_AGENT, TERMS }

    /**
     * Where the host stands and the controller over the Sidecar it opened, null
     * while there is none or its sign-in is not current.
     */
    fun setTarget(host: SidecarHostState, next: ComputeController?) {
        val changed = next !== controller
        if (changed) {
            generation += 1
            reading.clear()
            readAgain.clear()
            controller = next
            ui = ComputeUi(window = ui.window)
        }
        if (!sidecarSurfaceRuns(host) || next == null) {
            clearStorageWarning()
            ui = if (sidecarSurfaceForgets(host) || !sidecarSurfaceShows(host)) {
                ComputeUi(host = host, window = ui.window)
            } else {
                ui.copy(host = host)
            }
            return
        }
        val wasHost = ui.host != null
        ui = ui.copy(host = null, recurringControls = next is ComputeRecurringController)
        if (visible && (changed || wasHost)) readAll()
    }

    fun setVisible(next: Boolean) {
        if (visible == next) return
        visible = next
        if (next) readAll() else clearStorageWarning()
    }

    /** Invalidate any prompt immediately, then fetch the latest choices. */
    fun balanceChanged() {
        if (visible) read(Read.BALANCE)
    }

    /** A timer for a previous warning cannot refresh a different account or reopen a hidden view. */
    fun refreshStorageWarning(shown: ComputeStorageWarning) {
        if (readyAccount()?.storageWarning == shown) balanceChanged()
    }

    private fun clearStorageWarning() {
        val account = readyAccount() ?: return
        if (account.storageWarning != null) {
            ui = ui.copy(account = ComputePart.Ready(account.copy(storageWarning = null)))
        }
    }

    /** Try again: what failed is read again. */
    fun retry() {
        if (ui.account is ComputePart.Failed) read(Read.BALANCE)
        if (ui.spendByModel is ComputePart.Failed) read(Read.SPEND_MODEL)
        if (ui.spendByAgent is ComputePart.Failed) read(Read.SPEND_AGENT)
        if (ui.terms is ComputePart.Failed) read(Read.TERMS)
    }

    fun setWindow(window: ComputeWindow) {
        ui = ui.copy(window = window)
    }

    fun dismissNotice() {
        ui = ui.copy(notice = null)
    }

    fun dismissSheet() {
        val sheet = ui.sheet
        if (sheet is ComputeSheet.AddCredit && sheet.opening || sheet is ComputeSheet.Redeem && sheet.redeeming ||
            sheet is ComputeSheet.AutoRenew && sheet.saving
        ) {
            return
        }
        ui = ui.copy(sheet = null)
    }

    /**
     * Add credit: Stripe's packs, read now. Threshold turned on with the
     * purchase tops up at amounts, or at the network's amounts in force: the
     * card's saving sets them, and would set the ledger's defaults otherwise.
     */
    fun openAddCredit(threshold: Boolean = false, cardRequired: Boolean = false, amounts: ComputeThresholdAmounts? = null) {
        val opened = controller ?: return
        if (!mayBuy()) return
        val asked = generation
        val sheet = ComputeSheet.AddCredit(
            threshold = threshold,
            cardRequired = cardRequired,
            amounts = amounts ?: amountsInForce(),
        )
        ui = ui.copy(sheet = sheet, notice = null)
        opened.packs { answer ->
            post {
                val shown = ui.sheet as? ComputeSheet.AddCredit
                if (asked == generation && shown != null) {
                    ui = ui.copy(sheet = shown.copy(packs = answer.part()))
                }
            }
        }
    }

    fun setCheckoutThreshold(on: Boolean) {
        val shown = ui.sheet as? ComputeSheet.AddCredit ?: return
        if (!shown.opening) ui = ui.copy(sheet = shown.copy(threshold = on, error = null))
    }

    /** Buys pack through Stripe Checkout: its url opens in a Custom Tab. */
    fun checkout(pack: ComputePack) {
        val opened = controller ?: return
        val shown = ui.sheet as? ComputeSheet.AddCredit ?: return
        val offered = (shown.packs as? ComputePart.Ready)?.value.orEmpty()
        if (shown.opening || pack !in offered) return
        val request = if (pack.monthly) {
            ComputeCheckoutRequest.Monthly(pack.credits)
        } else {
            ComputeCheckoutRequest.Pack(pack.credits, threshold = shown.threshold, amounts = shown.amounts?.takeIf { shown.threshold })
        }
        val asked = generation
        ui = ui.copy(sheet = shown.copy(opening = true, error = null))
        opened.checkout(request) { answer ->
            post {
                val now = ui.sheet as? ComputeSheet.AddCredit
                if (asked != generation || now == null) return@post
                ui = when (answer) {
                    is ComputeRead.Ok ->
                        if (computeCheckoutUrlOpens(answer.value)) {
                            ui.copy(sheet = null, openUrl = answer.value)
                        } else {
                            ui.copy(sheet = now.copy(opening = false, error = ""))
                        }
                    is ComputeRead.Refused -> ui.copy(sheet = now.copy(opening = false, error = answer.code))
                    is ComputeRead.Failed -> ui.copy(sheet = now.copy(opening = false, error = ""))
                }
            }
        }
    }

    /** The Custom Tab opened Checkout's url: the balance is read when the person comes back. */
    fun urlOpened() {
        ui = ui.copy(openUrl = null)
    }

    fun openRedeem() {
        if (controller == null || !mayBuy()) return
        ui = ui.copy(sheet = ComputeSheet.Redeem(), notice = null)
    }

    fun editCode(text: String) {
        val shown = ui.sheet as? ComputeSheet.Redeem ?: return
        if (!shown.redeeming) {
            ui = ui.copy(sheet = shown.copy(code = text.take(settings.redeemCodeMaxCharCount), error = null))
        }
    }

    /** Redeem: the code as typed, trimmed; the balance and spend are read again after. */
    fun redeem() {
        val opened = controller ?: return
        val shown = ui.sheet as? ComputeSheet.Redeem ?: return
        val code = shown.code.trim()
        if (shown.redeeming || code.isEmpty()) return
        val asked = generation
        ui = ui.copy(sheet = shown.copy(redeeming = true, error = null))
        opened.redeem(code) { answer ->
            post {
                val now = ui.sheet as? ComputeSheet.Redeem
                if (asked != generation || now == null) return@post
                when (answer) {
                    is ComputeRead.Ok -> {
                        ui = ui.copy(sheet = null, notice = ComputeNotice.Redeemed(answer.value))
                        read(Read.BALANCE)
                        read(Read.SPEND_MODEL)
                    }
                    is ComputeRead.Refused -> ui = ui.copy(sheet = now.copy(redeeming = false, error = answer.code))
                    is ComputeRead.Failed -> ui = ui.copy(sheet = now.copy(redeeming = false, error = ""))
                }
            }
        }
    }

    /**
     * Turns the threshold mode on or off. Turning it on needs a card the
     * person saved for it: refused card_required, Add credit opens with it
     * on, so the purchase saves one.
     */
    fun setThreshold(on: Boolean) {
        val opened = controller as? ComputeRecurringController ?: return
        if (ui.changingAutoRenew || !mayBuy()) return
        val asked = generation
        ui = ui.copy(changingAutoRenew = true, notice = null)
        opened.setThreshold(on) { answer ->
            post {
                if (asked != generation) return@post
                ui = ui.copy(changingAutoRenew = false)
                when (answer) {
                    is ComputeRead.Ok -> read(Read.BALANCE)
                    is ComputeRead.Refused ->
                        if (on && answer.code == ComputeJson.REFUSAL_CARD_REQUIRED) {
                            openAddCredit(threshold = true, cardRequired = true)
                        } else {
                            ui = ui.copy(notice = ComputeNotice.Refused(ComputeAct.AUTO_RENEW, answer.code))
                            read(Read.BALANCE)
                        }
                    is ComputeRead.Failed -> {
                        ui = ui.copy(notice = ComputeNotice.Refused(ComputeAct.AUTO_RENEW, ""))
                        read(Read.BALANCE)
                    }
                }
            }
        }
    }

    /**
     * Auto-renew's amounts, the network's in force, written as locale writes
     * a number: to change them while it is on, or to turn it on at them, so
     * no top-up starts at amounts the person has not seen.
     */
    fun openAutoRenew(locale: Locale) {
        if (controller !is ComputeRecurringController || !mayBuy()) return
        val inForce = amountsInForce()
        val below = inForce?.let { computeAmountText(it.belowNanoUsd, locale) }.orEmpty()
        val pack = inForce?.let { computeAmountText(computeCreditsNanoUsd(it.packCredits), locale) }.orEmpty()
        val limit = inForce?.let { computeAmountText(it.monthLimitNanoUsd, locale) }.orEmpty()
        ui = ui.copy(
            sheet = ComputeSheet.AutoRenew(
                below = below,
                pack = pack,
                limit = limit,
                turningOn = readyAccount()?.threshold?.on != true,
                check = computeThresholdCheck(below, pack, limit, settings),
            ),
            notice = null,
        )
    }

    fun editAutoRenew(field: ComputeAmountField, text: String) {
        val shown = ui.sheet as? ComputeSheet.AutoRenew ?: return
        if (shown.saving) return
        val typed = text.take(settings.amountMaxCharCount)
        val edited = when (field) {
            ComputeAmountField.BELOW -> shown.copy(below = typed, error = null)
            ComputeAmountField.PACK -> shown.copy(pack = typed, error = null)
            ComputeAmountField.LIMIT -> shown.copy(limit = typed, error = null)
        }
        ui = ui.copy(sheet = edited.copy(check = computeThresholdCheck(edited.below, edited.pack, edited.limit, settings)))
    }

    /**
     * Turns auto-renew on at the amounts typed, or changes them; nothing is
     * sent while one is outside its bounds. Only the holder of the card it
     * charges may (R1-31): refused card_required, Add credit opens with it
     * on at these amounts, so a purchase saves the person's own card for it.
     */
    fun saveAutoRenew() {
        val opened = controller as? ComputeRecurringController ?: return
        val shown = ui.sheet as? ComputeSheet.AutoRenew ?: return
        if (shown.saving || !mayBuy()) return
        val amounts = computeThresholdCheck(shown.below, shown.pack, shown.limit, settings).amounts ?: return
        val asked = generation
        ui = ui.copy(sheet = shown.copy(saving = true, error = null), notice = null)
        opened.setThresholdAmounts(amounts) { answer ->
            post {
                if (asked != generation) return@post
                val now = ui.sheet as? ComputeSheet.AutoRenew
                when (answer) {
                    is ComputeRead.Ok -> if (now != null) ui = ui.copy(sheet = null)
                    is ComputeRead.Refused ->
                        if (answer.code == ComputeJson.REFUSAL_CARD_REQUIRED) {
                            ui = ui.copy(sheet = null)
                            openAddCredit(threshold = true, cardRequired = true, amounts = amounts)
                        } else if (now != null) {
                            ui = ui.copy(sheet = now.copy(saving = false, error = answer.code))
                        }
                    is ComputeRead.Failed -> if (now != null) ui = ui.copy(sheet = now.copy(saving = false, error = ""))
                }
                read(Read.BALANCE)
            }
        }
    }

    /** Ends the monthly plan: Stripe's alone, since a store's is ended in the store (refused store_subscription). */
    fun stopMonthly() {
        val opened = controller as? ComputeRecurringController ?: return
        if (ui.changingAutoRenew || !mayBuy()) return
        if (readyAccount()?.monthly?.market != ComputeMarket.STRIPE) return
        val asked = generation
        ui = ui.copy(changingAutoRenew = true, notice = null)
        opened.stopMonthly { answer ->
            post {
                if (asked != generation) return@post
                ui = ui.copy(changingAutoRenew = false)
                when (answer) {
                    is ComputeRead.Ok -> Unit
                    is ComputeRead.Refused -> ui = ui.copy(notice = ComputeNotice.Refused(ComputeAct.MONTHLY, answer.code))
                    is ComputeRead.Failed -> ui = ui.copy(notice = ComputeNotice.Refused(ComputeAct.MONTHLY, ""))
                }
                read(Read.BALANCE)
            }
        }
    }

    /**
     * Accepts the web search clause at the version shown, whole, to one who
     * may accept. A clause changed since it showed is refused terms_changed:
     * the new text is read, for the person to read before accepting.
     */
    fun acceptTerms() {
        val opened = controller ?: return
        val terms = (ui.terms as? ComputePart.Ready)?.value ?: return
        val version = terms.clauseVersion ?: return
        if (ui.accepting || !terms.mayAccept || terms.searchCurrent) return
        val asked = generation
        ui = ui.copy(accepting = true, notice = null)
        opened.acceptTerms(version) { answer ->
            post {
                if (asked != generation) return@post
                ui = ui.copy(accepting = false)
                when (answer) {
                    is ComputeRead.Ok -> Unit
                    is ComputeRead.Refused -> ui = ui.copy(notice = ComputeNotice.Refused(ComputeAct.ACCEPT, answer.code))
                    is ComputeRead.Failed -> ui = ui.copy(notice = ComputeNotice.Refused(ComputeAct.ACCEPT, ""))
                }
                read(Read.TERMS)
            }
        }
    }

    fun close() {
        generation += 1
        controller = null
        reading.clear()
        readAgain.clear()
    }

    private fun readyAccount(): ComputeAccount? = (ui.account as? ComputePart.Ready)?.value

    // the threshold's amounts as the balance names them (the ledger's defaults where the network set none); null where
    // it names none whole
    private fun amountsInForce(): ComputeThresholdAmounts? =
        readyAccount()?.threshold?.amounts()?.takeIf { 0 < it.belowNanoUsd && 0 < it.packCredits && 0 < it.monthLimitNanoUsd }

    private fun mayBuy(): Boolean = readyAccount()?.let { it.mayBuy && it.salesOpen } == true

    private fun readAll() = Read.entries.forEach(::read)

    private fun read(kind: Read) {
        val opened = controller ?: return
        if (ui.host != null) return
        if (kind == Read.BALANCE) clearStorageWarning()
        if (!reading.add(kind)) {
            readAgain.add(kind)
            return
        }
        val asked = generation
        // what shows stays while it is read again; a failure shows loading on the way
        ui = when (kind) {
            Read.BALANCE -> ui.copy(account = ui.account.reloading())
            Read.SPEND_MODEL -> ui.copy(spendByModel = ui.spendByModel.reloading())
            Read.SPEND_AGENT -> ui.copy(spendByAgent = ui.spendByAgent.reloading())
            Read.TERMS -> ui.copy(terms = ui.terms.reloading())
        }
        fun <T> deliver(answer: ComputeRead<T>, apply: (ComputePart<T>) -> ComputeUi) {
            post {
                if (asked != generation) return@post
                reading.remove(kind)
                ui = apply(answer.part())
                if (kind == Read.BALANCE && (!visible || ui.host != null || kind in readAgain)) clearStorageWarning()
                if (readAgain.remove(kind)) read(kind)
            }
        }
        when (kind) {
            Read.BALANCE -> opened.balance { answer -> deliver(answer) { ui.copy(account = it) } }
            Read.SPEND_MODEL -> opened.spend(SPEND_BY_MODEL) { answer -> deliver(answer) { ui.copy(spendByModel = it) } }
            Read.SPEND_AGENT -> opened.spend(SPEND_BY_AGENT) { answer -> deliver(answer) { ui.copy(spendByAgent = it) } }
            Read.TERMS -> opened.terms { answer -> deliver(answer) { ui.copy(terms = it) } }
        }
    }

    private companion object {
        const val SPEND_BY_MODEL = "model"
        const val SPEND_BY_AGENT = "agent"
    }
}

private fun <T> ComputePart<T>.reloading(): ComputePart<T> = if (this is ComputePart.Failed) ComputePart.Loading else this

private fun <T> ComputeRead<T>.part(): ComputePart<T> = when (this) {
    is ComputeRead.Ok -> ComputePart.Ready(value)
    is ComputeRead.Refused -> ComputePart.Failed(code)
    is ComputeRead.Failed -> ComputePart.Failed("")
}
