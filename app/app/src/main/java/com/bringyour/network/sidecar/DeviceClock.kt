package com.bringyour.network.sidecar

import com.bringyour.network.ui.shell.DeviceClockNotice
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How often the shell reads the clock. The sdk sends no event for it, and a read asks nothing of the network. */
internal data class DeviceClockSettings(val readEvery: Duration = 10.seconds)

/** Sidecar.deviceClock()'s answer, as far as the app reads it (sdk/sidecar_device_clock.go). */
@Serializable
private data class DeviceClockAnswer(
    @SerialName("v") val version: Int = 0,
    val wrong: Boolean = false,
    @SerialName("device_ahead_ms") val deviceAheadMillis: Long = 0,
)

private const val DEVICE_CLOCK_VERSION = 1
private const val MINUTE_MILLIS = 60_000L
private const val HOUR_MINUTES = 60L

/**
 * What to say of the clock the sdk answered, or null for a right one. An answer the app cannot read says nothing: the
 * person never reads that their clock is wrong on a guess. Rounded to the minute, as the sdk's own words are.
 */
internal fun deviceClockNoticeOf(json: String): DeviceClockNotice? {
    val answer = runCatching { SidecarJson.decodeFromString<DeviceClockAnswer>(json) }.getOrNull() ?: return null
    if (answer.version != DEVICE_CLOCK_VERSION || !answer.wrong || answer.deviceAheadMillis == 0L) return null
    val minutes = (abs(answer.deviceAheadMillis) + MINUTE_MILLIS / 2) / MINUTE_MILLIS
    return DeviceClockNotice(ahead = 0 < answer.deviceAheadMillis, hours = minutes / HOUR_MINUTES, minutes = minutes % HOUR_MINUTES)
}

/**
 * The clock as each open Sidecar measures it: read once it opens and every [DeviceClockSettings.readEvery] after, so the
 * line goes soon after the person has set the clock. Nothing is said while none is open, or after a read that failed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <Handle : Any> deviceClockNotices(
    open: Flow<Handle?>,
    settings: DeviceClockSettings = DeviceClockSettings(),
    read: (Handle) -> String,
): Flow<DeviceClockNotice?> = open.flatMapLatest { handle ->
    if (handle == null) {
        flowOf<DeviceClockNotice?>(null)
    } else {
        flow<DeviceClockNotice?> {
            while (true) {
                emit(runCatching { read(handle) }.getOrNull()?.let(::deviceClockNoticeOf))
                delay(settings.readEvery)
            }
        }
    }
}.distinctUntilChanged()
