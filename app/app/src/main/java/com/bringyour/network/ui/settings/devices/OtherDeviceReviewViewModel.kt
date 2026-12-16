package com.bringyour.network.ui.settings.devices

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarOtherDeviceInventory
import com.bringyour.sdk.SidecarOtherDeviceInvalidationListener
import com.bringyour.sdk.SidecarOtherDeviceReader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the other-device route shows before and around its reader. */
internal sealed interface OtherDeviceOpening {
    data object Opening : OtherDeviceOpening
    data object Unavailable : OtherDeviceOpening
    class Open(val reader: OtherDeviceReader) : OtherDeviceOpening
}

/**
 * Opens one actor-bound native reader for the Settings entry: the app Sidecar the host holds, its sign-in's Api, the
 * network it was opened for and the observed member enrollment, with that Sidecar's own id as the expected acting
 * device. A change of any of them, the gate or the host ends the reader and opens a new one.
 */
@HiltViewModel
class OtherDeviceReviewViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val gate: SidecarAppGate,
) : ViewModel() {
    private val mutableOpening = MutableStateFlow<OtherDeviceOpening>(OtherDeviceOpening.Opening)
    internal val opening: StateFlow<OtherDeviceOpening> = mutableOpening.asStateFlow()
    private var opened: ActorBoundOtherDeviceReader? = null
    private var job: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, gate.open, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collect { bind() }
        }
    }

    /** Opens again after an unavailable opening or an ended reader. */
    internal fun retry() = bind()

    private fun retire() {
        opened?.end()
        opened = null
        job?.cancel()
        job = null
    }

    private fun bind() {
        if (opened?.sessionCurrent() == true) return
        retire()
        val sidecar = access.sidecar.value
        val status = if (gate.open.value) host.state.value else null
        if (status == null || !sidecarSurfaceRuns(status) || sidecar == null) {
            mutableOpening.value = OtherDeviceOpening.Unavailable
            return
        }
        val signIn = access.teamSignIn(sidecar)
        if (signIn == null) {
            mutableOpening.value = OtherDeviceOpening.Unavailable
            return
        }
        mutableOpening.value = OtherDeviceOpening.Opening
        job = viewModelScope.launch {
            val reader = try {
                withContext(Dispatchers.IO) {
                    val api = signIn.api() ?: return@withContext null
                    val network = access.teamNetworkId(sidecar) ?: return@withContext null
                    val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
                    val expected = sidecar.sidecarId?.idStr ?: return@withContext null
                    fun owner() = gate.open.value && sidecarSurfaceRuns(host.state.value) && access.sidecar.value === sidecar &&
                        signIn.current && enrollment.observationCurrent
                    if (!owner() || !enrollment.verifiedForRead()) return@withContext null
                    val native = sidecar.openOtherDeviceReader(api, network, enrollment.expectedMemberId, expected)
                    ActorBoundOtherDeviceReader.adopt(SdkOtherDeviceNative(native), expected, ::owner,
                        enrollment::verifiedForRead, Dispatchers.IO)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (reader == null || !reader.current) {
                reader?.end()
                mutableOpening.value = OtherDeviceOpening.Unavailable
                return@launch
            }
            opened = reader
            mutableOpening.value = OtherDeviceOpening.Open(reader)
        }
    }

    override fun onCleared() = retire()
}

/** Settings' other-device destination: the review over the reader [viewModel] opened, or its opening and retry. */
@Composable
internal fun OtherDeviceReviewRoute(viewModel: OtherDeviceReviewViewModel, onBack: () -> Unit) {
    val opening by viewModel.opening.collectAsState()
    when (val shown = opening) {
        is OtherDeviceOpening.Open -> OtherDeviceReviewScreen(shown.reader, onBack, viewModel::retry)
        OtherDeviceOpening.Opening -> OtherDeviceReviewScreen(null, onBack, viewModel::retry, opening = true)
        OtherDeviceOpening.Unavailable -> OtherDeviceReviewScreen(null, onBack, viewModel::retry)
    }
}

/** The gomobile reader behind [OtherDeviceNative]; each call blocks on the read worker. */
private class SdkOtherDeviceNative(private val reader: SidecarOtherDeviceReader) : OtherDeviceNative {
    override val actingId: String? get() = runCatching { reader.actingSidecarId?.idStr }.getOrNull()
    override val isActive: Boolean get() = runCatching { reader.isActive }.getOrDefault(false)

    override fun devices(): OtherDeviceOffer? {
        val inventory = reader.devices ?: return null
        val rows = inventory.devices?.copyDeviceRows() ?: return null
        return OtherDeviceOffer(inventory, rows)
    }

    override fun preview(offer: OtherDeviceOffer, targetId: String, reason: String, lostAtMillis: Long, sinceN: Long): DevicePreview? {
        val inventory = offer.handle as? SidecarOtherDeviceInventory ?: return null
        val review = reader.previewRevokeDevice(inventory, Sdk.parseId(targetId), reason, lostAtMillis, sinceN) ?: return null
        return review.plan?.copyDevicePreview()
    }

    override fun onEnded(ended: () -> Unit): AutoCloseable {
        val sub = reader.addInvalidationListener(SidecarOtherDeviceInvalidationListener { ended() })
        return AutoCloseable { sub?.close() }
    }

    override fun close() = reader.close()
}
