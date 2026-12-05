package com.bringyour.network.ui.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot proxy's devices as the app wires them, read from the sources:
 * the view model, the screen, the application and the notification need the
 * sdk and Android, which these JVM tests do not have; the decisions are
 * HotspotProxyPresentationTest's, HotspotProxyDeviceSheetTest's and
 * HotspotProxyJoinNotifierTest's (sdk PROXY-DEVICES.md).
 *
 * The screen reads and acts only through the ProxyViewController, open on
 * the current device while the screen's view model lives and started while it
 * shows; Disconnect reaches the controller only from the confirmation; the
 * notify switch writes the setting and asks for the notification permission
 * as it turns on; and the app process, not a screen, posts the join
 * notification, tagged with the device's id, only while notifications are
 * allowed.
 */
class HotspotProxyDevicesWiringTest {
    companion object {
        private const val SRC = "src/main/java/com/bringyour/network"
        private const val VIEW_MODEL = "$SRC/ui/settings/HotspotProxyViewModel.kt"
        private const val SCREEN = "$SRC/ui/settings/HotspotProxyScreen.kt"
        private const val MAIN_APPLICATION = "$SRC/MainApplication.kt"
        private const val NOTIFICATIONS = "$SRC/HotspotProxyJoinNotifications.kt"
        private const val NOTIFICATION = "$SRC/HotspotProxyJoinNotification.kt"
        private const val NAV_HOST = "$SRC/ui/MainNavHost.kt"

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start higher up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        /** Source text without comments, each whitespace run one space. */
        private fun normalized(path: String): String =
            moduleFile(path).readText()
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
                .lines()
                .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
                .replace(Regex("""\s+"""), " ")

        /** The brace-matched block that opens at `open`, braces in strings ignored. */
        private fun block(source: String, open: Int): String {
            assertTrue("no block", 0 <= open && source[open] == '{')
            var depth = 0
            var inString = false
            var i = open
            while (i < source.length) {
                val c = source[i]
                when {
                    inString && c == '\\' -> i += 1
                    c == '"' -> inString = !inString
                    !inString && c == '{' -> depth += 1
                    !inString && c == '}' -> {
                        depth -= 1
                        if (depth == 0) {
                            return source.substring(open, i + 1)
                        }
                    }
                }
                i += 1
            }
            throw AssertionError("unterminated block")
        }

        /** The body of the declaration that starts with `marker`. */
        private fun body(source: String, marker: String): String {
            val at = source.indexOf(marker)
            assertTrue("no `$marker`", 0 <= at)
            return block(source, source.indexOf('{', at + marker.length))
        }

        private fun count(source: String, text: String): Int =
            Regex(Regex.escape(text)).findAll(source).count()

        private fun assertInOrder(where: String, source: String, vararg parts: String) {
            var from = 0
            for (part in parts) {
                val at = source.indexOf(part, from)
                assertTrue("$where: no `$part` after the previous step", 0 <= at)
                from = at + part.length
            }
        }
    }

    /** One controller on the device, started while the screen shows, closed through the device that opened it. */
    @Test
    fun theScreenReadsThroughTheProxyViewController() {
        val viewModel = normalized(VIEW_MODEL)
        assertTrue(viewModel.contains(
            "VisibleDeviceControllerOwner<DeviceLocal, ProxyViewController>( open = { openProxy(it) }, " +
                "close = { device, vc -> closeProxy(device, vc) }, start = { it.start() }, stop = { it.stop() }, )"
        ))
        val init = body(viewModel, "init ")
        assertInOrder("init", init,
            "controllerOwner.setEnabled(true)",
            "deviceManager.addDeviceChangeListener { device -> viewModelScope.launch { controllerOwner.setDevice(device) } }",
            "hotspotProxyManager.refresh()")
        assertInOrder("openProxy", body(viewModel, "private fun openProxy("),
            "device.openProxyViewController()",
            "vc.addProxyDevicesListener { viewModelScope.launch { update() } }",
            "update()")
        assertInOrder("closeProxy", body(viewModel, "private fun closeProxy("),
            "subs.forEach { it.close() }", "vc.stop()", "device.closeProxyViewController(vc)")
        // the status, the devices, the usage and the setting are the controller's copy
        val update = body(viewModel, "private fun update(")
        assertTrue(update.contains("status = vc.status?.let { hotspotProxyUi(it) } ?: HotspotProxyUi()"))
        assertTrue(update.contains("devices = hotspotProxyDevicesUi(vc)"))
        val devices = body(viewModel, "private fun hotspotProxyDevicesUi(")
        for (getter in listOf("vc.devices", "vc.blockedDevices", "vc.deviceCount", "vc.maxDeviceCount",
            "vc.totalBytesUp", "vc.totalBytesDown", "notifyOnJoin = vc.notifyOnJoin")) {
            assertTrue("hotspotProxyDevicesUi reads no `$getter`", devices.contains(getter))
        }
        // nothing reaches the proxy except through the controller
        assertFalse(viewModel.contains("hotspotProxyManager.proxy"))
        assertFalse(viewModel.contains("device.setHotspotProxy"))
        assertFalse(viewModel.contains("device.disconnectHotspotProxyDevice"))

        val screen = normalized(SCREEN)
        assertTrue(screen.contains(
            "LifecycleStartEffect(viewModel) { viewModel.setVisible(true) onStopOrDispose { viewModel.setVisible(false) } }"
        ))
    }

    /** The switch, New password and every device action are the controller's actions. */
    @Test
    fun theActionsGoToTheController() {
        val viewModel = normalized(VIEW_MODEL)
        assertTrue(body(viewModel, "fun setEnabled(").contains("proxyVc?.setEnabled(enabled)"))
        assertTrue(body(viewModel, "fun regenerateCredentials(").contains("proxyVc?.regenerateCredentials()"))
        assertInOrder("allowDevice", body(viewModel, "fun allowDevice("),
            "if (!HotspotProxyPresentation.deviceActionsEnabled(status)) { return }",
            "proxyVc?.allowDevice(deviceId)")
        assertInOrder("setNotifyOnJoin", body(viewModel, "fun setNotifyOnJoin("),
            "devices = devices.copy(notifyOnJoin = notifyOnJoin)", "vc.setNotifyOnJoin(notifyOnJoin)")
        val apply = body(viewModel, "private fun apply(")
        assertTrue(apply.contains("is HotspotProxyDeviceAction.Disconnect -> vc.disconnectDevice(action.deviceId)"))
        assertTrue(apply.contains("is HotspotProxyDeviceAction.SetLabel -> vc.setDeviceLabel(action.deviceId, action.label)"))
    }

    /** Disconnect on the sheet only asks; the confirmation's button is the one that disconnects. */
    @Test
    fun disconnectReachesTheControllerOnlyFromTheConfirmation() {
        val viewModel = normalized(VIEW_MODEL)
        assertEquals(1, count(viewModel, "disconnectDevice("))
        assertEquals(1, count(viewModel, "HotspotProxyDeviceSheetFlow.disconnectConfirmed(sheet)"))
        assertTrue(body(viewModel, "fun disconnectConfirmed(")
            .contains("apply(HotspotProxyDeviceSheetFlow.disconnectConfirmed(sheet))"))
        assertTrue(body(viewModel, "fun disconnectTapped(")
            .contains("sheet = HotspotProxyDeviceSheetFlow.disconnectTapped(sheet)"))

        val screen = normalized(SCREEN)
        assertTrue(screen.contains(
            "is HotspotProxyDeviceSheet.Open -> HotspotProxyDeviceDialog( device = sheet.device, " +
                "dismiss = viewModel::dismissDevice, rename = viewModel::renameDevice, " +
                "disconnect = viewModel::disconnectTapped, )"
        ))
        assertTrue(screen.contains(
            "is HotspotProxyDeviceSheet.Confirming -> HotspotProxyDisconnectConfirmDialog( " +
                "name = sheet.device.displayName, cancel = viewModel::disconnectCanceled, " +
                "confirm = viewModel::disconnectConfirmed, )"
        ))
        assertEquals(1, count(screen, "viewModel::disconnectConfirmed"))
        val confirm = body(screen, "private fun HotspotProxyDisconnectConfirmDialog(")
        assertTrue(confirm.contains("stringResource(id = R.string.hotspot_proxy_disconnect_confirm, name)"))
        assertInOrder("the confirmation", confirm,
            "onClick = cancel", "R.string.cancel", "onClick = confirm", "R.string.hotspot_proxy_disconnect")
    }

    /** A tap writes the setting; turned on, it asks for POST_NOTIFICATIONS where Android asks. */
    @Test
    fun theNotifySwitchWritesTheSettingAndAsksForThePermission() {
        val screen = normalized(SCREEN)
        val row = body(screen, "private fun HotspotProxyNotifyRow(")
        assertTrue(row.contains("rememberLauncherForActivityResult( ActivityResultContracts.RequestPermission() )"))
        assertInOrder("the switch", row,
            "URSwitch( checked = on, enabled = enabled,",
            "HotspotProxyNotifyToggle.tapped( on = on, sdkInt = Build.VERSION.SDK_INT, " +
                "permissionGranted = notificationPermissionGranted(context), )",
            "setNotifyOnJoin(tap.notifyOnJoin)",
            "if (tap.askPermission) { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }")
        assertTrue(screen.contains(
            "HotspotProxyNotifyRow( on = devices.notifyOnJoin, " +
                "enabled = HotspotProxyPresentation.notifySwitchEnabled(status), setNotifyOnJoin = setNotifyOnJoin, )"
        ))
        assertTrue(screen.contains("setNotifyOnJoin = viewModel::setNotifyOnJoin"))
    }

    /** The interface's fourteen strings and the blocked line's two, each shown by the app. */
    @Test
    fun everyDeviceStringIsShown() {
        val shown = normalized(SCREEN) + normalized(NOTIFICATION)
        for (key in listOf(
            "hotspot_proxy_connected_devices", "hotspot_proxy_no_devices", "hotspot_proxy_device_count_full",
            "hotspot_proxy_data_usage", "hotspot_proxy_blocked_devices", "hotspot_proxy_disconnect",
            "hotspot_proxy_disconnect_confirm", "hotspot_proxy_allow", "hotspot_proxy_blocked_note",
            "hotspot_proxy_rename_device", "hotspot_proxy_notify_on_join", "hotspot_proxy_notify_on_join_help",
            "hotspot_proxy_device_joined_title", "hotspot_proxy_device_joined_body",
            "hotspot_proxy_notifications_blocked", "hotspot_proxy_notification_settings",
        )) {
            assertTrue("R.string.$key is not shown", shown.contains("R.string.$key,") || shown.contains("R.string.$key)"))
        }
    }

    /** The app process follows the device from its start and posts each join, tagged with the device's id. */
    @Test
    fun theAppProcessPostsTheJoinNotification() {
        val application = normalized(MAIN_APPLICATION)
        assertTrue(application.contains("@Inject lateinit var hotspotProxyJoinNotifications: HotspotProxyJoinNotifications"))
        assertInOrder("onCreate", application,
            "hotspotProxyManager.start()", "hotspotProxyJoinNotifications.start()")
        assertEquals(1, count(application, "hotspotProxyJoinNotifications.start()"))

        val notifications = normalized(NOTIFICATIONS)
        assertTrue(notifications.contains(
            "device.addHotspotProxyDeviceEventListener { event -> onEvent(hotspotProxyDeviceEventUi(event)) }"
        ))
        assertTrue(notifications.contains("post = { notice -> HotspotProxyJoinNotification.post(context, notice) }"))
        assertTrue(body(notifications, "fun start(").contains(
            "deviceManager.addDeviceChangeListener { device -> notifier.setDevice(device) }"
        ))
        // the notifier reads the join, the setting and the rejoin from the sdk's event
        val event = body(notifications, "internal fun hotspotProxyDeviceEventUi(")
        assertTrue(event.contains("joined = event.eventType == Sdk.HotspotProxyDeviceEventJoined"))
        assertTrue(event.contains("notify = event.notify"))
        assertTrue(event.contains("rejoin = event.rejoin"))

        val notification = normalized(NOTIFICATION)
        assertInOrder("post", body(notification, "fun post("),
            "if (!permitted(appContext)) {",
            "R.string.hotspot_proxy_device_joined_body, notice.name",
            "R.string.hotspot_proxy_device_joined_title",
            "manager.notify(notice.deviceId, NOTIFICATION_ID, notification)")

        // the screen posts none: one process, one notification per join
        val screen = normalized(SCREEN) + normalized(VIEW_MODEL)
        assertFalse(screen.contains("HotspotProxyJoinNotification.post("))
        assertFalse(screen.contains(".notify("))
        assertFalse(screen.contains("addHotspotProxyDeviceEventListener"))
        assertFalse(screen.contains("addProxyDeviceEventListener"))
    }

    /**
     * The notification's tap reaches the screen whether the app runs or not:
     * the trampoline waits for a cold process's startup, leaves the route in
     * MainApplication's StateFlow, which keeps it until MainNavHost takes it,
     * and hands off to the launch intent, which starts the app or brings its
     * running task to the front; MainNavHost, composed then or already, opens
     * Settings > Hotspot proxy from the account root, so a tab restored with
     * them on it, or a second tap, keeps one of each.
     */
    @Test
    fun theNotificationsTapOpensTheScreenColdOrRunning() {
        val notification = normalized(NOTIFICATION)
        assertTrue(notification.contains(
            "PendingIntent.getActivity( appContext, CONTENT_REQUEST_CODE, " +
                "Intent(appContext, QuickConnectActivity::class.java) .setAction(QuickConnectActivity.ACTION_OPEN) " +
                ".putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_HOTSPOT_PROXY),"
        ))
        assertTrue(normalized("src/main/AndroidManifest.xml").contains("android:name=\".QuickConnectActivity\""))

        val trampoline = normalized("$SRC/QuickConnectActivity.kt")
        assertTrue(trampoline.contains("const val ROUTE_HOTSPOT_PROXY = \"hotspot_proxy\""))
        assertTrue(body(trampoline, "override fun onCreate(")
            .contains("app.whenApplicationStateReady(null) { if (!isDestroyed) { handleRequest(app) } }"))
        assertInOrder("handleRequest", body(trampoline, "private fun handleRequest("),
            "if (action == ACTION_OPEN) { app.widgetRoute.value = intent?.getStringExtra(EXTRA_ROUTE) ?: ROUTE_CONNECT",
            "openApp() return }")
        assertTrue(body(trampoline, "private fun openApp(")
            .contains("ActivityStart.handOff( this, QuickConnect.launchAppIntent(this),"))
        assertTrue(normalized("$SRC/QuickConnect.kt").contains(
            "fun launchAppIntent(context: Context): Intent? = " +
                "context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply { " +
                "addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }"
        ))
        assertTrue(normalized(MAIN_APPLICATION)
            .contains("val widgetRoute = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)"))

        val navHost = normalized(NAV_HOST)
        assertInOrder("MainNavHost", navHost,
            "val widgetRoute by (widgetApp?.widgetRoute ?: kotlinx.coroutines.flow.MutableStateFlow<String?>(null)).collectAsState()",
            "LaunchedEffect(widgetRoute) { val route = widgetRoute ?: return@LaunchedEffect widgetApp?.widgetRoute?.value = null",
            "if (route == com.bringyour.network.QuickConnectActivity.ROUTE_HOTSPOT_PROXY) { " +
                "selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER) " +
                "navController.popBackStack(Route.Account, inclusive = false) " +
                "navController.navigate(Route.Settings) " +
                "navController.navigate(Route.HotspotProxy) " +
                "return@LaunchedEffect }")
        assertEquals(1, count(navHost, "QuickConnectActivity.ROUTE_HOTSPOT_PROXY"))
        assertTrue(body(navHost, "composable<Route.HotspotProxy>(")
            .contains("HotspotProxyScreen(navController = navController)"))
    }

    /**
     * While the switch is on and the notification cannot show, a muted line and
     * Notification settings, which opens the channel's settings when only the
     * channel is blocked and else the app's, with App info where a device has
     * neither. What blocks it is asked again on resume, after the permission's
     * answer and as the switch changes, off the main thread, and the poster
     * reads the same rule.
     */
    @Test
    fun theBlockedLineOpensTheSystemsNotificationSettings() {
        val row = body(normalized(SCREEN), "private fun HotspotProxyNotifyRow(")
        assertTrue(row.contains("LifecycleResumeEffect(Unit) { blockChecks += 1 onPauseOrDispose { } }"))
        assertTrue(row.contains(
            "LaunchedEffect(blockChecks, on) { block = withContext(Dispatchers.IO) { " +
                "HotspotProxyJoinNotification.block(context.applicationContext) } }"
        ))
        assertTrue(row.contains(
            "rememberLauncherForActivityResult( ActivityResultContracts.RequestPermission() ) { blockChecks += 1 }"
        ))
        assertInOrder("the blocked line", row,
            "if (HotspotProxyPresentation.notificationsBlockedShown(on, block)) {",
            "R.string.hotspot_proxy_notifications_blocked",
            "onClick = { HotspotProxyJoinNotification.openSettings(context, block) }",
            "R.string.hotspot_proxy_notification_settings")
        assertEquals(1, count(row, "R.string.hotspot_proxy_notifications_blocked"))

        val notification = normalized(NOTIFICATION)
        assertTrue(body(notification, "fun block(").contains(
            "HotspotProxyPresentation.notificationsBlock( appNotificationsEnabled = manager.areNotificationsEnabled(), " +
                "channelBlocked = channel != null && channel.importance == NotificationManagerCompat.IMPORTANCE_NONE, )"
        ))
        assertTrue(notification.contains(
            "fun permitted(context: Context): Boolean = block(context) == HotspotProxyNotificationsBlock.None"
        ))
        assertTrue(notification.contains(
            "fun settingsIntent(context: Context, block: HotspotProxyNotificationsBlock): Intent = " +
                "when (HotspotProxyPresentation.notificationSettingsScreen(block)) {"
        ))
        val intent = body(notification, "fun settingsIntent(")
        assertTrue(intent.contains(
            "HotspotProxyNotificationSettingsScreen.Channel -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS) " +
                ".putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)"
        ))
        assertTrue(intent.contains(
            "HotspotProxyNotificationSettingsScreen.App -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS) " +
                ".putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)"
        ))
        assertTrue(body(notification, "fun openSettings(").contains(
            "for (intent in listOf(settingsIntent(context, block), appDetailsSettingsIntent(context))) {"
        ))
    }
}
