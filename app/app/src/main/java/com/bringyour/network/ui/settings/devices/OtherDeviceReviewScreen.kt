package com.bringyour.network.ui.settings.devices

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import com.bringyour.network.R
import java.text.DateFormat as DisplayDate
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.launch

/**
 * The route supplies one actor-bound reader and removes it as soon as its sign-in or enrollment changes. Without a
 * reader, a route that can [retry] shows its opening or that none opened; with neither, the review is coming.
 */
@Composable
internal fun OtherDeviceReviewScreen(
    reader: OtherDeviceReader?, onBack: () -> Unit, retry: (() -> Unit)? = null, opening: Boolean = false,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycle == Lifecycle.State.RESUMED
    key(reader?.scopeKey, resumed) {
        OtherDeviceEntry(reader, resumed, onBack, retry, opening)
    }
}

@Composable
private fun OtherDeviceEntry(reader: OtherDeviceReader?, resumed: Boolean, onBack: () -> Unit, retry: (() -> Unit)?, opening: Boolean) {
    val model = remember { OtherDeviceReview() }
    val active = reader?.active?.collectAsState()?.value == true
    val scope = rememberCoroutineScope()
    val change by model.pages.collectAsState()
    LaunchedEffect(model) { if (resumed) model.open(reader) }
    DisposableEffect(model) { onDispose { model.close() } }
    val page = when {
        reader == null && retry == null -> DeviceReviewPage.Coming
        reader == null && opening -> DeviceReviewPage.Loading()
        reader == null -> DeviceReviewPage.Unavailable
        !resumed || !active || !reader.current -> DeviceReviewPage.Unavailable
        change === DeviceReviewPage.Coming -> DeviceReviewPage.Loading()
        else -> change
    }
    val scrollState = key(page::class) { rememberLazyListState() }
    LazyColumn(state = scrollState, modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            Text(stringResource(R.string.other_device_title))
        }
        when (page) {
            DeviceReviewPage.Coming -> item { Text(stringResource(R.string.coming_soon)) }
            DeviceReviewPage.Unavailable -> item {
                Text(stringResource(R.string.manage_devices_load_failed))
                TextButton(onClick = {
                    retry?.invoke()
                    scope.launch { model.open(reader) }
                }) { Text(stringResource(R.string.retry)) }
            }
            is DeviceReviewPage.Loading -> item { Text(stringResource(R.string.loading)) }
            is DeviceReviewPage.Devices -> {
                if (page.rows.isEmpty()) item { Text(stringResource(R.string.bridge_no_devices)) }
                items(page.rows, key = { it.id }) { device ->
                    TextButton(onClick = { model.choose(page, device) }) { DeviceHeading(device) }
                }
                item { TextButton(onClick = { scope.launch { model.open(reader) } }) { Text(stringResource(R.string.dev_refresh)) } }
            }
            is DeviceReviewPage.Choose -> item {
                key(page) {
                    DeviceHeading(page.device)
                    LossOptions(page.previous) { loss -> scope.launch { model.preview(page, loss) } }
                }
            }
            is DeviceReviewPage.Refused -> item {
                DeviceHeading(page.target)
                Text(page.refusal.code)
                val guidance = when (page.refusal.code) {
                    "REVOKE_PARKS_SELF" -> R.string.other_device_parks_self
                    "REVOKE_STALE" -> R.string.other_device_stale_plan
                    "REVOKE_REFUSED" -> R.string.other_device_refused
                    "UNAVAILABLE" -> R.string.other_device_unreachable
                    else -> null
                }
                if (guidance != null) Text(stringResource(guidance))
                if (page.refusal.message.isNotBlank() && page.refusal.message != page.refusal.code) Text(page.refusal.message)
                if (page.refusal.parksSelfPosition > 0) Text("#" + page.refusal.parksSelfPosition)
                TextButton(onClick = {
                    if (page.refusal.code == "REVOKE_STALE" || page.refusal.code == "UNAVAILABLE") {
                        scope.launch { model.open(reader) }
                    } else model.changeReason(page)
                }) { Text(stringResource(R.string.retry)) }
            }
            is DeviceReviewPage.Review, is DeviceReviewPage.Selected -> {
                val review = if (page is DeviceReviewPage.Review) page else (page as DeviceReviewPage.Selected).review
                val editing = page is DeviceReviewPage.Review
                item {
                    DeviceHeading(review.target)
                    if (review.target.name.isEmpty() && review.plan.deviceName.isNotEmpty()) Text(review.plan.deviceName)
                    Text(stringResource(if (review.loss.reason == LossReason.Lost) R.string.other_device_lost else R.string.other_device_compromise))
                    if (review.loss.reason == LossReason.Lost) {
                        Text(stringResource(R.string.other_device_lost_effect))
                    } else {
                        Text(stringResource(R.string.other_device_last_held))
                        Text(timeText(review.loss.lostAtMillis))
                    }
                    if (review.plan.sinceN > 0) {
                        Text("#" + review.plan.sinceN)
                        if (review.plan.sinceMillis > 0) Text(stringResource(R.string.compute_since, timeText(review.plan.sinceMillis)))
                    }
                    Text(stringResource(R.string.other_device_signatures) + " " + review.plan.signatures)
                    if (review.plan.signatures > 1) Text(stringResource(R.string.other_device_admin_approval))
                    Text(stringResource(when {
                        !review.plan.presence -> R.string.other_device_no_presence
                        editing -> R.string.other_device_presence
                        else -> R.string.other_device_presence_required
                    }))
                    if (!editing) Text(stringResource(R.string.other_device_selection) + " " + review.selectedKeys.size)
                }
                val effects = if (editing) review.plan.items else review.plan.items.filter {
                    it.effect != "key" || it in review.selectedKeys
                }
                items(effects) { row ->
                    val selectable = review.plan.presence && row.effect == "key"
                    val checked = row in review.selectedKeys
                    val control = if (editing && selectable) Modifier.toggleable(
                        value = checked, role = Role.Checkbox, onValueChange = { model.setKey(review, row, it) },
                    ) else Modifier
                    Column(Modifier.fillMaxWidth().then(control).padding(vertical = 4.dp)) {
                        Text(stringResource(when (row.effect) {
                            "park" -> R.string.other_device_park
                            "void" -> R.string.other_device_void
                            "reseal" -> R.string.other_device_reseal
                            "stands" -> R.string.other_device_stands
                            "lose" -> R.string.other_device_lose
                            else -> R.string.other_device_key
                        }))
                        Text(listOf(row.kind, row.name).filter { it.isNotEmpty() }.joinToString(" · "))
                        Text(row.idHex)
                        if (row.position > 0) Text("#" + row.position)
                        if (selectable && editing) Checkbox(checked = checked, onCheckedChange = null)
                    }
                }
                item {
                    if (page is DeviceReviewPage.Review) {
                        Button(onClick = { model.reviewSelection(page) }) { Text(stringResource(R.string.other_device_review)) }
                        TextButton(onClick = { model.changeReason(page) }) { Text(stringResource(R.string.back)) }
                    } else if (page is DeviceReviewPage.Selected) {
                        Text(stringResource(R.string.other_device_commit_coming))
                        TextButton(onClick = { model.editSelection(page) }) { Text(stringResource(R.string.back)) }
                    }
                }
            }
        }
        if (page is DeviceReviewPage.Choose || page is DeviceReviewPage.Refused || page is DeviceReviewPage.Review || page is DeviceReviewPage.Selected) {
            item { TextButton(onClick = { scope.launch { model.open(reader) } }) { Text(stringResource(R.string.devices)) } }
        }
    }
}

private fun timeText(millis: Long): String = DisplayDate.getDateTimeInstance().format(Date(millis))

@Composable
private fun DeviceHeading(device: MemberDevice) {
    Column {
        if (device.name.isNotEmpty()) Text(device.name)
        Text(device.id)
        Text(stringResource(when (device.state) {
            "pending" -> R.string.other_device_pending
            "parked" -> R.string.burner_paused
            "stale" -> R.string.other_device_inactive
            "revoked" -> R.string.other_device_revoked
            else -> R.string.other_device_live
        }))
        Text(if (device.lastChangeMillis > 0) stringResource(R.string.bot_sessions_last_active, timeText(device.lastChangeMillis))
            else stringResource(R.string.sessions_last_use_unavailable))
    }
}

@Composable
private fun LossOptions(previous: DeviceLoss?, preview: (DeviceLoss) -> Unit) {
    var compromise by remember { mutableStateOf(previous?.reason == LossReason.Compromise) }
    var lastHeld by remember { mutableStateOf(previous?.lostAtMillis?.takeIf { it > 0 }) }
    var since by remember { mutableStateOf(previous?.sinceN?.takeIf { it > 0 }?.toString().orEmpty()) }
    var picking by remember { mutableStateOf(false) }
    TextButton(onClick = { preview(DeviceLoss(LossReason.Lost)) }) { Text(stringResource(R.string.other_device_lost)) }
    TextButton(onClick = { compromise = true; picking = true }) { Text(stringResource(R.string.other_device_compromise)) }
    if (picking) LossTimePicker(lastHeld, { picking = false }) { lastHeld = it; picking = false }
    if (compromise && lastHeld != null) {
        TextButton(onClick = { picking = true }) { Text(timeText(requireNotNull(lastHeld))) }
        OutlinedTextField(value = since, onValueChange = { since = it }, singleLine = true,
            label = { Text(stringResource(R.string.other_device_earlier)) })
        val position = if (since.isEmpty()) 0L else since.toLongOrNull()?.takeIf { it > 0 }
        Button(enabled = position != null, onClick = {
            position?.let { preview(DeviceLoss(LossReason.Compromise, requireNotNull(lastHeld), it)) }
        }) { Text(stringResource(R.string.other_device_review)) }
    }
}

@Composable
private fun LossTimePicker(previous: Long?, dismiss: () -> Unit, choose: (Long) -> Unit) {
    val context = LocalContext.current
    val title = stringResource(R.string.other_device_last_held)
    val calendar = remember { Calendar.getInstance().apply { previous?.let { timeInMillis = it } } }
    var time by remember { mutableStateOf(false) }
    DisposableEffect(time) {
        val dialog = if (!time) DatePickerDialog(context, { _, year, month, day ->
            calendar.set(year, month, day)
            time = true
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.maxDate = System.currentTimeMillis()
        } else TimePickerDialog(context, { _, hour, minute ->
            calendar.set(Calendar.HOUR_OF_DAY, hour)
            calendar.set(Calendar.MINUTE, minute)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            choose(calendar.timeInMillis)
        }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), DateFormat.is24HourFormat(context))
        dialog.setTitle(title)
        dialog.setOnCancelListener { dismiss() }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
}
