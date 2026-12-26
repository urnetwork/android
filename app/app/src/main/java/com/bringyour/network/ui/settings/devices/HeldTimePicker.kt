package com.bringyour.network.ui.settings.devices

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import java.util.Calendar

/**
 * When the person last had the device: the platform's date, then its time, never later than now. The time starts at the day's first
 * minute, so that someone who only knows the day doesn't let what the device did on it count. On the day of [keepsFromMillis] it starts
 * there: files that the device brought in stop opening where it is earlier, which the person can still pick.
 */
@Composable
internal fun HeldTimePicker(heldAtMillis: Long, keepsFromMillis: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
    val context = LocalContext.current
    val title = stringResource(R.string.other_device_last_held)
    val calendar = remember {
        Calendar.getInstance().apply {
            if (heldAtMillis != 0L) timeInMillis = heldAtMillis else {
                startOfDay()
                timeInMillis = firstHeldMillis(timeInMillis, keepsFromMillis)
            }
        }
    }
    var dated by remember { mutableStateOf(false) }
    DisposableEffect(dated) {
        val dialog = if (!dated) {
            DatePickerDialog(
                context,
                { _, year, month, day ->
                    val sameDay = calendar.get(Calendar.YEAR) == year && calendar.get(Calendar.MONTH) == month && calendar.get(Calendar.DAY_OF_MONTH) == day
                    // the time that was said belongs to its day
                    if (heldAtMillis == 0L || !sameDay) {
                        calendar.set(year, month, day)
                        calendar.startOfDay()
                        calendar.timeInMillis = firstHeldMillis(calendar.timeInMillis, keepsFromMillis)
                    }
                    dated = true
                },
                calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH),
            ).apply { datePicker.maxDate = System.currentTimeMillis() }
        } else {
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    calendar.set(Calendar.HOUR_OF_DAY, hour)
                    calendar.set(Calendar.MINUTE, minute)
                    calendar.set(Calendar.SECOND, 0)
                    calendar.set(Calendar.MILLISECOND, 0)
                    onPicked(minOf(calendar.timeInMillis, System.currentTimeMillis()))
                },
                calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), DateFormat.is24HourFormat(context),
            )
        }
        dialog.setTitle(title)
        dialog.setOnCancelListener { onDismiss() }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
}

private fun Calendar.startOfDay() {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}

/** The first time offered on the day that starts at [dayMillis]: its start, or [keepsFromMillis] where that is on it, up to the picker's next minute. */
internal fun firstHeldMillis(dayMillis: Long, keepsFromMillis: Long): Long {
    if (keepsFromMillis <= dayMillis) return dayMillis
    val nextDay = Calendar.getInstance().apply {
        timeInMillis = dayMillis
        add(Calendar.DAY_OF_MONTH, 1)
    }
    return if (keepsFromMillis < nextDay.timeInMillis) (keepsFromMillis + 59_999) / 60_000 * 60_000 else dayMillis
}
