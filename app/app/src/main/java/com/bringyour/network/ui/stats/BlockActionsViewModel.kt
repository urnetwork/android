package com.bringyour.network.ui.stats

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
import com.bringyour.network.openLiveReadings
import com.bringyour.network.utils.isIpAddressValue
import com.bringyour.network.utils.listToSdkStringList
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.BlockActionOverride
import com.bringyour.sdk.BlockActionOverrideList
import com.bringyour.sdk.BlockActionViewController
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.RouteOverride
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * A host split rule (a block action override with host values)
 */
@Immutable
data class SplitRuleUi(
    val id: String,
    // the raw host values (host names and ips mixed), for the editor
    val hosts: List<String>,
    // the rule's host names exactly as they match (Sdk.collapseHostNames: an exact
    // host as itself, "*." only for a wildcard the user typed), and its exact ip
    // values — both rendered as green chips in the row
    val hostBaseNames: List<String>,
    val ipValues: List<String>,
)

typealias AppRuleMode = AppSplitMode

fun AppRuleMode.toRouteOverride(): RouteOverride {
    val route = RouteOverride()
    when (this) {
        AppRuleMode.EXCLUDED -> route.local = true
        AppRuleMode.INCLUDED -> route.local = false
        AppRuleMode.PINNED -> {
            route.local = false
            route.pin = true
        }
    }
    return route
}

/**
 * An app split rule (a block action override with app ids); see [AppRuleMode]
 */
data class AppSplitRuleUi(
    val id: String,
    val appId: String,
    val mode: AppRuleMode,
) {
    val includedInTunnel: Boolean
        get() = mode == AppRuleMode.INCLUDED
}

/** One reading of the block action controller: its actions newest first, with their exits, and its counts. */
private class BlockActionsReading(
    val actions: List<BlockActionUi>,
    val allowedCount: Int,
    val blockedCount: Int,
)

/** One reading of the overrides in force: the host rules, the app rules, and whether an edit can land. */
private class BlockActionOverridesReading(
    val splitRules: List<SplitRuleUi>,
    val appRules: List<AppSplitRuleUi>,
    val canCreateRule: Boolean,
)

/**
 * Publishes the live block action window, block stats, and the block
 * action overrides, split into host rules ("split rules") and app rules.
 *
 * Every reading is the window's actions with their hosts and exits, or the
 * overrides with their hosts collapsed, thousands of calls over JNI, which
 * the open, each burst and each edit made on the main thread (Play Android
 * vitals: anr-eb145c6b, the main thread in BlockActionViewController's
 * getBlockStats under openLiveUpdates; factury crash/android A12): every one
 * is read off the main thread and published on it, as the throughput screen's
 * are (openLiveReadings, ConflatedSnapshot).
 */
@HiltViewModel
class BlockActionsViewModel @Inject constructor(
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
    // the overrides' readings, off the main thread, for as long as the view
    // model lives: the rules show whether or not a controller is open
    private val overridesSnapshot = ConflatedSnapshot(
        scope = viewModelScope,
        readContext = Dispatchers.Default,
        read = { readOverrides() },
        publish = { publishOverrides(it) },
    )

    /**
     * newest first
     */
    var blockActions by mutableStateOf<List<BlockActionUi>>(listOf())
        private set

    var splitRules by mutableStateOf<List<SplitRuleUi>>(listOf())
        private set

    var appRules by mutableStateOf<List<AppSplitRuleUi>>(listOf())
        private set

    var canCreateRule by mutableStateOf(false)
        private set

    var allowedCount by mutableIntStateOf(0)
        private set

    var blockedCount by mutableIntStateOf(0)
        private set

    /**
     * The app rules partitioned by tunnel membership, recomputed each time
     * [appRules] changes. Single source of truth for all three membership
     * views and the include/exclude mode flags; see [AppRulePartition].
     */
    private var appRulePartition by mutableStateOf(
        AppRulePartition(
            includedAppIds = emptyList(),
            excludedAppIds = emptyList(),
            pinnedAppIds = emptyList(),
        )
    )

    /**
     * apps forced through the vpn. when non-empty, they take
     * precedence and the tunnel runs in allowlist mode
     */
    val tunnelIncludedAppIds: List<String>
        get() = appRulePartition.includedAppIds

    /**
     * apps that bypass the vpn. PINNED apps are deliberately absent from both
     * of these: pinning is exit placement inside the tunnel, not membership,
     * so a pinned app must neither flip the tunnel into allowlist mode nor
     * bypass it
     */
    val tunnelExcludedAppIds: List<String>
        get() = appRulePartition.excludedAppIds

    /** apps held to a single exit */
    val pinnedAppIds: List<String>
        get() = appRulePartition.pinnedAppIds

    /** true when any app is INCLUDED, i.e. the tunnel is in allowlist mode */
    val isIncludeMode: Boolean
        get() = appRulePartition.isIncludeMode

    /** true when no app is INCLUDED but at least one is EXCLUDED (denylist mode) */
    val isExcludeMode: Boolean
        get() = appRulePartition.isExcludeMode

    /** whether a rule of [mode] has a distinct effect under the current partition */
    fun isRuleActive(mode: AppRuleMode): Boolean = appRulePartition.isRuleActive(mode)

    init {
        overridesSnapshot.request()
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
        overridesSnapshot.request()
        controllerOwner.setDevice(device)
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
                subs.add(device.addBlockActionOverridesChangeListener { overridesSnapshot.request() })
            },
            start = { vc.start() },
        )
        overridesSnapshot.request()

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
        val list = vc.blockActions
        if (list != null) {
            val n = list.len()
            for (i in 0 until n) {
                val action = list.get(i) ?: continue
                val unmatchedHosts = sdkStringListToList(action.hosts)
                val ips = sdkStringListToList(action.ips)
                val matchedIps = sdkStringListToList(action.matchedIps)
                items.add(
                    BlockActionUi(
                        id = action.blockActionId?.idStr ?: "$i-${action.time}",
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
        // newest first
        return items.reversed()
    }

    /**
     * One reading of the overrides in force. Off the main thread, one at a
     * time: the list and each rule's host collapse are calls over JNI.
     */
    private fun readOverrides(): BlockActionOverridesReading {
        // the current device, not viewControllerDevice: during a device swap
        // that is still the retired device until its controller closes
        val list = deviceManager.blockActionOverrides
        val hostRules = mutableListOf<SplitRuleUi>()
        val appSplitRules = mutableListOf<AppSplitRuleUi>()
        if (list != null) {
            val n = list.len()
            for (i in 0 until n) {
                val override = list.get(i) ?: continue
                val overrideId = override.overrideId?.idStr ?: continue
                val appIds = sdkStringListToList(override.appIds)
                if (appIds.isNotEmpty()) {
                    // an app rule: excluded when the route override is local,
                    // pinned when it carries a pin, else included
                    val mode = AppRuleMode.of(
                        local = override.routeOverride?.local ?: false,
                        pin = override.routeOverride?.pin ?: false,
                    )
                    for (appId in appIds) {
                        appSplitRules.add(
                            AppSplitRuleUi(
                                id = overrideId,
                                appId = appId,
                                mode = mode,
                            )
                        )
                    }
                } else {
                    val ruleHosts = sdkStringListToList(override.hosts)
                    val ruleHostNames = ruleHosts.filter { !isIpAddressValue(it) }
                    val ruleIps = ruleHosts.filter { isIpAddressValue(it) }
                    hostRules.add(
                        SplitRuleUi(
                            id = overrideId,
                            hosts = ruleHosts,
                            hostBaseNames = collapseHosts(ruleHostNames),
                            ipValues = ruleIps,
                        )
                    )
                }
            }
        }
        return BlockActionOverridesReading(
            splitRules = hostRules,
            appRules = appSplitRules,
            // wherever an edit can land: the live device, or the persisted
            // list, which can exist before its first rule does
            canCreateRule = deviceManager.device != null ||
                deviceManager.asyncLocalState?.localState != null,
        )
    }

    /** A reading of the overrides, on the main thread. */
    private fun publishOverrides(reading: BlockActionOverridesReading) {
        splitRules = reading.splitRules
        appRules = reading.appRules
        appRulePartition = AppSplitRulePolicy.partition(
            rules = reading.appRules,
            appIdSelector = { it.appId },
            modeSelector = { it.mode },
        )
        canCreateRule = reading.canCreateRule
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
     * the "*.<base>" wildcards a rule editor opened from activity offers next
     * to the activity's exact values (Sdk.hostWildcardChoicesList), so covering
     * a site's future subdomains is an explicit choice
     */
    fun wildcardChoices(hostValues: List<String>): List<String> =
        if (hostValues.isEmpty()) {
            emptyList()
        } else {
            sdkStringListToList(Sdk.hostWildcardChoicesList(listToSdkStringList(hostValues)))
        }

    /**
     * the split rule matching a block action's applied override, if it still exists
     */
    fun splitRule(overrideId: String?): SplitRuleUi? {
        if (overrideId == null) {
            return null
        }
        return splitRules.firstOrNull { it.id == overrideId }
    }

    /**
     * creates a split rule forcing the selected host values to route local.
     * From the "Route locally" offer ([routeLocally]) the rule is the sdk's
     * (Sdk.newRouteLocallyOverride): the hosts routed locally and allowed, so
     * a safety drop the kill switch blocked leaves from this device's address
     * (owner 2026-12-08: "User's choice wins"). Any other local rule
     * un-blocks nothing.
     */
    fun createLocalRule(hosts: List<String>, routeLocally: Boolean = false) {
        if (hosts.isEmpty() || !canCreateRule) {
            return
        }
        if (routeLocally) {
            Sdk.newRouteLocallyOverride(Sdk.newId(), listToSdkStringList(hosts))?.let { addOverride(it) }
            return
        }
        val override = BlockActionOverride()
        override.overrideId = Sdk.newId()
        override.hosts = listToSdkStringList(hosts)
        val route = RouteOverride()
        route.local = true
        override.routeOverride = route
        addOverride(override)
    }

    /**
     * replaces the host values of an existing split rule
     */
    fun updateRule(id: String, hosts: List<String>) {
        if (hosts.isEmpty()) {
            removeRule(id)
            return
        }
        replaceOverrides { override ->
            if (override.overrideId?.idStr == id) {
                copyOverride(override).also { it.hosts = listToSdkStringList(hosts) }
            } else {
                override
            }
        }
    }

    fun removeRule(id: String) {
        removeOverride(id)
    }

    /**
     * creates an app split rule in one of the three modes; see [AppRuleMode]
     */
    fun createAppRule(appId: String, mode: AppRuleMode) {
        val override = BlockActionOverride()
        override.overrideId = Sdk.newId()
        val appIds = listToSdkStringList(listOf(appId))
        override.appIds = appIds
        override.routeOverride = mode.toRouteOverride()
        addOverride(override)
    }

    fun updateAppRule(id: String, mode: AppRuleMode) {
        replaceOverrides { override ->
            if (override.overrideId?.idStr == id) {
                copyOverride(override).also { it.routeOverride = mode.toRouteOverride() }
            } else {
                override
            }
        }
    }

    fun removeAppRule(id: String) {
        removeOverride(id)
    }

    /**
     * The mutations below each land in exactly one place, the live device or
     * the persisted list, off the main thread and in the order made; see
     * [DeviceManager.editBlockActionOverridesInBackground]
     */
    private fun editOverrides(
        live: (DeviceLocal) -> Unit,
        persisted: (BlockActionOverrideList?) -> BlockActionOverrideList?,
    ) {
        deviceManager.editBlockActionOverridesInBackground(live, persisted) {
            overridesSnapshot.request()
        }
    }

    private fun addOverride(override: BlockActionOverride) {
        val id = override.overrideId?.idStr
        editOverrides(
            live = { device -> device.addBlockActionOverride(override) },
            // replaces any override with the same id, as the device does
            persisted = { current ->
                rebuildOverrides(current) { it.takeIf { existing -> existing.overrideId?.idStr != id } }
                    .also { it.add(override) }
            },
        )
    }

    private fun removeOverride(id: String) {
        editOverrides(
            live = { device ->
                val list = device.blockActionOverrides
                val n = list?.len() ?: 0
                for (i in 0 until n) {
                    val override = list?.get(i) ?: continue
                    if (override.overrideId?.idStr == id) {
                        device.removeBlockActionOverride(override.overrideId)
                        break
                    }
                }
            },
            persisted = { current ->
                current?.let { list ->
                    rebuildOverrides(list) { it.takeIf { existing -> existing.overrideId?.idStr != id } }
                }
            },
        )
    }

    private fun replaceOverrides(transform: (BlockActionOverride) -> BlockActionOverride) {
        editOverrides(
            live = { device ->
                device.blockActionOverrides?.let { list ->
                    device.setBlockActionOverrides(rebuildOverrides(list, transform))
                }
            },
            persisted = { current -> current?.let { rebuildOverrides(it, transform) } },
        )
    }

    /**
     * a new list of the overrides passed through [transform]; a null result
     * drops the override
     */
    private fun rebuildOverrides(
        list: BlockActionOverrideList?,
        transform: (BlockActionOverride) -> BlockActionOverride?,
    ): BlockActionOverrideList {
        val next = BlockActionOverrideList()
        val n = list?.len() ?: 0
        for (i in 0 until n) {
            val override = list?.get(i) ?: continue
            transform(override)?.let { next.add(it) }
        }
        return next
    }

    /**
     * a copy to edit. An override read from a live device is the device's own
     * object, so setting a field on it edits the device's state outside the
     * device's lock, before setBlockActionOverrides ever sees the change
     */
    private fun copyOverride(override: BlockActionOverride): BlockActionOverride {
        val copy = BlockActionOverride()
        copy.overrideId = override.overrideId
        copy.hosts = override.hosts
        copy.appIds = override.appIds
        copy.blockOverride = override.blockOverride
        copy.routeOverride = override.routeOverride
        return copy
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }
}
