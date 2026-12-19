package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarThreads
import com.bringyour.sdk.SidecarThreadsListener
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A subscription and reads for this exact session. The UI owns no durable copy of a review. */
internal class SdkBotThreadSource(
    private val owner: Sidecar,
    private val access: SidecarSdkAccess,
    private val currentBinding: () -> Boolean,
    private val worker: ExecutorService,
    private val scope: CoroutineScope,
) : BotThreadSource {
    private val subs = SidecarSubs()
    // Take one proof on the worker for this whole binding. A later enrollment on a
    // reused Sidecar cannot be substituted into a request from the previous page.
    private val binding = lazy { access.memberEnrollment(owner) }
    private val membership by binding
    @Volatile private var closed = false
    private fun current() = !closed && access.sidecar.value === owner && currentBinding()

    override fun observed(): Boolean =
        current() && binding.isInitialized() && membership?.observationCurrent == true

    private fun enrolled(): SidecarMemberEnrollment? {
        if (!current()) return null
        return membership?.takeIf { it.observationCurrent && it.verifiedForRead() && current() }
    }

    private fun <T> request(action: (SidecarThreads) -> T, complete: (T?) -> Unit) {
        worker.executeOrDrop {
            val proof = runCatching { enrolled() }.getOrNull()
            val result = if (proof == null) null else runCatching {
                val target = requireNotNull(owner.threads())
                if (current() && proof.observationCurrent && proof.verifiedForRead()) {
                    action(target).takeIf { proof.observationCurrent && proof.verifiedForRead() }
                } else null
            }.getOrNull()
            scope.launch { if (current()) complete(result.takeIf { proof?.observationCurrent == true }) }
        }
    }

    override fun watch(change: (String) -> Unit) {
        worker.executeOrDrop {
            val proof = runCatching { enrolled() }.getOrNull()
            if (proof == null) {
                scope.launch { if (current()) change("") }
            } else {
                subs.add {
                    owner.threads()?.addListener(SidecarThreadsListener { raw ->
                        val valid = runCatching { current() && proof.verifiedForRead() }.getOrDefault(false)
                        scope.launch {
                            if (current()) change(if (valid && proof.observationCurrent) raw.orEmpty() else "")
                        }
                    })
                }
            }
        }
    }

    override fun read(complete: (String?) -> Unit) = request({ it.list() }, complete)

    override fun preview(choice: String, complete: (String?) -> Unit) = request({ it.preview(choice) }, complete)

    override fun apply(verb: String, choice: String, digest: String, complete: (Boolean) -> Unit) {
        request({ target ->
            when (verb) {
                "finish" -> target.finish(choice, digest)
                "drop" -> target.drop(choice, digest)
                "restore" -> target.restore(choice, digest)
                else -> error("Unsupported action")
            }
            true
        }) { complete(it == true) }
    }

    override fun acknowledge(notice: String) = request({ it.acknowledge(notice) }) {}

    override fun close() {
        closed = true
        subs.close()
    }
}
