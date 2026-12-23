package com.bringyour.network

import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The app rules' installed apps (TunnelApps.kt): one call for a long list
 * with the answers that asking app by app gave, read on the VPN start queue
 * while the main thread goes on (factury crash/android A26).
 *
 * The main thread here is one thread ("test-main"), as the main looper is; the
 * queue's executor is one thread ("vpn-start"), as the application's is. Every
 * ordering is forced with latches, never with sleeps.
 */
class TunnelAppsTest {
    companion object {
        private const val MAIN_THREAD = "test-main"
        private const val QUEUE_THREAD = "vpn-start"
        private const val OWNER = "com.example.tunnel.owner"
        private const val ABSENT = "com.example.absent"

        private fun denylist(vararg packageNames: String) =
            SplitTunnelAppSets(SplitTunnelAppSets.APP_MODE_DENYLIST, emptySet(), packageNames.toSet(), emptySet())

        private fun allowlist(vararg packageNames: String, pinned: Set<String> = emptySet()) =
            SplitTunnelAppSets(SplitTunnelAppSets.APP_MODE_ALLOWLIST, packageNames.toSet(), emptySet(), pinned)
    }

    /** The system's package manager: the installed apps by uid, and what it was asked. */
    private class Packages(var installed: Map<String, Int>, private val list: (Map<String, Int>) -> Map<String, Int> = { it }) {
        var lists = 0
        val asked = mutableListOf<String>()

        fun uids(appCount: Int) = InstalledAppUids(
            appCount = appCount,
            readAll = { lists += 1; list(installed) },
            readOne = { asked += it; installed[it] },
        )
    }

    private fun appsOf(
        sets: SplitTunnelAppSets,
        packages: Packages,
        denylistBypassAppIds: Set<String> = emptySet(),
        appCount: Int = sets.appCount,
    ) = tunnelAppsOf(OWNER, sets, { denylistBypassAppIds }, packages.uids(appCount))

    @Test
    fun aLongListIsOneCallAndOnlyAMissingAppIsAskedAbout() {
        val installed = (0 until 300).associate { "com.example.app$it" to 10_000 + it }
        val packages = Packages(installed)
        val apps = appsOf(denylist(ABSENT, OWNER, "", *installed.keys.toTypedArray()), packages)

        assertEquals(installed.keys, apps.disallowed)
        assertEquals(emptySet<String>(), apps.allowed)
        assertEquals(1, packages.lists)
        assertEquals(listOf(ABSENT), packages.asked)
    }

    /** The default rules name about ten apps: no list of every app on the phone for them. */
    @Test
    fun aShortListIsAskedAppByApp() {
        val packages = Packages(mapOf("com.example.a" to 10_001))
        val apps = appsOf(denylist("com.example.a", ABSENT), packages)

        assertEquals(setOf("com.example.a"), apps.disallowed)
        assertEquals(0, packages.lists)
        // once each, though the uid is needed too
        assertEquals(listOf("com.example.a", ABSENT), packages.asked)
    }

    /** A system that lists only a part of the apps, none, or fails, still answers for each by its name. */
    @Test
    fun anIncompleteAnswerGivesTheAppsOfAskingAppByApp() {
        val installed = mapOf("com.example.a" to 10_001, "com.example.b" to 10_002)
        val lists = listOf<(Map<String, Int>) -> Map<String, Int>>(
            { it },
            { it - "com.example.b" },
            { emptyMap() },
            { throw RuntimeException("the package manager's answer is too large") },
        )
        for (list in lists) {
            val sets = allowlist("com.example.a", "com.example.b", ABSENT, pinned = setOf("com.example.b", ABSENT))
            val packages = Packages(installed, list)
            val apps = appsOf(sets, packages, appCount = LIST_INSTALLED_APPS_FROM)
            assertEquals(1, packages.lists)
            assertEquals(installed.keys, apps.allowed)
            assertEquals(emptySet<String>(), apps.disallowed)
            assertEquals(installed, apps.appUids)
            assertEquals(mapOf(10_002 to "com.example.b"), apps.pinnedByUid)
            assertNull(apps.fallbackAppIds)
        }
    }

    @Test
    fun anAllowlistWithNoInstalledAppTakesTheRulesDenylist() {
        val packages = Packages(mapOf("com.example.bypass" to 10_003))
        val apps = appsOf(allowlist(ABSENT), packages, denylistBypassAppIds = setOf("com.example.bypass", "com.example.later"))

        assertEquals(emptySet<String>(), apps.allowed)
        assertEquals(setOf("com.example.bypass"), apps.disallowed)
        assertEquals(setOf("com.example.bypass", "com.example.later"), apps.fallbackAppIds)
    }

    /** The pinned lookup is swapped when this changes: a reinstall has a new uid, an update doesn't. */
    @Test
    fun aReinstalledPinnedAppHasItsNewUid() {
        val sets = allowlist("com.example.pinned", pinned = setOf("com.example.pinned"))
        val packages = Packages(mapOf("com.example.pinned" to 10_004))
        val before = appsOf(sets, packages)
        assertEquals(before, appsOf(sets, packages))
        packages.installed = mapOf("com.example.pinned" to 10_005)
        assertEquals(mapOf(10_005 to "com.example.pinned"), appsOf(sets, packages).pinnedByUid)
    }

    private lateinit var main: ExecutorService
    private lateinit var queueExecutor: ExecutorService

    // the reads and what followed them, with their threads, in order
    private val events = Collections.synchronizedList(mutableListOf<String>())
    private var packages = Packages(emptyMap())

    // the next read waits for it, or throws
    @Volatile
    private var hold: CountDownLatch? = null

    @Volatile
    private var fails = false

    // what the reader asked to be run later, on the main thread
    private val later = mutableListOf<() -> Unit>()

    private lateinit var reader: TunnelAppsReader

    @Before
    fun startThreads() {
        main = Executors.newSingleThreadExecutor { Thread(it, MAIN_THREAD) }
        queueExecutor = Executors.newSingleThreadExecutor { Thread(it, QUEUE_THREAD) }
        reader = TunnelAppsReader(
            queue = VpnStartQueue(executor = queueExecutor, postToMain = { main.execute(it) }),
            read = { sets ->
                // the apps installed when the read runs
                val apps = appsOf(sets, packages, denylistBypassAppIds = setOf("com.example.bypass"))
                events += "read on ${Thread.currentThread().name}"
                hold?.let { assertTrue("timed out", it.await(10, TimeUnit.SECONDS)) }
                if (fails) throw RuntimeException("the package manager has died")
                apps
            },
            onRead = { events += "allowed ${reader.apps?.allowed} disallowed ${reader.apps?.disallowed} on ${Thread.currentThread().name}" },
            later = { later += it },
        )
    }

    @After
    fun stopThreads() {
        queueExecutor.shutdownNow()
        main.shutdownNow()
    }

    /** Runs [work] on the main thread and waits for it. */
    private fun <T> onMain(work: () -> T): T = main.submit(Callable(work)).get(10, TimeUnit.SECONDS)

    /** Waits until the queue has run every read asked so far, and the main thread every answer. */
    private fun drain() {
        queueExecutor.submit {}.get(10, TimeUnit.SECONDS)
        onMain {}
    }

    // Before: the service asked on the main thread, which waited for each answer
    @Test
    fun theMainThreadGoesOnWhileTheSystemAnswers() {
        packages = Packages(mapOf("com.example.a" to 10_001))
        val answer = CountDownLatch(1)
        hold = answer
        onMain { reader.apply(denylist("com.example.a", ABSENT)) }
        // the read has not answered, and the main thread runs: no apps yet, so no tunnel
        assertNull(onMain { reader.apps })
        answer.countDown()
        drain()

        assertEquals(setOf("com.example.a"), onMain { reader.apps }?.disallowed)
        assertEquals(listOf("read on $QUEUE_THREAD", "allowed [] disallowed [com.example.a] on $MAIN_THREAD"), events)
    }

    @Test
    fun aPlanThatNamesNoAppIsKnownAtOnce() {
        for (sets in listOf(null, SplitTunnelAppSets("none", emptySet(), emptySet(), emptySet()))) {
            assertEquals(TunnelApps.NONE, onMain { reader.clear(); reader.apply(sets); reader.refresh(); reader.apps })
        }
        drain()
        assertEquals(emptyList<String>(), events)
    }

    /** The enforcement hands its first plan again to the adapter: the first read's answer counts. */
    @Test
    fun theSamePlanAgainAsksNothing() {
        onMain { reader.apply(allowlist("com.example.a")); reader.apply(allowlist("com.example.a")) }
        drain()
        assertEquals(1, events.count { it.startsWith("read") })
        assertEquals(1, events.count { it.startsWith("allowed") })
    }

    /** An app removed and installed again is two changes, each applied in its turn; the last answer holds until then. */
    @Test
    fun eachPackageChangeIsAppliedInItsTurn() {
        packages = Packages(mapOf("com.example.a" to 10_001))
        onMain { reader.apply(denylist("com.example.a")) }
        drain()
        events.clear()

        val answer = CountDownLatch(1)
        hold = answer
        packages.installed = emptyMap()
        onMain { reader.refresh() }
        assertEquals(setOf("com.example.a"), onMain { reader.apps }?.disallowed)
        answer.countDown()
        drain()
        packages.installed = mapOf("com.example.a" to 10_009)
        onMain { reader.refresh() }
        drain()
        assertEquals(
            listOf("allowed [] disallowed [] on $MAIN_THREAD", "allowed [] disallowed [com.example.a] on $MAIN_THREAD"),
            events.filter { it.startsWith("allowed") },
        )
    }

    /**
     * The queue is busy, with an establish for one, while a named app is removed and installed again: both reads see
     * the same names, and the interface that is up knows the old uid only, so the app would run outside an allowlist.
     */
    @Test
    fun aReinstallBetweenTwoReadsIsAnotherTunnel() {
        for (sets in listOf(allowlist("com.example.a"), denylist("com.example.a"))) {
            packages = Packages(mapOf("com.example.a" to 10_001))
            onMain { reader.apply(sets) }
            drain()
            val applied = configuration(onMain { reader.apps }!!)

            val busy = CountDownLatch(1)
            queueExecutor.execute { busy.await(10, TimeUnit.SECONDS) }
            packages.installed = emptyMap()
            onMain { reader.refresh() }
            packages.installed = mapOf("com.example.a" to 10_009)
            onMain { reader.refresh() }
            busy.countDown()
            drain()

            val desired = configuration(onMain { reader.apps }!!)
            assertEquals(applied.includedAppIds, desired.includedAppIds)
            assertEquals(applied.excludedAppIds, desired.excludedAppIds)
            assertTrue(vpnPacketFlowNeedsRebuild(packetFlowActive = true, applied = applied, desired = desired))

            // an update keeps the uid, and the tunnel
            onMain { reader.refresh() }
            drain()
            assertFalse(vpnPacketFlowNeedsRebuild(packetFlowActive = true, applied = desired, desired = configuration(onMain { reader.apps }!!)))
        }
    }

    private fun configuration(apps: TunnelApps) = VpnPacketFlowConfiguration(
        offline = false,
        connected = true,
        killSwitch = false,
        connectRequested = true,
        includedAppIds = apps.allowed,
        excludedAppIds = apps.disallowed,
        dnsIpv4s = listOf("192.0.2.53"),
        clientIpv4 = "192.0.2.10",
        dnsIpv6s = emptyList(),
        clientIpv6 = null,
        appUids = apps.appUids,
    )

    /** A new plan or a detach comes first: the answer to the older ask is dropped. */
    @Test
    fun anAnswerToAnOlderPlanOrDeviceIsDropped() {
        packages = Packages(mapOf("com.example.a" to 10_001, "com.example.b" to 10_002))
        val answer = CountDownLatch(1)
        hold = answer
        onMain { reader.apply(denylist("com.example.a")); reader.apply(denylist("com.example.b")) }
        answer.countDown()
        drain()
        assertEquals(listOf("allowed [] disallowed [com.example.b] on $MAIN_THREAD"), events.filter { it.startsWith("allowed") })

        val late = CountDownLatch(1)
        hold = late
        events.clear()
        onMain { reader.refresh(); reader.clear() }
        late.countDown()
        drain()
        assertNull(onMain { reader.apps })
        assertEquals(emptyList<String>(), events.filter { it.startsWith("allowed") })
    }

    /** A read that fails leaves no apps, so no tunnel with a wrong list, and is asked again at the next check. */
    @Test
    fun aFailedReadIsAskedAgain() {
        packages = Packages(mapOf("com.example.a" to 10_001))
        fails = true
        onMain { reader.apply(allowlist("com.example.a")) }
        drain()
        assertNull(onMain { reader.apps })
        fails = false
        onMain { reader.retry(); reader.retry() }
        drain()
        assertEquals(setOf("com.example.a"), onMain { reader.apps }?.allowed)
        // and with an answer there, neither a check nor the later turn asks
        onMain { reader.retry(); later.forEach { it() } }
        drain()
        assertEquals(2, events.count { it.startsWith("read") })
    }

    /** No tunnel check may come by itself while the tunnel is closed: the reader asks again on its own. */
    @Test
    fun aFailedReadIsAskedAgainWithNoTunnelCheck() {
        packages = Packages(mapOf("com.example.a" to 10_001))
        fails = true
        onMain { reader.apply(allowlist("com.example.a")) }
        drain()
        fails = false
        onMain { later.removeAt(0)() }
        drain()
        assertEquals("allowed [com.example.a] disallowed [] on $MAIN_THREAD", events.last())

        // not for a device that is gone
        fails = true
        onMain { reader.refresh() }
        drain()
        onMain { reader.clear(); later.removeAt(0)() }
        drain()
        assertNull(onMain { reader.apps })
        assertEquals(3, events.count { it.startsWith("read") })
    }

    /** The bypass rules build the tunnel of an allowlist with no installed app, and make no new plan. */
    @Test
    fun aRuleOrPackageOutsideTheAllowlistIsFollowedWhileItStandsIn() {
        packages = Packages(mapOf("com.example.bypass" to 10_003))
        onMain { reader.apply(allowlist(ABSENT)) }
        drain()
        assertTrue(onMain { reader.namesPackage(ABSENT) && reader.namesPackage("com.example.bypass") })
        assertFalse(onMain { reader.namesPackage("com.example.other") })
        onMain { reader.rulesChanged() }
        drain()
        assertEquals(2, events.count { it.startsWith("read") })

        // a denylist's plan changes with its rules
        onMain { reader.apply(denylist("com.example.bypass")) }
        drain()
        onMain { reader.rulesChanged() }
        drain()
        assertEquals(3, events.count { it.startsWith("read") })
    }
}
