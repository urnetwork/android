package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SidecarLocalEngineTest {
    private val opened = mutableListOf<Pair<String, Long>>()
    private val refused = mutableListOf<String?>()

    private fun engine(
        library: String = "liblitert-lm.so",
        installed: Set<String> = setOf("litert-lm"),
        memoryByteCount: Long = 8L shl 30,
        open: (String, Long) -> String = { name, memory -> opened += name to memory; "engine" },
    ) = localEngineOf(library, installed::contains, memoryByteCount, { refused += it.message }, open)

    @Test
    fun theSdkIsGivenTheFilesNameAndThePhonesMemory() {
        assertEquals("engine", engine())
        assertEquals(listOf("liblitert-lm.so" to (8L shl 30)), opened)
    }

    @Test
    fun aBuildOrAPhoneWithoutTheLibraryHasNoEngine() {
        assertNull(engine(library = ""))
        assertNull(engine(installed = emptySet()))
        assertNull(engine(memoryByteCount = 0))
        assertEquals(emptyList<Pair<String, Long>>(), opened)
    }

    @Test
    fun aRefusedPhoneHasNoEngineAndTheAppStarts() {
        assertNull(engine(open = { _, _ -> error("no engine for this processor") }))
        assertEquals(listOf<String?>("no engine for this processor"), refused)
    }
}
