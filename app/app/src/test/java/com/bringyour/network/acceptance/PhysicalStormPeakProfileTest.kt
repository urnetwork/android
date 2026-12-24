package com.bringyour.network.acceptance

import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The profiled storm's launch, its capture policy and one capture set, without a device. */
class PhysicalStormPeakProfileTest {
    private val mib = 1024L * 1024

    @Test
    fun onlyAProfiledDebugStormAtTheDiagnosticRateOptsIn() {
        assertNull(physicalStormPeakProfileRequested(null, null, true, true, 0))
        assertNull(physicalStormPeakProfileRequested(null, null, false, false, STORM_PEAK_PROFILE_RATE_BYTES))
        assertEquals(40 * mib, physicalStormPeakProfileRequested("1", null, true, true, 65_536)?.thresholdBytes)
        assertEquals(36 * mib, physicalStormPeakProfileRequested("1", (36 * mib).toString(), true, true, 65_536)?.thresholdBytes)
        assertThrows(IllegalStateException::class.java) { physicalStormPeakProfileRequested("1", null, true, false, 65_536) }
        for ((argument, threshold, storm, rate) in listOf(
            Quad("0", null, true, 65_536L),
            Quad("true", null, true, 65_536L),
            Quad("1", null, false, 65_536L),
            Quad("1", null, true, 0L),
            Quad("1", null, true, 262_144L),
            Quad("1", "0", true, 65_536L),
            Quad("1", "40MiB", true, 65_536L),
            Quad("1", (8 * mib).toString(), true, 65_536L),
            Quad("1", (129 * mib).toString(), true, 65_536L),
            Quad(null, (40 * mib).toString(), true, 65_536L),
        )) {
            assertThrows("$argument $threshold $storm $rate", IllegalArgumentException::class.java) {
                physicalStormPeakProfileRequested(argument, threshold, storm, true, rate)
            }
        }
    }

    @Test
    fun theRunnerRefusesPeakCapturesOutsideAStormLaunchBeforeTheAppStarts() {
        val storm = mapOf(HOSTED_H1_POLICY_ARGUMENT to HOSTED_H1_POLICY, "class" to HOSTED_H1_SESSION_CLASS,
            "acceptanceBuildId" to "fixture-build", CONNECT_STORM_ARGUMENT to "1")
        requireHostedH1Startup((storm + mapOf(STORM_PEAK_PROFILE_ARGUMENT to "1", STORM_PEAK_THRESHOLD_ARGUMENT to "41943040"))::get)
        for (arguments in listOf(
            storm - CONNECT_STORM_ARGUMENT + (STORM_PEAK_PROFILE_ARGUMENT to "1"),
            storm + (STORM_PEAK_PROFILE_ARGUMENT to "0"),
            storm + (STORM_PEAK_THRESHOLD_ARGUMENT to "41943040"),
        )) {
            assertThrows(IllegalArgumentException::class.java) { requireHostedH1Startup(arguments::get) }
        }
    }

    @Test
    fun theCaptureVerbExistsOnlyForTheBaselineOfAProfiledStorm() {
        requirePhysicalStormPeakCommand(true, STORM_PEAK_CAPTURE_VERB, "baseline")
        assertThrows(IllegalArgumentException::class.java) { requirePhysicalStormPeakCommand(false, STORM_PEAK_CAPTURE_VERB, "baseline") }
        for (argument in listOf("", "peak-01", "Baseline")) {
            assertThrows(IllegalArgumentException::class.java) { requirePhysicalStormPeakCommand(true, STORM_PEAK_CAPTURE_VERB, argument) }
        }
        for (verb in listOf("phase", "connect", "storm-sampler", "heap-profile", "finish")) {
            requirePhysicalStormPeakCommand(false, verb, "")
        }
        assertEquals(PhysicalStormPeakFiles("physical-peak-peak-03.json", "physical-peak-peak-03.heap.pprof",
            "physical-peak-peak-03.goroutines.txt"), PhysicalStormPeakFiles.of(physicalStormPeakLabel(3)))
        assertEquals("physical-peak-baseline.json", PhysicalStormPeakFiles.of("baseline").manifest)
        for (label in listOf("peak-06", "peak-1", "../x", "")) {
            assertThrows(IllegalArgumentException::class.java) { PhysicalStormPeakFiles.of(label) }
        }
        assertThrows(IllegalArgumentException::class.java) { physicalStormPeakLabel(6) }
    }

    /**
     * Nothing captures before the baseline arms it. The first sample at the
     * threshold captures; after it only a new maximum above every captured
     * value, at least 10 s after the last capture and with none in flight,
     * captures, at most five times. Suppressed maxima are counted.
     */
    @Test
    fun theFirstCrossingAndEachLaterMaximumCaptureWithinTheLimits() {
        val policy = PhysicalStormPeakCapturePolicy(40 * mib)
        assertNull(policy.observe(45 * mib, 1_000, false))
        policy.arm()
        assertThrows(IllegalStateException::class.java) { policy.arm() }
        assertNull(policy.observe(39 * mib, 2_000, false))
        val first = policy.observe(40 * mib, 2_250, false)
        assertEquals(PhysicalStormPeakDecision(1, "peak-01", 40 * mib, 40 * mib, 2_250), first)
        // a new maximum within 10 s is suppressed, and not queued
        assertNull(policy.observe(44 * mib, 5_000, false))
        // after 10 s only a value above the largest captured one captures
        assertNull(policy.observe(40 * mib, 12_500, false))
        assertEquals("peak-02", policy.observe(43 * mib, 12_750, false)?.label)
        // a maximum while a capture is in flight is skipped
        assertNull(policy.observe(48 * mib, 23_000, true))
        assertEquals(PhysicalStormPeakDecision(3, "peak-03", 48 * mib + 1, 48 * mib + 1, 23_250), policy.observe(48 * mib + 1, 23_250, false))
        assertEquals("peak-04", policy.observe(49 * mib, 33_250, false)?.label)
        assertEquals("peak-05", policy.observe(50 * mib, 43_250, false)?.label)
        // five is the limit
        assertNull(policy.observe(51 * mib, 60_000, false))
        val fields = policy.statusFields()
        assertEquals(true, fields["armed"])
        assertEquals(5, fields["peakCaptureCount"])
        assertEquals(50 * mib, fields["largestCapturedBytes"])
        assertEquals(51 * mib, fields["runningMaxBytes"])
        assertEquals(2_250L, fields["firstCrossingElapsedMs"])
        assertEquals(1L, fields["rateLimitedCount"])
        assertEquals(1L, fields["busySkippedCount"])
        assertEquals(1L, fields["limitSkippedCount"])
        assertEquals(10_000L, STORM_PEAK_MIN_INTERVAL_MILLIS)
        assertEquals(5, STORM_PEAK_MAX_CAPTURES)
    }

    private class FakeReads : PhysicalStormPeakReads {
        var now = 1_000L
        var runtime = 41 * 1024L * 1024
        var failHeap = false
        val order = mutableListOf<String>()
        override fun elapsedMs(): Long = now.also { now += 10 }
        override fun unixMs(): Long = 1_700_000_000_000L + now
        override fun runtimeBytes(): Long = runtime.also { order += "runtime" }
        override fun memoryClassesJson(): String = """{"heap_objects":123,"profiling_buckets":456}""".also { order += "classes" }
        override fun memStats(): Map<String, Long> = mapOf("gcSystemBytes" to 7L).also { order += "memstats" }
        override fun ledger(): Map<String, Any?> = mapOf("dialLedgerUsedBytes" to 1024L, "transferRootUsedBytes" to 2048L).also { order += "ledger" }
        override fun brakeJson(): String = """{"enabled":true,"state":"engaged","events":[]}""".also { order += "brake" }
        override fun writeGoroutineProfile(path: String) {
            order += "goroutines"
            File(path).writeText("goroutine profile: total 1\n")
        }
        override fun writeHeapProfile(path: String) {
            order += "heap"
            if (failHeap) throw IllegalStateException("synthetic heap profile failure")
            File(path).writeBytes(byteArrayOf(1, 2, 3))
            runtime = 35 * 1024L * 1024
        }
    }

    /**
     * The cheap reads describe the trigger's moment, before the goroutine
     * profile and the heap profile's forced collection; the manifest, written
     * last, names the files and their sizes, and the index line follows it.
     */
    @Test
    fun oneCaptureReadsFirstThenProfilesAndListsItselfLast() {
        val directory = Files.createTempDirectory("storm-peak").toFile()
        try {
            val reads = FakeReads()
            val identity = linkedMapOf<String, Any?>("sessionId" to "synthetic-session", "pid" to 4321L)
            val capturer = PhysicalStormPeakCapturer(directory, identity, reads) { file, text -> file.writeText(text) }
            val decision = PhysicalStormPeakDecision(1, "peak-01", 41 * mib, 42 * mib, 5_000)
            val line = capturer.capture("peak-01", "peak", "storm-c-underlay", decision, 40 * mib)
            assertEquals(listOf("runtime", "classes", "memstats", "ledger", "brake", "goroutines", "heap", "runtime", "classes"), reads.order)
            assertEquals(0, line["failureCount"])
            assertEquals("physical-peak-peak-01.json", line["manifest"])
            val manifest = Json.parseToJsonElement(File(directory, "physical-peak-peak-01.json").readText()).jsonObject
            assertEquals("physical-storm-peak-capture", manifest["type"]?.jsonPrimitive?.content)
            assertEquals("synthetic-session", manifest["sessionId"]?.jsonPrimitive?.content)
            assertEquals(41 * mib, manifest["before"]!!.jsonObject["goRuntimeBytes"]!!.jsonPrimitive.long)
            assertEquals(35 * mib, manifest["after"]!!.jsonObject["goRuntimeBytes"]!!.jsonPrimitive.long)
            assertEquals("engaged", manifest["before"]!!.jsonObject["memoryBrake"]!!.jsonObject["state"]!!.jsonPrimitive.content)
            assertEquals(456L, manifest["before"]!!.jsonObject["memoryClasses"]!!.jsonObject["profiling_buckets"]!!.jsonPrimitive.long)
            assertEquals(1024L, manifest["before"]!!.jsonObject["ledger"]!!.jsonObject["dialLedgerUsedBytes"]!!.jsonPrimitive.long)
            assertEquals(3L, manifest["heapProfile"]!!.jsonObject["bytes"]!!.jsonPrimitive.long)
            assertEquals(41 * mib, manifest["trigger"]!!.jsonObject["goRuntimeBytes"]!!.jsonPrimitive.long)
            assertTrue(manifest["failures"]!!.jsonArray.isEmpty())
            val index = File(directory, STORM_PEAK_INDEX_NAME).readLines()
            assertEquals(1, index.size)
            assertEquals(File(directory, "physical-peak-peak-01.json").length(),
                (Json.parseToJsonElement(index[0]) as JsonObject)["manifestBytes"]!!.jsonPrimitive.long)

            // a failed step is named and the capture still completes its manifest
            reads.failHeap = true
            val baseline = capturer.capture("baseline", "baseline", "storm-peak-capture-baseline", null, 40 * mib)
            assertEquals(2, baseline["failureCount"])
            val failed = Json.parseToJsonElement(File(directory, "physical-peak-baseline.json").readText()).jsonObject
            assertEquals(listOf("heap-profile: IllegalStateException", "heap-profile: empty"),
                failed["failures"]!!.jsonArray.map { it.jsonPrimitive.content })
            assertEquals(2, File(directory, STORM_PEAK_INDEX_NAME).readLines().size)
            assertThrows(IllegalArgumentException::class.java) {
                capturer.capture("peak-02", "peak", "x", decision, 40 * mib)
            }
            assertThrows(IllegalArgumentException::class.java) {
                capturer.capture("baseline", "peak", "x", null, 40 * mib)
            }

            // a new session starts from no capture files
            File(directory, "physical-memory.ndjson").writeText("kept\n")
            clearPhysicalStormPeakFiles(directory)
            assertEquals(listOf("physical-memory.ndjson"), directory.list()!!.toList())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun theEncoderWritesMapsListsNumbersAndTheSdksOwnJson() {
        assertEquals("""{"a":1,"b":[true,null,"x"],"c":{"d":2}}""",
            physicalJsonText(linkedMapOf("a" to 1, "b" to listOf(true, null, "x"), "c" to PhysicalRawJson("""{"d":2}"""))))
        assertThrows(IllegalArgumentException::class.java) { physicalJsonText(mapOf("a" to Any())) }
        assertEquals("""{"a":"quote\""}""", physicalJsonText(mapOf("a" to "quote\"")))
    }

    private data class Quad(val argument: String?, val threshold: String?, val storm: Boolean, val rate: Long)
}
