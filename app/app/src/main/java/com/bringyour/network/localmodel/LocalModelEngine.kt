package com.bringyour.network.localmodel

import com.bringyour.sdk.SidecarLocalInferenceHost
import com.bringyour.sdk.SidecarLocalInferenceListener
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * The sdk's engine for AI models on the phone, in a process of its own (LocalModelService). The VPN runs in the app's
 * process, which so loses nothing when a model takes too much memory or the engine crashes: only the answer ends, and the
 * next one loads the model again. A process has one model, and there is one at a time: letting the model go ends the process,
 * which frees its memory at once, and only then does [unload] return or another model load.
 *
 * [capabilities] is the sdk's text for this phone. The sdk calls from threads of its own, one request at a time on a model.
 */
internal class LocalModelEngine(private val capabilities: String, private val connect: LocalModelConnect) : SidecarLocalInferenceHost {
    private val stateLock = Any()
    private val models = HashMap<Long, Model>()
    private var lastHandle = 0L

    private val linkLock = Any()
    private var lastLink: Link? = null

    override fun capabilities(): String = capabilities

    override fun load(modelPath: String, settingsJson: String): Long {
        val model = Model(modelPath, settingsJson)
        try {
            model.loaded()
        } catch (failure: Exception) {
            model.close()
            throw failure
        }
        return synchronized(stateLock) {
            lastHandle += 1
            models[lastHandle] = model
            lastHandle
        }
    }

    /** Returns once the answer is over; what kept it from running is thrown. */
    override fun generate(handle: Long, requestJson: String, listener: SidecarLocalInferenceListener) {
        val model = synchronized(stateLock) { models[handle] } ?: throw IOException(LET_GO)
        model.loaded().generate(requestJson, listener)
    }

    override fun cancel(handle: Long) {
        synchronized(stateLock) { models[handle] }?.cancel()
    }

    /** Returns once the model's memory is free, which doesn't take long in the middle of an answer either. */
    override fun unload(handle: Long) {
        synchronized(stateLock) { models.remove(handle) }?.close()
    }

    // one that a sign-in before this one still has goes first; what holds it lets it go as it closes
    private fun openLink(path: String, settings: String): Link = synchronized(linkLock) {
        if (lastLink?.awaitGone() == false) throw IOException(IN_USE)
        Link(path, settings).also { lastLink = it }
    }

    private inner class Model(private val path: String, private val settings: String) {
        private val stateLock = Any()
        private var link: Link? = null
        private var closed = false

        /** The way to the loaded model: the one there is, or a new one where its process has ended. */
        fun loaded(): Link {
            val link = synchronized(stateLock) {
                if (closed) throw IOException(LET_GO)
                link?.takeUnless { it.isEnded } ?: openLink(path, settings).also { link = it }
            }
            link.awaitLoaded()
            return link
        }

        fun cancel() {
            synchronized(stateLock) { link }?.cancel()
        }

        fun close() {
            synchronized(stateLock) {
                closed = true
                link
            }?.run {
                close()
                awaitGone()
            }
        }
    }

    private class Call(val listener: SidecarLocalInferenceListener) {
        val done = CompletableFuture<Unit>()
    }

    private inner class Link(path: String, settings: String) {
        private val loading = CompletableFuture<Unit>()
        private val stateLock = Any()

        // the first is the one that runs: a new one can come before the last one's DONE
        private val calls = ArrayDeque<Call>()
        private var ended = false
        private val gone = CountDownLatch(1)
        private val pipe = connect(::received, ::ended)

        init {
            pipe.send(LocalModelFrame.PATH, path)
            pipe.send(LocalModelFrame.LOAD, settings)
        }

        val isEnded: Boolean get() = synchronized(stateLock) { ended }

        fun awaitLoaded() = await(loading, LOAD_MINUTES)

        fun generate(request: String, listener: SidecarLocalInferenceListener) {
            val call = Call(listener)
            synchronized(stateLock) {
                if (ended) throw IOException(LOST)
                calls.add(call)
                pipe.send(LocalModelFrame.GENERATE, request)
            }
            await(call.done)
        }

        fun cancel() = pipe.send(LocalModelFrame.CANCEL)

        fun close() = pipe.close()

        /** Whether its process has ended, which the end of the pipe says: a process frees its memory before that. */
        fun awaitGone(): Boolean = gone.await(GONE_SECONDS, TimeUnit.SECONDS)

        private fun received(kind: Int, bytes: ByteArray) {
            when (kind) {
                LocalModelFrame.LOADED -> loading.complete(Unit)
                LocalModelFrame.REFUSED -> loading.completeExceptionally(IOException(String(bytes)))
                LocalModelFrame.EVENT -> synchronized(stateLock) { calls.firstOrNull() }?.listener?.onEvent(String(bytes))
                LocalModelFrame.DONE -> {
                    val call = synchronized(stateLock) { calls.removeFirstOrNull() } ?: return
                    val failure = String(bytes)
                    if (failure.isEmpty()) call.done.complete(Unit) else call.done.completeExceptionally(IOException(failure))
                }
            }
        }

        private fun ended() {
            val left = synchronized(stateLock) {
                ended = true
                calls.toList().also { calls.clear() }
            }
            loading.completeExceptionally(IOException(LOST))
            left.forEach { it.done.completeExceptionally(IOException(LOST)) }
            gone.countDown()
        }
    }

    // the failure itself, which is what the sdk reads
    private fun await(future: CompletableFuture<Unit>, minutes: Long? = null) {
        try {
            if (minutes == null) future.get() else future.get(minutes, TimeUnit.MINUTES)
        } catch (failure: ExecutionException) {
            throw failure.cause ?: failure
        }
    }

    private companion object {
        const val LET_GO = "the model was let go"
        const val IN_USE = "the phone runs another model"
        const val LOST = "the process of the model's engine ended"

        // as long as a computer's engine may take (sidecar's EngineLoadTimeout)
        const val LOAD_MINUTES = 5L
        const val GONE_SECONDS = 5L
    }
}
