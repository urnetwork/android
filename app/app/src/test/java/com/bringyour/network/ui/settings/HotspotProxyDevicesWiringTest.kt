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
 * as it turns on, the screen reports whether the system allows notifications
 * and warns as the controller says; the app process, not a screen, posts the
 * join notification exactly when the event's notify is true, with its tag;
 * and its tap views the event's link, which opens the screen on the device
 * the controller puts in focus.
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
        // each change and the open ask for a reading, made off the main
        // thread (StatsReadsOffMainWiringTest)
        assertInOrder("openProxy", body(viewModel, "private fun openProxy("),
            "device.openProxyViewController()",
            "vc.addProxyDevicesListener { snapshot.request() }",
            "HotspotProxyLinks.take()?.let { vc.openLink(it) }",
            "systemNotificationsAllowed?.let { vc.setSystemNotificationsAllowed(it) }",
            "snapshot.request()")
        assertInOrder("closeProxy", body(viewModel, "private fun closeProxy("),
            "subs.forEach { it.close() }", "vc.stop()", "device.closeProxyViewController(vc)")
        // the status, the devices, the usage and the setting are the controller's copy
        val update = body(viewModel, "private fun readProxy(")
        assertTrue(update.contains("status = vc.status?.let { hotspotProxyUi(it) } ?: HotspotProxyUi()"))
        assertTrue(update.contains("devices = hotspotProxyDevicesUi(vc)"))
        val devices = body(viewModel, "private fun hotspotProxyDevicesUi(")
        for (getter in listOf("vc.devices", "vc.blockedDevices", "vc.deviceCount", "vc.maxDeviceCount",
            "vc.totalBytesUp", "vc.totalBytesDown", "notifyOnJoin = vc.notifyOnJoin",
            "focusDeviceId = vc.focusDeviceId.orEmpty()", "notificationsBlocked = vc.notificationsBlocked")) {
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
                "enabled = HotspotProxyPresentation.notifySwitchEnabled(status), setNotifyOnJoin = setNotifyOnJoin, " +
                "notificationsBlocked = devices.notificationsBlocked, notificationsBlock = notificationsBlock, " +
                "notificationPermissionAnswered = notificationPermissionAnswered, )"
        ))
        assertTrue(screen.contains("setNotifyOnJoin = viewModel::setNotifyOnJoin"))
    }

    /** The interface's sixteen strings, each shown by the app. */
    @Test
    fun everyDeviceStringIsShown() {
        val shown = normalized(SCREEN) + normalized(NOTIFICATION)
        for (key in listOf(
            "hotspot_proxy_connected_devices", "hotspot_proxy_no_devices", "hotspot_proxy_device_count_full",
            "hotspot_proxy_data_usage", "hotspot_proxy_blocked_devices", "hotspot_proxy_disconnect",
            "hotspot_proxy_disconnect_confirm", "hotspot_proxy_allow", "hotspot_proxy_blocked_note",
            "hotspot_proxy_rename_device", "hotspot_proxy_notify_on_join", "hotspot_proxy_notify_on_join_help",
            "hotspot_proxy_device_joined_title", "hotspot_proxy_device_joined_body",
            "hotspot_proxy_notifications_blocked", "hotspot_proxy_open_notification_settings",
        )) {
            assertTrue("R.string.$key is not shown", shown.contains("R.string.$key,") || shown.contains("R.string.$key)"))
        }
    }

    /**
     * The app process follows the device from its start and posts exactly for
     * a join whose notify is true, the sdk's whole answer (never the rejoin or
     * the setting), with the event's tag, one per device.
     */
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
        val event = body(notifications, "internal fun hotspotProxyDeviceEventUi(")
        assertTrue(event.contains("joined = event.eventType == Sdk.HotspotProxyDeviceEventJoined"))
        assertTrue(event.contains("notify = event.notify"))
        assertTrue(event.contains("link = event.link.orEmpty().ifEmpty { Sdk.hotspotProxyDeviceLink(deviceId) }"))
        assertTrue(event.contains(
            "notificationTag = event.notificationTag.orEmpty().ifEmpty { Sdk.hotspotProxyDeviceNotificationTag(deviceId) }"
        ))
        for (source in listOf(notifications, normalized(NOTIFICATION), normalized("$SRC/HotspotProxyJoinNotifier.kt"))) {
            assertFalse(source.contains("rejoin"))
            assertFalse(source.contains("Rejoin"))
        }

        val notification = normalized(NOTIFICATION)
        assertInOrder("post", body(notification, "fun post("),
            "if (!permitted(appContext)) {",
            "R.string.hotspot_proxy_device_joined_body, notice.name",
            "R.string.hotspot_proxy_device_joined_title",
            "manager.notify(notice.tag, NOTIFICATION_ID, notification)")

        // the screen posts none: one process, one notification per join
        val screen = normalized(SCREEN) + normalized(VIEW_MODEL)
        assertFalse(screen.contains("HotspotProxyJoinNotification.post("))
        assertFalse(screen.contains(".notify("))
        assertFalse(screen.contains("addHotspotProxyDeviceEventListener"))
        assertFalse(screen.contains("addProxyDeviceEventListener"))
    }

    /**
     * The notification's tap views the event's link, and the link reaches the
     * screen whether the app runs or not: QuickConnectActivity takes the
     * notification's tap and HotspotProxyLinkActivity, the exported one, any
     * app's urnetwork://hotspot-proxy link. Each waits for a cold process's
     * startup, and for a devices link (Sdk.parseHotspotProxyDevicesLink) hands
     * it on (HotspotProxyLinks) and asks MainNavHost for the screen through
     * MainApplication's StateFlow, which keeps it until taken; any link only
     * opens the app, and never reaches the toggle. The launch intent starts the
     * app or brings its task to the front; MainNavHost opens Settings > Hotspot
     * proxy from the account root, so one of each; the screen's controller
     * opens the link on its device as it opens.
     */
    @Test
    fun theNotificationsTapOpensTheScreenOnItsDeviceColdOrRunning() {
        val notification = normalized(NOTIFICATION)
        assertTrue(notification.contains(
            "PendingIntent.getActivity( appContext, CONTENT_REQUEST_CODE, " +
                "Intent(Intent.ACTION_VIEW, Uri.parse(notice.link), appContext, QuickConnectActivity::class.java),"
        ))

        val manifest = moduleFile("src/main/AndroidManifest.xml").readText()
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("""\s+"""), " ")
        val linkManifest = manifest.substring(
            manifest.indexOf("android:name=\".HotspotProxyLinkActivity\""),
        ).let { it.substring(0, it.indexOf("</activity>")) }
        assertTrue(linkManifest.contains(
            "<intent-filter> <action android:name=\"android.intent.action.VIEW\" /> " +
                "<category android:name=\"android.intent.category.DEFAULT\" /> " +
                "<category android:name=\"android.intent.category.BROWSABLE\" /> " +
                "<data android:host=\"hotspot-proxy\" android:scheme=\"urnetwork\" /> </intent-filter>"
        ))
        assertEquals("the link's only filter", 1, count(manifest, "android:scheme=\"urnetwork\""))

        val trampoline = normalized("$SRC/QuickConnectActivity.kt")
        assertTrue(body(trampoline, "override fun onCreate(")
            .contains("app.whenApplicationStateReady(null) { if (!isDestroyed) { handleRequest(app) } }"))
        val request = body(trampoline, "private fun handleRequest(")
        assertInOrder("handleRequest", request,
            "if (action == Intent.ACTION_VIEW) { HotspotProxyLinkActivity.deliver(app, intent?.dataString) openApp() return }",
            "if (action == ACTION_OPEN) {",
            "QuickConnect.toggle(")
        assertTrue(body(trampoline, "private fun openApp(")
            .contains("ActivityStart.handOff( this, QuickConnect.launchAppIntent(this),"))

        val linkActivity = normalized("$SRC/HotspotProxyLinkActivity.kt")
        assertTrue(body(linkActivity, "fun deliver(app: MainApplication, link: String?)").contains(
            "if (link != null && Sdk.parseHotspotProxyDevicesLink(link) != null) { " +
                "HotspotProxyLinks.deliver(link) app.widgetRoute.value = QuickConnectActivity.ROUTE_HOTSPOT_PROXY }"
        ))
        assertTrue(body(linkActivity, "override fun onCreate(")
            .contains("app.whenApplicationStateReady(null) { if (!isDestroyed) { openLink(app) } }"))
        assertInOrder("openLink", body(linkActivity, "private fun openLink("),
            "if (intent?.action == Intent.ACTION_VIEW) { deliver(app, intent?.dataString) }",
            "ActivityStart.handOff( this, QuickConnect.launchAppIntent(this),")
        // the exported entry never acts on the connection
        assertFalse(linkActivity.contains("QuickConnect.toggle("))
        assertFalse(linkActivity.contains("QuickConnect.setConnected("))
        assertTrue(normalized("$SRC/QuickConnect.kt").contains(
            "fun launchAppIntent(context: Context): Intent? = " +
                "context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply { " +
                "addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }"
        ))
        assertTrue(normalized(MAIN_APPLICATION)
            .contains("val widgetRoute = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)"))

        val navHost = normalized(NAV_HOST)
        assertInOrder("MainNavHost", navHost,
            "val widgetRoute = askedInFront(widgetApp?.widgetRoute ?: kotlinx.coroutines.flow.MutableStateFlow<String?>(null))",
            "LaunchedEffect(widgetRoute, shell.settled) { val route = widgetRoute ?: return@LaunchedEffect",
            // only a tap for the compute balance waits, until it is known whether the shell is open
            "if (toComputeBalance && !shell.settled) return@LaunchedEffect",
            "widgetApp?.widgetRoute?.value = null",
            "if (route == com.bringyour.network.QuickConnectActivity.ROUTE_HOTSPOT_PROXY) { " +
                "selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER) " +
                "navController.popBackStack(Route.Account, inclusive = false) " +
                "navController.navigate(Route.Settings) " +
                "navController.navigate(Route.HotspotProxy) " +
                "return@LaunchedEffect }")
        assertEquals(1, count(navHost, "QuickConnectActivity.ROUTE_HOTSPOT_PROXY"))
        assertTrue(body(navHost, "composable<Route.HotspotProxy>(")
            .contains("HotspotProxyScreen(navController = navController)"))

        // the screen's controller opens the link, which only names a device
        assertTrue(body(normalized(VIEW_MODEL), "private fun openProxy(")
            .contains("HotspotProxyLinks.take()?.let { vc.openLink(it) }"))
        assertEquals(1, count(normalized(VIEW_MODEL), "HotspotProxyLinks.take()"))
    }

    /**
     * The device the link named comes first in its list, outlined, selected for
     * assistive tech and scrolled into view. The controller clears it, at the
     * stop that ends the showing in which the screen showed it (sdk
     * ProxyViewController); the view model never clears it itself.
     */
    @Test
    fun theFocusDeviceIsShownFirstMarkedAndClearedOnceSeen() {
        val screen = normalized(SCREEN)
        assertTrue(screen.contains(
            "HotspotProxyPresentation.focusFirst(devices.connected, devices.focusDeviceId) { it.deviceId }.forEach { device ->"
        ))
        assertTrue(screen.contains(
            "HotspotProxyPresentation.focusFirst(devices.blocked, devices.focusDeviceId) { it.deviceId }.forEach { blocked ->"
        ))
        assertTrue(screen.contains("focused = HotspotProxyPresentation.isFocus(device.deviceId, devices.focusDeviceId),"))
        assertTrue(screen.contains("focused = HotspotProxyPresentation.isFocus(blocked.deviceId, devices.focusDeviceId),"))
        for (row in listOf("private fun HotspotProxyDeviceRow(", "private fun HotspotProxyBlockedRow(")) {
            assertInOrder(row, body(screen, row),
                "val bringIntoView = rememberFocusBringIntoView(focused)",
                ".bringIntoViewRequester(bringIntoView) .then(focusMark(focused))")
        }
        assertTrue(screen.contains(
            "private fun focusMark(focused: Boolean): Modifier = if (focused) { Modifier " +
                ".border(1.dp, BlueMedium, KitShape.group) .semantics { selected = true } } else { Modifier }"
        ))
        assertInOrder("rememberFocusBringIntoView", body(screen, "private fun rememberFocusBringIntoView("),
            "LaunchedEffect(focused) { if (focused) { withFrameNanos { } bringIntoView.bringIntoView() } }")

        val viewModel = normalized(VIEW_MODEL)
        assertTrue(body(viewModel, "fun setVisible(").contains("controllerOwner.setVisible(visible)"))
        assertEquals(0, count(viewModel, "setFocusDeviceId("))
        assertEquals(0, count(viewModel, "focusSeen"))
        // the devices are read off the main thread and published
        assertTrue(body(viewModel, "private fun readProxy(").contains("devices = hotspotProxyDevicesUi(vc)"))
        assertTrue(body(viewModel, "private fun publish(").contains("devices = reading.devices"))
    }

    /**
     * Whether the system lets the app post notifications
     * (HotspotProxyJoinNotification.permitted's rule, the poster's) is reported
     * to the controller as the screen opens and resumes and after the
     * permission's answer, asked off the main thread, and given again to each
     * controller as it opens. The warning and Open Settings show only as the
     * controller says (vc.GetNotificationsBlocked); the button opens the
     * channel's settings when only the channel is blocked, else the app's, with
     * App info where a device has neither.
     */
    @Test
    fun theWarningFollowsTheControllerAndOpensTheSystemsSettings() {
        val screen = normalized(SCREEN)
        val top = body(screen, "fun HotspotProxyScreen(")
        assertTrue(top.contains("LifecycleResumeEffect(Unit) { notificationsChecks += 1 onPauseOrDispose { } }"))
        assertTrue(top.contains(
            "LaunchedEffect(notificationsChecks) { val block = withContext(Dispatchers.IO) { " +
                "HotspotProxyJoinNotification.block(context.applicationContext) } notificationsBlock = block " +
                "viewModel.setSystemNotificationsAllowed(block == HotspotProxyNotificationsBlock.None) }"
        ))
        assertTrue(top.contains("notificationPermissionAnswered = { notificationsChecks += 1 },"))
        val row = body(screen, "private fun HotspotProxyNotifyRow(")
        assertTrue(row.contains(
            "rememberLauncherForActivityResult( ActivityResultContracts.RequestPermission() ) { notificationPermissionAnswered() }"
        ))
        assertInOrder("the warning", row,
            "if (notificationsBlocked) {",
            "R.string.hotspot_proxy_notifications_blocked",
            "onClick = { HotspotProxyJoinNotification.openSettings(context, notificationsBlock) }",
            "R.string.hotspot_proxy_open_notification_settings")
        assertEquals(1, count(screen, "R.string.hotspot_proxy_notifications_blocked"))
        assertEquals(1, count(screen, "if (notificationsBlocked) {"))
        assertTrue(screen.contains("notificationsBlocked = devices.notificationsBlocked,"))
        assertFalse(screen.contains("notificationsBlockedShown"))

        val viewModel = normalized(VIEW_MODEL)
        assertInOrder("setSystemNotificationsAllowed", body(viewModel, "fun setSystemNotificationsAllowed("),
            "systemNotificationsAllowed = allowed", "proxyVc?.setSystemNotificationsAllowed(allowed)")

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
