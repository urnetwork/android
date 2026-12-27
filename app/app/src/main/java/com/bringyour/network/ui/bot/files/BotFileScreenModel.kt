package com.bringyour.network.ui.bot.files

import com.bringyour.network.ui.bot.files.document.DocumentRead
import com.bringyour.sdk.FileEditorViewController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The sdk's file editor as this app holds it: whether it is still this member's, and when it changed. */
internal interface BotFilePort {
    val controller: FileEditorViewController

    fun current(): Boolean
    fun listen(changed: () -> Unit)

    /** What is to be drawn now; its text is [held]'s while that is of the same revision. */
    fun read(held: BotFileShown): BotFileShown

    /** Why the last act on a document did nothing, "" when it did. */
    fun refused(): String = ""
    fun close()
}

/** What is drawn: the state, and the text of its revision. */
internal data class BotFileShown(
    val ui: BotFileUi = BotFileUi(),
    val text: BotFileText? = null,
    // how many acts on a document had run when this was read, and the last of them that did nothing
    val acts: Long = 0,
    val refusal: BotFileRefusal? = null,
)

/**
 * The editor's state for Compose. The sdk owns the editing; here each change
 * is read off the main thread, the text only when it is not what the person
 * typed, and nothing of an editor that was replaced is drawn.
 *
 * An act on a document may take a tenth of a second. While one is open, every
 * act and every read of it goes through one line off the main thread, so a
 * Save comes after the letters typed before it.
 */
internal class BotFileScreenModel(
    private val scope: CoroutineScope,
    reading: CoroutineDispatcher = Dispatchers.Default,
) {
    private val line = BotFileLine(reading)

    /** How many acts were put in the line. */
    val sent: Long get() = line.sent

    private var changes: Channel<Unit>? = null

    private var port: BotFilePort? = null
    private var follower: Job? = null
    private val state = MutableStateFlow(BotFileShown())
    val shown: StateFlow<BotFileShown> = state.asStateFlow()

    fun bind(next: BotFilePort?) {
        if (port === next) return
        follower?.cancel()
        port?.let { old -> line.end(old::close) }
        port = next
        changes = null
        state.value = BotFileShown()
        if (next == null) return
        // changes that come while one is read are read once
        val changes = Channel<Unit>(Channel.CONFLATED)
        this.changes = changes
        next.listen { changes.trySend(Unit) }
        follower = scope.launch {
            for (change in changes) {
                if (!next.current()) return@launch bind(null)
                val held = state.value
                val read = line.shown { next.read(held) }
                if (next !== port) return@launch
                if (held.ui.version <= read.ui.version) state.value = read
            }
        }
    }

    /** Runs [act] on the editor that is shown now, if it is still this member's. */
    fun act(act: FileEditorViewController.() -> Unit) {
        val live = port ?: return
        if (!live.current()) return bind(null)
        if (state.value.ui.document == null && line.isIdle) return live.controller.act()
        val changes = changes
        line.act(
            {
                // a sign-in that ended changes nothing more
                if (live.current()) {
                    live.controller.act()
                    live.refused()
                } else {
                    ""
                }
            },
            after = { changes?.trySend(Unit) },
        )
    }

    /** What [ask] gives after all acts before it, null once the editor is no longer this member's. */
    suspend fun <T> ask(ask: FileEditorViewController.() -> T): DocumentRead<T>? {
        val live = port ?: return null
        val read = line.read { if (live.current()) listOf(live.controller.ask()) else null }
        return read.value?.let { DocumentRead(read.acts, it.single()) }
    }

    fun show(words: String, agent: String, exact: Boolean = false) = act { show(words, agent, exact) }

    /** One of the person's own files at a line, from 1, or 0 for its start. One with drafts shows them to choose from first. */
    fun showLine(path: String, line: Int) = act { showLine(path, "", line.toLong()) }

    /** One of the person's drafts, opened only while [path] still names one file that has it. */
    fun openDraft(path: String, agent: String, id: String) = act { showDraft(path, agent, id) }
}
