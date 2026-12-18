package com.bringyour.network.sidecar

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search's host on Android (§18.7): what the open Sidecar's search is told and
 * when, a background window from its start to each way it ends, which network
 * counts as unmetered, and the Android wiring read from the sources, which a
 * JVM test cannot run. Every timer and posted block runs only when the test
 * runs it.
 */
class SidecarSearchHostTest {

    private class Timer(val delay: Long, val block: () -> Unit) {
        var cancelled = false
    }

    private val timers = mutableListOf<Timer>()
    private val posted = ArrayDeque<() -> Unit>()

    private val schedule: SidecarSchedule = { delay, block ->
        val timer = Timer(delay, block)
        timers.add(timer)
        SidecarTimer { timer.cancelled = true }
    }

    private val settings = SidecarSearchHostSettings.default()

    private class FakeSurface : SidecarSearchSurface {
        val calls = mutableListOf<String>()
        val windows = mutableListOf<Pair<Long, (SidecarAnswer) -> Unit>>()

        override fun setForeground(foreground: Boolean) {
            calls.add("foreground:$foreground")
        }

        override fun setConditions(conditions: SidecarSearchConditions) {
            calls.add("conditions:${conditions.unmetered},${conditions.charging},${conditions.lowPower}")
        }

        override fun runBackgroundSync(budgetMillis: Long, answer: (SidecarAnswer) -> Unit) {
            calls.add("window:$budgetMillis")
            windows.add(budgetMillis to answer)
        }
    }

    private class FakeSource : SidecarSearchConditionsSource {
        var changed: ((SidecarSearchConditions) -> Unit)? = null
        var starts = 0
        var stops = 0

        override fun start(changed: (SidecarSearchConditions) -> Unit) {
            starts += 1
            this.changed = changed
        }

        override fun stop() {
            stops += 1
            changed = null
        }
    }

    // a Sidecar whose search the test hands out once it is "attached", and
    // whose components listeners the test calls as the sdk would (AN-51)
    private class FakeSidecar(var surface: SidecarSearchSurface? = null) {
        val listeners = mutableListOf<() -> Unit>()

        // the sdk attached a component: each listener is told
        fun attached() {
            listeners.toList().forEach { it() }
        }
    }

    private val source = FakeSource()
    private val surfaces = mutableListOf<SidecarSearchSurface?>()

    // what the reports asked of a Sidecar, in order: "listen", "look", "unlisten"
    private val asked = mutableListOf<String>()

    private fun reports() = SidecarSearchReports<FakeSidecar>(
        surfaceOf = { sidecar ->
            asked.add("look")
            sidecar.surface
        },
        watchComponents = { sidecar, changed ->
            asked.add("listen")
            sidecar.listeners.add(changed)
            ({
                asked.add("unlisten")
                sidecar.listeners.remove(changed)
            })
        },
        conditionsSource = source,
        onSurfaceChanged = { surfaces.add(it) },
    )

    private fun runTimers() {
        val due = timers.filter { !it.cancelled }
        timers.clear()
        due.forEach { it.block() }
    }

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private val wifiCharging = SidecarSearchConditions(unmetered = true, charging = true, lowPower = false)

    // ---- what the open Sidecar's search is told

    @Test
    fun nothingIsReadOrToldUntilASidecarIsOpen() {
        val reports = reports()
        reports.setForeground(true)
        reports.lookAgain()
        assertEquals(0, source.starts)
        assertTrue(surfaces.isEmpty())
        assertTrue(timers.isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun theConditionsAreToldBeforeTheForegroundAndThenEachChangeOnce() {
        val reports = reports()
        val surface = FakeSurface()
        reports.setForeground(true)
        reports.setSidecar(FakeSidecar(surface))
        assertEquals(1, source.starts)
        // the conditions came after the search was found: told as they come
        assertEquals(listOf("foreground:true"), surface.calls)
        source.changed!!(wifiCharging)
        source.changed!!(wifiCharging)
        assertEquals(listOf("foreground:true", "conditions:true,true,false"), surface.calls)
        reports.setForeground(false)
        reports.setForeground(false)
        assertEquals("foreground:false", surface.calls.last())
        assertEquals(3, surface.calls.size)
        assertSame(surface, reports.surface)
        assertEquals(listOf<SidecarSearchSurface?>(surface), surfaces)
    }

    @Test
    fun aSearchFoundLaterIsToldTheConditionsFirst() {
        val reports = reports()
        val sidecar = FakeSidecar()
        reports.setForeground(true)
        reports.setSidecar(sidecar)
        source.changed!!(wifiCharging)
        // the sdk attaches search a moment later, and says so (AN-51)
        val surface = FakeSurface()
        sidecar.surface = surface
        sidecar.attached()
        assertEquals(listOf("conditions:true,true,false", "foreground:true"), surface.calls)
        assertSame(surface, reports.surface)
    }

    @Test
    fun searchIsLookedForAtEachAttachmentTheSdkTellsAndEachChangeOfTheHostAndNeverOnTime() {
        val reports = reports()
        val sidecar = FakeSidecar()
        reports.setSidecar(sidecar)
        // listened to before the first look, so an attachment between the two is not missed
        assertEquals(listOf("listen", "look"), asked)
        assertTrue(timers.isEmpty())
        // another component attached first: search is looked for, and is not there yet
        sidecar.attached()
        assertEquals(listOf("listen", "look", "look"), asked)
        assertNull(reports.surface)
        // an enrollment attaches search: the host's state changes with it
        val surface = FakeSurface()
        sidecar.surface = surface
        reports.lookAgain()
        assertSame(surface, reports.surface)
        assertEquals(listOf("foreground:false"), surface.calls)
        // once found, neither an attachment nor the host looks again
        asked.clear()
        sidecar.attached()
        reports.lookAgain()
        assertEquals(listOf<String>(), asked)
        assertTrue(timers.isEmpty())
        assertEquals(listOf<SidecarSearchSurface?>(surface), surfaces)
    }

    @Test
    fun anotherSidecarStartsOverAndNoneStopsTheReading() {
        val reports = reports()
        val first = FakeSurface()
        reports.setSidecar(FakeSidecar(first))
        source.changed!!(wifiCharging)
        // the window's Sidecar gives way to the app's
        val second = FakeSurface()
        reports.setForeground(true)
        reports.setSidecar(FakeSidecar(second))
        assertEquals(listOf<SidecarSearchSurface?>(first, null, second), surfaces)
        // the reading goes on, and the new search hears what it holds
        assertEquals(1, source.starts)
        assertEquals(listOf("conditions:true,true,false", "foreground:true"), second.calls)
        // a later change goes to the new one alone
        source.changed!!(SidecarSearchConditions(unmetered = false, charging = true, lowPower = false))
        assertEquals("conditions:false,true,false", second.calls.last())
        assertFalse(first.calls.any { it.startsWith("conditions:false") })

        reports.setSidecar(null)
        assertEquals(1, source.stops)
        assertNull(reports.surface)
        // nothing read while none is open reaches the next
        val third = FakeSurface()
        reports.setSidecar(FakeSidecar(third))
        assertEquals(listOf("foreground:true"), third.calls)
    }

    @Test
    fun aSidecarThatClosedWhileItsSearchWasLookedForIsLookedForNoMore() {
        val reports = reports()
        val sidecar = FakeSidecar()
        reports.setSidecar(sidecar)
        // a listener call the sdk made just before the close, heard after it
        val late = sidecar.listeners.single()
        reports.setSidecar(null)
        assertEquals(listOf("listen", "look", "unlisten"), asked)
        assertTrue(sidecar.listeners.isEmpty())
        sidecar.surface = FakeSurface()
        late()
        assertNull(reports.surface)
        assertTrue(surfaces.isEmpty())
        // nor by a later Sidecar's listener once that one is open
        val next = FakeSidecar()
        reports.setSidecar(next)
        late()
        assertNull(reports.surface)
        assertEquals(listOf("listen", "look", "unlisten", "listen", "look"), asked)
    }

    // ---- one background window

    private val windowOpens = mutableListOf<Boolean>()

    private fun windows() = SidecarSearchWindows(
        setWindow = { windowOpens.add(it) },
        schedule = schedule,
        post = { posted.addLast(it) },
        settings = settings,
    ).also { it.setConditions(wifiCharging) }

    @Test
    fun aColdWindowWaitsForUnmeteredChargingBeforeTheSdkStartsIt() {
        val windows = windows()
        windows.setConditions(null)
        val reports = SidecarSearchReports<FakeSidecar>(
            surfaceOf = { it.surface },
            watchComponents = { _, _ -> {} },
            conditionsSource = source,
            onSurfaceChanged = windows::setSurface,
            onConditionsChanged = windows::setConditions,
        )
        val surface = FakeSurface()
        windows.run {}
        reports.setSidecar(FakeSidecar(surface))
        source.changed!!(wifiCharging.copy(unmetered = false))
        source.changed!!(wifiCharging.copy(lowPower = true))
        assertTrue(surface.windows.isEmpty())

        source.changed!!(wifiCharging)
        source.changed!!(wifiCharging)
        assertEquals(listOf("conditions:true,true,false", "window:${settings.windowBudgetMillis}"), surface.calls.takeLast(2))
        assertEquals(1, surface.windows.size)
    }

    @Test
    fun aWindowAsksForASidecarRunsOnItsSearchWithTheBudgetAndLetsItGo() {
        val windows = windows()
        val ends = mutableListOf<SidecarSearchWindowEnd>()
        windows.run { ends.add(it) }
        assertEquals(listOf(true), windowOpens)
        assertEquals(settings.windowOpenTimeoutMillis, timers.single().delay)

        val surface = FakeSurface()
        windows.setSurface(surface)
        assertEquals(listOf("window:${settings.windowBudgetMillis}"), surface.calls)
        assertTrue(timers.first().cancelled)
        assertEquals(settings.windowBudgetMillis + settings.windowGraceMillis, timers.last().delay)

        surface.windows.single().second(SidecarAnswer.Done(""))
        assertTrue(ends.isEmpty())
        runPosted()
        assertEquals(listOf(SidecarSearchWindowEnd.RAN), ends)
        assertEquals(listOf(true, false), windowOpens)
        assertTrue(timers.last().cancelled)
    }

    @Test
    fun inTheForegroundTheAppsSearchServesAtOnce() {
        val windows = windows()
        val surface = FakeSurface()
        windows.setSurface(surface)
        windows.run {}
        assertEquals(listOf("window:${settings.windowBudgetMillis}"), surface.calls)
    }

    @Test
    fun aWindowWhoseSidecarNeverOpensGivesUp() {
        val windows = windows()
        val ends = mutableListOf<SidecarSearchWindowEnd>()
        windows.run { ends.add(it) }
        runTimers()
        assertEquals(listOf(SidecarSearchWindowEnd.NOT_OPENED), ends)
        assertEquals(listOf(true, false), windowOpens)
        // a search found after has no window to run
        val surface = FakeSurface()
        windows.setSurface(surface)
        assertTrue(surface.calls.isEmpty())
    }

    @Test
    fun aWindowWhoseSidecarClosesEndsAndItsLateAnswerChangesNothing() {
        val windows = windows()
        val ends = mutableListOf<SidecarSearchWindowEnd>()
        windows.run { ends.add(it) }
        val surface = FakeSurface()
        windows.setSurface(surface)
        // the app came to the foreground: the window's Sidecar closed
        windows.setSurface(null)
        assertEquals(listOf(SidecarSearchWindowEnd.CLOSED), ends)
        surface.windows.single().second(SidecarAnswer.Done(""))
        runPosted()
        assertEquals(listOf(SidecarSearchWindowEnd.CLOSED), ends)
        assertEquals(listOf(true, false), windowOpens)
    }

    @Test
    fun aWindowTheSdkDoesNotAnswerEndsAfterItsBudgetAndGrace() {
        val windows = windows()
        val ends = mutableListOf<SidecarSearchWindowEnd>()
        windows.run { ends.add(it) }
        windows.setSurface(FakeSurface())
        runTimers()
        assertEquals(listOf(SidecarSearchWindowEnd.TIMED_OUT), ends)
    }

    @Test
    fun theOsTakingTheWindowBackEndsItOnce() {
        val windows = windows()
        val ends = mutableListOf<SidecarSearchWindowEnd>()
        val run = windows.run { ends.add(it) }
        windows.setSurface(FakeSurface())
        run.cancel()
        run.cancel()
        assertEquals(listOf(SidecarSearchWindowEnd.STOPPED), ends)
        assertEquals(listOf(true, false), windowOpens)
    }

    @Test
    fun aRefusalEndsTheWindowAndOneRunsAtATime() {
        val windows = windows()
        val ends = mutableListOf<SidecarSearchWindowEnd>()
        windows.run { ends.add(it) }
        windows.run { ends.add(it) }
        assertEquals(listOf(SidecarSearchWindowEnd.BUSY), ends)
        assertEquals(listOf(true), windowOpens)
        val surface = FakeSurface()
        windows.setSurface(surface)
        surface.windows.single().second(SidecarAnswer.Refused(code = "SEARCH_UNAVAILABLE", message = ""))
        runPosted()
        assertEquals(listOf(SidecarSearchWindowEnd.BUSY, SidecarSearchWindowEnd.REFUSED), ends)
        // the next one starts afresh on the search that is open
        windows.run { ends.add(it) }
        assertEquals(2, surface.windows.size)
    }

    // ---- which network counts as unmetered

    @Test
    fun onlyTheCurrentNetworksOwnCapabilitiesSayUnmetered() {
        val tracker = SidecarUnmeteredTracker<String>()
        assertFalse(tracker.value)
        tracker.onAvailable("wifi")
        // a new network is metered until its capabilities come
        assertFalse(tracker.value)
        tracker.onCapabilities("wifi", notMetered = true)
        assertTrue(tracker.value)
        // another network's word changes nothing
        tracker.onCapabilities("cell", notMetered = false)
        assertTrue(tracker.value)
        tracker.onLost("cell")
        assertTrue(tracker.value)
        // the default moves to the cell network
        tracker.onAvailable("cell")
        assertFalse(tracker.value)
        tracker.onCapabilities("cell", notMetered = false)
        assertFalse(tracker.value)
        tracker.onLost("cell")
        assertFalse(tracker.value)
        // capabilities with no network before them name the current one
        tracker.onCapabilities("wifi", notMetered = true)
        assertTrue(tracker.value)
        tracker.onLost("wifi")
        assertFalse(tracker.value)
    }

    // ---- the Android wiring, from the sources

    private fun moduleFile(path: String): File {
        val file = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.isFile }
        assertNotNull("$path not found", file)
        return file!!
    }

    private fun source(path: String) = moduleFile("src/main/java/com/bringyour/network/$path").readText()

    private fun between(text: String, start: String, end: String): String {
        val from = text.indexOf(start)
        assertTrue("missing: $start", 0 <= from)
        val to = text.indexOf(end, from + start.length)
        assertTrue("missing after $start: $end", 0 <= to)
        return text.substring(from, to)
    }

    @Test
    fun theWindowsAreWorkManagersPeriodicWorkWhileChargingOnAnUnmeteredNetwork() {
        val worker = source("sidecar/SidecarSearchWorker.kt")
        val schedule = between(worker, "internal fun schedule(", "\n        }\n")
        assertTrue(schedule.contains("PeriodicWorkRequestBuilder<SidecarSearchWorker>("))
        assertTrue(schedule.contains("settings.windowIntervalMillis,"))
        assertTrue(schedule.contains(".setRequiresCharging(true)"))
        assertTrue(schedule.contains(".setRequiredNetworkType(NetworkType.UNMETERED)"))
        // one work of the name, never one more per launch
        assertTrue(schedule.contains("enqueueUniquePeriodicWork("))
        assertFalse(worker.contains(".enqueue("))
        val work = between(worker, "override suspend fun doWork(): Result {", "\n    }\n")
        assertTrue(work.contains("application.awaitApplicationStateReady()"))
        assertTrue(work.contains("withContext(Dispatchers.IO)"))
        assertTrue(work.contains("application.sidecarSearchHost.runWindow()"))
        // never a retry sooner than the next period
        assertFalse(work.contains("Result.retry()"))
        assertFalse(work.contains("Result.failure()"))
        // WorkManager stops a worker at 10 minutes
        val defaults = SidecarSearchHostSettings.default()
        assertTrue(defaults.windowBudgetMillis + defaults.windowGraceMillis < 10 * 60_000L)
        // and asks for no period below 15 minutes
        assertTrue(15 * 60_000L <= defaults.windowIntervalMillis)
    }

    @Test
    fun theWindowsFollowTheGate() {
        val host = source("sidecar/SidecarSearchHost.kt")
        val gate = between(host, "private fun followGate(open: Boolean) {", "\n    }\n")
        assertTrue(gate.contains("scheduled = SidecarSearchWorker.schedule(context, settings)"))
        assertTrue(gate.contains("SidecarSearchWorker.cancel(context)"))
        assertTrue(host.contains("scope.launch { gate.open.collect { open -> followGate(open) } }"))
        // a window that finds the gate closed runs nothing and asks for no more
        val window = between(host, "internal suspend fun runWindow() {", "\n    }\n")
        assertTrue(window.contains("if (!gate.open.value) {\n            SidecarSearchWorker.cancel(context)\n            return\n        }"))
        assertTrue(window.contains("continuation.invokeOnCancellation { mainHandler.post { run.cancel() } }"))
        // the host opens a window's Sidecar only on its word
        assertTrue(host.contains("setWindow = { open -> host.setSearchWindow(open) },"))
    }

    @Test
    fun theHostReportsTheForegroundAndTheSidecarItFollowsIsTheAppsOrTheWindows() {
        val host = source("sidecar/SidecarSearchHost.kt")
        val start = between(host, "    fun start() {", "\n    }\n")
        assertTrue(start.contains("ProcessLifecycleOwner.get().lifecycle.addObserver("))
        assertTrue(start.contains("reports.setForeground(true)"))
        assertTrue(start.contains("reports.setForeground(false)"))
        assertTrue(start.contains("combine(host.sidecar, host.windowSidecar) { app, window -> app ?: window }"))
        assertTrue(start.contains("scope.launch { host.state.collect { reports.lookAgain() } }"))
        assertTrue(host.contains("surfaceOf = { sidecar -> runCatching { sidecar.search }.getOrNull()?.let { SdkSidecarSearchSurface(it) } },"))
        // the application starts it after the sidecar host, so it hears a
        // stop first and reports the background before the Sidecar closes
        val application = source("MainApplication.kt")
        val initialize = between(application, "private fun initializeApplicationState(initialized: () -> Unit) {", "\n    }\n")
        assertTrue(initialize.indexOf("sidecarHost.start()") < initialize.indexOf("sidecarSearchHost.start()"))
        // a screen never sees the window's Sidecar
        val sdkHost = source("sidecar/SdkSidecarHost.kt")
        assertTrue(sdkHost.contains("onWindowSessionChanged = { session -> windowSession.value = session as? SdkSidecarSession },"))
        assertTrue(sdkHost.contains("internal val windowSidecar = windowSession.sessionHandles { it.sidecar }"))
    }

    @Test
    fun theConditionsAreThePhysicalNetworksNotTheVpnsAndThePowerManagersOwn() {
        val conditions = source("sidecar/SidecarSearchConditions.kt")
        assertTrue(conditions.contains("physicalDefaultNetworkRequestBuilder().build(),"))
        assertTrue(conditions.contains("registerBestMatchingNetworkCallback("))
        assertTrue(conditions.contains("NetworkCapabilities.NET_CAPABILITY_NOT_METERED"))
        assertTrue(conditions.contains("context.getSystemService(BatteryManager::class.java)?.isCharging"))
        assertTrue(conditions.contains("context.getSystemService(PowerManager::class.java)?.isPowerSaveMode"))
        for (action in listOf(
            "BatteryManager.ACTION_CHARGING", "BatteryManager.ACTION_DISCHARGING", "Intent.ACTION_POWER_CONNECTED",
            "Intent.ACTION_POWER_DISCONNECTED", "PowerManager.ACTION_POWER_SAVE_MODE_CHANGED",
        )) {
            assertTrue(action, conditions.contains("addAction($action)"))
        }
        // the active network is this app's VPN while it runs, which says it is unmetered
        assertFalse(conditions.contains("isActiveNetworkMetered"))
        assertFalse(conditions.contains("activeNetwork"))
    }
}
