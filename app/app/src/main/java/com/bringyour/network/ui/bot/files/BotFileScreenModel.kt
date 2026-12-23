package com.bringyour.network.ui.bot.files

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
import kotlinx.coroutines.withContext

/** The sdk's file editor as this app holds it: whether it is still this member's, and when it changed. */
internal interface BotFilePort {
    val controller: FileEditorViewController

    fun current(): Boolean
    fun listen(changed: () -> Unit)
    fun close()
}

/** What is drawn: the state, and the text of its revision. */
internal data class BotFileShown(val ui: BotFileUi = BotFileUi(), val text: BotFileText? = null)

/**
 * The editor's state for Compose. The sdk owns the editing; here each change
 * is read off the main thread, the text only when it is not what the person
 * typed, and nothing of an editor that was replaced is drawn.
 */
internal class BotFileScreenModel(
    private val scope: CoroutineScope,
    private val reading: CoroutineDispatcher = Dispatchers.Default,
) {
    private var port: BotFilePort? = null
    private var follower: Job? = null
    private val state = MutableStateFlow(BotFileShown())
    val shown: StateFlow<BotFileShown> = state.asStateFlow()

    fun bind(next: BotFilePort?) {
        if (port === next) return
        follower?.cancel()
        port?.close()
        port = next
        state.value = BotFileShown()
        if (next == null) return
        // changes that come while one is read are read once
        val changes = Channel<Unit>(Channel.CONFLATED)
        next.listen { changes.trySend(Unit) }
        follower = scope.launch {
            for (change in changes) {
                if (!next.current()) return@launch bind(null)
                val held = state.value
                val read = withContext(reading) {
                    val ui = next.controller.view.toUi()
                    // a file alone has a text, and its revision is read after the text it is of
                    val text = when {
                        ui.file == null -> null
                        held.text?.revision == ui.textRevision -> held.text
                        else -> next.controller.text.toUi()
                    }
                    BotFileShown(ui, text)
                }
                if (next !== port) return@launch
                if (held.ui.version <= read.ui.version) state.value = read
            }
        }
    }

    /** Runs [act] on the editor that is shown now, if it is still this member's. */
    fun act(act: FileEditorViewController.() -> Unit) {
        val live = port ?: return
        if (live.current()) live.controller.act() else bind(null)
    }

    fun show(words: String, agent: String, exact: Boolean = false) = act { show(words, agent, exact) }

    /** One of the person's drafts, opened only while [path] still names one file that has it. */
    fun openDraft(path: String, agent: String, id: String) = act { showDraft(path, agent, id) }
}
