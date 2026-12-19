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
        override fun choose(path: String, draft: String) = Unit
        override fun edit(text: String, cursor: Int) { lastEdit = text }
        override fun history(forward: Boolean) = Unit
        override fun find(query: String, advance: Boolean) = Unit
        override fun save(choice: String) = Unit
        override fun export(share: Boolean) { exports++ }
        override fun back(discard: Boolean) = Unit
        override fun checkpoint() = Unit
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
