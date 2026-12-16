package com.bringyour.network.ui.settings.automaticapprovals

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal sealed interface AutomaticApprovalPage {
    data object Loading : AutomaticApprovalPage
    data class Unavailable(val notice: ApprovalEditNotice? = null) : AutomaticApprovalPage
    data class Overview(
        val mode: AutomaticApprovalMode,
        val policy: AutomaticApprovalSettings?,
        val notice: ApprovalEditNotice? = null,
    ) : AutomaticApprovalPage
    class Review(val proposal: AutomaticApprovalProposal) : AutomaticApprovalPage
    data object Saving : AutomaticApprovalPage
}

internal enum class ApprovalEditNotice { ReviewChanged, CheckResult }

// Native calls can outlive a navigation entry. A new entry's read waits for an already-dispatched save to finish.
private val automaticApprovalOperations = Mutex()

internal class AutomaticApprovalEditor(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
) {
    private val display = MutableStateFlow<AutomaticApprovalPage>(AutomaticApprovalPage.Loading)
    val page = display.asStateFlow()
    private var source: AutomaticApprovalSource? = null
    private var task: Job? = null

    fun clear(next: AutomaticApprovalPage = AutomaticApprovalPage.Loading) {
        task?.cancel()
        source = null
        display.value = next
    }

    fun attach(owner: AutomaticApprovalSource) {
        clear()
        source = owner
        refresh()
    }

    fun presented(collected: AutomaticApprovalPage): AutomaticApprovalPage = when {
        source?.current() == false -> AutomaticApprovalPage.Unavailable()
        // Lifecycle collection may still hold the previous value when a different owner attaches.
        collected !== display.value -> display.value
        else -> collected
    }

    fun refresh() {
        val owner = source ?: return
        if (display.value == AutomaticApprovalPage.Saving) return
        val notice = (display.value as? AutomaticApprovalPage.Unavailable)?.notice
        run(owner, AutomaticApprovalPage.Loading) { read(owner, notice) }
    }

    fun prepare(overview: AutomaticApprovalPage.Overview, target: AutomaticApprovalMode) {
        val owner = source ?: return
        if (display.value !== overview || !owner.current() || target == overview.mode ||
            (target == AutomaticApprovalMode.Auto && overview.policy == null)) return
        run(owner, AutomaticApprovalPage.Loading) {
            val proposal = attempt { owner.prepare(target) }
            if (proposal != null && proposal.view.prior == overview.mode && proposal.view.target == target) {
                AutomaticApprovalPage.Review(proposal)
            } else read(owner, ApprovalEditNotice.ReviewChanged)
        }
    }

    fun confirm(shown: AutomaticApprovalPage.Review) {
        val owner = source ?: return
        if (display.value !== shown || !shown.proposal.view.canSave || !owner.current()) return
        run(owner, AutomaticApprovalPage.Saving) {
            val context = currentCoroutineContext()
            val saved = attempt { shown.proposal.saveIfCurrent { context.isActive && owner.current() } }
            // Even an exception can follow a committed save. A new confirmation always starts with another read.
            context.ensureActive()
            read(owner, if (saved == null) ApprovalEditNotice.CheckResult else null)
        }
    }

    private fun run(
        owner: AutomaticApprovalSource,
        interim: AutomaticApprovalPage,
        action: suspend () -> AutomaticApprovalPage,
    ) {
        task?.cancel()
        display.value = interim
        task = scope.launch {
            val answer = withContext(worker) {
                automaticApprovalOperations.withLock {
                    if (owner.current()) action() else AutomaticApprovalPage.Unavailable()
                }
            }
            display.value = if (owner.current()) answer else AutomaticApprovalPage.Unavailable()
        }
    }

    private fun read(owner: AutomaticApprovalSource, notice: ApprovalEditNotice? = null): AutomaticApprovalPage {
        if (!owner.current()) return AutomaticApprovalPage.Unavailable(notice)
        val auto = attempt { owner.prepare(AutomaticApprovalMode.Auto).view }
        val disclosure = auto?.disclosure
        if (auto != null && disclosure != null && owner.current()) {
            val policy = AutomaticApprovalSettings(auto.prior, disclosure.version, disclosure.covered)
            return AutomaticApprovalPage.Overview(auto.prior, policy, notice)
        }
        // Ask is available on an eligible member device even when no current Auto policy can be read.
        if (!owner.current()) return AutomaticApprovalPage.Unavailable(notice)
        val ask = attempt { owner.prepare(AutomaticApprovalMode.Ask).view }
        if (ask != null && owner.current()) return AutomaticApprovalPage.Overview(ask.prior, null, notice)
        return AutomaticApprovalPage.Unavailable(notice)
    }

    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
