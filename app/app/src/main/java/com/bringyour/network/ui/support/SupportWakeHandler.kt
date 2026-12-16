package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarPushSettings
import com.bringyour.network.sidecar.SidecarSchedule
import com.bringyour.network.sidecar.SidecarTimer
import com.bringyour.network.sidecar.SidecarWakeHandler

/** What a support wake asks of one open Sidecar (the sdk's Support().Wake and AddNotificationListener). */
internal interface SupportWakeSurface {
    // each notification the Sidecar raises, on any thread, until close; a
    // listener added before the wake hears every notification its read raises
    fun listen(onNotification: (SupportNotification) -> Unit)

    // the sdk's Wake: reads the conversation now and answers once, on any
    // thread, Done with the count of notifications the read raised
    fun wake(answer: (SidecarAnswer) -> Unit)

    // ends the listener
    fun close()
}

/**
 * Support's wake (§18.7's support wakes; owner decision 783; DESIGN-COMPUTE
 * §28.9): the sdk's Wake reads the conversation, and each reply or move the
 * read raises becomes the app's own notification, over the item's number and
 * never a reply's text.
 *
 * In the foreground the Support tab's notices ([SupportNoticesModel]) already
 * listen on the app's Sidecar, so only the wake runs. In a window nothing else
 * listens: the handler listens before it wakes, shows each notification
 * through [notifier] as it comes, and answers once it has shown as many as
 * the wake said its read raised, or after the settings' settle, since those
 * come on the listener's own goroutine and can trail the wake's answer. Only
 * what the listener delivers is shown; the wake's count alone shows nothing.
 * A notification after the answer, or after a stop, is not shown here.
 */
internal class SupportWakeHandler<S : Any>(
    private val surfaceOf: (S) -> SupportWakeSurface,
    private val notifier: SupportNotifier,
    private val schedule: SidecarSchedule,
    // runs a block on the main thread, after what runs there now
    private val post: (() -> Unit) -> Unit,
    private val settings: SidecarPushSettings,
) : SidecarWakeHandler<S> {
    override fun run(sidecar: S, inWindow: Boolean, answer: (SidecarAnswer) -> Unit): SidecarTimer {
        val surface = surfaceOf(sidecar)
        var finished = false
        var shown = 0
        var raised: Int? = null
        var settle: SidecarTimer? = null
        var result: SidecarAnswer? = null

        fun finish(outcome: SidecarAnswer?) {
            if (finished) {
                return
            }
            finished = true
            settle?.cancel()
            surface.close()
            outcome?.let(answer)
        }

        if (inWindow) {
            surface.listen { notification ->
                post {
                    if (!finished) {
                        notifier.show(notification)
                        shown += 1
                        val count = raised
                        if (count != null && count <= shown) {
                            finish(result)
                        }
                    }
                }
            }
        }
        surface.wake { wakeAnswer ->
            post {
                if (finished) {
                    return@post
                }
                if (!inWindow || wakeAnswer !is SidecarAnswer.Done) {
                    finish(wakeAnswer)
                    return@post
                }
                // the count of notifications the read raised, as decimal text
                val count = wakeAnswer.value.toIntOrNull()?.takeIf { it >= 0 }
                if (count == null) {
                    finish(SidecarAnswer.Refused(code = CODE_MALFORMED_COUNT, message = ""))
                    return@post
                }
                raised = count
                result = wakeAnswer
                if (count <= shown) {
                    finish(wakeAnswer)
                } else {
                    settle = schedule(settings.wakeNoticeSettleMillis) { finish(wakeAnswer) }
                }
            }
        }
        // a stop, on the main thread, ends the listener and drops the answer
        return SidecarTimer { finish(null) }
    }

    companion object {
        // the wake's Value was not a count: the read is not taken for done
        const val CODE_MALFORMED_COUNT = "malformed_count"
    }
}
