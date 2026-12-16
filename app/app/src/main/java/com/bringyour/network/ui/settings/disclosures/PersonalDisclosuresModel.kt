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
    fun read(): PersonalDisclosures
    fun open(shown: PersonalDisclosure, active: () -> Boolean)
    fun acknowledge(shown: PersonalDisclosure, active: () -> Boolean)
}

// A dispatched JNI write can outlive this screen. A reopened screen must read after that write returns.
private val personalDisclosureOperations = Mutex()

internal sealed interface PersonalDisclosuresState {
    data class Host(val value: SidecarHostState) : PersonalDisclosuresState
    data object Loading : PersonalDisclosuresState
    data object Unavailable : PersonalDisclosuresState
    data class List(val catalogue: PersonalDisclosures) : PersonalDisclosuresState
    data class Detail(
        val shown: PersonalDisclosure,
        val policyVersion: ULong,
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
        read { native, _ -> PersonalDisclosuresState.List(native.read()) }
    }

    fun select(row: PersonalDisclosure) {
        val listed = state as? PersonalDisclosuresState.List ?: return
        if (listed.catalogue.rows.none { it === row }) return
        retirePage()
        owned = PersonalDisclosuresState.Loading
        read { native, _ ->
            val fresh = native.read()
            val shown = fresh.match(listed.catalogue.policyVersion, row)
            if (shown == null) PersonalDisclosuresState.List(fresh)
            else PersonalDisclosuresState.Detail(shown, fresh.policyVersion)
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
            val before = native.read()
            val fresh = before.match(detail.policyVersion, row) ?: return@read PersonalDisclosuresState.List(before)
            if (acknowledge && !fresh.canAcknowledge) {
                return@read PersonalDisclosuresState.Detail(fresh, before.policyVersion, opened = true)
            }
            check(active())
            try {
                if (acknowledge) native.acknowledge(row, active) else native.open(row, active)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The act may already have committed. Read once and require another review before any further act.
                check(active())
                return@read PersonalDisclosuresState.List(native.read())
            }
            check(active())
            val after = native.read()
            val result = after.match(detail.policyVersion, row) ?: return@read PersonalDisclosuresState.List(after)
            if (acknowledge) check(result.covered && result.acknowledged >= result.version)
            PersonalDisclosuresState.Detail(result, after.policyVersion, opened = true)
        }
    }

    private fun PersonalDisclosures.match(expectedPolicy: ULong, shown: PersonalDisclosure): PersonalDisclosure? =
        if (policyVersion == expectedPolicy) rows.singleOrNull { it.sameText(shown) } else null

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
