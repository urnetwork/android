package com.bringyour.network.ui.settings.automaticapprovals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class AutomaticApprovalsViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val gate: SidecarAppGate,
) : ViewModel() {
    internal val editor = AutomaticApprovalEditor(viewModelScope, Dispatchers.IO)
    private val blocked = MutableStateFlow<SidecarHostState?>(null)
    internal val hostStatus = blocked.asStateFlow()
    private var requestedLocale: String? = null
    private var deviceLocale: (() -> String)? = null
    private var opening: Job? = null
    private var observing: Job? = null
    private var source: SdkAutomaticApprovalSource? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, gate.open, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collect { bind() }
        }
    }

    internal fun show(locale: String, currentLocale: () -> String) {
        if (requestedLocale != locale) hide()
        requestedLocale = locale
        deviceLocale = currentLocale
        bind()
    }

    internal fun hide() {
        requestedLocale = null
        deviceLocale = null
        retire()
    }

    private fun retire() {
        source?.close()
        source = null
        opening?.cancel()
        observing?.cancel()
        editor.clear()
        blocked.value = null
    }

    internal fun refresh() {
        if (source?.current() == true) editor.refresh() else bind()
    }

    private fun bind() {
        val locale = requestedLocale ?: return
        val currentLocale = deviceLocale ?: return
        if (source?.current() == true) return
        retire()
        val status = if (gate.open.value) host.state.value else SidecarHostState.Off
        if (!sidecarSurfaceRuns(status)) {
            blocked.value = status
            return
        }
        val sidecar = access.sidecar.value
        if (sidecar == null) {
            editor.clear(AutomaticApprovalPage.Unavailable())
            return
        }
        val signIn = access.teamSignIn(sidecar)
        if (signIn == null) {
            blocked.value = SidecarHostState.NotSignedIn
            return
        }
        fun ownerCurrent() = gate.open.value && sidecarSurfaceRuns(host.state.value) && access.sidecar.value === sidecar &&
            signIn.current && locale.equals(currentLocale(), true)

        opening = viewModelScope.launch {
            val bound = try {
                withContext(Dispatchers.IO) {
                    val api = signIn.api() ?: return@withContext null
                    val network = access.teamNetworkId(sidecar) ?: return@withContext null
                    val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
                    SdkAutomaticApprovalSource(sidecar, api, network, enrollment, locale, ::ownerCurrent)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (bound != null && bound.current()) {
                source = bound
                observing = viewModelScope.launch(Dispatchers.IO) observer@{
                    val subscription = try {
                        bound.observeNotice {
                            viewModelScope.launch {
                                if (source === bound) {
                                    retire()
                                    blocked.value = SidecarHostState.NotSignedIn
                                }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        bound.close()
                        withContext(Dispatchers.Main.immediate) {
                            if (source === bound) editor.clear(AutomaticApprovalPage.Unavailable())
                        }
                        return@observer
                    }
                    try {
                        withContext(Dispatchers.Main.immediate) {
                            if (source === bound && bound.current()) editor.attach(bound)
                            else if (source === bound) editor.clear(AutomaticApprovalPage.Unavailable())
                        }
                        awaitCancellation()
                    } finally {
                        withContext(NonCancellable) { runCatching { subscription.close() } }
                    }
                }
            } else editor.clear(AutomaticApprovalPage.Unavailable())
        }
    }

    override fun onCleared() = hide()
}

private class SdkAutomaticApprovalSource(
    private val sidecar: Sidecar,
    private val api: Api,
    private val network: String,
    private val enrollment: SidecarMemberEnrollment,
    private val locale: String,
    private val owner: () -> Boolean,
) : AutomaticApprovalSource {
    @Volatile private var closed = false
    fun close() { closed = true }
    fun observeNotice(retire: () -> Unit) = checkNotNull(api.addAccountSignInRequiredListener {
        close()
        retire()
    })

    override fun current(): Boolean {
        if (!closed && owner() && enrollment.observationCurrent &&
            runCatching { !api.hasAccountSignInNotice() }.getOrDefault(false) && !closed) return true
        close()
        return false
    }

    private fun verified() = current() && enrollment.verifiedForRead() && current()

    override fun prepare(mode: AutomaticApprovalMode): AutomaticApprovalProposal {
        check(verified())
        val token = sidecar.reviewAutoApprovalSettings(api, network, enrollment.expectedMemberId, mode.wire, locale)
        val wire = token.getSettingsJson()
        val view = automaticApprovalReview(wire, mode, locale)
        check(verified())
        return AutomaticApprovalProposal(view) { active ->
            check(active() && verified() && token.getSettingsJson() == wire && active())
            sidecar.setAutoApprovalSettingsIfCurrent(token)
        }
    }
}
