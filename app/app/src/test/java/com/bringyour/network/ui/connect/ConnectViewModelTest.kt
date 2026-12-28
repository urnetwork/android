package com.bringyour.network.ui.connect

import android.content.ContextWrapper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.bringyour.network.DeviceManager
import com.bringyour.network.JwtManager
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.TransportDelayUi
import com.bringyour.network.ui.shared.models.ConnectStatus
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.ContractStatus
import com.bringyour.sdk.PerformanceProfile
import com.bringyour.sdk.Sub
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The pill stack with one pill showing. */
private fun pills(kind: String) = ConnectPillStackUi(
    version = 1L,
    pills = listOf(
        ConnectPillUi(
            kind = kind, visible = true, labelKey = kind, tagKey = "", iconId = "",
            trailingIconId = "", accessibilityLabelKey = "", tappable = false, tone = "",
        )
    ),
    toastKey = "",
    toastId = 0L,
)

/**
 * The connect screen's view model on a fake sdk, with the start connect gate
 * held until the test decides, as a balance fetch is held until the server
 * answers, and the connect command queue held until the test runs it, as the
 * sdk holds a connect while it commits the local state (owner report
 * 2026-10-16). It pins how the view model wires its start connect and its
 * commands: the user's disconnect and a device change end a start waiting on
 * its balance, a tap shows its state at once and holds it until the queue has
 * run it, and the presented controller closes only after the commands queued
 * against it.
 *
 * The fake controller reports a status change only when the test fires its
 * listener, as the sdk's listener reports on the sdk's own thread, later.
 * The main dispatcher runs each launch at once, as the main thread does for
 * work posted from it. Nothing waits on time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {

    // virtual time: only the tests that advance it see a delay end
    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    /** The start connect gate, held until [decide]. */
    /**
     * The sdk's start gate, holding a start until [decide]: it ends the one
     * waiting when a newer start or a cancel comes, as the sdk's does.
     */
    private class HeldGate : StartGate {
        var checks = 0
        private var pending: ((String) -> Unit)? = null

        override fun admitConnect(gesture: String, onAnswer: (String) -> Unit): String {
            end()
            checks += 1
            pending = onAnswer
            return StartGateValues.WAITING
        }

        override fun cancelStartWait() {
            end()
        }

        fun decide(blocked: Boolean) {
            val onAnswer = pending
            pending = null
            onAnswer?.invoke(if (blocked) StartGateValues.BLOCKED else StartGateValues.ADMITTED)
        }

        private fun end() {
            val onAnswer = pending
            pending = null
            onAnswer?.invoke(StartGateValues.ENDED)
        }
    }

    private class FakeSub(private val onClose: () -> Unit = {}) : Sub {
        override fun close() = onClose()
    }

    /** The connect command queue's thread, held: nothing runs until [runAll]. */
    private class HeldQueue {
        private val queued = ArrayDeque<Runnable>()

        val size: Int get() = queued.size

        fun execute(runnable: Runnable) {
            queued.addLast(runnable)
        }

        /** Runs what is queued, in order, also what the work queues meanwhile. */
        fun runAll() {
            while (queued.isNotEmpty()) {
                queued.removeFirst().run()
            }
        }
    }

    /**
     * The sdk's connect view controller: what it was asked, and its status.
     * Closed, it refuses a connect or disconnect, as the sdk's does
     * (ConnectViewController.beginLocalPreferenceGesture).
     */
    private class FakeController : ConnectController {
        val commands = mutableListOf<String>()
        var started = false
        var closed = false
        private var statusListener: (() -> Unit)? = null

        // runs inside the next command, while the sdk holds it
        var whileHeld: (() -> Unit)? = null

        private fun command(name: String, status: String) {
            if (closed) {
                commands.add("refused $name")
                return
            }
            whileHeld?.let {
                whileHeld = null
                it()
            }
            commands.add(name)
            connectionStatus = status
        }

        override var connectionStatus: String? = "DISCONNECTED"
        override val displayState: String? = null
        // the grid as the sdk has it, its reads counted, and a location the
        // sdk's own would need the native library for
        var gridNow = ConnectGridUi.None
        var gridReads = 0
        override val grid: ConnectGridUi
            get() {
                gridReads += 1
                return gridNow
            }
        override var selectedLocation: SelectedLocationUi? = null
            get() = answered(field)
        override var postQuantumUnavailableLocationName: String? = null
            get() = answered(field)

        // runs inside the next reading of the location or the notice, before
        // it is given what the sdk had when it asked
        var whileRead: (() -> Unit)? = null

        private fun <T> answered(asked: T): T {
            whileRead?.let {
                whileRead = null
                it()
            }
            return asked
        }

        private var gridListener: (() -> Unit)? = null
        override fun addGridListener(listener: () -> Unit): Sub {
            gridListener = listener
            return FakeSub { gridListener = null }
        }

        /** The sdk's listener reports the grid, on its own thread in the app. */
        fun reportGrid(grid: ConnectGridUi) {
            gridNow = grid
            gridListener?.invoke()
        }

        override fun addSnapshotListener(listener: () -> Unit): Sub = FakeSub()

        private var selectedLocationListener: (() -> Unit)? = null
        override fun addSelectedLocationListener(listener: () -> Unit): Sub {
            selectedLocationListener = listener
            return FakeSub { selectedLocationListener = null }
        }

        /** The sdk's listener reports the location, on its own thread in the app. */
        fun reportSelectedLocation(location: SelectedLocationUi?) {
            selectedLocation = location
            selectedLocationListener?.invoke()
        }

        private var postQuantumUnavailableListener: (() -> Unit)? = null
        override fun addPostQuantumUnavailableListener(listener: () -> Unit): Sub {
            postQuantumUnavailableListener = listener
            return FakeSub { postQuantumUnavailableListener = null }
        }

        /** The sdk's listener reports the notice, on its own thread in the app. */
        fun reportPostQuantumUnavailable(locationName: String?) {
            postQuantumUnavailableLocationName = locationName
            postQuantumUnavailableListener?.invoke()
        }

        override fun addConnectionStatusListener(listener: () -> Unit): Sub {
            statusListener = listener
            return FakeSub { statusListener = null }
        }

        override fun start() {
            started = true
        }

        override fun stop() {
            started = false
        }

        override fun connect(location: ConnectLocation) = command("connect", "DESTINATION_SET")

        // the sdk's own first status for a connect; its listener fires later
        override fun connectBestAvailable() = command("connectBestAvailable", "DESTINATION_SET")

        override fun disconnect() = command("disconnect", "DISCONNECTED")

        /** The sdk's listener reports `status`, on its own thread in the app. */
        fun report(status: String) {
            connectionStatus = status
            statusListener?.invoke()
        }
    }

    /**
     * The sdk's device: every controller it opened, in order, its tunnel, and
     * its transport delay, which its listener reports only when the test does.
     */
    private class FakeDevice : ConnectDevice {
        val controllers = mutableListOf<FakeController>()

        /** The status, grid and location a controller it opens has from the start. */
        var openedStatus = "DISCONNECTED"
        var openedGrid = ConnectGridUi.None
        var openedLocation: SelectedLocationUi? = null

        override val identity: Any get() = this

        override val connectEnabled = false
        override var tunnelStarted = false
        override val contractStatus: ContractStatus? = null
        override val connectLocation: ConnectLocation? = null
        override var transportDelay = TransportDelayUi.None

        private var transportDelayListener: ((TransportDelayUi) -> Unit)? = null
        val transportDelayListened: Boolean get() = transportDelayListener != null

        override fun addTunnelChangeListener(listener: (tunnelStarted: Boolean) -> Unit): Sub = FakeSub()
        override fun addContractStatusChangeListener(listener: () -> Unit): Sub = FakeSub()
        override fun addTransportDelayChangeListener(listener: (TransportDelayUi) -> Unit): Sub {
            transportDelayListener = listener
            return FakeSub { transportDelayListener = null }
        }

        /** The sdk's listener reports `delay`, on its own thread in the app. */
        fun reportTransportDelay(delay: TransportDelayUi) {
            transportDelay = delay
            transportDelayListener?.invoke(delay)
        }

        override fun openConnectViewController(): ConnectController =
            FakeController().also {
                it.connectionStatus = openedStatus
                it.gridNow = openedGrid
                it.selectedLocation = openedLocation
                controllers.add(it)
            }

        override fun closeViewController(controller: ConnectController) {
            (controller as FakeController).closed = true
        }

        /** The pill the pill stack it opens shows; none opens no stack. */
        var openedPill: String? = null
        val pillStacks = mutableListOf<FakePillStack>()

        override fun openConnectPillStackViewController(controller: ConnectController): ConnectPillStack? =
            openedPill?.let { FakePillStack(it).also(pillStacks::add) }
    }

    /**
     * The sdk's pill stack controller, showing one pill. It reports a plan
     * that changes on the caller's thread, inside the call, as the sdk's does.
     */
    private class FakePillStack(private var pill: String) : ConnectPillStack {
        var reads = 0
        private var listener: (() -> Unit)? = null

        override val snapshot: ConnectPillStackUi
            get() {
                reads += 1
                return pills(pill)
            }

        override fun addListener(listener: () -> Unit): Sub {
            this.listener = listener
            return FakeSub { this.listener = null }
        }

        override fun setPlatform(platform: String) = report(pill)
        override fun setAccountPro(pro: Boolean) = report(pill)
        override fun toggleMode(): String = ""

        fun report(pill: String) {
            this.pill = pill
            listener?.invoke()
        }
    }

    /**
     * The view model with the app around it replaced: the gate, the devices,
     * the process lifecycle, and the sdk's fixed IP rule, which is native: no
     * profile keeps a fixed IP unless the test says so.
     */
    private class Harness(
        isFixedIpProfile: (PerformanceProfile?) -> Boolean = { false },
        // where the grid is read; in place unless the test holds it
        readContext: CoroutineContext = EmptyCoroutineContext,
    ) {
        val gate = HeldGate()
        val queue = HeldQueue()
        val startConnect = StartConnect(gate = { gate }, postMain = { it() }, render = {})
        // the stall watchdog's posts, fired by the test
        val delayed = mutableListOf<Runnable>()
        val commands = ConnectCommands(
            execute = queue::execute,
            postMain = { it.run() },
            postMainDelayed = { runnable, _ -> delayed.add(runnable) },
        )
        private val lifecycleOwner: LifecycleOwner = object : LifecycleOwner {
            override val lifecycle: Lifecycle get() = registry
        }
        private val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(lifecycleOwner)
        private var deviceListener: ((ConnectDevice?) -> Unit)? = null

        val viewModel = ConnectViewModel(
            deviceManager = DeviceManager(JwtManager(), NetworkSpaceManagerProvider()),
            appContext = ContextWrapper(null),
            processLifecycle = registry,
            deviceChanges = { listener ->
                deviceListener = listener
                // the device manager delivers its device on subscribe: none yet
                listener(null)
                ({ deviceListener = null })
            },
            startConnect = startConnect,
            connectCommands = commands,
            isFixedIpProfile = isFixedIpProfile,
            readContext = readContext,
        )

        val displayed: ConnectStatus get() = viewModel.displayConnectStatus.value

        /** The device manager publishes `device`. */
        fun publish(device: FakeDevice?) {
            deviceListener?.invoke(device)
        }

        fun foreground() {
            registry.currentState = Lifecycle.State.STARTED
        }

        fun background() {
            registry.currentState = Lifecycle.State.CREATED
        }

        /** The view model's owner goes away (its activity finished): the store clears it. */
        fun clear() {
            val store = ViewModelStore()
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
            }
            ViewModelProvider(store, factory)[ConnectViewModel::class.java]
            store.clear()
        }
    }

    /** The thread the grid is read on, held: nothing is read until [runAll]. */
    private class HeldReads : CoroutineDispatcher() {
        private val queued = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queued.addLast(block)
        }

        fun runAll() {
            while (queued.isNotEmpty()) {
                queued.removeFirst().run()
            }
        }
    }

    private fun grid(vararg clientIds: String) = ConnectGridUi(
        width = 16,
        windowCurrentSize = clientIds.size,
        points = clientIds.associateWith {
            ConnectGridPointUi(clientId = it, x = 1, y = 2, state = "Added", ipFamily = "dualstack", extenderColorHexes = "")
        },
    )

    private fun location(id: String, name: String) = SelectedLocationUi(
        location = null,
        id = id,
        bestAvailable = false,
        clientId = null,
        isCountry = false,
        countryCode = null,
        serverName = name,
        providerCount = 12,
        canFavorite = true,
    )

    /** A view model presenting a controller of a published device, in the foreground. */
    private fun presenting(): Triple<Harness, FakeDevice, FakeController> {
        val harness = Harness()
        val device = FakeDevice()
        harness.foreground()
        harness.publish(device)
        assertEquals(1, device.controllers.size)
        val controller = device.controllers.single()
        assertTrue(controller.started)
        return Triple(harness, device, controller)
    }

    @Test
    fun theGridIsReadOffTheMainThreadAndTheFirstDrawHasTheLocation() {
        val reads = HeldReads()
        val harness = Harness(readContext = reads)
        val device = FakeDevice().apply {
            openedGrid = grid("a", "b")
            openedLocation = location("city:1", "Lyon")
        }
        harness.foreground()
        harness.publish(device)
        val controller = device.controllers.single()
        // the main thread has read nothing of the grid, however long its
        // reading takes, and the location is there for the first draw
        assertEquals(0, controller.gridReads)
        assertEquals("Lyon", harness.viewModel.selected?.serverName)
        assertEquals(ConnectGridUi.None, harness.viewModel.grid)
        reads.runAll()
        assertEquals(grid("a", "b"), harness.viewModel.grid)
        assertEquals(2, harness.viewModel.windowCurrentSize)
        assertEquals(2, harness.viewModel.grid.ipFamilyPoints.size)
        // a burst of reports is one more reading, off the main thread too
        val before = controller.gridReads
        controller.reportGrid(grid("a"))
        controller.reportGrid(grid("a", "c"))
        assertEquals(before, controller.gridReads)
        assertEquals(grid("a", "b"), harness.viewModel.grid)
        reads.runAll()
        assertEquals(grid("a", "c"), harness.viewModel.grid)
        assertTrue("${controller.gridReads}", controller.gridReads <= before + 2)
    }

    @Test
    fun theGridAndTheLocationStayAsTheAppReturnsUntilTheyAreReadAgain() {
        val reads = HeldReads()
        val harness = Harness(readContext = reads)
        val device = FakeDevice().apply {
            openedGrid = grid("a", "b")
            openedLocation = location("city:1", "Lyon")
        }
        harness.foreground()
        harness.publish(device)
        reads.runAll()
        harness.background()
        harness.queue.runAll()
        // while the app was away the location changed, and the window
        device.openedGrid = grid("c")
        device.openedLocation = location("city:2", "Paris")
        harness.foreground()
        assertEquals(2, device.controllers.size)
        // never the old location, and never an empty grid
        assertEquals("Paris", harness.viewModel.selected?.serverName)
        assertEquals(grid("a", "b"), harness.viewModel.grid)
        reads.runAll()
        assertEquals(grid("c"), harness.viewModel.grid)
    }

    /**
     * Two reports close together, each on its own thread: the older one's
     * reading gets to the main thread last, and the newer location stays.
     */
    @Test
    fun ofTwoCloseReportsTheNewerLocationStays() {
        val (harness, _, controller) = presenting()
        controller.whileRead = { controller.reportSelectedLocation(location("city:2", "Paris")) }
        controller.reportSelectedLocation(location("city:1", "Lyon"))
        assertEquals("Paris", harness.viewModel.selected?.serverName)
        controller.reportSelectedLocation(location("city:3", "Nice"))
        assertEquals("Nice", harness.viewModel.selected?.serverName)
    }

    /** The no post-quantum exits notice, which was read the same way. */
    @Test
    fun ofTwoCloseReportsTheNewerPostQuantumNoticeStays() {
        val (harness, _, controller) = presenting()
        controller.whileRead = { controller.reportPostQuantumUnavailable(null) }
        controller.reportPostQuantumUnavailable("Lyon")
        assertNull(harness.viewModel.postQuantumUnavailableLocationName)
        controller.reportPostQuantumUnavailable("Nice")
        assertEquals("Nice", harness.viewModel.postQuantumUnavailableLocationName)
        // nor does a reading under way bring back a closing controller's
        controller.whileRead = { harness.background() }
        controller.reportPostQuantumUnavailable("Paris")
        assertNull(harness.viewModel.postQuantumUnavailableLocationName)
    }

    @Test
    fun aDeviceChangeDropsTheGridAndTheLocationAndTheReadingInProgress() {
        val reads = HeldReads()
        val harness = Harness(readContext = reads)
        val device = FakeDevice().apply {
            openedGrid = grid("a", "b")
            openedLocation = location("city:1", "Lyon")
        }
        harness.foreground()
        harness.publish(device)
        reads.runAll()
        device.controllers.single().reportGrid(grid("a", "b", "c"))
        // signed out with a reading on its way: nothing of the account's shows
        harness.publish(null)
        assertEquals(ConnectGridUi.None, harness.viewModel.grid)
        assertNull(harness.viewModel.selected)
        reads.runAll()
        assertEquals(ConnectGridUi.None, harness.viewModel.grid)
    }

    @Test
    fun thePillsAreReadOffTheMainThreadAndStayAsTheAppReturns() {
        val reads = HeldReads()
        val harness = Harness(readContext = reads)
        val device = FakeDevice().apply { openedPill = "mode" }
        harness.foreground()
        harness.publish(device)
        // opening sets the platform and the plan, whose reports come on the
        // main thread: it reads nothing for them either
        assertEquals(0, device.pillStacks.single().reads)
        reads.runAll()
        assertEquals(pills("mode"), harness.viewModel.pillStack.value)
        harness.background()
        harness.queue.runAll()
        device.openedPill = "notice"
        harness.foreground()
        // the pills do not go away and come back
        assertEquals(pills("mode"), harness.viewModel.pillStack.value)
        reads.runAll()
        assertEquals(pills("notice"), harness.viewModel.pillStack.value)
        // signed out: none, and no reading of the account's lands after it
        device.pillStacks.last().report("mode")
        harness.publish(null)
        assertEquals(ConnectPillStackUi.None, harness.viewModel.pillStack.value)
        reads.runAll()
        assertEquals(ConnectPillStackUi.None, harness.viewModel.pillStack.value)
    }

    @Test
    fun theSameGridAgainIsNotDrawnAgain() {
        val reads = HeldReads()
        val harness = Harness(readContext = reads)
        val device = FakeDevice().apply { openedGrid = grid("a", "b") }
        harness.foreground()
        harness.publish(device)
        reads.runAll()
        val drawn = harness.viewModel.grid
        // the sdk reports the grid at every window event, as new objects
        device.controllers.single().reportGrid(grid("a", "b"))
        reads.runAll()
        assertSame(drawn, harness.viewModel.grid)
    }

    @Test
    fun screenConnectEndsTheQuickSurfacesWait() {
        // the sdk's gate holds one start: the screen's connect ends the quick
        // surface's, and the screen's disconnect ends its own
        val (harness, _, controller) = presenting()
        val quickResults = mutableListOf<String>()
        harness.startConnect.request(
            connectEnabled = false, connect = true, gesture = StartGateValues.GESTURE_TRAY,
            apply = { "connected" }, ended = { "ended" },
            onResult = { quickResults.add(it) },
        )
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)
        harness.viewModel.connect(null)
        assertEquals(2, harness.gate.checks)
        assertEquals(listOf("ended"), quickResults)
        harness.viewModel.disconnect()
        harness.gate.decide(false)
        harness.queue.runAll()
        assertEquals(listOf("ended"), quickResults)
        assertEquals(listOf("disconnect"), controller.commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun quickDisconnectCancelsTheScreensSharedAdmission() {
        val (harness, _, controller) = presenting()
        harness.viewModel.connect(null)
        harness.startConnect.request(
            connectEnabled = false, connect = false, gesture = StartGateValues.GESTURE_TRAY,
            apply = {}, ended = {}, onResult = {},
        )
        harness.gate.decide(false)
        harness.queue.runAll()
        assertEquals(emptyList<String>(), controller.commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun closingTheScreenDoesNotCancelAnotherSurfacesWait() {
        val (harness, _, _) = presenting()
        var applied = false
        harness.startConnect.request(
            connectEnabled = false, connect = true, gesture = StartGateValues.GESTURE_TRAY,
            apply = { applied = true }, ended = {}, onResult = {},
        )
        harness.clear()
        assertTrue(harness.startConnect.waiting)
        harness.gate.decide(false)
        assertTrue(applied)
    }

    @Test
    fun tapShowsConnectingWhileTheGateFetches() {
        val (harness, _, controller) = presenting()
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        harness.viewModel.connect(null)
        assertEquals(1, harness.gate.checks)
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)
        // nothing reaches the sdk until the gate admits the start
        assertEquals(emptyList<String>(), controller.commands)
    }

    @Test
    fun disconnectWhileTheStartWaitsEndsIt() {
        // the connecting state offers Disconnect: the user's disconnect ends
        // the start, so the gate's later admit never connects
        val (harness, _, controller) = presenting()
        harness.viewModel.connect(null)
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)

        harness.viewModel.disconnect()
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        harness.gate.decide(blocked = false)
        harness.queue.runAll()
        assertEquals(listOf("disconnect"), controller.commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun deviceChangeWhileTheStartWaitsEndsIt() {
        // the waiting start belonged to the previous device: the new one's
        // controller is never connected by it
        val (harness, previous, previousController) = presenting()
        harness.viewModel.connect(null)
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)

        val next = FakeDevice()
        harness.publish(next)
        harness.queue.runAll()
        assertTrue(previousController.closed)
        val nextController = next.controllers.single()
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        harness.gate.decide(blocked = false)
        harness.queue.runAll()
        assertEquals(emptyList<String>(), previousController.commands)
        assertEquals(emptyList<String>(), nextController.commands)
        assertEquals(1, previous.controllers.size)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun signOutWhileTheStartWaitsEndsIt() {
        val (harness, device, controller) = presenting()
        harness.viewModel.connect(null)

        harness.publish(null)
        harness.queue.runAll()
        assertTrue(controller.closed)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        harness.gate.decide(blocked = false)
        harness.queue.runAll()
        assertEquals(emptyList<String>(), controller.commands)
        assertEquals(1, device.controllers.size)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun admittedStartShowsTheControllersStatusAtOnce() {
        // the controller has the connect's status right after the connect,
        // but its listener reports it later, on the sdk's thread: the screen
        // reads it once the queue has run the connect instead of stepping back
        // to the status from before the tap
        val (harness, _, controller) = presenting()
        harness.viewModel.connect(null)

        harness.gate.decide(blocked = false)
        harness.queue.runAll()
        assertEquals(listOf("connectBestAvailable"), controller.commands)
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)
        assertEquals(ConnectStatus.DESTINATION_SET, harness.viewModel.connectStatus.value)

        // the sdk's statuses follow from here
        controller.report("CONNECTING")
        assertEquals(ConnectStatus.CONNECTING, harness.displayed)
    }

    @Test
    fun startAdmittedInTheBackgroundStillConnects() {
        // the app went to the background while the gate fetched the balance,
        // which closes the presented controller: the admitted connect runs on
        // a controller opened for it, so the user's connect is not lost
        val (harness, device, presented) = presenting()
        harness.viewModel.connect(null)
        harness.background()
        harness.queue.runAll()
        assertTrue(presented.closed)

        harness.gate.decide(blocked = false)
        harness.queue.runAll()
        assertEquals(2, device.controllers.size)
        val temporary = device.controllers[1]
        assertEquals(listOf("connectBestAvailable"), temporary.commands)
        assertTrue(temporary.closed)
        assertFalse(temporary.started)
        assertEquals(emptyList<String>(), presented.commands)
    }

    @Test
    fun clearedViewModelNeverConnectsAWaitingStart() {
        // the screen's view model is cleared while a start waits: it no longer
        // follows the device changes, so the start ends with it instead of
        // connecting whichever device is current when the gate decides
        val (harness, device, presented) = presenting()
        harness.viewModel.connect(null)
        harness.clear()
        harness.queue.runAll()
        assertTrue(presented.closed)

        harness.gate.decide(blocked = false)
        harness.queue.runAll()
        assertEquals(1, device.controllers.size)
        assertEquals(emptyList<String>(), presented.commands)
    }

    @Test
    fun disconnectWithoutAPresentedControllerStillReachesTheSdk() {
        val harness = Harness()
        val device = FakeDevice()
        // in the background no controller is presented
        harness.publish(device)
        assertEquals(0, device.controllers.size)

        harness.viewModel.disconnect()
        harness.queue.runAll()
        val temporary = device.controllers.single()
        assertEquals(listOf("disconnect"), temporary.commands)
        assertTrue(temporary.closed)
    }

    /** A view model presenting a controller that reports `status`, the queue empty. */
    private fun presentingWith(status: String): Triple<Harness, FakeDevice, FakeController> {
        val presenting = presenting()
        presenting.third.report(status)
        assertEquals(ConnectStatus.fromString(status), presenting.first.displayed)
        return presenting
    }

    @Test
    fun admittedConnectWaitsOnTheQueueAndShowsAtOnce() {
        // the connect runs on the queue, not where it was tapped, and the
        // screen shows it from the tap
        val (harness, _, controller) = presenting()
        harness.viewModel.connect(null)
        harness.gate.decide(blocked = false)

        assertEquals(emptyList<String>(), controller.commands)
        assertEquals(1, harness.queue.size)
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)

        harness.queue.runAll()
        assertEquals(listOf("connectBestAvailable"), controller.commands)
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)
    }

    @Test
    fun disconnectShowsAtOnceAndWaitsOnTheQueue() {
        val (harness, _, controller) = presentingWith("CONNECTED")

        harness.viewModel.disconnect()
        assertEquals(emptyList<String>(), controller.commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        harness.queue.runAll()
        assertEquals(listOf("disconnect"), controller.commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun aReportFromBeforeTheDisconnectCannotFlipItBack() {
        // the outgoing session's report lands after the tap but before the
        // queue ran the disconnect: the tap's state stands
        val (harness, _, controller) = presentingWith("CONNECTED")
        harness.viewModel.disconnect()

        controller.report("CONNECTED")
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        // once the queue has run it, the controller is read again
        harness.queue.runAll()
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
        assertEquals(ConnectStatus.DISCONNECTED, harness.viewModel.connectStatus.value)
    }

    @Test
    fun aReportFromBeforeTheConnectCannotFlipItBack() {
        val (harness, _, controller) = presenting()
        harness.viewModel.connect(null)
        harness.gate.decide(blocked = false)

        controller.report("DISCONNECTED")
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)

        harness.queue.runAll()
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)
        controller.report("CONNECTED")
        assertEquals(ConnectStatus.CONNECTED, harness.displayed)
    }

    @Test
    fun connectThenDisconnectShowsTheNewestAndRunsInOrder() {
        val (harness, _, controller) = presenting()
        harness.viewModel.connect(null)
        harness.gate.decide(blocked = false)
        harness.viewModel.disconnect()
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        harness.queue.runAll()
        assertEquals(listOf("connectBestAvailable", "disconnect"), controller.commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun disconnectTappedBeforeTheBackgroundStillReachesTheSdk() {
        // the app goes to the background while the disconnect is still
        // queued: the presented controller closes only after it, since a
        // closed controller refuses it and the next launch would reconnect
        val (harness, _, controller) = presentingWith("CONNECTED")
        harness.viewModel.disconnect()
        harness.background()
        assertFalse(controller.closed)

        harness.queue.runAll()
        assertEquals(listOf("disconnect"), controller.commands)
        assertTrue(controller.closed)
    }

    @Test
    fun aStartAdmittedAfterASignOutStartedNeverConnects() {
        // the server signs the device out while its start waits on the
        // balance: the gate's later admit is refused, and the screen goes
        // back to what the sdk reports
        val (harness, device, controller) = presenting()
        harness.viewModel.connect(null)
        harness.commands.signOutStarted(device.identity)

        harness.gate.decide(blocked = false)
        assertEquals(0, harness.queue.size)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
        harness.queue.runAll()
        assertEquals(emptyList<String>(), controller.commands)
    }

    @Test
    fun aConnectQueuedBeforeASignOutNeverRunsButADisconnectDoes() {
        val (harness, device, controller) = presenting()
        harness.viewModel.connect(null)
        harness.gate.decide(blocked = false)
        harness.commands.signOutStarted(device.identity)
        harness.viewModel.disconnect()

        harness.queue.runAll()
        assertEquals(listOf("disconnect"), controller.commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun aDisconnectHeldPastItsBoundShowsTheReportedStatusUntilItReturns() {
        // the sdk holds the disconnect: past the bound the screen shows what
        // the controller reports instead of the tap's state for as long as
        // the sdk holds it, and the disconnect still reaches the sdk
        val (harness, _, controller) = presentingWith("CONNECTED")
        harness.viewModel.disconnect()
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        var displayedWhileHeld: ConnectStatus? = null
        controller.whileHeld = {
            harness.delayed.toList().forEach { it.run() }
            displayedWhileHeld = harness.displayed
        }
        harness.queue.runAll()
        assertEquals(ConnectStatus.CONNECTED, displayedWhileHeld)
        assertEquals(listOf("disconnect"), controller.commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    @Test
    fun deviceChangeDropsThePreviousDevicesCommandsFromTheStatus() {
        // a sign out with the previous account's connect still queued: the
        // next account's screen does not show it, while it still runs
        val (harness, _, previousController) = presenting()
        harness.viewModel.connect(null)
        harness.gate.decide(blocked = false)
        assertEquals(ConnectStatus.DESTINATION_SET, harness.displayed)

        val next = FakeDevice()
        harness.publish(next)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)

        harness.queue.runAll()
        assertEquals(listOf("connectBestAvailable"), previousController.commands)
        assertEquals(emptyList<String>(), next.controllers.single().commands)
        assertEquals(ConnectStatus.DISCONNECTED, harness.displayed)
    }

    // The tunnel listener closes in the background. The screen kept the tunnel
    // up from before, so a tunnel lost meanwhile read as connected on return,
    // with no Reconnect, and the out-of-balance notice said it held the traffic.
    @Test
    fun aTunnelLostWhileTheAppWasAwayShowsReconnectOnReturn() {
        val harness = Harness()
        val device = FakeDevice()
        device.tunnelStarted = true
        device.openedStatus = "CONNECTED"
        harness.foreground()
        harness.publish(device)
        assertTrue(harness.viewModel.tunnelConnected)
        assertFalse(harness.viewModel.displayReconnectTunnel)

        harness.background()
        harness.queue.runAll()
        device.tunnelStarted = false
        harness.foreground()
        assertFalse(harness.viewModel.tunnelConnected)
        assertTrue(harness.viewModel.displayReconnectTunnel)

        // and one that came up meanwhile shows no Reconnect
        harness.background()
        harness.queue.runAll()
        device.tunnelStarted = true
        harness.foreground()
        assertTrue(harness.viewModel.tunnelConnected)
        assertFalse(harness.viewModel.displayReconnectTunnel)
    }

    private val slow = TransportDelayUi(downQuality = 0.5, downQueueDelayMillis = 640, downBitsPerSecond = 48_000)
    private val slower = TransportDelayUi(downQuality = 1.0, downQueueDelayMillis = 2_400)

    @Test
    fun theSlowInternetReadingIsReadWhenTheScreenOpens() {
        // the listener reports changes only: a connection already slow when
        // the screen opens shows at once
        val harness = Harness()
        val device = FakeDevice()
        device.transportDelay = slow
        harness.foreground()
        harness.publish(device)

        assertTrue(device.transportDelayListened)
        assertEquals(slow, harness.viewModel.transportDelay.value)
    }

    @Test
    fun theSlowInternetReadingFollowsTheListener() {
        val (harness, device, _) = presenting()
        assertEquals(TransportDelayUi.None, harness.viewModel.transportDelay.value)

        device.reportTransportDelay(slow)
        assertEquals(slow, harness.viewModel.transportDelay.value)
        device.reportTransportDelay(TransportDelayUi.None)
        assertEquals(TransportDelayUi.None, harness.viewModel.transportDelay.value)
    }

    @Test
    fun theSlowInternetListenerClosesInTheBackgroundAndTheReadingIsReadAgainOnReturn() {
        val (harness, device, _) = presenting()
        device.reportTransportDelay(slow)

        harness.background()
        harness.queue.runAll()
        assertFalse(device.transportDelayListened)
        // nothing listens: no stale reading
        assertEquals(TransportDelayUi.None, harness.viewModel.transportDelay.value)

        // it changed while the app was away, and no report reached the screen
        device.transportDelay = slower
        harness.foreground()
        assertTrue(device.transportDelayListened)
        assertEquals(slower, harness.viewModel.transportDelay.value)
    }

    @Test
    fun aDeviceChangeDropsTheSlowInternetReading() {
        val (harness, previous, _) = presenting()
        previous.reportTransportDelay(slow)

        val next = FakeDevice()
        harness.publish(next)
        assertEquals(TransportDelayUi.None, harness.viewModel.transportDelay.value)
        // the previous device's listener closes on the queue: a report it
        // makes until then is not the current device's
        previous.reportTransportDelay(slower)
        assertEquals(TransportDelayUi.None, harness.viewModel.transportDelay.value)

        harness.queue.runAll()
        assertFalse(previous.transportDelayListened)
        assertTrue(next.transportDelayListened)
    }

    private fun advance(millis: Long) {
        mainDispatcher.scheduler.advanceTimeBy(millis)
        mainDispatcher.scheduler.runCurrent()
    }

    @Test
    fun thePillsNumbersAreReadAgainWhileItShowsThem() {
        // the numbers change without a report: the pill reads them as it
        // shows, then every 10 s
        assertEquals(10_000L, SLOW_INTERNET_PILL_REFRESH_MILLIS)
        val (harness, device, _) = presenting()
        device.reportTransportDelay(slow)
        device.transportDelay = slow.copy(downQueueDelayMillis = 900)

        harness.viewModel.setSlowInternetPillVisible(true)
        assertEquals(900L, harness.viewModel.transportDelay.value.downQueueDelayMillis)

        device.transportDelay = slow.copy(downQueueDelayMillis = 1_100)
        advance(SLOW_INTERNET_PILL_REFRESH_MILLIS - 1)
        assertEquals(900L, harness.viewModel.transportDelay.value.downQueueDelayMillis)
        advance(1)
        assertEquals(1_100L, harness.viewModel.transportDelay.value.downQueueDelayMillis)
        device.transportDelay = slow.copy(downQueueDelayMillis = 1_300)
        advance(SLOW_INTERNET_PILL_REFRESH_MILLIS)
        assertEquals(1_300L, harness.viewModel.transportDelay.value.downQueueDelayMillis)
    }

    @Test
    fun thePillsNumbersAreNotReadWhileItIsHidden() {
        // recovered, gone, or the screen stopped: only a report moves them
        val (harness, device, _) = presenting()
        device.reportTransportDelay(slow)
        harness.viewModel.setSlowInternetPillVisible(true)
        harness.viewModel.setSlowInternetPillVisible(false)

        device.transportDelay = slow.copy(downQueueDelayMillis = 900)
        advance(10 * SLOW_INTERNET_PILL_REFRESH_MILLIS)
        assertEquals(slow, harness.viewModel.transportDelay.value)

        // shown again: read at once
        harness.viewModel.setSlowInternetPillVisible(true)
        assertEquals(900L, harness.viewModel.transportDelay.value.downQueueDelayMillis)
    }

    @Test
    fun theFixedIpSizeIsTheRulesAnswerForTheProfile() {
        // the rule is asked for the device manager's profile (none here, the
        // sdk's default) when the view model starts, and again for each device
        val asked = mutableListOf<PerformanceProfile?>()
        var fixedIp = true
        val harness = Harness(isFixedIpProfile = { profile ->
            asked.add(profile)
            fixedIp
        })
        assertEquals(listOf<PerformanceProfile?>(null), asked)
        assertTrue(harness.viewModel.fixedIpSize)

        fixedIp = false
        harness.publish(FakeDevice())
        assertEquals(listOf<PerformanceProfile?>(null, null), asked)
        assertFalse(harness.viewModel.fixedIpSize)
    }
}
