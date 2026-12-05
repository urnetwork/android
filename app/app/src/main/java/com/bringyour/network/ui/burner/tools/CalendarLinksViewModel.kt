package com.bringyour.network.ui.burner.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class CalendarLinksViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    internal val model = CalendarLinksScreenModel(post = { block -> viewModelScope.launch { block() } })
    private var controller: SdkCalendarLinksController? = null
    private val reads = Channel<() -> Unit>(Channel.CONFLATED)
    private val launch = MutableStateFlow<BurnerMailToolsLaunch?>(null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (read in reads) read()
        }
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges, launch) {
                _, _, _, _, _ -> Unit
            }
                .collectLatest { syncSource() }
        }
    }

    override fun onCleared() {
        model.hide()
        reads.close()
    }

    internal fun show(fromBurner: BurnerMailToolsLaunch?) {
        if (launch.value !== fromBurner) {
            model.hide()
            controller = null
            model.setSource(SidecarHostState.Starting, null)
            launch.value = fromBurner
        }
        model.show()
    }

    private suspend fun syncSource() {
        val origin = launch.value
        val sidecar = access.sidecar.value
        val currentHost = host.state.value
        val retained = controller?.takeIf { it.sidecar === sidecar && it.current }
        if (retained != null || sidecar == null || !sidecarSurfaceRuns(currentHost)) {
            controller = retained
            model.setSource(currentHost, retained)
            return
        }
        if (origin != null) {
            val captured = origin.takeIf { it.sidecar === sidecar && it.current }
            val source = captured?.let { SdkCalendarLinksController(sidecar, it.enrollment, it) }
            controller = source
            model.setSource(currentHost, source)
            return
        }

        val unavailable = if (access.teamSignIn(sidecar)?.current == true) {
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE)
        } else {
            SidecarHostState.NotSignedIn
        }
        controller = null
        model.setSource(unavailable, null)
        val enrollment = withContext(Dispatchers.IO) { access.memberEnrollment(sidecar) }
        if (launch.value != null || access.sidecar.value !== sidecar ||
            host.state.value != currentHost || enrollment?.current != true
        ) return
        val source = SdkCalendarLinksController(sidecar, enrollment, null)
        controller = source
        model.setSource(currentHost, source)
    }

    private inner class SdkCalendarLinksController(
        val sidecar: Sidecar,
        private val enrollment: SidecarMemberEnrollment,
        private val origin: BurnerMailToolsLaunch?,
    ) : CalendarLinksController {
        override val current: Boolean
            get() = access.sidecar.value === sidecar && enrollment.current && launch.value === origin &&
                (origin == null || origin.current)

        override val runnable: Boolean get() = current && sidecarSurfaceRuns(host.state.value)

        override fun read(request: CalendarLinksRequest, answer: (CalendarLinksRead) -> Unit) {
            reads.trySend(runRead@{
                if (!request.active) return@runRead
                if (!runnable || !enrollment.verifiedForRead()) {
                    answer(CalendarLinksRead.Refused)
                    return@runRead
                }
                if (!request.active) return@runRead
                val result = try {
                    decodeCalendarLinks(sidecar.calendar().linksForMember(enrollment.expectedMemberId))
                } catch (_: Exception) {
                    CalendarLinksRead.Failed
                }
                if (request.active) {
                    answer(if (runnable && enrollment.verifiedForRead()) result else CalendarLinksRead.Refused)
                }
            })
        }
    }
}
