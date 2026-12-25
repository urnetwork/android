package com.bringyour.network.ui.account.storage

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarAnswerOf
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarResultCallback
import com.bringyour.sdk.SidecarStorage
import com.bringyour.sdk.SidecarStorageListener
import java.util.concurrent.ExecutorService

/**
 * Storage() (DESIGN §18.5; sdk sidecar_storage.go) over one Sidecar the host
 * holds open: State() decoded into the app's types, Refresh, the listener,
 * pairing and the person’s cap, backup and format choices. Each
 * runs on [worker], never the main thread, since a gomobile call may wait on
 * the core; each answer is handed back as it is, and the screen model posts
 * it to the main thread. The Sidecar is the host's: this never closes it,
 * only its own listener. Storage() is nil until the core runs evs, and a
 * closed Sidecar answers closed: both read as unreadable, and an act as
 * refused, never as done.
 */
internal class SdkStorageController(
    private val sidecar: Sidecar,
    private val worker: ExecutorService,
) : StorageController {
    @Volatile private var closed = false

    // the listener's subscription, replaced at each setListener; touched on the worker alone
    private var subs: SidecarSubs? = null

    private fun storage(): SidecarStorage? =
        if (closed) null else runCatching { sidecar.storage() }.getOrNull()

    override fun read(answer: (StorageRead) -> Unit) = worker.executeOrDrop {
        val json = storage()?.let { runCatching { it.state() }.getOrNull() }
        answer(json?.let(::decodeStorageState)?.let { StorageRead.Ready(it) } ?: StorageRead.Unreadable)
    }

    override fun refresh() = worker.executeOrDrop {
        storage()?.let { runCatching { it.refresh() } }
    }

    override fun setCap(byteCount: Long, answer: (StorageAnswer) -> Unit) =
        act(answer) { storage, callback -> storage.setCap(byteCount, callback) }

    override fun setCacheCap(byteCount: Long, answer: (StorageAnswer) -> Unit) =
        act(answer) { storage, callback -> storage.setCacheCap(byteCount, callback) }

    override fun setBackup(enabled: Boolean, answer: (StorageAnswer) -> Unit) =
        act(answer) { storage, callback -> storage.setBackup(enabled, callback) }

    override fun setFormat(format: StorageFormat, answer: (StorageAnswer) -> Unit) =
        act(answer) { storage, callback -> storage.setFormat2(format.on, format.purge, format.drop, callback) }

    override fun pair(action: StoragePairAction, current: () -> Boolean, answer: (StorageAnswer) -> Unit) =
        worker.executeOrDrop {
            val unavailable = StorageAnswer.Refused(STORAGE_UNAVAILABLE, "")
            val callback = SidecarResultCallback { result, error ->
                answer(storageAnswerOf(sidecarAnswerOf(result, error)))
            }
            runCatching {
                val storage = storage()
                val state = storage?.state()?.let(::decodeStorageState)
                val pairs = storage?.pairings()
                if (pairs == null || state == null || !state.permits(action, System.currentTimeMillis()) ||
                    closed || !current()) {
                    answer(unavailable)
                    return@executeOrDrop
                }
                when (action) {
                    StoragePairAction.Open -> pairs.open(callback)
                    is StoragePairAction.Accept, is StoragePairAction.Offer -> {
                        val peerId = when (action) {
                            is StoragePairAction.Accept -> action.offer.peerId
                            is StoragePairAction.Offer -> action.candidate.peerId
                            else -> return@executeOrDrop
                        }
                        pairs.start(Sdk.parseId(peerId)) { result, error ->
                            answer(if (error == null && result != null) StorageAnswer.Done else unavailable)
                        }
                    }
                    is StoragePairAction.Compare ->
                        pairs.confirm(Sdk.parseId(action.shown.pairingId), action.matches, callback)
                    is StoragePairAction.Unpair -> pairs.unpair(Sdk.parseId(action.shown.peerId), callback)
                }
            }.onFailure { answer(unavailable) }
        }

    override fun join(refresh: Boolean, answer: (StorageJoin?) -> Unit) = worker.executeOrDrop {
        val storage = storage()
        if (storage == null) {
            answer(null)
            return@executeOrDrop
        }
        runCatching {
            storage.getStoreJoin(refresh) { result, error ->
                answer((sidecarAnswerOf(result, error) as? SidecarAnswer.Done)?.value?.let(::decodeStorageJoin))
            }
        }.onFailure { answer(null) }
    }

    override fun judgeJoin(shown: StorageJoinCandidate, matches: Boolean, answer: (StorageAnswer) -> Unit) =
        act(answer) { storage, callback ->
            val holderId = Sdk.parseId(shown.holderId)
            if (matches) storage.confirmStoreJoin(holderId, shown.safetyNumber, callback) else storage.declineStoreJoin(holderId, callback)
        }

    override fun setListener(listener: StorageListener?) = worker.executeOrDrop {
        subs?.close()
        subs = null
        val storage = storage() ?: return@executeOrDrop
        if (listener != null) {
            subs = SidecarSubs().also { next ->
                next.add { storage.addListener(SidecarStorageListener { listener.onStorageChanged() }) }
            }
        }
    }

    override fun close() {
        closed = true
        worker.executeOrDrop {
            subs?.close()
            subs = null
        }
    }

    private fun act(answer: (StorageAnswer) -> Unit, call: (SidecarStorage, SidecarResultCallback) -> Unit) =
        worker.executeOrDrop {
            val storage = storage()
            if (storage == null) {
                answer(StorageAnswer.Refused(STORAGE_UNAVAILABLE, ""))
                return@executeOrDrop
            }
            runCatching {
                call(storage) { result, error -> answer(storageAnswerOf(sidecarAnswerOf(result, error))) }
            }.onFailure { answer(StorageAnswer.Refused(STORAGE_UNAVAILABLE, "")) }
        }
}
