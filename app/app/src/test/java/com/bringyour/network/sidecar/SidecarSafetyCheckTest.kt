package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SidecarSafetyCheckTest {
    private val opened = mutableListOf<String>()
    private val refused = mutableListOf<String?>()

    private fun checker(installed: Set<String> = setOf("onnxruntime"), open: (String) -> String? = { opened += it; "check" }) =
        safetyCheckerOf(installed::contains, { refused += it.message }, open)

    @Test
    fun theSdkIsGivenTheFilesName() {
        assertEquals("check", checker())
        assertEquals(listOf("libonnxruntime.so"), opened)
    }

    @Test
    fun aPackageWithoutTheLibraryHasNoCheck() {
        assertNull(checker(installed = emptySet()))
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun aPhoneThatTheSdkRefusesHasNoCheckAndTheAppStarts() {
        assertNull(checker(open = { error("no check for this processor") }))
        assertEquals(listOf<String?>("no check for this processor"), refused)
    }
}
