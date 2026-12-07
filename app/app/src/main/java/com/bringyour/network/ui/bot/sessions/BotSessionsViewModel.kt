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
    private val owner = MutableStateFlow<BotSessionsOwner?>(null)
    private val reads = Channel<() -> Unit>(Channel.CONFLATED)

    internal val model = BotSessionsScreenModel(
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
            owner.collectLatest { source ->
                if (source == null) return@collectLatest
                combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges, source.state) {
                    _, _, _, _, _ -> Unit
                }.collect { model.synchronize() }
            }
        }
    }

    internal fun bind(source: BotSessionsOwner?) {
        model.bind(source)
        owner.value = source
    }

    internal fun unbind(source: BotSessionsOwner) {
        if (owner.value === source) bind(null)
    }

    override fun onCleared() {
        bind(null)
        reads.cancel()
    }
}
