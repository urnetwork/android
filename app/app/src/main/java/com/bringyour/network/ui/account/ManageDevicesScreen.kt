package com.bringyour.network.ui.account

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import com.bringyour.network.LoginActivity
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.navigateToUpgrade
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.FoldSafeDialog
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.connect.clientLimitMessage
import com.bringyour.network.ui.connect.ProFeaturesPromptUi
import com.bringyour.network.ui.connect.proFeaturesMessage
import com.bringyour.network.ui.connect.proFeaturesTitleId
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.utils.relativeTime
import kotlinx.coroutines.delay
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.theme.TextDanger

// how often "Last seen" moves on while the list shows
private const val MANAGE_DEVICES_CLOCK_MILLIS = 30_000L

// how close to an end of the read rows the next ones are asked for
private const val MANAGE_DEVICES_NEAR = 5

/**
 * Settings -> Manage devices, and the Manage devices of the client limit and
 * Pro features notices: the network's devices and hosted proxies, this device
 * first, each other one removable after a confirmation. A removal frees its
 * slot of the plan's devices connected at once, and the sdk then ends this
 * device's client limit hold so it connects (ManageDevicesStore). Above the
 * list, the network's Pro features in use, with Get Pro. A proxy removed, and
 * the list closing, read the proxies again for the main screen's notice.
 */
@Composable
fun ManageDevicesScreen(navController: NavController) {
    val application = LocalContext.current.applicationContext as? MainApplication
    val device = application?.device
    // one controller per device; a replaced device closes the former one's
    val store = remember(device) {
        device?.let {
            ManageDevicesStore.forDevice(
                it,
                proxiesMayHaveChanged = { application?.refreshProFeatures() },
            )
        }
    }
    DisposableEffect(store) {
        store?.start()
        onDispose {
            store?.close()
        }
    }

    ManageDevicesScaffold(
        navigationIcon = {
            IconButton(onClick = { navController.popBackStack() }, colors = kitIconColors()) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(id = R.string.back)
                )
            }
        },
    ) { modifier ->
        if (store == null) {
            // no device: only a new sign-in helps
            ManageDevicesMessage(
                stringResource(id = R.string.manage_devices_sign_in_required),
                modifier = modifier,
            )
        } else {
            ManageDevicesList(
                ui = store.ui,
                actions = remember(store) { store.actions() },
                message = null,
                // the upgrade screen every Get Pro opens. The list's only Get Pro
                // is its Pro features notice (SOCKS, WireGuard and OpenVPN), so
                // the gate is proxy_protocol, as the main screen's notice says
                onUpgrade = { navController.navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, Sdk.PaywallFeatureProxyProtocol) },
                modifier = modifier,
            )
            ManageDevicesConfirmation(store)
        }
    }
}

/**
 * The device list for a sign-in the client limit refused, as a full-screen
 * dialog over the sign-in screens: every request carries the sign-in's network
 * token, and a removal runs the sign-in again ([retry]). [message] says why
 * the list opened, and why the last retry failed.
 */
@Composable
fun SignInManageDevicesDialog(
    limit: SignInClientLimit,
    message: String,
    retry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val store = remember(limit) {
        ManageDevicesStore.forSignIn(limit.api, limit.networkJwt, retry)
    }
    DisposableEffect(store) {
        store.start()
        onDispose {
            store.close()
        }
    }

    FoldSafeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        fullScreen = true,
    ) {
        ManageDevicesScaffold(
            navigationIcon = {
                IconButton(onClick = onDismiss, colors = kitIconColors()) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(id = R.string.close)
                    )
                }
            },
        ) { modifier ->
            // no Get Pro: the purchase needs a signed-in device (SignInClientLimitDialog)
            ManageDevicesList(
                ui = store.ui,
                actions = remember(store) { store.actions() },
                message = message,
                onUpgrade = null,
                modifier = modifier,
            )
            ManageDevicesConfirmation(store)
        }
    }
}

/**
 * A sign-in the network's client limit refused (MainApplication
 * signInClientLimit), over the sign-in screens: first what to do with Manage
 * devices, then the device list, where a removal runs the sign-in again and a
 * success completes the login as the sign-in screens do.
 */
@Composable
fun SignInClientLimitOffer() {
    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication ?: return
    // the activity, captured outside the dialogs, whose context is not it
    val loginActivity = context as? LoginActivity
    val limit by application.signInClientLimit.collectAsState()
    val retryMessage by application.signInClientLimitRetryMessage.collectAsState()
    val current = limit ?: return
    var listOpen by remember(current.sequence) { mutableStateOf(false) }
    val message = retryMessage ?: clientLimitMessage(current.offersUpgrade)

    if (!listOpen) {
        SignInClientLimitDialog(
            message = message,
            onManageDevices = { listOpen = true },
            onDismiss = application::dismissSignInClientLimit,
        )
    } else {
        SignInManageDevicesDialog(
            limit = current,
            message = message,
            retry = {
                application.retrySignInClientLimit(current) { request ->
                    loginActivity?.finishAuthenticatedLoginNow(request)
                }
            },
            onDismiss = application::dismissSignInClientLimit,
        )
    }
}

/**
 * What a sign-in the client limit refused offers: what to do, and Manage
 * devices. No Get Pro: the purchase needs a signed-in device, and the server
 * signs the apps in and holds a free plan at connect, where the connect
 * notice offers it.
 */
@Composable
fun SignInClientLimitDialog(
    message: String,
    onManageDevices: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    FoldSafeBasicAlertDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(KitSpace.dialog(LocalWindowLayout.current.widthDp))) {
            Text(
                stringResource(id = R.string.client_limit_reached),
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                message,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(KitSpace.l))
            Row(
                horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                modifier = Modifier.fillMaxWidth()
            ) {
                URButton(
                    onClick = onDismiss,
                    style = ButtonStyle.SECONDARY,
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
                    onClick = onManageDevices,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("acceptance.client_limit_sign_in_manage_devices")
                ) { buttonTextStyle ->
                    Text(
                        stringResource(id = R.string.manage_devices),
                        style = buttonTextStyle,
                    )
                }
            }
            LaunchedEffect(Unit) {
                cancelFocus.requestFocus()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageDevicesScaffold(
    navigationIcon: @Composable () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.manage_devices),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = navigationIcon,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
            )
        },
        containerColor = PageBackground
    ) { innerPadding ->
        content(
            Modifier
                .padding(innerPadding)
                .fillMaxSize()
        )
    }
}

/** What the list asks of its store. */
internal interface ManageDevicesActions {
    fun refresh() = Unit
    fun search(text: String) = Unit
    fun filter(filterId: String) = Unit
    fun loadMore() = Unit
    fun loadBefore() = Unit
    fun requestRemove(device: ManagedDeviceUi) = Unit
}

private fun ManageDevicesStore.actions(): ManageDevicesActions {
    val store = this
    return object : ManageDevicesActions {
        override fun refresh() = store.refresh()
        override fun search(text: String) = store.search(text)
        override fun filter(filterId: String) = store.filter(filterId)
        override fun loadMore() = store.loadMore()
        override fun loadBefore() = store.loadBefore()
        override fun requestRemove(device: ManagedDeviceUi) = store.requestRemove(device)
    }
}

/** The list, under its search where there is one: the field stays in sight while the rows go by. */
@Composable
internal fun ManageDevicesList(
    ui: ManageDevicesUi,
    actions: ManageDevicesActions,
    message: String?,
    // the Pro features notice's Get Pro; null offers none
    onUpgrade: (() -> Unit)?,
    modifier: Modifier,
) {
    Column(modifier) {
        if (ui.showsSearch) ManageDevicesSearch(ui, actions)
        ManageDevicesRows(ui, actions, message, onUpgrade, Modifier.weight(1f))
    }
}

/** "All (over 20000)" and "Connected (312)", as the sdk counts them. */
@Composable
private fun ManageDevicesSearch(ui: ManageDevicesUi, actions: ManageDevicesActions) {
    Column(
        Modifier
            .tabletReadableColumn()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) {
        KitListSearch(ui.search, stringResource(id = R.string.manage_devices_search), actions::search)
        KitChoice(
            options = listOf(
                KitOption(
                    Sdk.ManageDevicesFilterAll,
                    stringResource(id = if (ui.countsMore) R.string.manage_devices_filter_all_more else R.string.manage_devices_filter_all, ui.totalCount),
                ),
                KitOption(
                    Sdk.ManageDevicesFilterConnected,
                    stringResource(
                        id = if (ui.countsMore) R.string.manage_devices_filter_connected_more else R.string.manage_devices_filter_connected,
                        ui.connectedCount,
                    ),
                ),
            ),
            selected = ui.filterId,
            onSelect = actions::filter,
        )
    }
}

@Composable
private fun ManageDevicesRows(
    ui: ManageDevicesUi,
    actions: ManageDevicesActions,
    message: String?,
    onUpgrade: (() -> Unit)?,
    modifier: Modifier,
) {
    // "Last seen" moves on while the list shows
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MANAGE_DEVICES_CLOCK_MILLIS)
            nowMillis = System.currentTimeMillis()
        }
    }

    val listState = rememberLazyListState()
    // whether a row near an end of the window is in sight
    val nearEnd by remember(listState, ui.devices) {
        val last = ui.devices.takeLast(MANAGE_DEVICES_NEAR).mapTo(HashSet<Any>()) { it.clientId }
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.key in last } }
    }
    val nearStart by remember(listState, ui.devices) {
        val first = ui.devices.take(MANAGE_DEVICES_NEAR).mapTo(HashSet<Any>()) { it.clientId }
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.key in first } }
    }
    // once for each end that comes into sight; one that failed waits for Try again
    LaunchedEffect(nearEnd, ui.hasMore, ui.loadingMore, ui.devices.lastOrNull()?.clientId) {
        if (nearEnd && ui.hasMore && !ui.loadingMore && !ui.loadMoreFailed) actions.loadMore()
    }
    LaunchedEffect(nearStart, ui.hasBefore, ui.devices.firstOrNull()?.clientId) {
        if (nearStart && ui.hasBefore) actions.loadBefore()
    }

    LazyColumn(
        modifier = modifier.tabletReadableColumn(),
        state = listState,
        contentPadding = PaddingValues(bottom = KitSpace.xl)
    ) {
        item(key = "help") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = KitSpace.l, vertical = KitSpace.m)
            ) {
                message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(modifier = Modifier.height(KitSpace.s))
                }
                Text(
                    stringResource(id = R.string.manage_devices_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }

        // the network's Pro features in use, from the proxies listed below
        if (ui.proFeaturesPrompt.isNotEmpty()) {
            item(key = "pro-features") {
                ManageDevicesProFeaturesNotice(prompt = ui.proFeaturesPrompt, onUpgrade = onUpgrade)
            }
        }

        // a hosted proxy tried to send email: shown while the sdk shows it
        ui.smtpWarning?.let { warning ->
            item(key = "smtp-warning") {
                ManageDevicesSmtpWarningNotice(warning = warning)
            }
        }

        if (ui.connectingThisDevice) {
            item(key = "connecting") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = KitSpace.l, vertical = KitSpace.s)
                        .testTag("acceptance.manage_devices_connecting"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = TextMuted,
                        trackColor = FaintMark,
                        strokeWidth = KitSpace.segment,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(KitSpace.s))
                    Text(
                        stringResource(id = R.string.manage_devices_connecting),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        when {
            // only a new sign-in, through the app's own flow, helps
            ui.signInRequired -> item(key = "sign-in-required") {
                ManageDevicesMessage(stringResource(id = R.string.manage_devices_sign_in_required))
            }

            !ui.loaded && ui.loadFailed && !ui.loading -> item(key = "load-failed") {
                ManageDevicesMessage(stringResource(id = R.string.manage_devices_load_failed)) {
                    URTextButton(onClick = actions::refresh) {
                        Text(stringResource(id = R.string.try_again))
                    }
                }
            }

            !ui.loaded -> item(key = "progress") {
                val loadingLabel = stringResource(id = R.string.loading)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = KitSpace.xxl)
                        .semantics { contentDescription = loadingLabel },
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = TextMuted,
                        trackColor = FaintMark,
                    )
                }
            }

            else -> {
                if (ui.loadFailed && !ui.loading) {
                    item(key = "refresh-failed") {
                        ManageDevicesFailed(stringResource(id = R.string.manage_devices_load_failed), actions::refresh)
                    }
                }
                if (ui.removeFailed || ui.removeUnsigned) {
                    item(key = "remove-failed") {
                        Text(
                            stringResource(id = if (ui.removeUnsigned) R.string.manage_devices_remove_unsigned else R.string.manage_devices_remove_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = Red,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = KitSpace.l, vertical = KitSpace.s)
                        )
                    }
                }
                if (ui.search.isNotEmpty() && ui.emptyId.isEmpty()) {
                    item(key = "match-count") {
                        Text(
                            pluralStringResource(
                                id = if (ui.countsMore) R.plurals.manage_devices_match_count_more else R.plurals.manage_devices_match_count,
                                count = ui.matchCount,
                                ui.matchCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = KitSpace.l, vertical = KitSpace.s)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                if (ui.emptyId.isNotEmpty()) {
                    item(key = "empty") { manageDevicesEmptyText(ui)?.let { ManageDevicesMessage(it) } }
                }
                items(ui.devices, key = { it.clientId }) { device ->
                    Column {
                        ManagedDeviceRow(
                            device = device,
                            nowMillis = nowMillis,
                            removing = ui.removingClientId,
                            onRemove = { actions.requestRemove(device) },
                        )
                        HorizontalDivider()
                    }
                }
                if (ui.loadingMore) {
                    item(key = "loading-more") {
                        val loadingLabel = stringResource(id = R.string.loading)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = KitSpace.l)
                                .semantics { contentDescription = loadingLabel },
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = TextMuted,
                                trackColor = FaintMark,
                                strokeWidth = KitSpace.segment,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else if (ui.loadMoreFailed) {
                    item(key = "load-more-failed") {
                        ManageDevicesFailed(stringResource(id = R.string.manage_devices_load_more_failed), actions::loadMore)
                    }
                }
            }
        }
    }

}

/** The removal that waits for the person's answer. */
@Composable
private fun ManageDevicesConfirmation(store: ManageDevicesStore) {
    store.confirmation?.let { device ->
        ManageDevicesConfirmDialog(
            body = stringResource(id = R.string.sessions_confirm_body_no_place, managedDeviceTitle(device)),
            onDismiss = store::cancelRemove,
            onConfirm = { store.confirmRemove(device) },
        )
    }
}

/** What stands where the rows would. */
@Composable
private fun manageDevicesEmptyText(ui: ManageDevicesUi): String? = when (ui.emptyId) {
    Sdk.ManageDevicesEmptyNoMatch -> stringResource(id = R.string.manage_devices_no_match, ui.search)
    Sdk.ManageDevicesEmptyNoneConnected -> stringResource(id = R.string.manage_devices_none_connected)
    Sdk.ManageDevicesEmptyNoDevices -> stringResource(id = R.string.manage_devices_none)
    else -> null
}

/** Reading failed, with Try again. */
@Composable
private fun ManageDevicesFailed(message: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = Red,
            modifier = Modifier.weight(1f)
        )
        URTextButton(onClick = onRetry) {
            Text(stringResource(id = R.string.try_again))
        }
    }
}

/**
 * The prompt above the list: the main screen notice's title and words, with
 * Get Pro when [onUpgrade] is given. No close: the list says it for as long as
 * the prompt lasts; only the main screen's notice can be closed.
 */
@Composable
private fun ManageDevicesProFeaturesNotice(prompt: ProFeaturesPromptUi, onUpgrade: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s)
    ) {
        Text(
            stringResource(id = proFeaturesTitleId(prompt.prompt)),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag("acceptance.manage_devices_pro_features_title")
        )
        Spacer(modifier = Modifier.height(KitSpace.xs))
        Text(
            proFeaturesMessage(prompt),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.testTag("acceptance.manage_devices_pro_features_notice")
        )
        onUpgrade?.let { upgrade ->
            Spacer(modifier = Modifier.height(KitSpace.s))
            URButton(
                onClick = upgrade,
                style = ButtonStyle.SECONDARY,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("acceptance.manage_devices_pro_features_upgrade")
            ) { buttonTextStyle ->
                Text(
                    stringResource(id = R.string.get_pro),
                    style = buttonTextStyle,
                )
            }
        }
    }
}

/**
 * The SMTP warning's words, with no action: the user stops the app or tool
 * that sent the email. Dates and times in the device's locale.
 */
@Composable
private fun ManageDevicesSmtpWarningNotice(warning: HostedSmtpWarningUi) {
    val context = LocalContext.current
    val format = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
    val warn = DateUtils.formatDateTime(context, warning.warnMillis, format)
    val start = DateUtils.formatDateTime(context, warning.repeatBanStartMillis, format)
    val end = DateUtils.formatDateTime(context, warning.repeatBanEndMillis, format)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s)
    ) {
        Text(
            stringResource(id = R.string.hosted_proxy_smtp_warning_title),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag("acceptance.manage_devices_smtp_warning_title")
        )
        Spacer(modifier = Modifier.height(KitSpace.xs))
        Text(
            stringResource(id = R.string.hosted_proxy_smtp_warning_message, warn, start),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.testTag("acceptance.manage_devices_smtp_warning_notice")
        )
        Spacer(modifier = Modifier.height(KitSpace.xs))
        Text(
            stringResource(id = R.string.hosted_proxy_smtp_warning_repeat, start, end),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("acceptance.manage_devices_smtp_warning_repeat")
        )
    }
}

/** The device's name, else what it is. */
@Composable
private fun managedDeviceTitle(device: ManagedDeviceUi): String = when {
    device.name.isNotEmpty() -> device.name
    device.proxy -> stringResource(id = R.string.manage_devices_proxy)
    else -> stringResource(id = R.string.sessions_device_unknown)
}

/** "This device · 18.5 Pixel 9 · Connected", or "Last seen 5m ago". */
@Composable
private fun managedDeviceDetail(device: ManagedDeviceUi, nowMillis: Long): String {
    val parts = mutableListOf<String>()
    if (device.thisDevice) {
        parts.add(stringResource(id = R.string.manage_devices_this_device))
    }
    if (device.proxy && device.name.isNotEmpty()) {
        parts.add(stringResource(id = R.string.manage_devices_proxy))
    }
    if (device.spec.isNotEmpty()) {
        parts.add(device.spec)
    }
    if (device.connected) {
        parts.add(stringResource(id = R.string.connected))
    } else if (0 < device.lastSeenMillis) {
        // past 7 days the same abbreviated date as the sessions list
        parts.add(
            stringResource(
                id = R.string.manage_devices_last_seen,
                relativeTime(device.lastSeenMillis, nowMillis, DateUtils.FORMAT_ABBREV_MONTH),
            )
        )
    }
    return parts.joinToString(" · ")
}

@Composable
private fun ManagedDeviceRow(
    device: ManagedDeviceUi,
    nowMillis: Long,
    removing: String?,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                managedDeviceTitle(device),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = managedDeviceDetail(device, nowMillis)
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!device.thisDevice) {
            Spacer(modifier = Modifier.width(KitSpace.s))
            if (removing == device.clientId) {
                CircularProgressIndicator(
                    color = TextMuted,
                    trackColor = FaintMark,
                    strokeWidth = KitSpace.segment,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                URTextButton(
                    onClick = onRemove,
                    enabled = removing == null,
                    modifier = Modifier.testTag("acceptance.manage_devices_remove")
                ) {
                    Text(
                        stringResource(id = R.string.remove),
                        color = if (removing == null) TextDanger else TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ManageDevicesMessage(
    message: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.xxl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            color = TextMuted
        )
        action()
    }
}

/**
 * The confirmation before a removal. Cancel is the default: it comes first,
 * takes the focus, and so do back and a tap outside.
 */
@Composable
private fun ManageDevicesConfirmDialog(
    body: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    FoldSafeBasicAlertDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(KitSpace.dialog(LocalWindowLayout.current.widthDp))) {
            Text(
                stringResource(id = R.string.manage_devices_remove_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(KitSpace.l))
            Row(
                horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                modifier = Modifier.fillMaxWidth()
            ) {
                URButton(
                    onClick = onDismiss,
                    style = ButtonStyle.SECONDARY,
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
                    onClick = onConfirm,
                    style = ButtonStyle.WARNING,
                    modifier = Modifier.weight(1f)
                ) { buttonTextStyle ->
                    Text(
                        stringResource(id = R.string.remove),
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
