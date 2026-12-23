package com.bringyour.network.ui.kit

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one copy of every sidecar page: "copied" is said only once the clipboard has the text. */
class KitCopyTest {

    private val scheduler = TestCoroutineScheduler()
    private val log = mutableListOf<String>()

    private fun copy(put: suspend () -> Unit) = KitCopy(
        CoroutineScope(StandardTestDispatcher(scheduler)),
        put = { label, text, sensitive ->
            log += "put $label $text $sensitive"
            put()
        },
        say = { log += "say" },
    )

    @Test
    fun copiedIsSaidOnceTheClipboardHasTheText() {
        val taken = CompletableDeferred<Unit>()
        copy { taken.await() }("Address", "ana@example.com", false) { log += "copied" }
        scheduler.runCurrent()
        assertEquals(listOf("put Address ana@example.com false"), log)

        taken.complete(Unit)
        scheduler.runCurrent()
        assertEquals(listOf("put Address ana@example.com false", "say", "copied"), log)
    }

    @Test
    fun nothingIsSaidWhereTheClipboardRefuses() {
        copy { throw SecurityException("refused") }("Password", "value", true) { log += "copied" }
        // the refusal ends here: nothing is thrown at the page
        scheduler.runCurrent()
        assertEquals(listOf("put Password value true"), log)
    }
}
