package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.Serializable

/*
 * This phone's join of another store of its network (ST7's first step), which
 * the storage page reads of the sdk's Storage() by itself, since the sdk's
 * page (SidecarStorageViewController) doesn't say it yet.
 */
@Immutable
internal data class StorageJoinUi(
    val version: Long = 0,
    // this phone still has a storage of its own
    val island: Boolean = false,
    // null while there is none to say anything of
    val join: StorageJoin? = null,
    // the person's word is on its way
    val sending: Boolean = false,
    // their last word that did not simply go through
    val refusal: StorageJoinRefusal? = null,
)

/** [known] for a word that wasn't taken, with the core's own words; without it nobody knows whether it was. */
@Immutable
internal data class StorageJoinRefusal(val known: Boolean, val text: String)

/** The sdk's calls. Each answers on a thread of its own, null where it could not be read. */
internal interface StorageJoinSource {
    fun state(answer: (String?) -> Unit)

    /** This phone's join as it stands; [refresh] looks for the network's stores again. */
    fun join(refresh: Boolean, answer: (String?) -> Unit)

    /** The person's word on the store [shown], whose number they compared: joined on a match, declined otherwise. */
    fun judge(shown: StorageJoinCandidate, matches: Boolean, answer: (SidecarAnswer) -> Unit)
}

@Serializable
private class StorageModeWire(val status: StorageModeStatusWire? = null)

@Serializable
private class StorageModeStatusWire(val mode: String = "")

/** Whether Storage()'s State says that this phone has a storage of its own; null for one that says nothing. */
internal fun decodeStorageIsland(json: String): Boolean? =
    runCatching { SidecarJson.decodeFromString<StorageModeWire>(json) }.getOrNull()?.status?.let { it.mode == "island" }

/** The page's part of it. Any thread; what [listen] was given is called after each change. */
internal class StorageJoinModel(private val source: StorageJoinSource) {
    private val lock = Any()
    private var ui = StorageJoinUi()
    private var changed: (() -> Unit)? = null
    private var running = false

    // the page appeared and has not looked for the network's store since
    private var joinDue = false

    // an answer from before the page was left is dropped
    private var generation = 0L

    val now: StorageJoinUi get() = synchronized(lock) { ui }

    fun listen(changed: (() -> Unit)?) = synchronized(lock) { this.changed = changed }

    fun start() {
        synchronized(lock) {
            running = true
            joinDue = true
            generation += 1
        }
        read()
    }

    fun stop() {
        synchronized(lock) {
            running = false
            generation += 1
        }
        publish { it.copy(join = null, sending = false) }
    }

    /** Reads whether there is a store to look for, which the storage's listener tells of. */
    fun read() {
        val asked = synchronized(lock) { generation.takeIf { running } } ?: return
        source.state { json ->
            val island = json?.let(::decodeStorageIsland) ?: return@state
            var looks = false
            val taken = take(asked) {
                looks = island && joinDue
                if (looks) joinDue = false
                // the network's store in use has none left to join
                it.copy(island = island, join = if (island) it.join else null)
            }
            if (taken && looks) readJoin(refresh = true)
        }
    }

    /** The join as it stands now, which no listener tells: the page asks again while it shows one. */
    fun readJoin(refresh: Boolean = false) {
        val asked = synchronized(lock) { generation.takeIf { running && ui.island } } ?: return
        source.join(refresh) { json ->
            // a read that failed leaves what the person compares on the screen
            val join = json?.let(::decodeStorageJoin) ?: return@join
            var joined = false
            val taken = take(asked) {
                joined = join.joined && it.join?.joined != true
                it.copy(join = join)
            }
            if (taken && joined) read()
        }
    }

    /** The person's word on the store [shown], only while the page still shows that number for it. */
    fun judge(shown: StorageJoinCandidate, matches: Boolean) {
        if (!shown.comparable) return
        var asked = 0L
        val sent = publish { now ->
            asked = generation
            val stands = now.join?.candidates?.singleOrNull { it.holderId == shown.holderId } == shown
            if (running && now.island && !now.sending && stands) now.copy(sending = true, refusal = null) else now
        }
        if (!sent) return
        source.judge(shown, matches) { answer ->
            if (take(asked) { it.copy(sending = false, refusal = storageJoinRefusal(answer)) }) {
                // a refusal too may have declined the store
                readJoin()
                read()
            }
        }
    }

    fun dismissRefusal() {
        publish { it.copy(refusal = null) }
    }

    /** Takes an answer to what was [asked]; false for one that comes too late. */
    private fun take(asked: Long, change: (StorageJoinUi) -> StorageJoinUi): Boolean {
        var current = false
        publish {
            current = running && generation == asked
            if (current) change(it) else it
        }
        return current
    }

    /** Whether anything changed. */
    private fun publish(change: (StorageJoinUi) -> StorageJoinUi): Boolean {
        val tell = synchronized(lock) {
            val next = change(ui)
            if (next == ui) return false
            ui = next.copy(version = ui.version + 1)
            changed
        }
        tell?.invoke()
        return true
    }
}

private fun storageJoinRefusal(answer: SidecarAnswer): StorageJoinRefusal? = when (answer) {
    is SidecarAnswer.Done -> null
    is SidecarAnswer.Refused -> StorageJoinRefusal(known = answer.code != SidecarAnswers.CODE_ERROR, text = answer.message)
    is SidecarAnswer.ApprovalPending, is SidecarAnswer.CosignsPending -> StorageJoinRefusal(known = false, text = "")
}
