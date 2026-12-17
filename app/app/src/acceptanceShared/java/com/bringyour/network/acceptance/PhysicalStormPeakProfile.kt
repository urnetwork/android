package com.bringyour.network.acceptance

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The profiled connect storm (debug only): the storm sampler watches Go's
 * runtime total and, at the first sample at or above a threshold and again at
 * each new maximum after it, captures what the process holds: a heap profile
 * (inuse_space, from the build's diagnostic heap profile rate), a goroutine
 * profile aggregated by stack, the Go runtime's memory classes and the device's
 * memory ledger and brake. One baseline capture at connected idle comes first,
 * on the runner's command. The runner pulls every capture the index lists.
 */
internal const val STORM_PEAK_PROFILE_ARGUMENT = "stormPeakProfile"
internal const val STORM_PEAK_THRESHOLD_ARGUMENT = "stormPeakThresholdBytes"
internal const val STORM_PEAK_DEFAULT_THRESHOLD_BYTES = 40L * 1024 * 1024
internal const val STORM_PEAK_MIN_INTERVAL_MILLIS = 10_000L
internal const val STORM_PEAK_MAX_CAPTURES = 5

/** The one diagnostic heap profile rate (physical_memory_profile.mjs DIAGNOSTIC_PROFILE_RATE_BYTES). */
internal const val STORM_PEAK_PROFILE_RATE_BYTES = 65_536L

internal const val STORM_PEAK_CAPTURE_VERB = "storm-peak-capture"
internal const val STORM_PEAK_BASELINE_LABEL = "baseline"
internal const val STORM_PEAK_INDEX_NAME = "physical-peak-index.ndjson"
internal const val STORM_PEAK_FILE_PREFIX = "physical-peak-"

private const val STORM_PEAK_MIB = 1024L * 1024

internal data class PhysicalStormPeakProfileLaunch(val thresholdBytes: Long)

/**
 * Absent is off. "1" requires the connect storm launch, a private debug build
 * and the diagnostic heap profile rate the build linked; the threshold is
 * optional, 16 to 128 MiB, 40 MiB by default.
 */
internal fun physicalStormPeakProfileRequested(
    argument: String?,
    thresholdArgument: String?,
    connectStorm: Boolean,
    privateDebug: Boolean,
    profileRateBytes: Long,
): PhysicalStormPeakProfileLaunch? {
    require(argument == null || argument == "1") { "invalid storm peak profile option" }
    if (argument == null) {
        require(thresholdArgument == null) { "a storm peak threshold requires the storm peak profile" }
        return null
    }
    require(connectStorm) { "storm peak profile requires the connect storm launch" }
    check(privateDebug) { "storm peak profile requires a private debug build" }
    require(profileRateBytes == STORM_PEAK_PROFILE_RATE_BYTES) {
        "storm peak profile requires the diagnostic heap profile rate"
    }
    val threshold = thresholdArgument?.let {
        require(Regex("[1-9][0-9]{0,9}").matches(it)) { "invalid storm peak threshold" }
        it.toLong()
    } ?: STORM_PEAK_DEFAULT_THRESHOLD_BYTES
    require(threshold in 16 * STORM_PEAK_MIB..128 * STORM_PEAK_MIB) { "storm peak threshold out of range" }
    return PhysicalStormPeakProfileLaunch(threshold)
}

/** The capture verb exists only in a profiled storm, and only for the baseline. */
internal fun requirePhysicalStormPeakCommand(peakProfile: Boolean, verb: String, argument: String) {
    if (verb == STORM_PEAK_CAPTURE_VERB) {
        require(peakProfile && argument == STORM_PEAK_BASELINE_LABEL) { "storm peak capture requires the profiled storm launch" }
    }
}

/** A peak capture's label: peak-01 to peak-05. */
internal fun physicalStormPeakLabel(index: Int): String {
    require(index in 1..STORM_PEAK_MAX_CAPTURES) { "storm peak capture index out of range" }
    return "peak-%02d".format(index)
}

/** The files of one capture, all in the private acceptance directory. */
internal data class PhysicalStormPeakFiles(val manifest: String, val heapProfile: String, val goroutineProfile: String) {
    companion object {
        fun of(label: String): PhysicalStormPeakFiles {
            require(label == STORM_PEAK_BASELINE_LABEL || Regex("peak-0[1-5]").matches(label)) { "invalid storm peak label" }
            val base = STORM_PEAK_FILE_PREFIX + label
            return PhysicalStormPeakFiles("$base.json", "$base.heap.pprof", "$base.goroutines.txt")
        }
    }
}

/** A sample the policy turned into a capture. */
internal data class PhysicalStormPeakDecision(
    val index: Int,
    val label: String,
    val triggerBytes: Long,
    val runningMaxBytes: Long,
    val elapsedMs: Long,
)

/**
 * When a storm sample captures. Off until armed (after the baseline). The
 * first sample at or above the threshold captures; after it, a sample
 * captures only when it is above every value captured before, at least
 * [minIntervalMillis] after the last capture, while no capture is in flight,
 * and at most [maxCaptures] times. A suppressed new maximum is counted, not
 * queued: the next sample above the largest captured value is the next
 * candidate.
 */
internal class PhysicalStormPeakCapturePolicy(
    val thresholdBytes: Long,
    val minIntervalMillis: Long = STORM_PEAK_MIN_INTERVAL_MILLIS,
    val maxCaptures: Int = STORM_PEAK_MAX_CAPTURES,
) {
    private var armed = false
    private var captures = 0
    private var lastCaptureElapsedMs = 0L
    private var largestCapturedBytes = 0L
    private var runningMaxBytes = 0L
    private var firstCrossingElapsedMs: Long? = null
    private var rateLimitedCount = 0L
    private var limitSkippedCount = 0L
    private var busySkippedCount = 0L

    @Synchronized
    fun arm() {
        check(!armed) { "storm peak capture already armed" }
        armed = true
    }

    @Synchronized
    fun observe(runtimeBytes: Long, elapsedMs: Long, busy: Boolean): PhysicalStormPeakDecision? {
        if (!armed) return null
        runningMaxBytes = maxOf(runningMaxBytes, runtimeBytes)
        if (runtimeBytes < thresholdBytes) return null
        if (firstCrossingElapsedMs == null) firstCrossingElapsedMs = elapsedMs
        if (captures > 0 && runtimeBytes <= largestCapturedBytes) return null
        if (captures >= maxCaptures) {
            limitSkippedCount += 1
            return null
        }
        if (captures > 0 && elapsedMs - lastCaptureElapsedMs < minIntervalMillis) {
            rateLimitedCount += 1
            return null
        }
        if (busy) {
            busySkippedCount += 1
            return null
        }
        captures += 1
        lastCaptureElapsedMs = elapsedMs
        largestCapturedBytes = runtimeBytes
        return PhysicalStormPeakDecision(captures, physicalStormPeakLabel(captures), runtimeBytes, runningMaxBytes, elapsedMs)
    }

    @Synchronized
    fun statusFields(): Map<String, Any?> = linkedMapOf(
        "armed" to armed,
        "thresholdBytes" to thresholdBytes,
        "minIntervalMs" to minIntervalMillis,
        "maxCaptures" to maxCaptures,
        "peakCaptureCount" to captures,
        "largestCapturedBytes" to largestCapturedBytes,
        "runningMaxBytes" to runningMaxBytes,
        "firstCrossingElapsedMs" to firstCrossingElapsedMs,
        "rateLimitedCount" to rateLimitedCount,
        "limitSkippedCount" to limitSkippedCount,
        "busySkippedCount" to busySkippedCount,
    )
}

/** The reads and writers one capture uses; the session supplies the sdk's. */
internal interface PhysicalStormPeakReads {
    fun elapsedMs(): Long
    fun unixMs(): Long
    /** Go's runtime total (Sdk.getTotalRuntimeByteCount). */
    fun runtimeBytes(): Long
    /** The Go runtime's memory classes (Sdk.memoryClassesJsonForDiag), a JSON object. */
    fun memoryClassesJson(): String
    /** The allocator's MemStats fields (Sdk.getMemoryStats). */
    fun memStats(): Map<String, Long>
    /** The device's memory ledger (DeviceLocal.memoryUsed), null without a device. */
    fun ledger(): Map<String, Any?>?
    /** The device's memory brake (DeviceLocal.memoryBrakeJson), a JSON object, null without a device. */
    fun brakeJson(): String?
    fun writeGoroutineProfile(path: String)
    /** Forces a collection, then writes inuse and alloc samples (Sdk.writeHeapProfile). */
    fun writeHeapProfile(path: String)
}

/**
 * One capture set: the cheap reads first, so they describe the moment of the
 * trigger, then the goroutine profile, then the heap profile (whose forced
 * collection changes what the process holds), then the runtime again. A step
 * that fails is named in the manifest and the rest still run; the manifest is
 * written last, atomically, and the index line after it, so a listed capture
 * is complete on the phone.
 */
internal class PhysicalStormPeakCapturer(
    private val directory: File,
    private val identity: Map<String, Any?>,
    private val reads: PhysicalStormPeakReads,
    private val writeFile: (File, String) -> Unit,
) {
    fun capture(label: String, kind: String, phase: String, decision: PhysicalStormPeakDecision?, thresholdBytes: Long): Map<String, Any?> {
        require(kind == "baseline" && label == STORM_PEAK_BASELINE_LABEL && decision == null ||
            kind == "peak" && decision != null && decision.label == label) { "storm peak capture kind and label disagree" }
        val files = PhysicalStormPeakFiles.of(label)
        val failures = mutableListOf<String>()
        fun <T> step(name: String, action: () -> T): T? = try {
            action()
        } catch (error: InterruptedException) {
            throw error
        } catch (error: Exception) {
            failures += "$name: ${error.javaClass.simpleName}"
            null
        }
        val startedElapsedMs = reads.elapsedMs()
        val startedUnixMs = reads.unixMs()
        val before = linkedMapOf<String, Any?>(
            "goRuntimeBytes" to step("runtime-before") { reads.runtimeBytes() },
            "memoryClasses" to step("memory-classes-before") { PhysicalRawJson(reads.memoryClassesJson()) },
            "memStats" to step("mem-stats-before") { reads.memStats() },
            "ledger" to step("ledger") { reads.ledger() },
            "memoryBrake" to step("memory-brake") { reads.brakeJson()?.let(::PhysicalRawJson) },
        )
        val goroutineFile = File(directory, files.goroutineProfile)
        val goroutineStarted = reads.elapsedMs()
        step("goroutine-profile") { reads.writeGoroutineProfile(goroutineFile.absolutePath) }
        val goroutineDuration = reads.elapsedMs() - goroutineStarted
        val heapFile = File(directory, files.heapProfile)
        val heapStarted = reads.elapsedMs()
        step("heap-profile") { reads.writeHeapProfile(heapFile.absolutePath) }
        val heapDuration = reads.elapsedMs() - heapStarted
        val after = linkedMapOf<String, Any?>(
            "goRuntimeBytes" to step("runtime-after") { reads.runtimeBytes() },
            "memoryClasses" to step("memory-classes-after") { PhysicalRawJson(reads.memoryClassesJson()) },
        )
        for ((name, file) in listOf("goroutine-profile" to goroutineFile, "heap-profile" to heapFile)) {
            if (!file.isFile || file.length() <= 0) failures += "$name: empty"
        }
        val manifest = linkedMapOf<String, Any?>(
            "type" to "physical-storm-peak-capture",
            "schemaVersion" to 1,
            "label" to label,
            "kind" to kind,
            "index" to (decision?.index ?: 0),
        )
        manifest.putAll(identity)
        manifest.putAll(linkedMapOf(
            "phase" to phase,
            "thresholdBytes" to thresholdBytes,
            "trigger" to decision?.let {
                linkedMapOf("goRuntimeBytes" to it.triggerBytes, "runningMaxBytes" to it.runningMaxBytes, "elapsedMs" to it.elapsedMs)
            },
            "startedElapsedMs" to startedElapsedMs,
            "startedUnixMs" to startedUnixMs,
            "before" to before,
            "goroutineProfile" to linkedMapOf("name" to files.goroutineProfile, "bytes" to goroutineFile.length(),
                "durationMs" to goroutineDuration, "debug" to 1),
            "heapProfile" to linkedMapOf("name" to files.heapProfile, "bytes" to heapFile.length(),
                "durationMs" to heapDuration, "sampleType" to "inuse_space", "forcedCollection" to true),
            "after" to after,
            "completedElapsedMs" to reads.elapsedMs(),
            "failures" to failures.toList(),
        ))
        writeFile(File(directory, files.manifest), physicalJsonText(manifest) + "\n")
        val manifestBytes = File(directory, files.manifest).length()
        val line = linkedMapOf<String, Any?>("label" to label, "kind" to kind, "index" to (decision?.index ?: 0),
            "manifest" to files.manifest, "manifestBytes" to manifestBytes, "heapProfile" to files.heapProfile,
            "goroutineProfile" to files.goroutineProfile, "failureCount" to failures.size)
        File(directory, STORM_PEAK_INDEX_NAME).appendText(physicalJsonText(line) + "\n")
        return line
    }
}

/** An object the sdk already encoded as JSON, embedded as it is. */
internal class PhysicalRawJson(val text: String)

/** JSON text of maps, lists, strings, numbers, booleans, null and raw sdk JSON. */
internal fun physicalJsonText(value: Any?): String = physicalJsonElement(value).toString()

internal fun physicalJsonElement(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is PhysicalRawJson -> Json.parseToJsonElement(value.text)
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Map<*, *> -> JsonObject(value.entries.associate { (key, item) -> key.toString() to physicalJsonElement(item) })
    is Iterable<*> -> JsonArray(value.map(::physicalJsonElement))
    else -> throw IllegalArgumentException("unsupported JSON value")
}

/** Removes every earlier session's capture files, so an index lists only this session's. */
internal fun clearPhysicalStormPeakFiles(directory: File) {
    directory.listFiles()?.forEach { file ->
        if (file.name.startsWith(STORM_PEAK_FILE_PREFIX)) check(file.delete() || !file.exists()) { "stale storm peak file remains" }
    }
}
