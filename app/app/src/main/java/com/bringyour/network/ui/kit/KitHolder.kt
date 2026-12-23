package com.bringyour.network.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * One sdk view controller as the holder drives it (sdk, sidecar view
 * controllers). The binding gives its controllers no common type for these
 * calls, so a screen's view model names them once; nothing here decides
 * anything.
 *
 * [G] is the controller's snapshot, whose every field is a call over JNI;
 * [S] is the same snapshot as plain Kotlin values, which the screen draws.
 */
internal interface KitController<G : Any, S : Any> {
    val viewController: ViewController

    /** Calls [changed] after a change, on any thread, until the Sub closes. */
    fun listen(changed: () -> Unit): Sub?

    /** The controller's GetSnapshotSince: its lists and texts are what changed since [version], all of them since 0. */
    fun snapshotSince(version: Long): G?

    fun version(snapshot: G): Long

    /**
     * The [snapshot] as plain values, off the main thread: its lists and
     * texts are [previous]'s with the changes made to them (kitSpliced,
     * kitTexts), so a row that didn't change is the same value.
     */
    fun read(snapshot: G, previous: S?): S

    /** Gives the controller back to what opened it, which closes it. */
    fun close()
}

/**
 * A controller's snapshot as Compose state. The controller runs while a
 * started screen shows it ([shown]) and is closed with the view model that
 * holds it, so a rotation keeps it and a hidden app runs nothing. Every
 * snapshot is read off the main thread and published on it, each from the
 * version the last one gave, and the changes made during a read share the
 * next. The last one stays through a stop, so a page opens again with its
 * content, less what the controller clears at its Stop; nothing stays after
 * [close].
 *
 * Main thread, and on [scope]'s, which is the view model's.
 */
@Stable
internal class KitHolder<G : Any, S : Any>(
    scope: CoroutineScope,
    private val controller: KitController<G, S>,
    readContext: CoroutineContext = Dispatchers.Default,
) : AutoCloseable {

    /** The snapshot last read: null until the first. */
    var snapshot: S? by mutableStateOf(null)
        private set

    private class Reading<S>(val version: Long, val values: S)

    // the reading context's, where one read follows another
    private var held: Reading<S>? = null
    private var holders = 0
    private var closed = false

    private val readings = ConflatedSnapshot(
        scope = scope,
        readContext = readContext,
        read = ::read,
        publish = { values -> if (values != null) snapshot = values },
    )
    private val sub: Sub? = controller.listen(readings::request)

    private fun read(): S? {
        val previous = held
        val next = controller.snapshotSince(previous?.version ?: 0) ?: return previous?.values
        val version = controller.version(next)
        if (previous != null && version <= previous.version) return previous.values
        return controller.read(next, previous?.values).also { held = Reading(version, it) }
    }

    /** Runs the controller while anything shows it; each call is matched by a [stop]. */
    fun start() {
        if (closed) return
        holders += 1
        if (holders > 1) return
        controller.viewController.start()
        readings.request()
    }

    fun stop() {
        if (closed || holders == 0) return
        holders -= 1
        if (holders == 0) controller.viewController.stop()
    }

    override fun close() {
        if (closed) return
        closed = true
        sub?.close()
        readings.close()
        if (holders > 0) controller.viewController.stop()
        holders = 0
        controller.close()
        // what it showed may hold a secret, which goes with its page
        snapshot = null
    }
}

/** The [KitHolder.snapshot], with the controller running while this shows on a started screen. */
@Composable
internal fun <S : Any> KitHolder<*, S>.shown(): S? {
    LifecycleStartEffect(this) {
        start()
        onStopOrDispose { stop() }
    }
    return snapshot
}

/** One splice of a snapshot's list: at [start], [removed] rows go and [added] come. */
internal data class KitEdit(val start: Int, val removed: Int, val added: Int)

/**
 * The rows of a list after a snapshot's [edits], made in their order.
 * [added] is called for each row that came, and for no other: the edits take
 * them one after another. A [reset] list is given whole.
 */
internal fun <R : Any> kitSpliced(previous: List<R>, reset: Boolean, edits: List<KitEdit>, added: (Int) -> R): List<R> {
    // the same list where nothing changed, which the screen then doesn't draw again
    if (!reset && edits.isEmpty()) return previous
    val rows = if (reset) mutableListOf() else previous.toMutableList()
    var next = 0
    for (edit in edits) {
        val at = rows.subList(edit.start, edit.start + edit.removed)
        at.clear()
        at.addAll(List(edit.added) { added(next++) })
    }
    return rows
}

/** One change of a row's streamed text. */
internal data class KitTextEdit(val key: String, val text: String, val append: Boolean, val drop: Boolean)

/**
 * A row's streamed text as one snapshot left it: the first [length]
 * characters of a builder that only grows. A word that comes is written after
 * the ones there, so none copies the whole answer, and what an earlier
 * snapshot holds stays as it was. The string is made once, when it is drawn.
 *
 * Any thread: the next snapshot is read while this one is drawn.
 */
@Immutable
internal class KitText private constructor(private val written: CharSequence, private val length: Int) {
    constructor(text: String) : this(text, text.length)

    val string: String by lazy {
        when (written) {
            is String -> written
            else -> synchronized(written) { written.substring(0, length) }
        }
    }

    operator fun plus(text: String): KitText {
        val builder = written as? StringBuilder ?: return KitText(StringBuilder(string).append(text), length + text.length)
        return synchronized(builder) {
            // where another text went on from here, this one goes on apart from it
            val own = if (builder.length == length) builder else StringBuilder(builder.substring(0, length))
            KitText(own.append(text), length + text.length)
        }
    }

    override fun equals(other: Any?) =
        other is KitText && length == other.length && (written === other.written || string == other.string)

    override fun hashCode() = length

    override fun toString() = string
}

/** The streamed texts by their rows' keys, after a snapshot's [edits]; a [reset] list starts them anew. */
internal fun kitTexts(previous: Map<String, KitText>, reset: Boolean, edits: List<KitTextEdit>): Map<String, KitText> {
    if (!reset && edits.isEmpty()) return previous
    val texts = if (reset) mutableMapOf() else previous.toMutableMap()
    for (edit in edits) {
        when {
            edit.drop -> texts.remove(edit.key)
            edit.append -> texts[edit.key] = texts[edit.key]?.plus(edit.text) ?: KitText(edit.text)
            else -> texts[edit.key] = KitText(edit.text)
        }
    }
    return texts
}

/** What a read shows, from the sdk's SidecarReadState: the ids as they are, and one this build doesn't know is not shown as content. */
internal fun kitShown(state: String, stale: String, canRetry: Boolean): KitShown = KitShown(
    body = when (state) {
        "loading" -> KitBody.Skeleton
        "content" -> KitBody.Content
        "empty" -> KitBody.Empty
        "failed" -> KitBody.Failed
        "locked" -> KitBody.Locked
        "not_allowed" -> KitBody.NotAllowed
        else -> KitBody.Unavailable
    },
    stale = when (stale) {
        "offline" -> KitStale.Offline
        "refresh_failed" -> KitStale.RefreshFailed
        else -> KitStale.None
    },
    retry = canRetry,
)

/** One end of a list, from the sdk's SidecarListWindow: whether it has rows past the window, and how their load stands. */
internal fun kitMore(has: Boolean, load: String): KitMore = when {
    !has -> KitMore.End
    load == "loading" -> KitMore.Loading
    load == "failed" -> KitMore.Failed
    else -> KitMore.Ready
}
