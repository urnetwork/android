package com.bringyour.network.localmodel

import com.bringyour.network.AppProcessPipe
import com.bringyour.sdk.SidecarLocalInferenceHost
import com.bringyour.sdk.SidecarLocalInferenceListener
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

/** The app's end and the process's, joined by a pipe in memory, over an engine that is made up. */
class LocalModelEngineTest {
    @get:Rule
    val limit: Timeout = Timeout.seconds(20)

    /** Both ends of one socket: each end's thread runs what the other sent, and then that it's over. */
    private class Socket {
        private val ends = List(2) { Executors.newSingleThreadExecutor() }
        private val received = List(2) { CompletableFuture<(Int, ByteArray) -> Unit>() }
        private val ended = List(2) { CompletableFuture<() -> Unit>() }

        fun end(own: Int): LocalModelConnect = { received, ended ->
            this.received[own].complete(received)
            this.ended[own].complete(ended)
            object : AppProcessPipe {
                override fun send(kind: Int, bytes: ByteArray) {
                    runCatching { ends[1 - own].execute { this@Socket.received[1 - own].get()(kind, bytes) } }
                }

                override fun close() = cut()
            }
        }

        /** As when either process ends. */
        fun cut() = ends.forEachIndexed { index, end ->
            runCatching { end.execute { ended[index].get()() } }
            end.shutdown()
        }
    }

    private class Engine : SidecarLocalInferenceHost {
        val told = CopyOnWriteArrayList<String>()
        val answering = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val unloaded = CountDownLatch(1)

        override fun capabilities() = "the engine's own"

        override fun load(modelPath: String, settingsJson: String): Long {
            told += "load $modelPath $settingsJson"
            if (modelPath == "torn") throw IOException("the file is torn")
            return 7
        }

        override fun generate(handle: Long, requestJson: String, listener: SidecarLocalInferenceListener) {
            told += "generate $handle $requestJson"
            when (requestJson) {
                "refused" -> throw IOException("the model runs a call")
                "long" -> {
                    listener.onEvent("first")
                    answering.countDown()
                    stopped.await()
                    listener.onEvent("canceled")
                }
                else -> listOf("a", "b", "end").forEach(listener::onEvent)
            }
        }

        override fun cancel(handle: Long) {
            told += "cancel $handle"
            stopped.countDown()
        }

        override fun unload(handle: Long) {
            told += "unload $handle"
            stopped.countDown()
            unloaded.countDown()
        }
    }

    private val sockets = CopyOnWriteArrayList<Socket>()
    private val engine = Engine()
    private val host = LocalModelEngine("this phone's") { received, ended ->
        val socket = Socket().also(sockets::add)
        LocalModelServer(socket.end(1)) { engine }.start()
        socket.end(0)(received, ended)
    }
    private val events = CopyOnWriteArrayList<String>()
    private val listener = SidecarLocalInferenceListener { events += it }

    @Test
    fun aModelLoadsAnswersInOrderAndGoes() {
        assertEquals("this phone's", host.capabilities())
        val handle = host.load("models/e2b", "{}")
        host.generate(handle, "one", listener)
        host.generate(handle, "two", listener)
        assertEquals(listOf("a", "b", "end", "a", "b", "end"), events)
        host.unload(handle)
        engine.unloaded.await()
        assertEquals(listOf("load models/e2b {}", "generate 7 one", "generate 7 two", "unload 7"), engine.told)
        assertThrows(IOException::class.java) { host.generate(handle, "three", listener) }
        assertEquals("a model that was let go opened its process again", 1, sockets.size)
    }

    @Test
    fun aRefusedLoadSaysWhyAndLeavesNoProcess() {
        val refusal = assertThrows(IOException::class.java) { host.load("torn", "{}") }
        assertEquals("the file is torn", refusal.message)
        assertEquals(listOf("load torn {}"), engine.told)
    }

    @Test
    fun aRefusedAnswerSaysWhyAndTheNextOneRuns() {
        val handle = host.load("models/e2b", "{}")
        val refusal = assertThrows(IOException::class.java) { host.generate(handle, "refused", listener) }
        assertEquals("the model runs a call", refusal.message)
        host.generate(handle, "one", listener)
        assertEquals(listOf("a", "b", "end"), events)
    }

    @Test
    fun cancelReachesTheAnswerThatRuns() {
        val handle = host.load("models/e2b", "{}")
        val answer = thread { host.generate(handle, "long", listener) }
        engine.answering.await()
        host.cancel(handle)
        answer.join()
        assertEquals(listOf("first", "canceled"), events)
    }

    // the VPN's process goes on: the answer fails, and the model is loaded again for the next one, under the same handle
    @Test
    fun aProcessThatEndsFailsTheAnswerAndTheNextOneLoadsTheModelAgain() {
        val handle = host.load("models/e2b", "{}")
        val failure = CompletableFuture<Throwable?>()
        thread { failure.complete(runCatching { host.generate(handle, "long", listener) }.exceptionOrNull()) }
        engine.answering.await()
        sockets.single().cut()
        assertTrue(failure.get(10, TimeUnit.SECONDS) is IOException)
        events.clear()
        host.generate(handle, "one", listener)
        assertEquals(listOf("a", "b", "end"), events)
        assertEquals(2, engine.told.count { it == "load models/e2b {}" })
        assertEquals(2, sockets.size)
    }

    @Test
    fun aModelIsLetGoInTheMiddleOfAnAnswer() {
        val handle = host.load("models/e2b", "{}")
        val failure = CompletableFuture<Throwable?>()
        thread { failure.complete(runCatching { host.generate(handle, "long", listener) }.exceptionOrNull()) }
        engine.answering.await()
        host.unload(handle)
        assertTrue(failure.get(10, TimeUnit.SECONDS) is IOException)
        assertTrue(engine.unloaded.await(10, TimeUnit.SECONDS))
    }
}
