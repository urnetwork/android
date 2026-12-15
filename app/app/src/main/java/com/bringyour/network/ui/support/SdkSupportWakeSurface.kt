package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarSupportNotificationListener
import java.util.concurrent.ExecutorService

/**
 * [SupportWakeSurface] over the sdk's Support(), its calls on [worker], one
 * at a time in the order they are made, so the listener is added before the
 * wake reads. Nothing throws back across the binding: an exception out of a
 * gomobile callback ends the process.
 */
internal class SdkSupportWakeSurface(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
) : SupportWakeSurface {
    private val subs = SidecarSubs()

    override fun listen(onNotification: (SupportNotification) -> Unit) {
        worker.executeOrDrop {
            subs.add {
                sidecar.support().addNotificationListener(
                    SidecarSupportNotificationListener { json ->
                        runCatching { json?.let { SupportJson.notification(it) }?.let(onNotification) }
                    },
                )
            }
        }
    }

    override fun wake(answer: (SidecarAnswer) -> Unit) {
        worker.executeOrDrop {
            runCatching {
                sidecar.support().wake { result, error -> answer(sidecarAnswerOf(result, error)) }
            }.onFailure { answer(SidecarAnswers.ofError(it.message)) }
        }
    }

    override fun close() {
        worker.executeOrDrop { subs.close() }
    }
}
