package com.bringyour.network.autofill

import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillChooserTest {
    @Test
    fun coldChooserRequiresTheOriginalLoginAndPositiveAvailability() = runTest {
        val settings = AutofillSettings.default()
        val open = MutableStateFlow(false)
        var current = true
        var cancelled = false
        fun offer() = async { awaitAutofillAvailability(open, { current }, { cancelled }, settings) }

        assertFalse(offer().await())
        val cold = offer()
        yield()
        assertFalse(cold.isCompleted)
        open.value = true
        assertTrue(cold.await())
        open.value = false
        val replaced = offer()
        yield()
        current = false
        open.value = true
        assertFalse(replaced.await())
        current = true
        open.value = false
        val ended = offer()
        yield()
        cancelled = true
        open.value = true
        assertFalse(ended.await())
    }
}
