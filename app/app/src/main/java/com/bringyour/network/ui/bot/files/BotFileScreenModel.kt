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
    fun back(discard: Boolean)
    fun checkpoint()
}

/** Confined to the main thread. A callback for a detached device is never drawn. */
internal class BotFileScreenModel {
    private var port: BotFilePort? = null
    private val state = MutableStateFlow(BotFileUi())
    val ui = state.asStateFlow()

    fun bind(next: BotFilePort?) {
        if (port === next) return
        val previous = port
        port = next
        state.value = BotFileUi()
        previous?.close()
        next?.observe { view ->
            if (next === port) {
                if (!next.current()) bind(null)
                else if (view.version >= state.value.version) state.value = view
            }
        }
    }

    private fun active(): BotFilePort? {
        val live = port ?: return null
        if (live.current()) return live
        bind(null)
        return null
    }

    fun show(words: String, agent: String, exact: Boolean = false) { active()?.show(words, agent, exact) }
    fun search(words: String, namesOnly: Boolean) { active()?.search(words, namesOnly) }
    fun choose(card: BotFileCard, draft: String = "") { active()?.choose(card.path, draft) }
    fun edit(text: String, cursor: Int) { active()?.edit(text, cursor) }
    fun history(forward: Boolean) { active()?.history(forward) }
    fun find(query: String, advance: Boolean) { active()?.find(query, advance) }
    fun save(choice: BotFileChoice = BotFileChoice.Save) { active()?.save(choice.wire) }
    fun export(share: Boolean) { active()?.export(share) }
    fun back(discard: Boolean = false) { active()?.back(discard) }
    fun checkpoint() { active()?.checkpoint() }
}
