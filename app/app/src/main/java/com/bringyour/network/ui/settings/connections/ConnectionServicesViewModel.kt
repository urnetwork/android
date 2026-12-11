package com.bringyour.network.ui.settings.connections

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers

@HiltViewModel
class ConnectionServicesViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    gate: SidecarAppGate,
) : ViewModel() {
    internal val route = ConnectionServicesRouteModel(
        scope = viewModelScope,
        worker = Dispatchers.IO,
        host = host.state,
        sidecars = access.sidecar,
        gateOpen = gate.open,
        signInChanges = access.teamSignInChanges,
        enrollmentChanges = access.memberEnrollmentChanges,
        captureAdmission = capture@{ sidecar ->
            val signIn = access.teamSignIn(sidecar)?.takeIf { it.current }
                ?: return@capture ConnectionServicesAdmission.SignedOut
            val api = signIn.api() ?: return@capture ConnectionServicesAdmission.SignedOut
            val enrollment = access.memberEnrollment(sidecar)
                ?: return@capture ConnectionServicesAdmission.MissingEnrollment
            ConnectionServicesAdmission.Admitted(
                signInCurrent = { signIn.current },
                enrollmentObserved = { enrollment.observationCurrent },
                hasAccountSignInNotice = api::hasAccountSignInNotice,
                verifiedForRead = enrollment::verifiedForRead,
                readCatalogue = { requestedTag -> sidecar.connections().servicesWithDisclosures(requestedTag) },
            )
        },
    )

    override fun onCleared() {
        route.hideChooser()
    }
}
