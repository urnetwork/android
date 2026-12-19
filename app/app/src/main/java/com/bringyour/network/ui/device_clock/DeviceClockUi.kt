package com.bringyour.network.ui.device_clock

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.theme.TextMuted
import java.util.Locale
import kotlin.time.DurationUnit

/**
 * How far the device clock is off, in Android's own duration words for
 * [locale]: ICU's wide unit format over [deviceClockSkewMeasures]
 * ("2 hours, 5 minutes" in English)
 */
fun formatDeviceClockSkew(skewMillis: Long, locale: Locale): String {
    val measures = deviceClockSkewMeasures(skewMillis).map { (count, unit) ->
        Measure(
            count,
            when (unit) {
                DurationUnit.DAYS -> MeasureUnit.DAY
                DurationUnit.HOURS -> MeasureUnit.HOUR
                else -> MeasureUnit.MINUTE
            },
        )
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        .formatMeasures(*measures.toTypedArray())
}

/** The message: the clock is the duration ahead or behind, and what to do */
@Composable
fun deviceClockText(skewMillis: Long): String {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    return stringResource(
        id = deviceClockMessageId(skewMillis),
        formatDeviceClockSkew(skewMillis, locale),
    )
}

/** The system date and time settings, where the automatic setting is */
fun openDeviceDateSettings(context: Context) {
    val intent = Intent(Settings.ACTION_DATE_SETTINGS)
    if (context !is Activity) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

/**
 * The prominent message, raised by a stall ([DeviceClockMessage.prompt]): a
 * dialog in the can't-reach prompt's place (CantReachRegionPrompt draws it, and
 * not its own, while it shows). The message and Settings open the system date
 * and time settings; Close closes it. Nothing here opens the region picker.
 */
@Composable
fun DeviceClockPrompt(
    skewMillis: Long,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val openSettings = {
        dismiss()
        openDeviceDateSettings(context)
    }
    FoldSafeAlertDialog(
        onDismissRequest = dismiss,
        text = {
            Text(
                deviceClockText(skewMillis),
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = openSettings)
                    .testTag("acceptance.device_clock_prompt"),
            )
        },
        confirmButton = {
            TextButton(onClick = openSettings) {
                Text(stringResource(id = R.string.settings))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(id = R.string.close))
            }
        },
    )
}

/**
 * The less prominent banner, with the connect buttons' other notices: while
 * [connected] and the window status says the device clock is wrong
 * ([DeviceClockMessage.skewMillis]). A tap opens the system date and time
 * settings; it stays while the sdk says the clock is wrong.
 */
@Composable
fun DeviceClockNotice(
    connected: Boolean,
    message: DeviceClockMessage = DeviceClockMessage.shared,
) {
    val skewMillis by message.skewMillis.collectAsState()
    val skew = skewMillis?.takeIf { connected } ?: return
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            deviceClockText(skew),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { openDeviceDateSettings(context) }
                .padding(horizontal = 4.dp)
                .testTag("acceptance.device_clock_notice"),
        )
    }
}
