package com.bringyour.network.ui.account.storage

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.network.ui.kit.KitController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarResultCallback
import com.bringyour.sdk.SidecarStorage
import com.bringyour.sdk.SidecarStorageListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import java.util.concurrent.Executors

/**
 * [StorageJoinModel] over the sdk's Storage(), as a page's controller. Every
 * call runs on a thread of its own, since one may wait on the core. The
 * Sidecar is the host's: this closes only its own listener.
 */
internal class StorageJoinController(private val sidecar: Sidecar) : KitController<StorageJoinUi, StorageJoinUi> {
    private val worker = Executors.newSingleThreadExecutor()

    // the worker's
    private var subs: SidecarSubs? = null

    val model = StorageJoinModel(Source())

    override val viewController: ViewController = object : ViewController {
        override fun start() {
            worker.executeOrDrop {
                subs?.close()
                subs = SidecarSubs().also { next ->
                    next.add { sidecar.storage()?.addListener(SidecarStorageListener { model.read() }) }
                }
            }
            model.start()
        }

        override fun stop() {
            model.stop()
            worker.executeOrDrop {
                subs?.close()
                subs = null
            }
        }

        override fun close() = Unit
    }

    override fun listen(changed: () -> Unit): Sub {
        model.listen(changed)
        return Sub { model.listen(null) }
    }

    override fun snapshotSince(version: Long): StorageJoinUi? = model.now.takeIf { it.version != version }
    override fun version(snapshot: StorageJoinUi) = snapshot.version
    override fun read(snapshot: StorageJoinUi, previous: StorageJoinUi?) = snapshot

    override fun close() {
        viewController.stop()
        worker.shutdown()
    }

    private inner class Source : StorageJoinSource {
        // nil until the core runs evs
        private fun storage(): SidecarStorage? = runCatching { sidecar.storage() }.getOrNull()

        override fun state(answer: (String?) -> Unit) = worker.executeOrDrop {
            answer(storage()?.let { runCatching { it.state() }.getOrNull() })
        }

        override fun join(refresh: Boolean, answer: (String?) -> Unit) = worker.executeOrDrop {
            val storage = storage() ?: return@executeOrDrop answer(null)
            runCatching {
                storage.getStoreJoin(
                    refresh,
                    SidecarResultCallback { result, error -> answer((sidecarAnswerOf(result, error) as? SidecarAnswer.Done)?.value) },
                )
            }.onFailure { answer(null) }
        }

        override fun judge(shown: StorageJoinCandidate, matches: Boolean, answer: (SidecarAnswer) -> Unit) = worker.executeOrDrop {
            // nothing was sent
            val storage = storage() ?: return@executeOrDrop answer(SidecarAnswer.Refused(code = "", message = ""))
            val callback = SidecarResultCallback { result, error -> answer(sidecarAnswerOf(result, error)) }
            runCatching {
                val holderId = Sdk.parseId(shown.holderId)
                if (matches) storage.confirmStoreJoin(holderId, shown.safetyNumber, callback) else storage.declineStoreJoin(holderId, callback)
            }.onFailure { answer(SidecarAnswers.ofError(null)) }
        }
    }
}
