package com.bringyour.network.ui.burner.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarTeamListener
import com.bringyour.sdk.SidecarMail
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.resume

/** The screen holds a visit in memory only. No route, saved state or log contains mailbox contents. */
internal class BurnerMailVisit(
    private val sidecar: Sidecar,
    private val enrollment: SidecarMemberEnrollment,
    private val signIn: SidecarSignInBinding<Api>,
    private val signedIn: () -> Boolean,
) {
    val recordSettings = BurnerRecordSettings.default()
    val memberId get() = enrollment.expectedMemberId
    fun current() = signedIn() && enrollment.observationCurrent

    /** Check the bound identity before each native call and before accepting any later answer. */
    private suspend fun <T : Any> bound(block: suspend () -> T?): T? = withContext(Dispatchers.IO) {
        try {
            if (!current() || !enrollment.verifiedForRead()) return@withContext null
            block()?.takeIf { current() && enrollment.verifiedForRead() && current() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    suspend fun <T : Any> call(block: suspend (SidecarMail) -> T?): T? = bound {
        val mail = sidecar.mail ?: return@bound null
        if (current()) block(mail) else null
    }

    suspend fun book(): BurnerBook? = call { mail ->
        (BurnerJson.book(mail.book().state()) as? BurnerRead.Ok)?.value?.takeIf { book ->
            BurnerBookPart.PEOPLE !in book.unavailable && book.people.singleOrNull { it.me }?.memberId == memberId
        }
    }

    suspend fun canChangeMailDomain() = book()?.people?.singleOrNull { it.me }?.let {
        mayChangeMailDomain(it.role, enrollment.personal)
    } == true

    suspend fun domain(request: String, visible: () -> Boolean = { true }): String? {
        val me = book()?.people?.singleOrNull { it.me && it.ownerOrAdmin } ?: return null
        if (!mayChangeMailDomain(me.role, enrollment.personal)) return null
        return call {
            val api = signIn.api() ?: return@call null
            val team = sidecar.team()
            team.setApi(api)
            if (!current() || !enrollment.verifiedForRead() || !visible()) return@call null
            if (enrollment.personal) team.changePersonalMailDomain(me.memberId, request)
            else team.changeMailDomain(me.memberId, request)
        }
    }

    /** TM9 reads only verified records of the same signed-in administrator. Never retain the full Team answer. */
    suspend fun proofs(): Map<String, DomainProof>? = bound {
        val api = signIn.api() ?: return@bound null
        val team = sidecar.team()
        val ready = Channel<Unit>(Channel.CONFLATED)
        val sub = team.addListener(SidecarTeamListener { ready.trySend(Unit) }) ?: return@bound null
        try {
            team.setApi(api)
            ready.trySend(Unit)
            withTimeoutOrNull(recordSettings.proofWaitMillis) {
                var result: Map<String, DomainProof>? = null
                while (result == null && current()) {
                    ready.receive()
                    if (!current() || !enrollment.verifiedForRead()) break
                    result = verifiedDomains(team.state(), memberId)
                }
                result
            }
        } finally {
            ready.close()
            runCatching { sub.close() }
        }
    }
}

/** Native callbacks arrive on a worker. A closed view cannot claim the answer. */
internal suspend fun <T> mailReply(start: ((T?, Exception?) -> Unit) -> Unit): T? =
    suspendCancellableCoroutine { reply ->
        start { answer, error ->
            if (reply.isActive) reply.resume(answer.takeIf { error == null })
        }
    }

@HiltViewModel
internal class BurnerMailVisitModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    gate: SidecarAppGate,
) : ViewModel() {
    private val active = MutableStateFlow<BurnerMailVisit?>(null)
    val visit = active.asStateFlow()

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges, gate.open) {
                _, _, _, _, _ -> Unit
            }.collectLatest {
                active.value = null
                val sidecar = access.sidecar.value ?: return@collectLatest
                val signIn = access.teamSignIn(sidecar) ?: return@collectLatest
                fun current() = gate.open.value && access.sidecar.value === sidecar && signIn.current &&
                    sidecarSurfaceRuns(host.state.value)
                if (!current()) return@collectLatest
                val enrollment = withContext(Dispatchers.IO) { access.memberEnrollment(sidecar) } ?: return@collectLatest
                val next = BurnerMailVisit(sidecar, enrollment, signIn, ::current)
                if (next.current()) active.value = next
            }
        }
    }
}

@Composable
internal fun burnerMailVisit(model: BurnerMailVisitModel = hiltViewModel()): BurnerMailVisit? {
    val visit by model.visit.collectAsStateWithLifecycle()
    return visit?.takeIf { it.current() }
}
