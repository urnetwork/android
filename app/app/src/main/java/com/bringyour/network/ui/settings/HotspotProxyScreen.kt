package com.bringyour.network.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation.NavController
import com.bringyour.network.HotspotProxyJoinNotification
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URDialog
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.URTextInputLabel
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.utils.formatByteCountCompact
import com.bringyour.network.utils.formatByteRate
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Account > Settings > Hotspot proxy: lets the devices on this phone's Wi-Fi
 * hotspot or USB tethering use URnetwork through an HTTP or SOCKS5 proxy on the
 * phone (HotspotProxyViewModel). Off until the user turns it on. While on, it
 * shows where it listens and the credentials to copy to the other device, and
 * like a phone's hotspot screen the devices using it (sdk PROXY-DEVICES.md):
 * each with its usage and rate, a sheet to rename or disconnect it, the
 * session's data usage, the blocked devices to allow again, and the switch for
 * a notification when a device joins. What shows is decided in
 * HotspotProxyPresentation.kt; this draws it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotspotProxyScreen(
    navController: NavController,
    viewModel: HotspotProxyViewModel = hiltViewModel(),
) {
    // the device pushes the usage only while the screen shows
    LifecycleStartEffect(viewModel) {
        viewModel.setVisible(true)
        onStopOrDispose {
            viewModel.setVisible(false)
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.hotspot_proxy),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Black
                ),
            )
        },
        containerColor = Black
    ) { innerPadding ->
        HotspotProxyContent(
            status = viewModel.status,
            devices = viewModel.devices,
            setEnabled = viewModel::setEnabled,
            regenerateCredentials = viewModel::regenerateCredentials,
            openDevice = viewModel::openDevice,
            allowDevice = viewModel::allowDevice,
            setNotifyOnJoin = viewModel::setNotifyOnJoin,
            modifier = Modifier.padding(innerPadding),
        )
    }

    when (val sheet = viewModel.sheet) {
        HotspotProxyDeviceSheet.Closed -> {}
        is HotspotProxyDeviceSheet.Open -> HotspotProxyDeviceDialog(
            device = sheet.device,
            dismiss = viewModel::dismissDevice,
            rename = viewModel::renameDevice,
            disconnect = viewModel::disconnectTapped,
        )
        is HotspotProxyDeviceSheet.Confirming -> HotspotProxyDisconnectConfirmDialog(
            name = sheet.device.displayName,
            cancel = viewModel::disconnectCanceled,
            confirm = viewModel::disconnectConfirmed,
        )
    }
}

@Composable
private fun HotspotProxyContent(
    status: HotspotProxyUi,
    devices: HotspotProxyDevicesUi,
    setEnabled: (Boolean) -> Unit,
    regenerateCredentials: () -> Unit,
    openDevice: (HotspotProxyDeviceUi) -> Unit,
    allowDevice: (String) -> Unit,
    setNotifyOnJoin: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val copy: (String) -> Unit = { text ->
        clipboardManager.setText(AnnotatedString(text))
        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = modifier
            .tabletReadableColumn()
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(PaddingValues(horizontal = 16.dp)),
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(id = R.string.hotspot_proxy_share),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            // the switch's touch target adds 6 dp of its own
            Spacer(modifier = Modifier.width(10.dp))
            URSwitch(
                checked = status.enabled,
                enabled = status.available,
                toggle = { setEnabled(!status.enabled) },
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            stringResource(id = R.string.hotspot_proxy_description),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )

        if (status.enabled) {
            Spacer(modifier = Modifier.height(24.dp))

            when (status.errorId) {
                Sdk.HotspotProxyErrorNoHotspot -> Text(
                    stringResource(id = R.string.hotspot_proxy_waiting_for_hotspot),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
                Sdk.HotspotProxyErrorListenFailed -> URInlineErrorText(
                    stringResource(id = R.string.hotspot_proxy_listen_failed)
                )
            }

            status.endpoints.forEach { endpoint ->
                Spacer(modifier = Modifier.height(16.dp))
                HotspotProxyCopyRow(
                    label = stringResource(id = R.string.hotspot_proxy_http),
                    value = "${endpoint.host}:${endpoint.httpPort}",
                    copy = copy,
                )
                Spacer(modifier = Modifier.height(16.dp))
                HotspotProxyCopyRow(
                    label = stringResource(id = R.string.hotspot_proxy_socks),
                    value = "${endpoint.host}:${endpoint.socksPort}",
                    copy = copy,
                )
            }

            if (status.username.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                HotspotProxyCopyRow(
                    label = stringResource(id = R.string.hotspot_proxy_username),
                    value = status.username,
                    copy = copy,
                )
                Spacer(modifier = Modifier.height(16.dp))
                HotspotProxyCopyRow(
                    label = stringResource(id = R.string.password_label),
                    value = status.password,
                    copy = copy,
                )
            }

            if (status.listening) {
                Spacer(modifier = Modifier.height(24.dp))
                URButton(
                    onClick = { copy(status.connectionDetails) },
                    style = ButtonStyle.SECONDARY,
                ) { style ->
                    Text(stringResource(id = R.string.hotspot_proxy_copy_details), style = style)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            URButton(
                onClick = regenerateCredentials,
                style = ButtonStyle.OUTLINE,
                enabled = status.available,
            ) { style ->
                Text(stringResource(id = R.string.hotspot_proxy_new_password), style = style)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = R.string.hotspot_proxy_new_password_note),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }

        if (HotspotProxyPresentation.devicesShown(status)) {
            HotspotProxyDevicesSections(
                status = status,
                devices = devices,
                openDevice = openDevice,
                allowDevice = allowDevice,
                setNotifyOnJoin = setNotifyOnJoin,
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

/**
 * Like a phone's hotspot screen: the connected devices with their count, the
 * session's data usage, the blocked devices with Allow and the note that a
 * block is on the address, and the notify switch.
 */
@Composable
private fun HotspotProxyDevicesSections(
    status: HotspotProxyUi,
    devices: HotspotProxyDevicesUi,
    openDevice: (HotspotProxyDeviceUi) -> Unit,
    allowDevice: (String) -> Unit,
    setNotifyOnJoin: (Boolean) -> Unit,
) {
    val actionsEnabled = HotspotProxyPresentation.deviceActionsEnabled(status)

    Spacer(modifier = Modifier.height(32.dp))
    val countText = when (val count = HotspotProxyPresentation.deviceCount(devices)) {
        is HotspotProxyDeviceCount.Plain ->
            NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(count.count)
        is HotspotProxyDeviceCount.Full ->
            stringResource(id = R.string.hotspot_proxy_device_count_full, count.count, count.max)
    }
    HotspotProxySectionHeading(
        title = stringResource(id = R.string.hotspot_proxy_connected_devices),
        trailing = countText,
    )
    if (devices.connected.isEmpty()) {
        Text(
            stringResource(id = R.string.hotspot_proxy_no_devices),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
    } else {
        val nowMillis = rememberConnectedTimeClock(devices.connected)
        devices.connected.forEach { device ->
            key(device.deviceId) {
                HotspotProxyDeviceRow(
                    device = device,
                    nowMillis = nowMillis,
                    enabled = actionsEnabled,
                    onClick = { openDevice(device) },
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    Spacer(modifier = Modifier.height(24.dp))
    URTextInputLabel(text = stringResource(id = R.string.hotspot_proxy_data_usage))
    Text(
        HotspotProxyPresentation.upDown(devices.totalBytesUp, devices.totalBytesDown, ::formatByteCountCompact),
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White,
    )

    if (HotspotProxyPresentation.blockedShown(devices)) {
        Spacer(modifier = Modifier.height(24.dp))
        URTextInputLabel(text = stringResource(id = R.string.hotspot_proxy_blocked_devices))
        devices.blocked.forEach { blocked ->
            key(blocked.deviceId) {
                HotspotProxyBlockedRow(
                    blocked = blocked,
                    enabled = actionsEnabled,
                    allow = { allowDevice(blocked.deviceId) },
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
        Text(
            stringResource(id = R.string.hotspot_proxy_blocked_note),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }

    Spacer(modifier = Modifier.height(24.dp))
    HotspotProxyNotifyRow(
        on = devices.notifyOnJoin,
        enabled = HotspotProxyPresentation.notifySwitchEnabled(status),
        setNotifyOnJoin = setNotifyOnJoin,
    )
}

/** A section's label, as URTextInputLabel draws it, with a value at its end. */
@Composable
private fun HotspotProxySectionHeading(title: String, trailing: String) {
    val style = TextStyle(fontSize = 12.sp, color = TextMuted)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = style, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(8.dp))
        Text(trailing, style = style)
    }
    Spacer(modifier = Modifier.height(8.dp))
}

/** The clock the rows' connected times read, ticking only when one of them would read differently. */
@Composable
private fun rememberConnectedTimeClock(connected: List<HotspotProxyDeviceUi>): Long {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val firstSeenTimes = connected.map { it.firstSeenTimeMillis }
    LaunchedEffect(firstSeenTimes) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            val wait = HotspotProxyPresentation.millisUntilConnectedTimesChange(connected, nowMillis) ?: break
            delay(wait)
        }
    }
    return nowMillis
}

@Composable
private fun connectedTimeText(time: HotspotProxyConnectedTime): String? = when (time) {
    HotspotProxyConnectedTime.None -> null
    is HotspotProxyConnectedTime.Seconds ->
        stringResource(id = R.string.provider_connected_duration_seconds, time.seconds)
    is HotspotProxyConnectedTime.Minutes ->
        stringResource(id = R.string.provider_connected_duration_minutes, time.minutes)
    is HotspotProxyConnectedTime.HoursMinutes ->
        stringResource(id = R.string.provider_connected_duration_hours, time.hours, time.minutes)
}

/** A connected device: its name; its address, time connected and usage; its rate while it moves data. */
@Composable
private fun HotspotProxyDeviceRow(
    device: HotspotProxyDeviceUi,
    nowMillis: Long,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val connectedTime = connectedTimeText(
        HotspotProxyPresentation.connectedTime(device.firstSeenTimeMillis, nowMillis)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color(0x1AFFFFFF),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                device.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(device.address, connectedTime).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            Text(
                HotspotProxyPresentation.upDown(device.bytesUp, device.bytesDown, ::formatByteCountCompact),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        if (HotspotProxyPresentation.rateShown(device)) {
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "↑ ${formatByteRate(device.rateUp)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                )
                Text(
                    "↓ ${formatByteRate(device.rateDown)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                )
            }
        }
    }
}

/** A blocked address: its name and address, and Allow. */
@Composable
private fun HotspotProxyBlockedRow(
    blocked: HotspotProxyBlockedDeviceUi,
    enabled: Boolean,
    allow: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color(0x1AFFFFFF),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                blocked.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                blocked.address,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        TextButton(onClick = allow, enabled = enabled) {
            Text(
                stringResource(id = R.string.hotspot_proxy_allow),
                color = if (enabled) BlueMedium else TextMuted,
            )
        }
    }
}

/**
 * The notify switch. Turned on, it asks for the notification permission
 * where Android asks at run time and it is not granted
 * (HotspotProxyNotifyToggle): the setting is written either way, and without
 * the permission the notification does not show. While it is on and the
 * notification cannot show, for the app or for its channel, a muted line says
 * so above Notification settings, which opens the system screen that turns it
 * back on (HotspotProxyJoinNotification.openSettings). What blocks it is asked
 * again as the screen resumes (back from the system's settings), after the
 * permission's answer and as the switch changes, off the main thread.
 */
@Composable
private fun HotspotProxyNotifyRow(
    on: Boolean,
    enabled: Boolean,
    setNotifyOnJoin: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var block by remember { mutableStateOf(HotspotProxyNotificationsBlock.None) }
    var blockChecks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        blockChecks += 1
        onPauseOrDispose { }
    }
    LaunchedEffect(blockChecks, on) {
        block = withContext(Dispatchers.IO) {
            HotspotProxyJoinNotification.block(context.applicationContext)
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        blockChecks += 1
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(id = R.string.hotspot_proxy_notify_on_join),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
            )
            Text(
                stringResource(id = R.string.hotspot_proxy_notify_on_join_help),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        // the switch's touch target adds 6 dp of its own
        Spacer(modifier = Modifier.width(10.dp))
        URSwitch(
            checked = on,
            enabled = enabled,
            toggle = {
                val tap = HotspotProxyNotifyToggle.tapped(
                    on = on,
                    sdkInt = Build.VERSION.SDK_INT,
                    permissionGranted = notificationPermissionGranted(context),
                )
                setNotifyOnJoin(tap.notifyOnJoin)
                if (tap.askPermission) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
    }
    if (HotspotProxyPresentation.notificationsBlockedShown(on, block)) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(id = R.string.hotspot_proxy_notifications_blocked),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Spacer(modifier = Modifier.height(8.dp))
        URButton(
            onClick = { HotspotProxyJoinNotification.openSettings(context, block) },
            style = ButtonStyle.OUTLINE,
            modifier = Modifier.fillMaxWidth(),
        ) { buttonTextStyle ->
            Text(stringResource(id = R.string.hotspot_proxy_notification_settings), style = buttonTextStyle)
        }
    }
}

private fun notificationPermissionGranted(context: Context): Boolean =
    Build.VERSION.SDK_INT < HotspotProxyNotifyToggle.RUNTIME_PERMISSION_SDK_INT ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/**
 * A connected device's sheet: its name and address, a field for the name the
 * owner gives it (its label; empty returns to its host name or address) with
 * Rename, and Disconnect, which asks first.
 */
@Composable
private fun HotspotProxyDeviceDialog(
    device: HotspotProxyDeviceUi,
    dismiss: () -> Unit,
    rename: (String) -> Unit,
    disconnect: () -> Unit,
) {
    var labelField by remember(device.deviceId) { mutableStateOf(TextFieldValue(device.label)) }
    URDialog(
        visible = true,
        onDismiss = dismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                device.displayName,
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            HotspotProxyPresentation.sheetDetails(device).forEach { detail ->
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            URTextInput(
                value = labelField,
                onValueChange = { labelField = it },
                label = null,
                placeholder = HotspotProxyPresentation.labelPlaceholder(device),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onDone = { rename(labelField.text) },
                escapeAction = dismiss,
            )
            Spacer(modifier = Modifier.height(16.dp))
            URButton(
                onClick = { rename(labelField.text) },
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.hotspot_proxy_rename_device), style = buttonTextStyle)
            }
            Spacer(modifier = Modifier.height(8.dp))
            URButton(
                onClick = disconnect,
                style = ButtonStyle.WARNING,
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.hotspot_proxy_disconnect), style = buttonTextStyle)
            }
            Spacer(modifier = Modifier.height(8.dp))
            URButton(
                onClick = dismiss,
                style = ButtonStyle.OUTLINE,
                modifier = Modifier.fillMaxWidth(),
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.cancel), style = buttonTextStyle)
            }
        }
    }
}

/**
 * Before a disconnect: the device stays blocked until the owner allows it.
 * Cancel is the default: it comes first, takes the focus, and so do back and
 * a tap outside, which return to the device's sheet.
 */
@Composable
private fun HotspotProxyDisconnectConfirmDialog(
    name: String,
    cancel: () -> Unit,
    confirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    FoldSafeBasicAlertDialog(onDismissRequest = cancel) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = AlertDialogDefaults.TonalElevation
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(id = R.string.hotspot_proxy_disconnect_confirm, name),
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    URButton(
                        onClick = cancel,
                        style = ButtonStyle.OUTLINE,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(cancelFocus)
                    ) { buttonTextStyle ->
                        Text(
                            stringResource(id = R.string.cancel),
                            style = buttonTextStyle
                        )
                    }
                    URButton(
                        onClick = confirm,
                        style = ButtonStyle.WARNING,
                        modifier = Modifier.weight(1f)
                    ) { buttonTextStyle ->
                        Text(
                            stringResource(id = R.string.hotspot_proxy_disconnect),
                            style = buttonTextStyle
                        )
                    }
                }
                LaunchedEffect(Unit) {
                    cancelFocus.requestFocus()
                }
            }
        }
    }
}

/** A label over a value that copies on tap. */
@Composable
private fun HotspotProxyCopyRow(
    label: String,
    value: String,
    copy: (String) -> Unit,
) {
    URTextInputLabel(text = label)
    Spacer(modifier = Modifier.height(4.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color(0x1AFFFFFF),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { copy(value) }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            painter = painterResource(id = R.drawable.content_copy),
            contentDescription = stringResource(id = R.string.copy),
            tint = TextMuted,
            modifier = Modifier.width(16.dp)
        )
    }
}
