package com.bringyour.network.ui.stats

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.androidSplitTunnelCapabilities
import com.bringyour.network.openLiveReadings
import com.bringyour.network.utils.listToSdkStringList
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.AppSplitListener
import com.bringyour.sdk.AppSplitSnapshot
import com.bringyour.sdk.AppSplitViewController
import com.bringyour.sdk.BlockAction
import com.bringyour.sdk.BlockActionViewController
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SplitInstalledApp
import com.bringyour.sdk.SplitInstalledAppList
import com.bringyour.sdk.SplitQuickAction
import com.bringyour.sdk.SplitRulesListener
import com.bringyour.sdk.SplitRulesSnapshot
import com.bringyour.sdk.SplitRulesViewController
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

// coalescing window for bursts of block-action updates
private const val BLOCK_ACTIONS_COALESCE_MILLIS = 100L

/**
 * A recent routing decision, aggregated per destination cluster
 */
@Immutable
data class BlockActionUi(
    val id: String,
    val timeMillis: Long,
    // cluster hosts/ips that did not match an override (disjoint from the matched sets)
    val hosts: List<String>,
    val ips: List<String>,
    // the exact hosts/ips that matched an override rule, shown as green chips at the
    // front (disjoint from hosts/ips)
    val matchedHosts: List<String>,
    val matchedIps: List<String>,
    // the unmatched hosts, each exactly as it is (Sdk.collapseHostNames), white chips
    val hostBaseNames: List<String>,
    val block: Boolean,
    val local: Boolean,
    val hasBlockOverride: Boolean,
    val hasRouteOverride: Boolean,
    // the deciding route override id, when a rule determined the decision
    val overrideId: String?,
    val byteCount: Long,
    // the URnetwork safety rules decided this action (sdk BlockAction.safetyRule)
    val safetyRule: Boolean = false,
    // offer "Route locally", the sdk's rule (BlockAction.offersRouteLocal): a
    // safety drop the kill switch blocked, that a local split rule is offered
    // for, with no override deciding it and a host value for the rule
    val offersRouteLocal: Boolean = false,
    // short client ids of the exits currently carrying flows to this
    // cluster's ips (live join against the flow table). One id is the normal
    // healthy shape; two ids on one row is a site split across egress IPs --
    // the exact event the affinity work exists to prevent
    val exitShortIds: List<String> = listOf(),
) {
    /** every host name (matched + unmatched) and every ip (matched + unmatched) */
    val allHostNames: List<String>
        get() = matchedHosts + hosts
    val allIps: List<String>
        get() = matchedIps + ips

    /**
     * all host values that can be added to a split rule, host names first
     */
    val hostValues: List<String>
        get() = allHostNames + allIps

    /** count of unmatched ips, rendered as a single "X IPs" pill */
    val ipCount: Int
        get() = ips.size
}

/**
 * A host split rule as the sdk's split rules controller draws it
 * (SplitHostRuleRow)
 */
@Immutable
data class SplitRuleUi(
    val id: String,
    // the rule's values exactly as they match (Sdk.collapseHostNames): an exact
    // host as itself, "*." only for a wildcard the user typed; green chips
    val hosts: List<String>,
    // the sdk's SplitMode value: bypass, tunnel, pin, block or allow
    val mode: String,
    // the sdk's SplitRuleOrigin value, "default" for a built-in default
    val origin: String,
    // the preset the rule is, "" for none
    val presetId: String,
)

/** A preset the split rules screen offers (SplitPresetRow). */
@Immutable
data class SplitPresetUi(
    // the sdk's SplitPreset value; the app shows its own string for it
    val presetId: String,
    val hosts: List<String>,
    // a rule already holds every value
    val applied: Boolean,
)

/** One of a connection's quick actions (SplitQuickAction). */
@Immutable
data class SplitQuickActionUi(
    val enabled: Boolean,
    // a rule of this kind covers the connection: a press removes it
    val active: Boolean,
    // the sdk's SplitQuickLabel value: what a press leaves behind
    val label: String,
)

/** A connection's two quick actions: block or allow, and bypass or tunnel. */
@Immutable
data class SplitQuickActionsUi(
    val block: SplitQuickActionUi,
    val route: SplitQuickActionUi,
)

/** What the rule editor offers for an activity row (SplitEditorChoices). */
@Immutable
data class SplitEditorChoicesUi(
    val hosts: List<String>,
    val wildcardChoices: List<String>,
    val selected: List<String>,
)

/** An app row of the app rules screen (SplitAppRow). */
@Immutable
data class AppSplitRowUi(
    val appId: String,
    val name: String,
    val installed: Boolean,
    // the sdk's SplitMode value: bypass, include or pin; "" for no rule
    val mode: String,
    // the sdk's SplitRuleOrigin value, "default" for a built-in default
    val origin: String,
    // the rule takes effect now (a bypass not while an app is included)
    val active: Boolean,
    // the modes this row offers besides no rule
    val modes: List<String>,
) {
    val ruled: Boolean
        get() = mode.isNotEmpty()

    val builtInDefault: Boolean
        get() = origin == Sdk.SplitRuleOriginDefault

    /**
     * The row is drawn: an installed app, or an app the user ruled (kept so
     * the rule can be changed or removed). The built-in defaults are seeded
     * for every device, so a default for an app that is not installed is
     * not shown.
     */
    val shown: Boolean
        get() = installed || (ruled && !builtInDefault)
}

/** One reading of the app rules controller (AppSplitSnapshot). */
@Immutable
data class AppSplitUi(
    val loaded: Boolean = false,
    val canAddRule: Boolean = false,
    // the platform's app modes, in order
    val modes: List<String> = emptyList(),
    // the plan's SplitAppMode value
    val appMode: String = "none",
    // only included apps use the VPN: "Included apps take precedence"
    val includeNotice: Boolean = false,
    // the apps with a rule first, then the other installed apps
    val rows: List<AppSplitRowUi> = emptyList(),
)

/** One reading of the split rules controller (SplitRulesSnapshot). */
@Immutable
data class SplitRulesUi(
    val loaded: Boolean = false,
    // the host rules, newest first
    val rules: List<SplitRuleUi> = emptyList(),
    // the modes the rule editor offers, in order
    val editorModes: List<String> = emptyList(),
    val presets: List<SplitPresetUi> = emptyList(),
    val canCreateRule: Boolean = false,
)

/** One reading of the block action controller: its actions newest first, with their exits, and its counts. */
private class BlockActionsReading(
    val actions: List<BlockActionUi>,
    val allowedCount: Int,
    val blockedCount: Int,
)

/**
 * Publishes the live block action window and block stats, and draws the sdk's
 * split rules controller (host rules, the rule editor, presets, the activity
 * rows' quick actions) and app rules controller (SplitRulesViewController,
 * AppSplitViewController). The rules, their modes and every decision about
 * them are the sdk's; this gives the controllers Android's capabilities and
 * its installed apps, publishes their snapshots, and calls their actions.
 *
 * Every reading is the window's actions with their hosts and exits, or a
 * controller's snapshot, many calls over JNI, which
 * the open, each burst and each edit made on the main thread (Play Android
 * vitals: anr-eb145c6b, the main thread in BlockActionViewController's
 * getBlockStats under openLiveUpdates; factury crash/android A12): every one
 * is read off the main thread and published on it, as the throughput screen's
 * are (openLiveReadings, ConflatedSnapshot).
 */
@HiltViewModel
class BlockActionsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceManager: DeviceManager,
) : ViewModel(), DefaultLifecycleObserver {

    private var blockActionVc: BlockActionViewController? = null
    private val subs = mutableListOf<Sub>()
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private var viewControllerDevice: DeviceLocal? = null
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, BlockActionViewController>(
            open = { openLiveUpdates(it) },
            close = { device, vc -> closeLiveUpdates(device, vc) },
        )

    // coalesces bursts of block-action updates (see the listener below)
    private var blockActionsUpdateJob: Job? = null
    // the exit-attribution re-poll (see openLiveUpdates); canceled with the
    // rest of the live updates
    private var exitAttributionJob: Job? = null
    // the open controller's readings, off the main thread
    private var liveSnapshot: ConflatedSnapshot<BlockActionsReading>? = null
    // the split rules and app rules controllers of the current device, open
    // for as long as the view model has a device: the rules show whether or
    // not the window is open. Main thread
    private var splitRulesVc: SplitRulesViewController? = null
    private var appSplitVc: AppSplitViewController? = null
    private var splitRulesDevice: DeviceLocal? = null
    private val splitRulesSubs = mutableListOf<Sub>()
    // the controllers' readings, off the main thread
    private val splitRulesSnapshot = ConflatedSnapshot(
        scope = viewModelScope,
        readContext = Dispatchers.Default,
        read = { readSplitRules() },
        publish = { splitRules = it },
    )
    private val appSplitSnapshot = ConflatedSnapshot(
        scope = viewModelScope,
        readContext = Dispatchers.Default,
        read = { readAppSplit() },
        publish = { appSplit = it },
    )
    // the controllers' actions write the device's rules, which commit to
    // storage before they answer: off the main thread, one at a time in the
    // order asked (Play Android vitals, 60 days to 12-02: the tap that added
    // an app rule waited for the storage)
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ruleEdits = Dispatchers.Default.limitedParallelism(1)
    // the window's sdk rows by row id, for the controller's actions on a row.
    // Written by the read thread
    @Volatile
    private var sdkBlockActions: Map<String, BlockAction> = emptyMap()
    // the launcher apps, given to the app rules controller (package, label)
    @Volatile
    private var launcherApps: List<Pair<String, String>>? = null

    /**
     * newest first
     */
    var blockActions by mutableStateOf<List<BlockActionUi>>(listOf())
        private set

    var splitRules by mutableStateOf(SplitRulesUi())
        private set

    var appSplit by mutableStateOf(AppSplitUi())
        private set

    var allowedCount by mutableIntStateOf(0)
        private set

    var blockedCount by mutableIntStateOf(0)
        private set

    /**
     * The apps an include rule puts in the tunnel, drawn ones only (see
     * [AppSplitRowUi.shown]). While any is included, only they use the VPN
     */
    val tunnelIncludedAppIds: List<String>
        get() = appSplit.rows.filter { it.shown && it.mode == Sdk.SplitModeInclude }.map { it.appId }

    /** The apps a bypass rule keeps outside the tunnel, drawn ones only. */
    val tunnelExcludedAppIds: List<String>
        get() = appSplit.rows.filter { it.shown && it.mode == Sdk.SplitModeBypass }.map { it.appId }

    init {
        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                setupDevice(device)
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    /**
     * The block policy stays installed in DeviceLocal while this controller is
     * closed. Only the UI's recent-action snapshots/listeners pause, avoiding
     * a full JNI/list/hostname rebuild for every burst generated by another
     * foreground app.
     */
    private fun setupDevice(device: DeviceLocal?) {
        blockActions = listOf()
        allowedCount = 0
        blockedCount = 0
        controllerOwner.setDevice(device)
        if (device !== splitRulesDevice) {
            closeSplitRules()
            device?.let { openSplitRules(it) }
        }
    }

    /**
     * Opens the device's split rules and app rules controllers, with
     * Android's capabilities and the launcher apps. Main thread.
     */
    private fun openSplitRules(device: DeviceLocal) {
        val capabilities = androidSplitTunnelCapabilities(android.os.Build.VERSION.SDK_INT)
        val rulesVc = device.openSplitRulesViewController() ?: return
        val appVc = device.openAppSplitViewController()
        if (appVc == null) {
            device.closeViewController(rulesVc)
            return
        }
        rulesVc.setCapabilities(capabilities)
        appVc.setCapabilities(capabilities)
        splitRulesDevice = device
        splitRulesVc = rulesVc
        appSplitVc = appVc
        splitRulesSubs.add(rulesVc.addListener(object : SplitRulesListener {
            override fun splitRulesChanged(snapshot: SplitRulesSnapshot?) {
                splitRulesSnapshot.request()
            }
        }))
        splitRulesSubs.add(appVc.addListener(object : AppSplitListener {
            override fun appSplitChanged(snapshot: AppSplitSnapshot?) {
                appSplitSnapshot.request()
            }
        }))
        rulesVc.start()
        appVc.start()
        splitRulesSnapshot.request()
        appSplitSnapshot.request()
        val apps = launcherApps
        if (apps != null) {
            viewModelScope.launch(ruleEdits) { appVc.setInstalledApps(installedAppList(apps)) }
        } else {
            viewModelScope.launch {
                val loaded = withContext(Dispatchers.IO) { loadLauncherApps(context) }
                setInstalledApps(loaded)
            }
        }
    }

    /** Closes the split rules controllers. Main thread. */
    private fun closeSplitRules() {
        splitRulesSubs.forEach { it.close() }
        splitRulesSubs.clear()
        val device = splitRulesDevice
        splitRulesVc?.let { vc ->
            vc.stop()
            device?.closeViewController(vc)
        }
        appSplitVc?.let { vc ->
            vc.stop()
            device?.closeViewController(vc)
        }
        splitRulesVc = null
        appSplitVc = null
        splitRulesDevice = null
        splitRules = SplitRulesUi()
        appSplit = AppSplitUi()
    }

    private fun openLiveUpdates(device: DeviceLocal): BlockActionViewController {
        val vc = device.openBlockActionViewController()
        viewControllerDevice = device
        blockActionVc = vc

        // one controller's readings: its rows or their exits when asked for
        // since the last reading, and its counts
        val reader = BlockActionsReader(
            BlockActionsProjection(
                readRows = { readBlockActions(vc) },
                readExits = { readDestinationExits() },
                collapseHosts = { collapseHosts(it) },
            )
        )
        liveSnapshot = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readLive(vc, reader) },
            publish = { publishLive(it) },
            subscribe = { request ->
                subs.add(vc.addBlockActionsListener {
                    // Coalesce bursts into one reading: this fires per routing
                    // decision (many/sec while browsing) and the full list
                    // rebuild plus per-host JNI is otherwise wasted every time.
                    blockActionsUpdateJob?.cancel()
                    blockActionsUpdateJob = viewModelScope.launch {
                        delay(BLOCK_ACTIONS_COALESCE_MILLIS)
                        reader.askRows()
                        request()
                    }
                })
                subs.add(vc.addBlockActionStatsListener { request() })
            },
            start = { vc.start() },
        )

        // keep the exit attribution live: flows re-race and rebind between
        // block-action events, so the join is refreshed on a slow tick as
        // well -- a row growing a second exit chip mid-session is exactly
        // the observation this feature exists for
        exitAttributionJob?.cancel()
        exitAttributionJob = viewModelScope.launch {
            while (true) {
                delay(5_000L)
                if (blockActions.isNotEmpty()) {
                    // Only the live join changes on this timer: the reading
                    // reads the exits only, not every SDK row or its hostname
                    // collapse through JNI.
                    reader.askExits()
                    liveSnapshot?.request()
                }
            }
        }
        return vc
    }

    private fun closeLiveUpdates(device: DeviceLocal, vc: BlockActionViewController) {
        // a reading under way is not published; the closed controller still
        // answers it
        liveSnapshot?.close()
        liveSnapshot = null
        blockActionsUpdateJob?.cancel()
        blockActionsUpdateJob = null
        exitAttributionJob?.cancel()
        exitAttributionJob = null
        subs.forEach { it.close() }
        subs.clear()
        vc.stop()
        device.closeViewController(vc)
        if (blockActionVc === vc) {
            blockActionVc = null
            viewControllerDevice = null
        }
    }

    /** One reading of the open controller. Off the main thread, one at a time. */
    private fun readLive(vc: BlockActionViewController, reader: BlockActionsReader): BlockActionsReading {
        val actions = reader.read()
        val stats = vc.blockStats
        return BlockActionsReading(
            actions = actions,
            allowedCount = (stats?.allowedCount ?: 0L).toInt(),
            blockedCount = (stats?.blockedCount ?: 0L).toInt(),
        )
    }

    /** A reading of the open controller, on the main thread. */
    private fun publishLive(reading: BlockActionsReading) {
        blockActions = reading.actions
        allowedCount = reading.allowedCount
        blockedCount = reading.blockedCount
    }

    private fun readDestinationExits(): Map<String, Set<String>> {
        // the live destination->exit attribution, joined onto each cluster's
        // ips below. Pull-model: this reflects the exit currently carrying
        // each ip, after any re-race or rebind -- so a row growing a second
        // exit chip is a site split across egress IPs, live
        val exitsByIp = mutableMapOf<String, MutableSet<String>>()
        deviceManager.device?.destinationExits?.let { destinationExits ->
            val n = destinationExits.len()
            for (i in 0 until n) {
                val row = destinationExits.get(i) ?: continue
                val shortId = row.clientId?.idStr?.take(8) ?: continue
                exitsByIp.getOrPut(row.destinationIp) { mutableSetOf() }.add(shortId)
            }
        }
        return exitsByIp
    }

    private fun readBlockActions(vc: BlockActionViewController): List<BlockActionUi> {
        val items = mutableListOf<BlockActionUi>()
        val sdkActions = mutableMapOf<String, BlockAction>()
        val list = vc.blockActions
        if (list != null) {
            val n = list.len()
            for (i in 0 until n) {
                val action = list.get(i) ?: continue
                val unmatchedHosts = sdkStringListToList(action.hosts)
                val ips = sdkStringListToList(action.ips)
                val matchedIps = sdkStringListToList(action.matchedIps)
                val id = action.blockActionId?.idStr ?: "$i-${action.time}"
                sdkActions[id] = action
                items.add(
                    BlockActionUi(
                        id = id,
                        timeMillis = action.time,
                        hosts = unmatchedHosts,
                        ips = ips,
                        matchedHosts = sdkStringListToList(action.matchedHosts),
                        matchedIps = matchedIps,
                        // Projection reuses these display names while hosts are unchanged.
                        hostBaseNames = emptyList(),
                        block = action.block,
                        local = action.local,
                        hasBlockOverride = action.blockOverride != null,
                        hasRouteOverride = action.routeOverride != null,
                        overrideId = action.overrideId?.idStr,
                        byteCount = action.byteCount,
                        safetyRule = action.safetyRule,
                        offersRouteLocal = action.offersRouteLocal,
                    )
                )
            }
        }
        sdkBlockActions = sdkActions
        // newest first
        return items.reversed()
    }

    /** One reading of the split rules controller. Off the main thread. */
    private fun readSplitRules(): SplitRulesUi {
        val snapshot = splitRulesVc?.snapshot ?: return SplitRulesUi()
        val rules = mutableListOf<SplitRuleUi>()
        snapshot.rules?.let { list ->
            for (i in 0 until list.len()) {
                val row = list.get(i) ?: continue
                rules.add(
                    SplitRuleUi(
                        id = row.ruleId ?: continue,
                        hosts = sdkStringListToList(row.hosts),
                        mode = row.mode ?: "",
                        origin = row.origin ?: "",
                        presetId = row.presetId ?: "",
                    )
                )
            }
        }
        val presets = mutableListOf<SplitPresetUi>()
        snapshot.presets?.let { list ->
            for (i in 0 until list.len()) {
                val row = list.get(i) ?: continue
                presets.add(
                    SplitPresetUi(
                        presetId = row.presetId ?: continue,
                        hosts = sdkStringListToList(row.hosts),
                        applied = row.applied,
                    )
                )
            }
        }
        return SplitRulesUi(
            loaded = snapshot.loaded,
            rules = rules,
            editorModes = sdkStringListToList(snapshot.editorModes),
            presets = presets,
            canCreateRule = snapshot.canCreateRule,
        )
    }

    /** One reading of the app rules controller. Off the main thread. */
    private fun readAppSplit(): AppSplitUi {
        val snapshot = appSplitVc?.snapshot ?: return AppSplitUi()
        val rows = mutableListOf<AppSplitRowUi>()
        snapshot.rows?.let { list ->
            for (i in 0 until list.len()) {
                val row = list.get(i) ?: continue
                rows.add(
                    AppSplitRowUi(
                        appId = row.appId ?: continue,
                        name = row.name ?: row.appId,
                        installed = row.installed,
                        mode = row.mode ?: "",
                        origin = row.origin ?: "",
                        active = row.active,
                        modes = sdkStringListToList(row.modes),
                    )
                )
            }
        }
        return AppSplitUi(
            loaded = snapshot.loaded,
            canAddRule = snapshot.canAddRule,
            modes = sdkStringListToList(snapshot.modes),
            appMode = snapshot.appMode ?: Sdk.SplitAppModeNone,
            includeNotice = snapshot.includeNotice,
            rows = rows,
        )
    }

    /**
     * the display form of host names through the shared SDK logic
     * (Sdk.collapseHostNamesList), so every platform shows them identically:
     * exact hosts as themselves, "*." only for a wildcard the user typed
     */
    private fun collapseHosts(hosts: List<String>): List<String> =
        if (hosts.isEmpty()) {
            emptyList()
        } else {
            sdkStringListToList(Sdk.collapseHostNamesList(listToSdkStringList(hosts)))
        }

    /**
     * Gives the app rules controller the launcher apps, as the app rules
     * screen lists them. Main thread.
     */
    fun setInstalledApps(apps: List<Pair<String, String>>) {
        launcherApps = apps
        val vc = appSplitVc ?: return
        viewModelScope.launch(ruleEdits) { vc.setInstalledApps(installedAppList(apps)) }
    }

    private fun installedAppList(apps: List<Pair<String, String>>): SplitInstalledAppList {
        val list = SplitInstalledAppList()
        for ((packageName, label) in apps) {
            val app = SplitInstalledApp()
            app.appId = packageName
            app.name = label
            list.add(app)
        }
        return list
    }

    /** Runs a controller action off the main thread, in the order asked. */
    private fun <T> edit(vc: T?, action: (T) -> Unit) {
        val target = vc ?: return
        viewModelScope.launch(ruleEdits) { action(target) }
    }

    /**
     * The rule editor's choices for an activity row: its values, its
     * "*.<base>" choices and the values selected as it opens
     * (SplitRulesViewController.EditorChoicesFor). Null without the row.
     */
    fun editorChoicesFor(actionId: String): SplitEditorChoicesUi? {
        val vc = splitRulesVc ?: return null
        val action = sdkBlockActions[actionId] ?: return null
        val choices = vc.editorChoicesFor(action) ?: return null
        return SplitEditorChoicesUi(
            hosts = sdkStringListToList(choices.hosts),
            wildcardChoices = sdkStringListToList(choices.wildcardChoices),
            selected = sdkStringListToList(choices.selected),
        )
    }

    /**
     * An activity row's quick actions, from the rules in force now
     * (SplitRulesViewController.QuickActionsFor). Null without the row.
     */
    fun quickActionsFor(actionId: String): SplitQuickActionsUi? {
        val vc = splitRulesVc ?: return null
        val action = sdkBlockActions[actionId] ?: return null
        val actions = vc.quickActionsFor(action) ?: return null
        fun ui(quickAction: SplitQuickAction?) = SplitQuickActionUi(
            enabled = quickAction?.enabled ?: false,
            active = quickAction?.active ?: false,
            label = quickAction?.label ?: "",
        )
        return SplitQuickActionsUi(block = ui(actions.block), route = ui(actions.route))
    }

    /**
     * Presses an activity row's quick action of [kind] (the sdk's
     * SplitQuickKind): removes the rule in force, or makes the rule of the
     * inverse polarity
     */
    fun runQuickAction(actionId: String, kind: String) {
        val action = sdkBlockActions[actionId] ?: return
        edit(splitRulesVc) { it.runQuickAction(action, kind) }
    }

    /** Makes a host rule of [mode] (the sdk's SplitMode) over [hosts]. */
    fun createHostRule(hosts: List<String>, mode: String) {
        if (hosts.isEmpty()) {
            return
        }
        edit(splitRulesVc) { it.createHostRule(listToSdkStringList(hosts), mode) }
    }

    /** Changes a host rule's values and mode; no values removes it. */
    fun updateHostRule(id: String, hosts: List<String>, mode: String) {
        edit(splitRulesVc) { it.updateHostRule(id, listToSdkStringList(hosts), mode) }
    }

    /** Removes a rule, host or app. */
    fun removeRule(id: String) {
        edit(splitRulesVc) { it.removeRule(id) }
    }

    /** Makes a preset's bypass rule (the sdk's SplitPreset value). */
    fun applyPreset(presetId: String) {
        edit(splitRulesVc) { it.applyPreset(presetId) }
    }

    /**
     * Sets an app's mode (the sdk's SplitMode; no mode removes its rule). The
     * controller refuses a mode the row does not offer.
     */
    fun setAppMode(appId: String, mode: String) {
        edit(appSplitVc) { it.setAppMode(appId, mode) }
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        splitRulesSnapshot.close()
        appSplitSnapshot.close()
        closeSplitRules()
        super.onCleared()
    }
}
