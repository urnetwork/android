package com.bringyour.network

import java.io.Closeable
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A VPN interface is up while a descriptor of it is open, and the sdk's io loop
 * closes the one it reads when it ends (device_local_ioloop.go). The service
 * keeps a second one beside it: the interface stays up, with nothing reading
 * it, until the next one is up or the service stops.
 *
 * The interface here counts its open descriptors, and the io loop closes its
 * own as it ends. The packet flow and the holding are the service's
 * (packetFlowBesideItsInterface, VpnTunnelEstablish); [Service] does with them
 * what MainService does, which the last test reads from its source.
 */
class PacketFlowInterfaceTest {
    private class FakeInterface {
        private var openDescriptorCount = 0
        val up: Boolean
            get() = 0 < openDescriptorCount

        fun descriptor(): Closeable {
            openDescriptorCount += 1
            return object : Closeable {
                private var closed = false

                override fun close() {
                    if (closed) return
                    closed = true
                    openDescriptorCount -= 1
                }
            }
        }
    }

    /** The sdk's io loop on its own [descriptor]: closed or ended, it closes it and says so once. */
    private class FakeIoLoop(private val descriptor: Closeable) {
        private lateinit var done: () -> Unit
        private var ended = false

        fun create(done: () -> Unit): () -> Unit {
            this.done = done
            return ::end
        }

        fun end() {
            if (ended) return
            ended = true
            descriptor.close()
            done()
        }
    }

    /** MainService's part: an applied tunnel, a flow that ends, a stop. */
    private class Service {
        private val mainPosts = ArrayDeque<() -> Unit>()
        private val tunnelEstablish = VpnTunnelEstablish<String, Closeable>(
            VpnStartQueue(executor = Executor { it.run() }, postToMain = { it.run() }),
        )
        var packetFlow: PacketFlow? = null
            private set

        fun applyTunnel(tunnelInterface: FakeInterface): FakeIoLoop {
            val replacedPacketFlow = packetFlow
            val ioLoop = FakeIoLoop(tunnelInterface.descriptor())
            packetFlow = packetFlowBesideItsInterface(
                interfaceHold = tunnelInterface.descriptor(),
                createIoLoop = ioLoop::create,
            ) { endedPacketFlow, interfaceHold ->
                mainPosts.add {
                    if (packetFlow === endedPacketFlow) {
                        packetFlow = null
                        interfaceHold?.let { tunnelEstablish.hold(it) }
                    }
                }
            }
            replacedPacketFlow?.close()
            tunnelEstablish.closeSuperseded()
            return ioLoop
        }

        fun stop() {
            tunnelEstablish.stop()
            packetFlow?.close()
            packetFlow = null
        }

        fun runMainPosts() {
            while (mainPosts.isNotEmpty()) mainPosts.removeFirst().invoke()
        }
    }

    @Test
    fun theInterfaceOfAFlowThatEndedStaysUntilTheNextOneIsUp() {
        val service = Service()
        val first = FakeInterface()
        val ioLoop = service.applyTunnel(first)

        ioLoop.end()
        assertTrue("the interface went with its flow", first.up)
        service.runMainPosts()
        assertNull(service.packetFlow)
        assertTrue("the interface went before the next one was up", first.up)

        val second = FakeInterface()
        service.applyTunnel(second)
        assertTrue(second.up)
        assertFalse("the replaced interface was left up", first.up)
    }

    /** A disconnect, a revoke or a sign-out stops the service: no interface is left. */
    @Test
    fun theStopTakesTheInterfaceDownWhateverItsFlowDid() {
        for (endsFirst in listOf(false, true)) {
            for (postRuns in listOf(false, true)) {
                val service = Service()
                val tunnelInterface = FakeInterface()
                val ioLoop = service.applyTunnel(tunnelInterface)
                if (endsFirst) ioLoop.end()
                if (postRuns) service.runMainPosts()

                service.stop()
                service.runMainPosts()
                assertFalse("ends first $endsFirst, post runs $postRuns", tunnelInterface.up)
            }
        }
    }

    /** The end of a flow that was replaced before the main thread heard of it holds nothing. */
    @Test
    fun aReplacedFlowsEndLeavesNoInterface() {
        val service = Service()
        val first = FakeInterface()
        val ioLoop = service.applyTunnel(first)
        ioLoop.end()

        val second = FakeInterface()
        service.applyTunnel(second)
        val current = service.packetFlow
        service.runMainPosts()
        assertSame(current, service.packetFlow)
        assertFalse(first.up)
        assertTrue(second.up)

        service.stop()
        assertFalse(second.up)
    }

    /** With no second descriptor the flow runs as before: its interface goes with it. */
    @Test
    fun aFlowWithNoHoldEndsWithItsInterface() {
        val tunnelInterface = FakeInterface()
        val ioLoop = FakeIoLoop(tunnelInterface.descriptor())
        val held = mutableListOf<Closeable?>()
        val flow = packetFlowBesideItsInterface<Closeable>(
            interfaceHold = null,
            createIoLoop = ioLoop::create,
        ) { _, interfaceHold -> held += interfaceHold }
        ioLoop.end()
        assertFalse(flow.isActive())
        assertFalse(tunnelInterface.up)
        assertEquals(listOf<Closeable?>(null), held)
    }

    @Test
    fun aFlowThatFailsToStartLeavesNoHold() {
        val tunnelInterface = FakeInterface()
        val failure = IllegalStateException("synthetic native construction failure")
        val thrown = assertThrows(IllegalStateException::class.java) {
            packetFlowBesideItsInterface(
                interfaceHold = tunnelInterface.descriptor(),
                createIoLoop = { throw failure },
            ) { _, _ -> }
        }
        assertSame(failure, thrown)
        assertFalse(tunnelInterface.up)
    }

    /** MainService gives each flow a second descriptor, and holds it before the retry is scheduled. */
    @Test
    fun theServiceHoldsTheInterfaceOfAFlowThatEnded() {
        val service = normalized("src/main/java/com/bringyour/network/MainService.kt")
        val create = service.substring(service.indexOf("private fun createPacketFlow("))
        assertTrue(create.contains("interfaceHold = runCatching { pfd.dup() }.getOrNull(), createIoLoop = {"))
        assertTrue(create.indexOf("pfd.dup()") < create.indexOf("pfd.detachFd()"))
        val ended = service.indexOf(
            "if (packetFlow === endedPacketFlow) { packetFlow = null interfaceHold?.let { tunnelEstablish.hold(it) }",
        )
        assertTrue("the ended flow's interface is not held", 0 <= ended)
        assertTrue(ended < service.indexOf("\"packet-flow-ended\"", ended))
        // the next tunnel and the stop close what is held
        assertTrue(service.contains("replacedPacketFlow?.close() tunnelEstablish.closeSuperseded()"))
        assertTrue(service.contains("tunnelEstablish.stop() closeMonitorGeneration.incrementAndGet() detachDeviceBindings(closePacketFlow = true)"))
    }

    // gradle runs unit tests with the module directory as the working
    // directory; the other candidates cover runners that start higher up
    private fun normalized(path: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + path) }
            .firstOrNull { it.isFile }
        assertNotNull("$path not found", file)
        return file!!.readText()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
            .lines()
            .joinToString(" ") { line -> line.replace(Regex("""(^|\s)//.*$"""), "") }
            .replace(Regex("""\s+"""), " ")
    }
}
