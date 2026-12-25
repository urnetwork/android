package com.bringyour.network.ui.shell

import android.content.ActivityNotFoundException
import android.content.Intent
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import kotlinx.coroutines.flow.StateFlow

/** This device's clock while it is wrong: ahead of the platform's or behind it, and how far, to the minute. */
data class DeviceClockNotice(val ahead: Boolean, val hours: Long, val minutes: Long)

/** Where the shell reads the clock: the sdk's Sidecar.deviceClock(). Null while the clock is right, or nothing has measured it. */
interface DeviceClockSource {
    val notice: StateFlow<DeviceClockNotice?>
}

/**
 * The wrong clock's place above every tab's content in the five-tab shell (DESIGN-MCP.md 51.27, "Telling the person").
 * A device whose clock is hours off has its connections and changes refused, and without this line the person reads
 * "Offline" and looks for the fault in the network. Draws nothing while the clock is right.
 */
@Composable
fun DeviceClockSlot(notice: DeviceClockNotice?) {
    if (notice == null) return
    val context = LocalContext.current
    val text = if (notice.ahead) R.string.device_clock_ahead else R.string.device_clock_behind
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(text, deviceClockDuration(notice)),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(
            onClick = {
                try {
                    context.startActivity(Intent(Settings.ACTION_DATE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) {
                    // a device with no such page: the line says what to turn on
                }
            },
            modifier = Modifier.focusRing(shape = CircleShape),
        ) {
            Text(stringResource(R.string.device_clock_settings))
        }
    }
}

/** How far off the clock is, in the system's own words for the person's language: 8 hours, or 1 hour, 12 minutes. */
@Composable
private fun deviceClockDuration(notice: DeviceClockNotice): String {
    val parts = listOfNotNull(
        Measure(notice.hours, MeasureUnit.HOUR).takeIf { 0 < notice.hours },
        Measure(notice.minutes, MeasureUnit.MINUTE).takeIf { 0 < notice.minutes || notice.hours == 0L },
    )
    return MeasureFormat.getInstance(LocalConfiguration.current.locales[0], MeasureFormat.FormatWidth.WIDE)
        .formatMeasures(*parts.toTypedArray())
}
