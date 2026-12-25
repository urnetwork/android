package com.bringyour.network.ui.bot.files

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A short set of previews or a complete, bounded list of names. */
internal data class BotFileCards(
    val items: List<BotFileCard>,
    val more: Int = 0,
    val coverage: List<String> = emptyList(),
)

/** All text is ephemeral. This object never goes in navigation arguments or a saved state handle. */
internal data class BotFileUi(
    val version: Long = 0,
    val selection: BotFileSelection? = null,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val cards: BotFileCards? = null,
    val list: Boolean = false,
    val revision: BotFileRevision? = null,
    val text: String = "",
    val cursor: Int = 0,
    val conflict: BotFileRevision? = null,
    val dirty: Boolean = false,
    val editable: Boolean = false,
    val undo: Boolean = false,
    val redo: Boolean = false,
    val waiter: String = "",
    val query: String = "",
    val matches: Int = 0,
    val canSave: Boolean = false,
    val canDiscard: Boolean = false,
    val canExport: Boolean = false,
    val canList: Boolean = false,
    val canAdvance: Boolean = false,
)

/** The SDK owns editor behavior. Android only binds a device, draws a snapshot and forwards gestures. */
internal interface BotFilePort {
    fun current(): Boolean
    fun observe(draw: (BotFileUi) -> Unit)
    fun close()
    fun show(words: String, agent: String, exact: Boolean)
    fun search(words: String, namesOnly: Boolean)
    fun choose(path: String, draft: String)
    fun edit(text: String, cursor: Int)
    fun history(forward: Boolean)
    fun find(query: String, advance: Boolean)
    fun save(choice: String)
    fun export(share: Boolean)
    fun handOver(path: String, share: Boolean)
    fun back(discard: Boolean)
    fun checkpoint()
}

/** Confined to the main thread. A callback for a detached device is never drawn. */
internal class BotFileScreenModel {
    private var port: BotFilePort? = null
    private data class DraftOpening(
        val path: String, val agent: String, val id: String, val after: Long, val current: () -> Boolean,
    )
    private var opening: DraftOpening? = null
    private val state = MutableStateFlow(BotFileUi())
    val ui = state.asStateFlow()

    fun bind(next: BotFilePort?) {
        if (port === next) return
        opening = null
        val previous = port
        port = next
        state.value = BotFileUi()
        previous?.close()
        next?.observe { view ->
            if (next === port) {
                if (!next.current()) bind(null)
                else if (view.version >= state.value.version) {
                    state.value = view
                    val draft = opening
                    if (draft != null && view.version > draft.after && !view.busy) {
                        opening = null
                        val selected = BotFileSelection(path = draft.path, agent = draft.agent)
                        val card = view.cards?.items?.singleOrNull()
                        if (!view.failed && !view.list && view.revision == null && view.selection == selected &&
                            card != null && card.path == draft.path && card.drafts.count { it == draft.id } == 1 &&
                            draft.current() && next.current()
                        ) next.choose(draft.path, draft.id)
                    }
                }
            }
        }
    }

    private fun active(): BotFilePort? {
        val live = port ?: return null
        if (live.current()) return live
        bind(null)
        return null
    }

    fun openDraft(path: String, agent: String, id: String, current: () -> Boolean) {
        val bound = active() ?: return
        val previous = state.value
        if (opening != null || previous.selection != null || previous.busy || !current()) return
        opening = DraftOpening(path, agent, id, previous.version, current)
        bound.show(path, agent, true)
    }

    fun show(words: String, agent: String, exact: Boolean = false) {
        opening = null
        active()?.show(words, agent, exact)
    }
    fun search(words: String, namesOnly: Boolean) {
        opening = null
        active()?.search(words, namesOnly)
    }
    fun choose(card: BotFileCard, draft: String = "") {
        opening = null
        active()?.choose(card.path, draft)
    }
    fun edit(text: String, cursor: Int) { active()?.edit(text, cursor) }
    fun history(forward: Boolean) { active()?.history(forward) }
    fun find(query: String, advance: Boolean) { active()?.find(query, advance) }
    fun save(choice: BotFileChoice = BotFileChoice.Save) { active()?.save(choice.wire) }
    fun export(share: Boolean) { active()?.export(share) }
    /** Shares or exports a file the editor can't take, straight from its card. */
    fun handOver(card: BotFileCard, share: Boolean) {
        opening = null
        active()?.handOver(card.path, share)
    }
    fun back(discard: Boolean = false) {
        opening = null
        active()?.back(discard)
    }
    fun checkpoint() { active()?.checkpoint() }
}
