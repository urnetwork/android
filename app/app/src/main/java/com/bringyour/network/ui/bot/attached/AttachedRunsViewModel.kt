package com.bringyour.network.ui.bot.attached

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.SidecarHarnessRunsListener
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class AttachPage(
    val owner: Any,
    val rows: AttachedRuns,
    val current: () -> Boolean,
    val sent: String? = null,
    val matches: List<String> = emptyList(),
    val answered: Set<String> = emptySet(),
    val failed: Boolean = false,
)

/** One serialized reader per visible, enrolled Sidecar. Callbacks only invalidate its snapshot. */
@HiltViewModel
internal class AttachedRunsViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    var page by mutableStateOf<AttachPage?>(null)
        private set
    var pending by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var visible = false
    private var session: Job? = null
    private var commands: Channel<AttachAction?>? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { refresh() }
        }
    }

    fun visible(value: Boolean) {
        visible = value
        refresh()
    }

    fun send(shown: AttachPage, action: AttachAction) {
        if (page !== shown || !shown.current() || pending) return
        pending = commands?.trySend(action)?.isSuccess == true
    }

    fun refresh() {
        session?.cancel()
        commands?.close()
        commands = null
        page = null
        failed = false
        pending = false
        if (!visible) return
        val sidecar = access.sidecar.value ?: return
        val signIn = access.teamSignIn(sidecar) ?: return
        fun same() = access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value)
        if (!same()) return
        val requests = Channel<AttachAction?>(Channel.UNLIMITED)
        commands = requests
        val owner = Any()
        session = viewModelScope.launch {
            val binding = this
            try {
                val member = withContext(Dispatchers.IO) { checkNotNull(access.memberEnrollment(sidecar)) }
                fun current() = binding.isActive && same() && member.observationCurrent
                fun checkOwner() = check(current() && member.verifiedForRead() && current())
                val source = withContext(Dispatchers.IO) {
                    checkOwner()
                    checkNotNull(sidecar.harnessRuns())
                }
                fun read(): AttachedRuns {
                    checkOwner()
                    val offers = source.offers()
                    checkOwner()
                    val runs = source.list()
                    checkOwner()
                    return AttachedRuns.read(offers, runs)
                }
                val invalidated = java.util.concurrent.atomic.AtomicBoolean()
                fun invalidate() {
                    if (invalidated.compareAndSet(false, true)) requests.trySend(null)
                }
                // Acquire outside the cancellation boundary so every acquired subscription closes.
                var sub: com.bringyour.sdk.Sub? = null
                try {
                    withContext(Dispatchers.IO) {
                        checkOwner()
                        sub = checkNotNull(source.addListener(SidecarHarnessRunsListener { invalidate() }))
                    }
                    invalidate()
                    var sent: String? = null
                    var matches = emptyList<String>()
                    var refused = false
                    val answered = mutableSetOf<String>()
                    for (action in requests) {
                        if (action == null) invalidated.set(false)
                        val rows = withContext(Dispatchers.IO) {
                            if (action != null) {
                                refused = runCatching {
                                    val payload = action.request(read(), System.currentTimeMillis())
                                    checkOwner()
                                    when (action) {
                                        is AttachAction.Start -> {
                                            val reply = SidecarJson.decodeFromString<StartReceipt>(source.start(payload))
                                            require(reply.run.isNotBlank() xor reply.matches.isNotEmpty())
                                            sent = reply.run.ifBlank { null }
                                            matches = reply.matches
                                        }
                                        is AttachAction.Answer -> {
                                            val id = requireNotNull(action.run.prompt).id
                                            check(id !in answered)
                                            source.answer(payload)
                                            answered.add(id)
                                        }
                                        is AttachAction.Stop -> source.stop(payload)
                                        is AttachAction.Steer, is AttachAction.Switch -> source.steer(payload)
                                    }
                                }.isFailure
                            }
                            read()
                        }
                        if (!current()) break
                        page = AttachPage(owner, rows, ::current, sent, matches, answered.toSet(), refused)
                        if (action != null) pending = false
                    }
                } finally {
                    requests.close()
                    withContext(NonCancellable + Dispatchers.IO) { runCatching { sub?.close() } }
                }
            } catch (_: Exception) {
                if (isActive) {
                    page = null
                    failed = true
                    pending = false
                }
            }
        }
    }
}
