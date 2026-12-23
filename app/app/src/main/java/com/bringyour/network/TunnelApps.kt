package com.bringyour.network

import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build

/*
 * What the installed apps make of the app rules. The sdk's plan names packages
 * (SplitTunnelAppSets); which of them are installed, and under which uid, only
 * the package manager knows, and every question to it is a call to the system
 * server. The service asked about each app of the plan, one after another on
 * the main thread, at every tunnel check (Play Android vitals, 2026.12.13: an
 * ANR in getApplicationInfo under MainService.reconcilePfd; factury
 * crash/android A26). The answer is now read off the main thread, when it can
 * have changed, and the tunnel checks take the one read last.
 */

/**
 * The plan's apps as the system has them: the VpnService builder's [allowed]
 * and [disallowed] packages ([tunnelAppSplitForPlan]) with their uids
 * ([VpnPacketFlowConfiguration.appUids]), and the pinned apps that
 * [PinnedAppFlowLookup] answers for, by uid.
 */
internal data class TunnelApps(
    val allowed: Set<String>,
    val disallowed: Set<String>,
    val appUids: Map<String, Int>,
    val pinnedByUid: Map<Int, String>,
    // the rules' denylist that stands in for an allowlist with no installed
    // app; null when the plan's own sets are used
    val fallbackAppIds: Set<String>?,
) {
    companion object {
        /** No app rules: every app uses the tunnel, and none is pinned. */
        val NONE = TunnelApps(emptySet(), emptySet(), emptyMap(), emptyMap(), null)
    }
}

/** [TunnelApps] of the plan's [sets], with the apps [installed] now. Off the main thread. */
internal fun tunnelAppsOf(
    ownerPackageName: String,
    sets: SplitTunnelAppSets,
    denylistBypassAppIds: () -> Set<String>,
    installed: InstalledAppUids,
): TunnelApps {
    var fallbackAppIds: Set<String>? = null
    val (allowed, disallowed) = tunnelAppSplitForPlan(
        ownerPackageName = ownerPackageName,
        sets = sets,
        denylistBypassAppIds = { denylistBypassAppIds().also { fallbackAppIds = it } },
        isPackageInstalled = { installed.uid(it) != null },
    )
    val appUids = buildMap {
        for (packageName in allowed + disallowed) {
            installed.uid(packageName)?.let { put(packageName, it) }
        }
    }
    val pinnedByUid = buildMap {
        for (packageName in sets.pinnedAppIds) {
            // an uninstalled pinned app matches nothing, which is correct
            installed.uid(packageName)?.let { put(it, packageName) }
        }
    }
    return TunnelApps(allowed, disallowed, appUids, pinnedByUid, fallbackAppIds)
}

/**
 * From how many apps on one call for the list of all installed apps is the
 * shorter way. The list has every app the phone lets this app see, a few
 * hundred with their details; the default rules name about ten, and the first
 * tunnel waits for the answer.
 */
internal const val LIST_INSTALLED_APPS_FROM = 100

/**
 * The uid of an installed app, null for one that is not installed, for a
 * caller that asks about [appCount] apps. From [LIST_INSTALLED_APPS_FROM] on
 * [readAll] lists them all in one call; an app that the list leaves out is
 * asked about alone with [readOne]. So a system that hands out a short list,
 * or none (some do until the user allows more), gets the same answers as
 * asking app by app. Each app is asked about once, so one read holds one answer.
 */
internal class InstalledAppUids(
    private val appCount: Int,
    private val readAll: () -> Map<String, Int>,
    private val readOne: (String) -> Int?,
) {
    private val listed by lazy(LazyThreadSafetyMode.NONE) {
        if (LIST_INSTALLED_APPS_FROM <= appCount) runCatching(readAll).getOrDefault(emptyMap()) else emptyMap()
    }

    // null for an app that is not installed
    private val answers = mutableMapOf<String, Int?>()

    fun uid(packageName: String): Int? {
        if (packageName !in answers) answers[packageName] = listed[packageName] ?: readOne(packageName)
        return answers[packageName]
    }
}

/** The apps installed now, read from the package manager. Off the main thread. */
// The list has the packages visible to this app (the manifest's queries), as
// getApplicationInfo answers for them
@SuppressLint("QueryPermissionsNeeded")
@Suppress("DEPRECATION")
internal fun installedAppUids(packageManager: PackageManager, appCount: Int) = InstalledAppUids(
    appCount = appCount,
    readAll = {
        val apps = if (Build.VERSION_CODES.TIRAMISU <= Build.VERSION.SDK_INT) {
            packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
        } else {
            packageManager.getInstalledApplications(0)
        }
        apps.associate { it.packageName to it.uid }
    },
    readOne = { packageName ->
        try {
            if (Build.VERSION_CODES.TIRAMISU <= Build.VERSION.SDK_INT) {
                packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0)).uid
            } else {
                packageManager.getApplicationInfo(packageName, 0).uid
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    },
)

/** How long after a failed read the installed apps are asked for again. */
internal const val TUNNEL_APPS_RETRY_MILLIS = 5_000L

/**
 * One MainService's [TunnelApps]: [read] runs on the VPN start queue, before
 * the establish that takes its answer, and [onRead] follows each answer on the
 * main thread, in the order asked. A read that throws is asked again at the
 * next tunnel check, or by [later] when none comes: with no apps there is no
 * tunnel. Main thread only, except [read].
 */
internal class TunnelAppsReader(
    private val queue: VpnStartQueue,
    private val read: (SplitTunnelAppSets) -> TunnelApps,
    private val onRead: () -> Unit,
    private val later: (() -> Unit) -> Unit,
) {
    /**
     * The newest answer. Null until the first one for a plan that names apps:
     * no tunnel may be established then, it would take in or leave out the
     * wrong apps. A later change keeps this answer until its own is there.
     */
    var apps: TunnelApps? = null
        private set

    private var sets: SplitTunnelAppSets? = null

    // moves on each new plan and on a detach: the answer to an older ask is
    // dropped. A refresh doesn't move it: an app removed and installed again
    // is two changes for the tunnel
    private var generation = 0L

    // the last read threw: retry asks again
    private var failed = false

    /**
     * The plan the rules make now, null for none. One that names no app is
     * answered here, with no read and no [onRead].
     */
    fun apply(sets: SplitTunnelAppSets?) {
        // the enforcement hands its first plan again to a new adapter
        if (sets != null && sets == this.sets) return
        generation += 1
        failed = false
        this.sets = sets
        if (sets == null || !sets.namesApps) {
            apps = TunnelApps.NONE
        } else {
            ask(sets)
        }
    }

    /** A package the plan names was installed, replaced or removed. */
    fun refresh() {
        sets?.takeIf { it.namesApps }?.let(::ask)
    }

    /**
     * The rules changed. The plan of an allowlist is the same when only a
     * bypass rule did, and with none of its apps installed the tunnel is built
     * from the bypass rules ([tunnelAppSplitForPlan]).
     */
    fun rulesChanged() {
        if (sets?.appMode == SplitTunnelAppSets.APP_MODE_ALLOWLIST) refresh()
    }

    /** Asks again after a read that failed. */
    fun retry() {
        if (failed) refresh()
    }

    /** No device is bound: no answer in flight is taken. */
    fun clear() {
        generation += 1
        failed = false
        sets = null
        apps = null
    }

    /** Whether a change of [packageName] can change [apps]. */
    fun namesPackage(packageName: String): Boolean =
        sets?.namesPackage(packageName) == true || apps?.fallbackAppIds?.contains(packageName) == true

    private fun ask(sets: SplitTunnelAppSets) {
        failed = false
        val asked = generation
        queue.submit({ read(sets) }) { answer ->
            if (generation != asked) return@submit
            answer.fold(
                onSuccess = {
                    failed = false
                    apps = it
                    onRead()
                },
                onFailure = {
                    failed = true
                    later { if (generation == asked) retry() }
                },
            )
        }
    }
}
