package com.bringyour.network.ui.burner.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.search.BurnerSearchWords
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
internal class BurnerIndexerStatusViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    private val visible = MutableStateFlow(false)
    private val currentStatus = MutableStateFlow<BurnerIndexerStatus>(BurnerIndexerStatus.Idle)
    val status = currentStatus.asStateFlow()

    private var reader: Job? = null
    private var activeRead: Any? = null
    private var standingOwner: SidecarMemberEnrollment? = null

    init {
        viewModelScope.launch {
            combine(visible, host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collect { read() }
        }
    }

    fun show() {
        visible.value = true
    }

    fun hide() {
        visible.value = false
        activeRead = null
        standingOwner = null
        reader?.cancel()
        currentStatus.value = BurnerIndexerStatus.Idle
    }

    fun retry() {
        if (visible.value && reader?.isActive != true) read(keepStanding = true)
    }

    private fun read(keepStanding: Boolean = false) {
        reader?.cancel()
        activeRead = null
        val previousOwner = standingOwner.takeIf { keepStanding }
        standingOwner = null
        if (!visible.value) return
        val hostState = host.state.value
        if (!sidecarSurfaceRuns(hostState)) {
            currentStatus.value = BurnerIndexerStatus.Host(hostState)
            return
        }
        val sidecar = access.sidecar.value
        if (sidecar == null) {
            currentStatus.value = BurnerIndexerStatus.Unavailable
            return
        }
        val signIn = access.teamSignIn(sidecar)
        if (signIn == null) {
            currentStatus.value = BurnerIndexerStatus.Host(SidecarHostState.NotSignedIn)
            return
        }
        fun ownerCurrent(): Boolean = visible.value && access.sidecar.value === sidecar &&
            host.state.value == hostState && signIn.current

        fun scopeCurrent(enrollment: SidecarMemberEnrollment): Boolean =
            ownerCurrent() && enrollment.observationCurrent

        val request = Any()
        activeRead = request
        val previousStatus = currentStatus.value
        if (previousOwner == null || !scopeCurrent(previousOwner)) {
            currentStatus.value = BurnerIndexerStatus.Loading
        }
        reader = viewModelScope.launch {
            if (previousOwner != null) {
                val sameOwner = withContext(Dispatchers.IO) {
                    scopeCurrent(previousOwner) && previousOwner.verifiedForRead() && scopeCurrent(previousOwner)
                }
                if (!isActive || activeRead !== request) return@launch
                if (!ownerCurrent()) {
                    currentStatus.value = BurnerIndexerStatus.Unavailable
                    return@launch
                }
                currentStatus.value = pendingBurnerIndexerStatus(
                    previousStatus,
                    sameOwnerRetry = sameOwner && scopeCurrent(previousOwner),
                )
            }
            val result = withContext(Dispatchers.IO) {
                if (!ownerCurrent()) return@withContext null
                val enrollment = access.memberEnrollment(sidecar) ?: return@withContext null
                fun enrolled(): Boolean = isActive && scopeCurrent(enrollment) &&
                    enrollment.verifiedForRead() && scopeCurrent(enrollment)

                val snapshot = readBurnerIndexerStatus(
                    current = ::enrolled,
                    readMailStanding = {
                        sidecar.mail?.let { mail ->
                            (BurnerJson.status(mail.inbox().status()) as? BurnerRead.Ok)?.value?.mailIndexer
                        }
                    },
                    readSearchIndexers = { searchIndexers(sidecar) },
                )
                if (enrolled()) enrollment to snapshot else null
            }
            // Check the host's latest observation even if the collector has not seen it yet.
            if (!isActive || activeRead !== request) return@launch
            currentStatus.value = if (result != null && scopeCurrent(result.first)) {
                val (enrollment, snapshot) = result
                if (snapshot is BurnerIndexerStatus.Standing) standingOwner = enrollment
                snapshot
            } else {
                BurnerIndexerStatus.Unavailable
            }
        }
    }

    override fun onCleared() {
        hide()
    }
}

private fun searchIndexers(sidecar: Sidecar): List<BurnerSearchIndexerStatus> {
    val indexers = sidecar.search?.indexers ?: return emptyList()
    return (0L until indexers.len()).mapNotNull { index ->
        val indexer = indexers.get(index) ?: return@mapNotNull null
        BurnerSearchIndexerStatus(
            id = indexer.sidecarId?.idStr.orEmpty(),
            name = indexer.name.orEmpty(),
            state = BurnerSearchWords.indexerState(indexer.state),
        )
    }
}
