package com.bringyour.network.ui.bot.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@HiltViewModel
class BotSessionsViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) : ViewModel() {
    private val visit = MutableStateFlow<BotSessionsVisit?>(null)
    private val reads = Channel<() -> Unit>(Channel.CONFLATED)

    private val model = BotSessionsScreenModel(
        host = { host.state.value },
        foregroundSidecar = { access.sidecar.value },
        dispatch = { reads.trySend(it).isSuccess },
        post = { block -> viewModelScope.launch { block() } },
    )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (read in reads) read()
        }
        viewModelScope.launch {
            visit.collectLatest { bound ->
                val source = bound?.owner ?: return@collectLatest
                combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges, source.state) {
                    _, _, _, _, _ -> Unit
                }.collect { model.synchronize() }
            }
        }
    }

    internal fun bind(source: BotSessionsOwner): BotSessionsVisit =
        model.bind(source).also { visit.value = it }

    internal fun unbind(bound: BotSessionsVisit) {
        model.unbind(bound)
        if (visit.value === bound) visit.value = null
    }

    internal fun presentation(
        owner: BotSessionsOwner,
        bound: BotSessionsVisit?,
        onBack: () -> Unit,
    ): BotSessionsPresentation =
        model.presentation(owner, bound) {
            if (visit.value === bound) visit.value = null
            onBack()
        }

    override fun onCleared() {
        visit.value?.let(::unbind)
        reads.cancel()
    }
}
