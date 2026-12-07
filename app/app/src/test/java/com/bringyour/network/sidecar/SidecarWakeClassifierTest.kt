package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SidecarWakeClassifierTest {
    @Test
    fun acceptsEachClassAndPreservesExactVersionTextOnEveryCall() {
        val classes = listOf(
            "mail" to WakeClass.MAIL,
            "team" to WakeClass.TEAM,
            "evs" to WakeClass.EVS,
            "core" to WakeClass.CORE,
            "support" to WakeClass.SUPPORT,
        )
        val versions = listOf("1", "9007199254740993", "18446744073709551615")
        for ((wireClass, topicClass) in classes) {
            for (version in versions) {
                val data = mapOf("v" to version, "t" to wireClass)
                val expected = WakeHint(topicClass = topicClass, version = version)
                assertEquals(expected, classifyWake(data))
                assertEquals(expected, classifyWake(data))
            }
        }
    }

    @Test
    fun acceptsLowerAndRepeatedVersionsOfTheSameClass() {
        for (version in listOf("18446744073709551615", "1", "1", "9999999999999999999")) {
            assertEquals(
                WakeHint(topicClass = WakeClass.EVS, version = version),
                classifyWake(mapOf("t" to "evs", "v" to version)),
            )
        }
    }

    @Test
    fun rejectsMapsWithMissingOrExtraFields() {
        for (data in listOf(
            emptyMap(),
            mapOf("t" to "mail"),
            mapOf("v" to "1"),
            mapOf("topic" to "mail", "v" to "1"),
            mapOf("t" to "mail", "version" to "1"),
            mapOf("t" to "mail", "v" to "1", "extra" to ""),
        )) {
            assertNull("Unexpected wake for $data", classifyWake(data))
        }
    }

    @Test
    fun rejectsUnknownClassesAndFullTopics() {
        for (topic in listOf("", "MAIL", " mail", "mail ", "compute", "evs:fixture-repo")) {
            assertNull("Unexpected wake for class $topic", classifyWake(mapOf("t" to topic, "v" to "1")))
        }
    }

    @Test
    fun rejectsNonCanonicalAndOutOfRangeVersions() {
        val versions = listOf(
            "", "0", "00", "01", "+1", "-1", " 1", "1 ", "1\n", "1e3", "1.0", "1_000",
            "\u0661", "1\uff11", "18446744073709551616", "100000000000000000000",
        )
        for (version in versions) {
            assertNull("Unexpected wake for version $version", classifyWake(mapOf("t" to "support", "v" to version)))
        }
    }
}
