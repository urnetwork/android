package com.bringyour.network.ui.bot.files

import com.bringyour.sdk.FileEditorViewController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Android holds of the sdk's file editor: whose it is, and what was drawn last. The editing is tested in the sdk. */
@OptIn(ExperimentalCoroutinesApi::class)
class BotFileScreenModelTest {
    private class Port(var next: BotFileShown = BotFileShown()) : BotFilePort {
        var live = true
        var closed = false
        var readCount = 0
        lateinit var changed: () -> Unit

        // no test reaches the sdk
        override val controller: FileEditorViewController get() = error("the editor was used")
        override fun current() = live
        override fun listen(changed: () -> Unit) { this.changed = changed }
        override fun read(held: BotFileShown): BotFileShown { readCount++; return next }
        override fun close() { closed = true }
    }

    private fun shown(version: Long, text: String) = BotFileShown(BotFileUi(version = version, closed = false), BotFileText(version, text, 0))

    private fun TestScope.model() = BotFileScreenModel(backgroundScope, StandardTestDispatcher(testScheduler))

    @Test
    fun anEditorThatWasReplacedDrawsNothing() = runTest {
        val model = model()
        val old = Port(shown(2, "old"))
        val current = Port(shown(1, "current"))
        model.bind(old)
        old.changed()
        model.bind(current)
        assertTrue(old.closed)
        current.changed()
        old.changed()
        runCurrent()
        assertEquals("current", model.shown.value.text?.text)
        assertEquals(0, old.readCount)
    }

    @Test
    fun aCardsShareReachesOnlyTheBoundDevice() = runTest {
        val model = model()
        val window = Port()
        val reached = mutableListOf<String>()
        val handing = object : BotFilePort by window {
            override val controller: FileEditorViewController get() {
                reached += "editor"
                error("the editor was used")
            }
        }
        val actions = BotFileModelActions(model) { reached += "to an app" }
        model.bind(handing)
        for (share in listOf(true, false)) runCatching { actions.handOver("map.png", share) }
        // the picker is for another app before the editor is asked, as for the editor's own Share
        assertEquals(listOf("to an app", "editor", "to an app", "editor"), reached)
        window.live = false
        actions.handOver("map.png", share = true)
        assertEquals(listOf("to an app"), reached.drop(4))
        assertTrue(window.closed)
    }

    @Test
    fun aMemberThatChangedLosesTheTextAndTheGesture() = runTest {
        val model = model()
        val port = Port(shown(1, "earlier"))
        model.bind(port)
        port.changed()
        runCurrent()
        assertEquals("earlier", model.shown.value.text?.text)
        port.live = false
        model.act { error("a gesture ran for another member") }
        assertTrue(port.closed)
        assertEquals(BotFileShown(), model.shown.value)
    }

    @Test
    fun aMemberThatChangedIsSeenBeforeTheNextRead() = runTest {
        val model = model()
        val port = Port(shown(1, "earlier"))
        model.bind(port)
        port.live = false
        port.changed()
        runCurrent()
        assertEquals(0, port.readCount)
        assertTrue(port.closed)
        assertEquals(BotFileShown(), model.shown.value)
    }

    @Test
    fun anOlderReadDoesNotRewindTheScreen() = runTest {
        val model = model()
        val port = Port(shown(3, "later"))
        model.bind(port)
        port.changed()
        runCurrent()
        val later = model.shown.value
        port.next = shown(2, "earlier")
        port.changed()
        runCurrent()
        assertSame(later, model.shown.value)
        assertFalse(port.closed)
    }

    @Test
    fun changesThatComeTogetherAreReadOnce() = runTest {
        val model = model()
        val port = Port(shown(1, "text"))
        model.bind(port)
        repeat(100) { port.changed() }
        runCurrent()
        assertEquals(1, port.readCount)
    }
}
