package com.bringyour.network.localmodel

import com.bringyour.network.AppProcessPipe
import com.bringyour.sdk.SidecarLocalInferenceHost
import com.bringyour.sdk.SidecarLocalInferenceListener
import java.util.concurrent.Executors

/** The engine's end of one socket: one model of [openEngine]'s, its requests answered in order. See [LocalModelEngine]. */
internal class LocalModelServer(connect: LocalModelConnect, private val openEngine: () -> SidecarLocalInferenceHost) {
    private class Loaded(val engine: SidecarLocalInferenceHost, val handle: Long)

    private val worker = Executors.newSingleThreadExecutor()
    private val stateLock = Any()
    private var loaded: Loaded? = null
    private var ended = false

    // on the socket's reader
    private var path = ""
    private val pipe: AppProcessPipe by lazy { connect(::received, ::ended) }

    /** Begins to listen. */
    fun start() {
        pipe
    }

    private fun received(kind: Int, bytes: ByteArray) {
        val text = String(bytes)
        when (kind) {
            LocalModelFrame.PATH -> path = text
            LocalModelFrame.LOAD -> {
                val from = path
                worker.execute { load(from, text) }
            }
            LocalModelFrame.GENERATE -> worker.execute { generate(text) }
            // not in the line of requests: it stops the one that runs
            LocalModelFrame.CANCEL -> synchronized(stateLock) { loaded }?.let { it.engine.cancel(it.handle) }
        }
    }

    private fun load(path: String, settings: String) {
        val model = try {
            openEngine().let { Loaded(it, it.load(path, settings)) }
        } catch (failure: Exception) {
            pipe.send(LocalModelFrame.REFUSED, words(failure))
            return
        }
        val isKept = synchronized(stateLock) {
            if (!ended) loaded = model
            !ended
        }
        if (isKept) pipe.send(LocalModelFrame.LOADED) else model.engine.unload(model.handle)
    }

    private fun generate(request: String) {
        val failure = try {
            val model = checkNotNull(synchronized(stateLock) { loaded }) { "no model is loaded" }
            model.engine.generate(model.handle, request, SidecarLocalInferenceListener { pipe.send(LocalModelFrame.EVENT, it) })
            ""
        } catch (failure: Exception) {
            words(failure)
        }
        pipe.send(LocalModelFrame.DONE, failure)
    }

    private fun ended() {
        val model = synchronized(stateLock) {
            ended = true
            loaded.also { loaded = null }
        }
        worker.shutdown()
        model?.let { it.engine.unload(it.handle) }
    }

    // never empty: an empty DONE is an answer that ran
    private fun words(failure: Exception): String = failure.message?.ifEmpty { null } ?: failure.javaClass.simpleName
}
