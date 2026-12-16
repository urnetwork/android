package com.bringyour.network.ui.settings.disclosures

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal interface PersonalDisclosureSource {
    fun current(): Boolean
    fun review(): PersonalDisclosureReceipt
}

/** These operations retain the native review that produced this catalogue. */
internal class PersonalDisclosureReceipt(
    val catalogue: PersonalDisclosures,
    private val open: (PersonalDisclosure, () -> Boolean) -> Unit,
    private val acknowledge: (PersonalDisclosure, () -> Boolean) -> Unit,
) {
    fun apply(shown: PersonalDisclosure, acknowledgment: Boolean, active: () -> Boolean) {
        check(active() && catalogue.rows.any { it === shown } && shown.scope == "person")
        if (acknowledgment) {
            check(shown.canAcknowledge)
            acknowledge(shown, active)
        } else open(shown, active)
    }
}

// An already-dispatched JNI write may outlive its navigation entry. The next read must observe its outcome.
private val personalDisclosureOperations = Mutex()

internal sealed interface PersonalDisclosuresState {
    data class Host(val value: SidecarHostState) : PersonalDisclosuresState
    data object Loading : PersonalDisclosuresState
    data object Unavailable : PersonalDisclosuresState
    data class List(val catalogue: PersonalDisclosures) : PersonalDisclosuresState
    class Detail(
        val shown: PersonalDisclosure,
        val receipt: PersonalDisclosureReceipt,
        val opened: Boolean = false,
    ) : PersonalDisclosuresState
}

internal class PersonalDisclosuresModel(private val scope: CoroutineScope, private val worker: CoroutineDispatcher) {
    private var source: PersonalDisclosureSource? = null
    private var job: Job? = null
    private var owned by mutableStateOf<PersonalDisclosuresState>(PersonalDisclosuresState.Loading)
    val state: PersonalDisclosuresState get() = if (source?.current() == false) PersonalDisclosuresState.Unavailable else owned
    var busy by mutableStateOf(false)
        private set

    private class Page {
        @Volatile var current = true
    }
    private var page = Page()

    private fun retirePage() {
        page.current = false
        page = Page()
        job?.cancel()
        job = null
        busy = false
    }

    fun clear(next: PersonalDisclosuresState) {
        retirePage()
        source = null
        owned = next
    }

    fun attach(opened: PersonalDisclosureSource) {
        clear(PersonalDisclosuresState.Loading)
        source = opened
        reload()
    }

    fun reload() {
        retirePage()
        owned = PersonalDisclosuresState.Loading
        read { native, _ -> PersonalDisclosuresState.List(native.review().catalogue) }
    }

    fun select(row: PersonalDisclosure) {
        val listed = state as? PersonalDisclosuresState.List ?: return
        if (listed.catalogue.rows.none { it === row }) return
        retirePage()
        owned = PersonalDisclosuresState.Loading
        read { native, _ ->
            val fresh = native.review()
            val shown = fresh.match(listed.catalogue, row)
            if (shown == null) PersonalDisclosuresState.List(fresh.catalogue) else PersonalDisclosuresState.Detail(shown, fresh)
        }
    }

    fun back(): Boolean {
        if (state !is PersonalDisclosuresState.Detail) return false
        reload()
        return true
    }

    fun presented(row: PersonalDisclosure) = applyShown(row, acknowledge = false)
    fun acknowledge(row: PersonalDisclosure) = applyShown(row, acknowledge = true)

    private fun applyShown(row: PersonalDisclosure, acknowledge: Boolean) {
        val detail = state as? PersonalDisclosuresState.Detail ?: return
        if (busy || detail.shown !== row || detail.opened != acknowledge || acknowledge && !row.canAcknowledge) return
        read { native, active ->
            val before = native.review()
            val fresh = before.match(detail.receipt.catalogue, row)
                ?: return@read PersonalDisclosuresState.List(before.catalogue)
            if (acknowledge && !fresh.canAcknowledge) return@read PersonalDisclosuresState.Detail(fresh, before, true)
            try {
                detail.receipt.apply(row, acknowledge, active)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The native act may already have committed. Reconcile into a fresh list; another act needs a new review.
                check(active())
                return@read PersonalDisclosuresState.List(native.review().catalogue)
            }
            check(active())
            val after = native.review()
            val result = after.match(detail.receipt.catalogue, row) ?: return@read PersonalDisclosuresState.List(after.catalogue)
            if (acknowledge && !(result.covered && result.acknowledged >= result.version)) {
                return@read PersonalDisclosuresState.List(after.catalogue)
            }
            PersonalDisclosuresState.Detail(result, after, opened = true)
        }
    }

    private fun PersonalDisclosureReceipt.match(prior: PersonalDisclosures, shown: PersonalDisclosure): PersonalDisclosure? =
        if (catalogue.policyVersion == prior.policyVersion) catalogue.rows.singleOrNull { it.sameText(shown) } else null

    private fun read(block: (PersonalDisclosureSource, () -> Boolean) -> PersonalDisclosuresState) {
        val native = source ?: return
        val captured = page
        val active = { captured.current && native.current() }
        if (!active()) {
            owned = PersonalDisclosuresState.Unavailable
            return
        }
        busy = true
        job = scope.launch {
            try {
                val next = withContext(worker) {
                    personalDisclosureOperations.withLock {
                        check(active())
                        block(native, active).also { check(active()) }
                    }
                }
                if (active()) owned = next
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (captured.current) owned = PersonalDisclosuresState.Unavailable
            } finally {
                if (captured.current) busy = false
            }
        }
    }
}
