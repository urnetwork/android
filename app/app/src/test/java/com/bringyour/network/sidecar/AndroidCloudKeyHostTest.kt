package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The keystore's name for a cloud machine's key is made of its id alone, so no other name reaches another key. */
class AndroidCloudKeyHostTest {
    @Test
    fun aKeyIsNamedByItsMachine() {
        assertEquals("sidecar_cloud_0190a1b2-0000-7000-8000-000000000001", cloudKeyAlias("0190a1b2-0000-7000-8000-000000000001"))
        for (other in listOf(null, "", "sidecar", "0190a1b2-0000-7000-8000-00000000000", "../0190a1b2-0000-7000-8000-0000000001")) {
            assertThrows(IllegalArgumentException::class.java) { cloudKeyAlias(other) }
        }
    }
}
