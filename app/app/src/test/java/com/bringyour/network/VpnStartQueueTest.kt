package com.bringyour.network

import java.io.Closeable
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
 * The VPN start path's binder calls off the main thread (VpnStartQueue.kt),
 * the way MainService and MainApplication use them: the tunnel's builder is
 * configured on the main thread (configureVpnTunnel, against the recording
 * builder), its establish runs on the start queue and its answer is applied
 * on the main thread (updatePfd, applyEstablishedTunnel); a stop closes what
 * an establish in flight returns (stop); the Always-on guard still
 * establishes on the main thread, after a tunnel establish in flight
 * (establishAlwaysOnGuard); and VpnService.prepare is asked on the queue,
 * its consent intent deciding the launch on the main thread (startVpnService).
 *
 * Play Android vitals, 60 days to 12-05 (factury crash/android A7): ANRs with
 * the main thread in IVpnManager.establishVpn under MainService.updatePfd and
 * in IVpnManager.prepareVpn under MainApplication.startVpnService.
 *
 * The main thread here is one thread ("test-main"), as the main looper is;
 * the queue's executor is one thread ("vpn-start"), as the application's is.
 * Every ordering is forced with latches, never with sleeps.
 */
class VpnStartQueueTest {
    companion object {
        private const val MAIN_THREAD = "test-main"
        private const val QUEUE_THREAD = "vpn-start"
        private const val OWNER = "com.example.tunnel.owner"

        // a connected capture tunnel, on documentation addresses
        private val CONFIGURATION = VpnPacketFlowConfiguration(
            offline = false,
            connected = true,
            killSwitch = false,
            connectRequested = true,
            includedAppIds = emptySet(),
            excludedAppIds = emptySet(),
            dnsIpv4s = listOf("192.0.2.53"),
            clientIpv4 = "192.0.2.10",
            dnsIpv6s = listOf("2001:db8::53"),
            clientIpv6 = "2001:db8::10",
        )

        private val ROUTES = VpnTunnelRouteLists(
            excludedRoutesIpv4 = VpnRouteFixtures.excludedRoutesIpv4,
            captureRoutesIpv4 = VpnRouteFixtures.captureRoutesIpv4,
            captureRoutesIpv6 = VpnRouteFixtures.captureRoutesIpv6,
        )

        private fun awaitLatch(latch: CountDownLatch) {
            assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
        }
    }

    /** A descriptor as establish returns one: it records its close. */
    private class FakeDescriptor(val name: String) : Closeable {
        @Volatile
        var closed = false

        override fun close() {
            closed = true
        }
    }

    private lateinit var main: ExecutorService
    private lateinit var queueExecutor: ExecutorService
    private lateinit var queue: VpnStartQueue

    // every call that ran, with its thread, in order
    private val events = Collections.synchronizedList(mutableListOf<String>())

    @Before
    fun startThreads() {
        main = Executors.newSingleThreadExecutor { Thread(it, MAIN_THREAD) }
        queueExecutor = Executors.newSingleThreadExecutor { Thread(it, QUEUE_THREAD) }
        queue = VpnStartQueue(executor = queueExecutor, postToMain = { main.execute(it) })
    }

    @After
    fun stopThreads() {
        queueExecutor.shutdownNow()
        main.shutdownNow()
    }

    /** Runs [work] on the main thread and waits for it. */
    private fun <T> onMain(work: () -> T): T = main.submit(Callable(work)).get(10, TimeUnit.SECONDS)

    /** Waits until the queue has run everything asked so far, and the main thread every answer. */
    private fun drain() {
        queueExecutor.submit {}.get(10, TimeUnit.SECONDS)
        onMain {}
    }

    private fun thread() = Thread.currentThread().name

    /** The tunnel's builder for [configuration], configured as updatePfd does, on the calling thread. */
    private fun configuredBuilder(configuration: VpnPacketFlowConfiguration): RecordingVpnTunnelBuilder {
        val builder = RecordingVpnTunnelBuilder(apiLevel = 36, installedPackageNames = setOf(OWNER))
        configureVpnTunnel(
            builder = builder,
            configuration = configuration,
            apiLevel = 36,
            mtu = 1280,
            ipv4PrefixLength = 32,
            ipv6PrefixLength = 64,
            routes = ROUTES,
            packageName = OWNER,
            defaultExcludedPackageNames = emptyList(),
        )
        events += "configure on ${thread()}"
        return builder
    }

    /**
     * updatePfd's ask: the builder configured on the main thread, its
     * establish handed to the queue, its answer applied on the main thread
     * (a packet flow started on the descriptor, recorded as "apply").
     */
    private fun askTunnel(
        tunnel: VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>,
        name: String,
        establish: () -> FakeDescriptor? = { FakeDescriptor(name) },
    ) {
        val builder = configuredBuilder(CONFIGURATION)
        tunnel.establish(
            key = CONFIGURATION,
            establish = {
                events += "establish $name on ${thread()} with ${builder.calls.size} builder calls"
                establish()
            },
        ) { answer ->
            events += "apply $name on ${thread()}: ${answer.getOrNull()?.name}"
        }
    }

    // the tunnel's establish runs on the queue, after the builder was
    // configured on the main thread, and its answer is applied on the main
    // thread. Before: establish ran on the main thread, inside updatePfd
    @Test
    fun theTunnelEstablishesOffTheMainThreadAndIsAppliedOnIt() {
        val tunnel = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        onMain { askTunnel(tunnel, "first") }
        drain()
        assertEquals(3, events.size)
        assertEquals("configure on $MAIN_THREAD", events[0])
        assertTrue(events[1], events[1].startsWith("establish first on $QUEUE_THREAD with "))
        assertEquals("apply first on $MAIN_THREAD: first", events[2])
        assertNull(onMain { tunnel.establishing })
    }

    // a stop while an establish is in flight closes the descriptor it
    // returns, and nothing is applied on it: no packet flow, no half started
    // tunnel. Before: the establish ran to the end and its tunnel was applied
    // before the stop could run
    @Test
    fun aStopDuringAnEstablishClosesItsDescriptor() {
        val tunnel = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val descriptor = FakeDescriptor("in-flight")
        main.execute {
            askTunnel(tunnel, "in-flight") {
                entered.countDown()
                awaitLatch(release)
                descriptor
            }
        }
        awaitLatch(entered)
        // MainService.stop, while the establish is in the system server
        main.execute {
            events += "stop on ${thread()}"
            tunnel.stop()
        }
        release.countDown()
        drain()
        assertTrue("the in-flight descriptor was not closed", descriptor.closed)
        assertFalse("a tunnel was applied on the stopped service: $events", events.any { it.startsWith("apply") })
    }

    // an establish asked before a stop and not yet run is not run at all,
    // and a stopped service establishes nothing more
    @Test
    fun aStopBeforeAnEstablishRunsSkipsIt() {
        val tunnel = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        onMain {
            askTunnel(tunnel, "queued")
            tunnel.stop()
        }
        gate.countDown()
        drain()
        onMain { askTunnel(tunnel, "after-stop") }
        drain()
        assertFalse(events.toString(), events.any { it.startsWith("establish") || it.startsWith("apply") })
    }

    // connect, disconnect, connect, disconnect, connect, faster than the
    // system server answers: the stopped services' establishes are never run,
    // and the last service's runs and ends connected. Before: every establish
    // ran, and every tunnel was applied, on the main thread in turn
    @Test
    fun aStartAStopAndAStartKeepTheirOrderAndEndConnected() {
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        val first = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val second = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val third = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val thirdDescriptor = FakeDescriptor("third")
        onMain {
            askTunnel(first, "first")
            first.stop()
            askTunnel(second, "second")
            second.stop()
            askTunnel(third, "third") { thirdDescriptor }
        }
        gate.countDown()
        drain()
        assertEquals(
            listOf("establish third", "apply third"),
            events.filter { it.startsWith("establish") || it.startsWith("apply") }.map { it.split(" on ")[0] },
        )
        assertEquals("apply third on $MAIN_THREAD: third", events.last())
        assertFalse(thirdDescriptor.closed)
    }

    // two establishes of one service are answered in the order asked: the
    // later one's tunnel is the one applied last
    @Test
    fun establishesAreAnsweredInTheOrderAsked() {
        val tunnel = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        onMain {
            askTunnel(tunnel, "one")
            askTunnel(tunnel, "two")
        }
        gate.countDown()
        drain()
        assertEquals(
            listOf("apply one", "apply two"),
            events.filter { it.startsWith("apply") }.map { it.split(" on ")[0] },
        )
    }

    // VpnService.prepare is asked on the queue, and its consent intent still
    // decides the launch on the main thread: the permission is requested.
    // With no intent the service starts; a stop drops a late answer. Before:
    // prepare ran on the main thread, inside startVpnService
    @Test
    fun prepareOffTheMainThreadStillYieldsTheConsentIntent() {
        val consentIntent = Any()
        var answerFromAndroid: Any? = consentIntent
        val prepare = VpnPrepareCheck(queue) {
            events += "prepare on ${thread()}"
            answerFromAndroid
        }
        val decisions = Collections.synchronizedList(mutableListOf<String>())
        fun ask() = prepare.ask { answer ->
            val decision = decideVpnServiceLaunch(
                serviceActive = false,
                startPending = false,
                vpnPermissionRequired = answer.getOrThrow() != null,
            )
            decisions += "$decision on ${thread()}"
        }

        onMain { ask() }
        drain()
        assertEquals(listOf("prepare on $QUEUE_THREAD"), events.toList())
        assertEquals(listOf("${VpnServiceLaunchDecision.REQUEST_VPN_PERMISSION} on $MAIN_THREAD"), decisions.toList())

        answerFromAndroid = null
        onMain { ask() }
        drain()
        assertEquals("${VpnServiceLaunchDecision.START_FOREGROUND} on $MAIN_THREAD", decisions.last())

        // stopVpnService before the answer: nothing is decided
        val gate = CountDownLatch(1)
        queueExecutor.execute { awaitLatch(gate) }
        onMain {
            ask()
            prepare.cancel()
        }
        gate.countDown()
        drain()
        assertEquals(2, decisions.size)
    }

    // the Always-on guard is configured and established on the main thread,
    // as it was, with the same builder calls. With a tunnel establish in
    // flight, the guard supersedes it and establishes after it (the start
    // queue's establish lock), and the tunnel's descriptor is held, never
    // applied, until the guard is up, then closed
    @Test
    fun theGuardStillEstablishesOnTheMainThreadAfterATunnelInFlight() {
        val tunnel = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val tunnelDescriptor = FakeDescriptor("tunnel")
        main.execute {
            askTunnel(tunnel, "tunnel") {
                entered.countDown()
                awaitLatch(release)
                events += "tunnel established"
                tunnelDescriptor
            }
        }
        awaitLatch(entered)

        val guardBuilder = RecordingVpnTunnelBuilder(apiLevel = 36, installedPackageNames = setOf(OWNER))
        val referenceBuilder = RecordingVpnTunnelBuilder(apiLevel = 36, installedPackageNames = setOf(OWNER))
        configureVpnAlwaysOnGuard(referenceBuilder, 36, OWNER, VpnLocalRoutes.routeLists)
        val guardDescriptor = FakeDescriptor("guard")
        val guardDone = CountDownLatch(1)
        // establishAlwaysOnGuard, on the main thread
        val guardWaiting = CountDownLatch(1)
        main.execute {
            val tunnelPending = tunnel.supersede()
            configureVpnAlwaysOnGuard(guardBuilder, 36, OWNER, VpnLocalRoutes.routeLists)
            guardWaiting.countDown()
            val established = queue.establishOnCaller {
                events += "guard established on ${thread()} with the tunnel's descriptor ${if (tunnelDescriptor.closed) "closed" else "open"}"
                guardDescriptor
            }
            tunnel.closeSuperseded()
            events += "guard up: $tunnelPending ${established.name}"
            guardDone.countDown()
        }
        // the guard is at the establish lock, which the tunnel in flight holds
        awaitLatch(guardWaiting)
        release.countDown()
        awaitLatch(guardDone)
        drain()

        assertEquals(referenceBuilder.calls, guardBuilder.calls)
        val established = events.indexOf("tunnel established")
        val guard = events.indexOfFirst { it.startsWith("guard established") }
        assertTrue("the guard did not come after the tunnel in flight: $events", 0 <= established && established < guard)
        assertEquals("guard established on $MAIN_THREAD with the tunnel's descriptor open", events[guard])
        assertEquals("guard up: true guard", events.last())
        assertTrue("the superseded tunnel's descriptor was not closed", tunnelDescriptor.closed)
        assertFalse(guardDescriptor.closed)
        assertFalse(events.toString(), events.any { it.startsWith("apply") })
    }

    // with no tunnel establish pending, the guard's path is the one it was:
    // nothing superseded, established on the main thread at once
    @Test
    fun theGuardWithNoTunnelPendingIsUnchanged() {
        val tunnel = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val guardDescriptor = FakeDescriptor("guard")
        val pending = onMain {
            val pending = tunnel.supersede()
            queue.establishOnCaller {
                events += "guard established on ${thread()}"
                guardDescriptor
            }
            tunnel.closeSuperseded()
            pending
        }
        assertFalse(pending)
        assertEquals(listOf("guard established on $MAIN_THREAD"), events.toList())
        assertFalse(guardDescriptor.closed)
    }

    // an answer for a device no longer bound is held, with no packet flow,
    // until the next tunnel is up; a stop closes what is still held
    @Test
    fun aHeldDescriptorIsClosedOnceItsReplacementIsUpOrAtTheStop() {
        val tunnel = VpnTunnelEstablish<VpnPacketFlowConfiguration, FakeDescriptor>(queue)
        val replaced = FakeDescriptor("replaced")
        val kept = FakeDescriptor("kept")
        onMain {
            tunnel.hold(replaced)
            tunnel.closeSuperseded()
            tunnel.hold(kept)
        }
        assertTrue(replaced.closed)
        assertFalse(kept.closed)
        onMain { tunnel.stop() }
        assertTrue(kept.closed)
    }
}
