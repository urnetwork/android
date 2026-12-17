package com.bringyour.network.sidecar

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionHandlesTest {
    // Distinct handles compare equal just as two gomobile Sidecars do.
    private data class Handle(val fields: List<String> = emptyList())
    private class Session(val handle: Handle)

    @Test
    fun aCollectorThatMissesTheCloseBindsTheReplacement() = runTest {
        val first = Handle()
        val second = Handle()
        assertEquals(first, second)
        assertNotSame(first, second)
        val sessions = MutableStateFlow<Session?>(Session(first))
        val handles = sessions.sessionHandles { it.handle }
        val seen = mutableListOf<Handle?>()
        backgroundScope.launch { handles.collect { seen.add(it) } }
        runCurrent()
        assertSame(first, seen.single())

        sessions.value = null
        assertNull(handles.value)
        sessions.value = Session(second)
        assertSame(second, handles.value)
        runCurrent()
        assertEquals(2, seen.size)
        assertSame(second, seen.last())

        sessions.value = null
        runCurrent()
        assertEquals(3, seen.size)
        assertNull(seen.last())
    }
}
