package com.bringyour.network.ui.settings.disclosures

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
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class PersonalDisclosuresViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val gate: SidecarAppGate,
) : ViewModel() {
    internal val model = PersonalDisclosuresModel(viewModelScope, Dispatchers.IO)
    private var requestedTag: String? = null
    private var actualTag: (() -> String)? = null
    private var opening: Job? = null
    private var admitted: NativePersonalDisclosures? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, gate.open, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collect { bind() }
        }
    }

    internal fun show(tag: String, currentTag: () -> String) {
        if (requestedTag != tag) hide()
        requestedTag = tag
        actualTag = currentTag
        bind()
    }

    internal fun refresh() {
        if (admitted?.current() == true) model.reload() else bind()
    }

    internal fun hide() {
        requestedTag = null
        actualTag = null
        retire()
        model.clear(PersonalDisclosuresState.Loading)
    }

    private fun retire() {
        admitted?.close()
        admitted = null
        opening?.cancel()
        opening = null
    }

    private fun bind() {
        val tag = requestedTag ?: return
        val language = actualTag ?: return
        if (admitted?.current() == true) return
        retire()
        val status = if (gate.open.value) host.state.value else SidecarHostState.Off
        if (!sidecarSurfaceRuns(status)) {
            model.clear(PersonalDisclosuresState.Host(status))
            return
        }
        val sidecar = access.sidecar.value
        if (sidecar == null) {
            model.clear(PersonalDisclosuresState.Unavailable)
            return
        }
        val signIn = access.teamSignIn(sidecar)
        if (signIn == null) {
            model.clear(PersonalDisclosuresState.Host(SidecarHostState.NotSignedIn))
            return
        }
        model.clear(PersonalDisclosuresState.Loading)
        fun ownerCurrent() = gate.open.value && sidecarSurfaceRuns(host.state.value) && access.sidecar.value === sidecar &&
            signIn.current && language().equals(tag, true)

        opening = viewModelScope.launch {
            try {
                val source = withContext(Dispatchers.IO) {
                    val api = signIn.api() ?: return@withContext null
                    val network = access.teamNetworkId(sidecar) ?: return@withContext null
                    val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
                    NativePersonalDisclosures(sidecar, api, network, enrollment, tag, ::ownerCurrent)
                }
                if (source == null || !source.current()) {
                    model.clear(PersonalDisclosuresState.Unavailable)
                    return@launch
                }
                admitted = source
                withContext(Dispatchers.IO) {
                    val subscription = source.observeNotice {
                        viewModelScope.launch {
                            if (admitted === source) {
                                retire()
                                model.clear(PersonalDisclosuresState.Host(SidecarHostState.NotSignedIn))
                            }
                        }
                    }
                    try {
                        withContext(Dispatchers.Main.immediate) {
                            if (admitted === source && source.current()) model.attach(source)
                            else if (admitted === source) model.clear(PersonalDisclosuresState.Unavailable)
                        }
                        awaitCancellation()
                    } finally {
                        withContext(NonCancellable) { runCatching { subscription.close() } }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isActive) {
                    admitted?.close()
                    model.clear(PersonalDisclosuresState.Unavailable)
                }
            }
        }
    }

    override fun onCleared() = hide()
}

internal class NativePersonalDisclosures(
    private val sidecar: Sidecar,
    private val api: Api,
    private val network: String,
    private val enrollment: SidecarMemberEnrollment,
    private val tag: String,
    private val owner: () -> Boolean,
) : PersonalDisclosureSource {
    @Volatile private var retired = false
    fun close() { retired = true }
    fun observeNotice(notify: () -> Unit) = checkNotNull(api.addAccountSignInRequiredListener {
        close()
        notify()
    })

    override fun current(): Boolean {
        if (!retired && owner() && enrollment.observationCurrent &&
            runCatching { !api.hasAccountSignInNotice() }.getOrDefault(false) && !retired) return true
        close()
        return false
    }

    private fun verify() {
        if (current() && enrollment.verifiedForRead() && current()) return
        close()
        error("Disclosure scope unavailable")
    }

    override fun review(): PersonalDisclosureReceipt {
        verify()
        val receipt = sidecar.openPersonalDisclosureReview(api, network, enrollment.expectedMemberId, enrollment.generation, tag)
        val catalogue = personalDisclosures(receipt.disclosures(), tag)
        verify()
        return PersonalDisclosureReceipt(catalogue,
            open = { shown, active ->
                verify()
                check(active())
                receipt.openShown(shown.id, shown.version, shown.revision, shown.locale)
                verify()
            },
            acknowledge = { shown, active ->
                verify()
                check(active())
                receipt.ackShown(shown.id, shown.version, shown.revision, shown.locale)
                verify()
            },
        )
    }
}
