package com.bringyour.network.localmodel

import com.bringyour.network.AppProcessEnd
import com.bringyour.sdk.SidecarLocalInferenceHost
import com.bringyour.sdk.SidecarLocalInferenceListener
import java.util.concurrent.Executors

/**
 * The engine's end of one pipe: one model of [openEngine]'s, its requests answered in order. See [LocalModelEngine]. Nothing
 * unloads the model: once the app's end has closed, [endProcess] ends the process, and the model's memory goes with it, also
 * in the middle of an answer.
 */
internal class LocalModelServer(
    connect: LocalModelConnect,
    private val endProcess: () -> Unit,
    private val openEngine: () -> SidecarLocalInferenceHost,
) {
    private class Loaded(val engine: SidecarLocalInferenceHost, val handle: Long)

    private val worker = Executors.newSingleThreadExecutor()

    @Volatile
    private var loaded: Loaded? = null

    // on the pipe's reader
    private var path = ""
    private val pipe: AppProcessEnd by lazy { connect(::received, endProcess) }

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
            LocalModelFrame.CANCEL -> loaded?.let { it.engine.cancel(it.handle) }
        }
    }

    private fun load(path: String, settings: String) {
        try {
            loaded = openEngine().let { Loaded(it, it.load(path, settings)) }
            pipe.send(LocalModelFrame.LOADED)
        } catch (failure: Exception) {
            pipe.send(LocalModelFrame.REFUSED, words(failure))
        }
    }

    private fun generate(request: String) {
        val failure = try {
            val model = checkNotNull(loaded) { "no model is loaded" }
            model.engine.generate(model.handle, request, SidecarLocalInferenceListener { pipe.send(LocalModelFrame.EVENT, it) })
            ""
        } catch (failure: Exception) {
            words(failure)
        }
        pipe.send(LocalModelFrame.DONE, failure)
    }

    // never empty: an empty DONE is an answer that ran
    private fun words(failure: Exception): String = failure.message?.ifEmpty { null } ?: failure.javaClass.simpleName
}
