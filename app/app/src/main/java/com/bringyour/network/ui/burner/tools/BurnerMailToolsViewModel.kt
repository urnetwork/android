package com.bringyour.network.ui.burner.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.burner.BurnerAddressKind
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerMailPlace
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarMailBookListener
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class BurnerMailToolsTarget(val place: BurnerMailPlace.Inbox, val memberId: String)

/** The verified target and the identity of the Book read that supplied it. */
internal data class BurnerMailToolsOrigin(val target: BurnerMailToolsTarget, val bookRead: Any)

internal class BurnerMailToolsOffer(
    val origin: BurnerMailToolsOrigin,
    val sidecar: Sidecar,
    val enrollment: SidecarMemberEnrollment,
)

/** Only the offer the menu displayed can authorize that menu's action. */
internal fun <T : Any> currentMailToolsOffer(offered: T, current: T?): T? =
    offered.takeIf { it === current }

/** Verify the particular inbox and the member that Book used to describe it. */
internal fun burnerMailToolsTarget(place: BurnerMailPlace.Inbox, book: BurnerBook): BurnerMailToolsTarget? {
    if (place.address.isBlank() || BurnerBookPart.PEOPLE in book.unavailable) return null
    val me = book.people.singleOrNull { it.me }?.takeIf { it.memberId.isNotBlank() } ?: return null
    val available = if (place.groupScoped) {
        place.matchesGroup(book) && book.groups.singleOrNull {
            it.address.equals(place.address, ignoreCase = true) && it.repoId.equals(place.groupRepoId, ignoreCase = true)
        }?.let { group ->
            group.manages || group.members.any { it.me && it.memberId == me.memberId }
        } == true
    } else {
        BurnerBookPart.ADDRESSES !in book.unavailable && book.addresses.singleOrNull {
            it.address.equals(place.address, ignoreCase = true)
        }?.let { it.mine || (it.kind == BurnerAddressKind.ADMIN && me.ownerOrAdmin) } == true
    }
    return if (available) BurnerMailToolsTarget(place, me.memberId) else null
}

/** Belongs to the list's exact in-memory sign-in and never follows a replacement. */
internal class BurnerMailToolsLaunch(
    val target: BurnerMailToolsTarget,
    val sidecar: Sidecar,
    val enrollment: SidecarMemberEnrollment,
) {
    val id: String = UUID.randomUUID().toString()
    private val live = AtomicBoolean(true)

    val current: Boolean get() = live.get() && enrollment.current

    fun retire() {
        live.set(false)
    }
}

internal enum class BurnerMailToolsStatus { Checking, Available, Unavailable }

/** A Book change retires the exact check even if its prior result is about to arrive. */
internal class BurnerMailToolsReview(
    private val target: BurnerMailToolsTarget,
    private val current: () -> Boolean,
) {
    class Check(val status: BurnerMailToolsStatus, val openCalendars: (() -> Unit)? = null)

    private val latest = MutableStateFlow(Check(BurnerMailToolsStatus.Checking))
    val state = latest.asStateFlow()

    fun invalidate() {
        latest.value = Check(BurnerMailToolsStatus.Checking)
    }

    fun complete(check: Check, book: BurnerBook?): Check? {
        val matches = book != null && burnerMailToolsTarget(target.place, book) == target
        val answer = Check(
            if (matches && current()) BurnerMailToolsStatus.Available else BurnerMailToolsStatus.Unavailable,
        )
        return answer.takeIf { latest.compareAndSet(check, answer) }
    }

    fun allows(check: Check): Boolean =
        check.status == BurnerMailToolsStatus.Available && latest.value === check && current()

    fun requestCalendars(presented: Check, open: () -> Unit): Boolean =
        allows(presented) && latest.compareAndSet(presented, Check(BurnerMailToolsStatus.Checking, open))

    fun openIfAllowed(request: Check, completed: Check) {
        if (allows(completed)) request.openCalendars?.invoke()
    }
}

@HiltViewModel
class BurnerMailToolsViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) : ViewModel() {
    private class Visible(val launch: BurnerMailToolsLaunch)

    private class Watch(
        val launch: BurnerMailToolsLaunch,
        val current: () -> Boolean,
    ) {
        val review = BurnerMailToolsReview(launch.target, current)
        val changes = Channel<Unit>(Channel.CONFLATED)
        fun refresh() {
            review.invalidate()
            changes.trySend(Unit)
        }
    }

    private val visible = MutableStateFlow<Visible?>(null)
    private var watch: Watch? = null
    private val activeReview = MutableStateFlow<BurnerMailToolsReview?>(null)
    internal val review = activeReview.asStateFlow()

    init {
        viewModelScope.launch {
            combine(visible, host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) {
                shown, _, _, _, _ -> shown
            }.collectLatest { shown ->
                if (shown == null) return@collectLatest
                val launch = shown.launch
                val active = Watch(launch) {
                    visible.value === shown && launch.current && access.sidecar.value === launch.sidecar &&
                        sidecarSurfaceRuns(host.state.value)
                }
                watch = active
                activeReview.value = active.review
                try {
                    withContext(Dispatchers.IO) { watchBook(active) }
                } finally {
                    watch = null
                }
            }
        }
    }

    internal fun show(launch: BurnerMailToolsLaunch?) {
        visible.value = launch?.let(::Visible)
    }

    internal fun hide() {
        visible.value = null
        activeReview.value = null
    }

    internal fun openCalendars(
        review: BurnerMailToolsReview,
        presented: BurnerMailToolsReview.Check,
        open: () -> Unit,
    ) {
        val active = watch ?: return
        if (active.review === review && review.requestCalendars(presented, open)) {
            // The fresh read belongs to this tap and a Book invalidation retires it.
            active.changes.trySend(Unit)
        }
    }

    private suspend fun watchBook(active: Watch) {
        val launch = active.launch
        val book = if (active.current() && launch.enrollment.verifiedForRead()) {
            runCatching { launch.sidecar.mail?.book() }.getOrNull()
        } else {
            null
        }
        if (book == null) {
            active.review.complete(active.review.state.value, null)
            return
        }
        val sub = runCatching { book.addListener(SidecarMailBookListener { active.refresh() }) }.getOrNull()
        if (sub == null) {
            active.review.complete(active.review.state.value, null)
            return
        }
        try {
            active.refresh()
            for (ignored in active.changes) {
                val check = active.review.state.value
                if (!active.current()) {
                    active.review.complete(check, null)
                    break
                }
                val answer = if (launch.enrollment.verifiedForRead()) {
                    try {
                        (BurnerJson.book(book.state()) as? BurnerRead.Ok)?.value
                            ?.takeIf { launch.enrollment.verifiedForRead() }
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }
                val completed = active.review.complete(check, answer) ?: continue
                if (check.openCalendars != null) {
                    withContext(Dispatchers.Main) {
                        if (watch === active) active.review.openIfAllowed(check, completed)
                    }
                }
            }
        } finally {
            active.changes.close()
            runCatching { sub.close() }
        }
    }
}
