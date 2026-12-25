package com.bringyour.network.ui.bot.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A device binding can vanish while Android has a main-thread callback queued. */
class BotFileScreenModelTest {
    private class Port : BotFilePort {
        var live = true
        var closed = false
        var exports = 0
        var lastEdit = ""
        lateinit var send: (BotFileUi) -> Unit
        override fun current() = live
        override fun close() { closed = true }
        override fun observe(draw: (BotFileUi) -> Unit) { send = draw }
        override fun show(words: String, agent: String, exact: Boolean) = Unit
        override fun search(words: String, namesOnly: Boolean) = Unit
        val choices = mutableListOf<Pair<String, String>>()
        override fun choose(path: String, draft: String) { choices += path to draft }
        override fun edit(text: String, cursor: Int) { lastEdit = text }
        override fun history(forward: Boolean) = Unit
        override fun find(query: String, advance: Boolean) = Unit
        override fun save(choice: String) = Unit
        override fun export(share: Boolean) { exports++ }
        val handed = mutableListOf<Pair<String, Boolean>>()
        override fun handOver(path: String, share: Boolean) { handed += path to share }
        override fun back(discard: Boolean) = Unit
        override fun checkpoint() = Unit
    }

    @Test
    fun onlyAFreshExactCardCanOpenAThreadDraft() {
        val id = "a".repeat(32)
        val card = BotFileCard("file", "file", "", 0, 0, "", "", "", "", listOf(id))
        val exact = BotFileUi(
            version = 4, selection = BotFileSelection(path = "file", agent = "agent"),
            cards = BotFileCards(listOf(card)),
        )
        fun attempt(view: BotFileUi, stale: Boolean = false, switched: Boolean = false): Int {
            val model = BotFileScreenModel()
            val port = Port()
            model.bind(port)
            var current = true
            model.openDraft("file", "agent", id) { current }
            current = !stale
            if (switched) model.bind(Port())
            port.send(exact.copy(busy = true, version = 2))
            port.send(view)
            port.send(view)
            return port.choices.size
        }
        assertEquals(1, attempt(exact))
        assertEquals(0, attempt(exact, stale = true))
        assertEquals(0, attempt(exact, switched = true))
        assertEquals(0, attempt(exact.copy(selection = BotFileSelection(path = "file", agent = "other"))))
        assertEquals(0, attempt(exact.copy(cards = BotFileCards(listOf(card, card)))))
        assertEquals(0, attempt(exact.copy(cards = BotFileCards(listOf(card.copy(drafts = listOf("other")))))))
        assertEquals(0, attempt(exact.copy(failed = true)))
    }

    @Test
    fun anOldWindowCannotPublishIntoANewOne() {
        val model = BotFileScreenModel()
        val old = Port()
        val current = Port()
        model.bind(old)
        model.bind(current)
        current.send(BotFileUi(version = 1, text = "current"))
        old.send(BotFileUi(version = 2, text = "old"))
        assertEquals("current", model.ui.value.text)
        assertTrue(old.closed)
    }

    @Test
    fun membershipChangeClearsQueuedGesturesAndText() {
        val model = BotFileScreenModel()
        val window = Port()
        model.bind(window)
        window.send(BotFileUi(version = 1, text = "earlier"))
        window.live = false
        model.export(true)
        assertEquals(0, window.exports)
        assertTrue(window.closed)
        assertEquals(BotFileUi(), model.ui.value)
    }

    @Test
    fun aCardsShareReachesOnlyTheBoundDevice() {
        val model = BotFileScreenModel()
        val window = Port()
        val card = BotFileCard("map.png", "map.png", "", 0, 0, "", "", "", "Can't be edited here yet", emptyList(), handOver = true)
        model.bind(window)
        model.handOver(card, share = true)
        model.handOver(card, share = false)
        assertEquals(listOf("map.png" to true, "map.png" to false), window.handed)
        window.live = false
        model.handOver(card, share = true)
        assertEquals(2, window.handed.size)
        assertTrue(window.closed)
    }

    @Test
    fun aDelayedSnapshotCannotRewindTheEditor() {
        val model = BotFileScreenModel()
        val window = Port()
        model.bind(window)
        window.send(BotFileUi(version = 3, text = "later", canExport = false))
        window.send(BotFileUi(version = 2, text = "earlier", canExport = true))
        assertEquals("later", model.ui.value.text)
        assertEquals(false, model.ui.value.canExport)
        model.edit("local", 5)
        assertEquals("local", window.lastEdit)
        assertEquals("later", model.ui.value.text)
    }
}
