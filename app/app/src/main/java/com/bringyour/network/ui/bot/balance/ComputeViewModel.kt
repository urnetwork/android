package com.bringyour.network.ui.bot.balance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarCompute
import com.bringyour.sdk.SidecarComputeListener
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * T7 (DESIGN-UI T7): binds [ComputeScreenModel] to the sidecar host and the
 * open Sidecar under its current sign-in. Every call of Compute()'s runs on
 * a worker thread, and a read is taken only while the Sidecar's sign-in is
 * current and its member enrollment verifies, checked before the call and
 * again after it.
 */
@HiltViewModel
class ComputeViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    private val worker: ExecutorService = Executors.newCachedThreadPool { Thread(it, "compute") }

    internal val model = ComputeScreenModel(
        post = { block -> viewModelScope.launch { block() } },
        settings = ComputeScreenSettings.default(),
    )

    private var bound: SdkComputeController? = null
    private var visible = false
    private var watch: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { bind() }
        }
    }

    internal fun setVisible(next: Boolean) {
        visible = next
        model.setVisible(next)
        if (next) observeBalance() else stopObserving()
    }

    /** Keep a single SDK listener while this balance view is visible. */
    private fun observeBalance() {
        val current = bound ?: return
        if (!visible || watch?.isActive == true || !sidecarSurfaceRuns(host.state.value)) return
        watch = viewModelScope.launch(Dispatchers.IO) {
            val subscription = runCatching {
                current.listen {
                    viewModelScope.launch {
                        if (bound === current && visible) model.balanceChanged()
                    }
                }
            }.getOrNull() ?: return@launch
            try {
                awaitCancellation()
            } finally {
                runCatching { subscription.close() }
            }
        }
    }

    private fun stopObserving() {
        watch?.cancel()
        watch = null
    }

    private fun bind() {
        val state = host.state.value
        val sidecar = access.sidecar.value
        val signIn = sidecar?.let { access.teamSignIn(it) }?.takeIf { it.current }
        val target = when {
            !sidecarSurfaceRuns(state) -> state
            sidecar == null -> SidecarHostState.Starting
            signIn == null -> SidecarHostState.NotSignedIn
            else -> state
        }
        if (sidecar == null || signIn == null || !sidecarSurfaceRuns(state)) {
            stopObserving()
            if (bound != null && (sidecar == null || signIn == null || bound?.sidecar !== sidecar)) {
                bound?.close()
                bound = null
            }
            model.setTarget(target, bound)
            return
        }
        val held = bound
        if (held == null || held.sidecar !== sidecar || held.signIn !== signIn || held.enrollment?.observationCurrent != true) {
            stopObserving()
            held?.close()
            val enrollment = access.memberEnrollment(sidecar)
            bound = SdkComputeController(sidecar, signIn, enrollment, worker) {
                access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value) &&
                    enrollment?.observationCurrent == true && enrollment.verifiedForRead() &&
                    access.sidecar.value === sidecar && signIn.current && enrollment.observationCurrent
            }
        }
        model.setTarget(target, bound)
        observeBalance()
    }

    override fun onCleared() {
        stopObserving()
        model.close()
        bound?.close()
        worker.shutdown()
        super.onCleared()
    }
}

/**
 * [ComputeController] over the sdk's Compute(). An exception of the sdk's
 * naming the api's code ("compute refused: <code>") is that refusal; any
 * other is a failure. A read whose verification fails before or after the
 * call answers a failure, and an act is sent only where it verifies first.
 */
private class SdkComputeController(
    val sidecar: Sidecar,
    val signIn: Any,
    val enrollment: SidecarMemberEnrollment?,
    private val worker: ExecutorService,
    private val verified: () -> Boolean,
) : ComputeController {
    @Volatile
    private var closed = false

    /** The SDK signals invalidation only. Read again through the verified balance path. */
    fun listen(changed: () -> Unit): Sub? {
        if (closed || !verified()) return null
        return sidecar.compute().addListener(object : SidecarComputeListener {
            override fun onComputeChanged() {
                if (!closed) changed()
            }
        })
    }

    override fun balance(answer: (ComputeRead<ComputeAccount>) -> Unit) = read(answer) { ComputeJson.account(it.balance()) }

    override fun spend(by: String, answer: (ComputeRead<ComputeSpend>) -> Unit) =
        read(answer) { ComputeJson.spend(it.spend(ComputeJson.spendRequest(by))) }

    override fun terms(answer: (ComputeRead<ComputeTerms>) -> Unit) = read(answer) { ComputeJson.terms(it.terms()) }

    override fun packs(answer: (ComputeRead<List<ComputePack>>) -> Unit) =
        read(answer) { ComputeJson.packs(it.packs(MARKET_STRIPE)) }

    override fun checkout(request: ComputeCheckoutRequest, answer: (ComputeRead<String>) -> Unit) =
        act(answer) { ComputeRead.Ok(it.checkout(ComputeJson.checkoutRequest(request))) }

    override fun redeem(code: String, answer: (ComputeRead<ComputeRedemption>) -> Unit) =
        act(answer) { ComputeJson.redemption(it.redeem(code)) }

    override fun setThreshold(on: Boolean, answer: (ComputeRead<Unit>) -> Unit) =
        act(answer) { it.autoRenew(ComputeJson.thresholdChange(on)); ComputeRead.Ok(Unit) }

    override fun setThresholdAmounts(amounts: ComputeThresholdAmounts, answer: (ComputeRead<Unit>) -> Unit) =
        act(answer) { it.autoRenew(ComputeJson.thresholdAmountsChange(amounts)); ComputeRead.Ok(Unit) }

    override fun stopMonthly(answer: (ComputeRead<Unit>) -> Unit) =
        act(answer) { it.autoRenew(ComputeJson.monthlyStop()); ComputeRead.Ok(Unit) }

    override fun acceptTerms(version: Long, answer: (ComputeRead<Unit>) -> Unit) =
        act(answer) { it.acceptTerms(version.toString()); ComputeRead.Ok(Unit) }

    override fun close() {
        closed = true
    }

    // a read: verified before the call and again after it
    private fun <T> read(answer: (ComputeRead<T>) -> Unit, call: (SidecarCompute) -> ComputeRead<T>) =
        run(answer, after = true, call)

    // an act of the person's: verified before it is sent
    private fun <T> act(answer: (ComputeRead<T>) -> Unit, call: (SidecarCompute) -> ComputeRead<T>) =
        run(answer, after = false, call)

    private fun <T> run(answer: (ComputeRead<T>) -> Unit, after: Boolean, call: (SidecarCompute) -> ComputeRead<T>) {
        worker.executeOrDrop {
            val result = try {
                if (closed || !verified()) {
                    ComputeRead.Failed("")
                } else {
                    val read = call(sidecar.compute())
                    if (after && (closed || !verified())) ComputeRead.Failed("") else read
                }
            } catch (e: Throwable) {
                ComputeJson.refusalOfError(e.message)?.let { ComputeRead.Refused(it) } ?: ComputeRead.Failed("")
            }
            runCatching { answer(result) }
        }
    }

    private companion object {
        // Add credit goes through Stripe Checkout on every flavor; the stores' products are an owner step
        const val MARKET_STRIPE = "stripe"
    }
}
