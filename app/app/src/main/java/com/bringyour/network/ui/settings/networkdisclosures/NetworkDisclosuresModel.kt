package com.bringyour.network.ui.settings.networkdisclosures

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class NetworkDisclosureSettings(val refreshMillis: Long = 5_000)

internal interface NetworkDisclosureSource {
    fun current(): Boolean
    fun open(locale: String): NetworkDisclosureReview
}

internal interface NetworkDisclosureReview {
    val policy: NetworkDisclosurePolicy
    fun stillCurrent(): Boolean
    fun acknowledge(shown: NetworkDisclosure, active: () -> Boolean): NetworkDisclosureOutcome
}

internal enum class NetworkDisclosureOutcome { Saved, Refused, Uncertain }

internal sealed interface NetworkDisclosuresState {
    data object Loading : NetworkDisclosuresState
    data object Unavailable : NetworkDisclosuresState
    class ListPage(val policy: NetworkDisclosurePolicy) : NetworkDisclosuresState
    class Detail(val list: ListPage, val shown: NetworkDisclosure, val confirming: Boolean = false) : NetworkDisclosuresState
    data object Saving : NetworkDisclosuresState
    class Result(val outcome: NetworkDisclosureOutcome) : NetworkDisclosuresState
}

// Serialize Settings reads with a possible in-flight acknowledgment from a previously closed route.
internal val networkDisclosureWork = Mutex()

// UI transitions run on the screen coroutine scope. Native work runs on the supplied worker.
internal class NetworkDisclosuresModel(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
    private val source: NetworkDisclosureSource,
    private val locale: String,
    private val screenCurrent: () -> Boolean,
) {
    private val retired = AtomicBoolean(false)
    private val mutableState = MutableStateFlow<NetworkDisclosuresState>(NetworkDisclosuresState.Loading)
    val state = mutableState.asStateFlow()
    private var review: NetworkDisclosureReview? = null
    private var readPending = false
    private var revalidation: Job? = null

    private fun current() = !retired.get() && screenCurrent() && source.current() && !retired.get()

    fun retire() {
        retired.set(true)
        review = null
        mutableState.value = NetworkDisclosuresState.Unavailable
    }

    fun refresh() {
        if (!current()) return retire()
        if (readPending || state.value == NetworkDisclosuresState.Saving) return
        readPending = true
        review = null
        mutableState.value = NetworkDisclosuresState.Loading
        scope.launch {
            val opened = try {
                withContext(worker) { networkDisclosureWork.withLock { if (current()) source.open(locale) else null } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            readPending = false
            if (!current()) return@launch retire()
            review = opened
            mutableState.value = opened?.let { NetworkDisclosuresState.ListPage(it.policy) } ?: NetworkDisclosuresState.Unavailable
        }
    }

    fun select(list: NetworkDisclosuresState.ListPage, row: NetworkDisclosure) {
        if (!current()) return retire()
        if (list.policy.disclosures.any { it === row }) withCurrentReview(list) {
            mutableState.value = NetworkDisclosuresState.Detail(list, row)
        }
    }

    fun back(): Boolean {
        if (!current()) {
            retire()
            return false
        }
        val detail = state.value as? NetworkDisclosuresState.Detail ?: return false
        mutableState.value = if (detail.confirming) NetworkDisclosuresState.Detail(detail.list, detail.shown) else detail.list
        return true
    }

    fun requestConfirmation(detail: NetworkDisclosuresState.Detail) {
        if (!current()) return retire()
        if (!detail.confirming && !detail.shown.acknowledged) withCurrentReview(detail) {
            mutableState.value = NetworkDisclosuresState.Detail(detail.list, detail.shown, confirming = true)
        }
    }

    fun revalidate() {
        if (!current()) return retire()
        if (revalidation?.isActive != true) revalidation = withCurrentReview(state.value) {}
    }

    // A pinned native review may lose its writer, standing or policy while the page is idle.
    // Only the exact page that scheduled this check may consume its result.
    private fun withCurrentReview(page: NetworkDisclosuresState, action: () -> Unit): Job? {
        val opened = review ?: return null
        if (page !== state.value) return null
        return scope.launch {
            val valid = withContext(worker) {
                networkDisclosureWork.withLock {
                    try { current() && opened.stillCurrent() } catch (_: Exception) { false }
                }
            }
            if (!current()) return@launch retire()
            if (review !== opened || state.value !== page) return@launch
            if (valid) action() else {
                review = null
                mutableState.value = NetworkDisclosuresState.Unavailable
            }
        }
    }

    fun confirm(detail: NetworkDisclosuresState.Detail) {
        if (!current()) return retire()
        if (state.value !== detail || !detail.confirming || detail.shown.acknowledged) return
        val opened = review ?: return
        if (opened.policy !== detail.list.policy) return
        review = null
        mutableState.value = NetworkDisclosuresState.Saving
        scope.launch {
            val outcome = withContext(worker) {
                networkDisclosureWork.withLock {
                    val verified = try { current() && opened.stillCurrent() && current() } catch (_: Exception) { false }
                    if (!verified) NetworkDisclosureOutcome.Refused else try {
                        opened.acknowledge(detail.shown, ::current)
                    } catch (_: Exception) {
                        NetworkDisclosureOutcome.Uncertain
                    }
                }
            }
            if (!current()) return@launch retire()
            mutableState.value = NetworkDisclosuresState.Result(outcome)
        }
    }
}

// Gomobile exposes Go errors as Exception messages. Only known pre-publication refusals are definite.
// Any other failure after calling ackShown requires reading the signed network state again.
internal fun networkDisclosureFailure(message: String?): NetworkDisclosureOutcome {
    val refused = "the network's acknowledgment of a disclosure is made only by an Owner's or Admin's own act on an approval-capable device that runs the network's config writer, never through MCP, a hook, a harness, a run or a server"
    val uncovered = "the network's acknowledgment covers web search, inference, listeners:publish and support:urnetwork alone"
    return if (message?.startsWith("disclosure_changed: ") == true || message == refused ||
        message?.startsWith("$refused: ") == true || message == uncovered || message?.startsWith("$uncovered: ") == true ||
        message == "the acknowledgment would change the network's rows, so it was not saved") {
        NetworkDisclosureOutcome.Refused
    } else NetworkDisclosureOutcome.Uncertain
}
