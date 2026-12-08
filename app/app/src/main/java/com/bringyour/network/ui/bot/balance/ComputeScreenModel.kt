package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.sidecar.sidecarSurfaceShows

/** T7's limits, a settings object rather than constants (QD-702). */
internal data class ComputeScreenSettings(
    // the longest promotion code the field takes
    val redeemCodeMaxCharCount: Int,
) {
    companion object {
        fun default() = ComputeScreenSettings(redeemCodeMaxCharCount = 64)
    }
}

/** One part of the screen, read on its own. */
internal sealed interface ComputePart<out T> {
    data object Loading : ComputePart<Nothing>

    // the api's refusal code, or "" for a failure
    data class Failed(val code: String) : ComputePart<Nothing>

    data class Ready<T>(val value: T) : ComputePart<T>
}

/** Which spend the totals and breakdowns show: the 7 days the view holds, or since the first charge. */
internal enum class ComputeWindow { WEEK, ALL }

/** A sheet over T7. */
internal sealed interface ComputeSheet {
    // Add credit: Stripe's packs and plans; Checkout's url opens in a Custom Tab
    data class AddCredit(
        val packs: ComputePart<List<ComputePack>> = ComputePart.Loading,
        // turn the threshold mode on with the purchase
        val threshold: Boolean = false,
        // auto-renew could not turn on without a card saved for it
        val cardRequired: Boolean = false,
        val opening: Boolean = false,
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
    val window: ComputeWindow = ComputeWindow.WEEK,
    val sheet: ComputeSheet? = null,
    val notice: ComputeNotice? = null,
    val changingAutoRenew: Boolean = false,
    val accepting: Boolean = false,
    // Checkout's url, to open once in a Custom Tab
    val openUrl: String? = null,
)

/**
 * T7's state machine (DESIGN-UI T7, DESIGN-COMPUTE §15.4), main-thread
 * confined: the balance, auto-renew, Add credit and Redeem for one who may
 * buy, the spend view for the 7 days the sdk answers or since the first
 * charge, and the web search clause for an Owner or Admin. [post] brings each
 * answer to the main thread; an answer for an earlier target is dropped.
 *
 * The screen reads everything each time it shows, and again after each act
 * of the person's; Compute() has no change listener (AN-7), so a purchase
 * completed in the browser shows when the person comes back.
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
            ui = if (sidecarSurfaceForgets(host) || !sidecarSurfaceShows(host)) {
                ComputeUi(host = host, window = ui.window)
            } else {
                ui.copy(host = host)
            }
            return
        }
        val wasHost = ui.host != null
        ui = ui.copy(host = null)
        if (visible && (changed || wasHost)) readAll()
    }

    fun setVisible(next: Boolean) {
        if (visible == next) return
        visible = next
        if (next) readAll()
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
        if (sheet is ComputeSheet.AddCredit && sheet.opening || sheet is ComputeSheet.Redeem && sheet.redeeming) return
        ui = ui.copy(sheet = null)
    }

    /** Add credit: Stripe's packs, read now. */
    fun openAddCredit(threshold: Boolean = false, cardRequired: Boolean = false) {
        val opened = controller ?: return
        if (!mayBuy()) return
        val asked = generation
        ui = ui.copy(sheet = ComputeSheet.AddCredit(threshold = threshold, cardRequired = cardRequired), notice = null)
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
            ComputeCheckoutRequest.Pack(pack.credits, threshold = shown.threshold)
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
        val opened = controller ?: return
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

    /** Ends the monthly plan. */
    fun stopMonthly() {
        val opened = controller ?: return
        if (ui.changingAutoRenew || !mayBuy()) return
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

    private fun mayBuy(): Boolean = (ui.account as? ComputePart.Ready)?.value?.let { it.mayBuy && it.salesOpen } == true

    private fun readAll() = Read.entries.forEach(::read)

    private fun read(kind: Read) {
        val opened = controller ?: return
        if (ui.host != null) return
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
