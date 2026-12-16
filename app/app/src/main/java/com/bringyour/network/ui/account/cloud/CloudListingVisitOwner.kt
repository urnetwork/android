package com.bringyour.network.ui.account.cloud

import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bound once to a single destination, host, sign-in and enrollment observation.
 * sameObservation checks identity and capability without entering native code.
 * A new enrollment for the same member must have a different observation.
 * verifiedForRead checks the bound credential on the worker. read delivers only
 * the copied text from sdkCloudListingCallback, never a native result.
 */
internal class CloudListingBinding(
    val sameObservation: () -> Boolean,
    val verifiedForRead: () -> Boolean,
    val read: ((String?) -> Unit) -> Unit,
)

/** Show, hide, ui and next belong to main. Both queues must dispatch asynchronously.
 * Hide on every observed loss of the visit, including loss of the mobile capability. */
internal class CloudListingVisitOwner(
    private val post: (() -> Unit) -> Unit,
    private val readWorker: Executor,
) {
    private val model = CloudSetupScreenModel(post)
    private var visit: Visit? = null

    val ui: CloudSetupUi get() = model.ui

    fun next(row: CloudRow): CloudNext? = model.next(row)

    fun show(entry: CloudEntry, binding: CloudListingBinding?) {
        hide()
        if (binding == null) return
        val opened = Visit(binding)
        visit = opened
        model.show(entry, opened)
    }

    fun hide() {
        visit?.retire()
        visit = null
        model.hide()
    }

    private inner class Visit(private val binding: CloudListingBinding) : CloudSetupController {
        private val active = AtomicBoolean(true)

        fun retire() {
            active.set(false)
        }

        // A failed check is terminal even if the same account returns before main runs.
        private fun checkScope(check: () -> Boolean): Boolean {
            if (!active.get()) return false
            val valid = try {
                check()
            } catch (_: Exception) {
                false
            }
            if (!valid && active.compareAndSet(true, false)) {
                post { if (visit === this) hide() }
            }
            return valid && active.get()
        }

        override fun current(): Boolean = checkScope(binding.sameObservation)

        private fun verified(): Boolean = current() && checkScope(binding.verifiedForRead) && current()

        override fun clouds(answer: (String?) -> Unit) {
            val completed = AtomicBoolean()
            fun copied(text: String?) {
                // The native callback can race retirement, duplicates and a synchronous error.
                if (!completed.compareAndSet(false, true) || !active.get()) return
                enqueue(answer) {
                    if (verified()) answer(text)
                }
            }
            enqueue(answer) {
                if (verified()) {
                    try {
                        binding.read(::copied)
                    } catch (_: Exception) {
                        copied(null)
                    }
                }
            }
        }

        private fun enqueue(answer: (String?) -> Unit, work: () -> Unit) {
            try {
                readWorker.execute { work() }
            } catch (_: RejectedExecutionException) {
                answer(null)
            }
        }
    }
}
