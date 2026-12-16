package com.bringyour.network.ui.settings.disclosures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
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
        opening = viewModelScope.launch {
            try {
                val enrollment = withContext(Dispatchers.IO) { access.memberEnrollment(sidecar) }
                if (enrollment == null) {
                    model.clear(PersonalDisclosuresState.Unavailable)
                    return@launch
                }
                val source = NativePersonalDisclosures(sidecar, enrollment, tag,
                    owner = {
                        gate.open.value && sidecarSurfaceRuns(host.state.value) && access.sidecar.value === sidecar &&
                            signIn.current && language().equals(tag, true)
                    },
                )
                if (source.current()) {
                    admitted = source
                    model.attach(source)
                } else model.clear(PersonalDisclosuresState.Unavailable)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                model.clear(PersonalDisclosuresState.Unavailable)
            }
        }
    }

    override fun onCleared() = hide()
}

private class NativePersonalDisclosures(
    private val sidecar: Sidecar,
    private val enrollment: SidecarMemberEnrollment,
    private val tag: String,
    private val owner: () -> Boolean,
) : PersonalDisclosureSource {
    @Volatile private var retired = false
    fun close() { retired = true }
    override fun current() = !retired && owner() && enrollment.observationCurrent && !retired

    private fun verify() {
        if (current() && enrollment.verifiedForRead() && current()) return
        close()
        error("Disclosure scope unavailable")
    }

    override fun read(): PersonalDisclosures {
        verify()
        sidecar.setDisclosureLocale(tag)
        verify()
        val answer = personalDisclosures(sidecar.disclosures(), tag)
        verify()
        return answer
    }

    override fun open(shown: PersonalDisclosure, active: () -> Boolean) {
        verify()
        check(active() && shown.scope == "person")
        sidecar.openDisclosureShown(shown.id, shown.version, shown.revision, shown.locale)
        verify()
    }

    override fun acknowledge(shown: PersonalDisclosure, active: () -> Boolean) {
        verify()
        check(active() && shown.canAcknowledge)
        sidecar.ackDisclosureShown(shown.id, shown.version, shown.revision, shown.locale)
        verify()
    }
}
