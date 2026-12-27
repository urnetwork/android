package com.bringyour.network.goapp

import android.content.Context
import android.os.Bundle
import com.bringyour.network.AppProcessPipes

/**
 * Opens web engines for Go apps, in their own process (GoAppEngineService; sidecar DESIGN-COMPUTE.md section 58, CO-194). The
 * process is bound while an engine is open, and ends after the last one closes. Any thread.
 */
class GoAppEngines(context: Context) {

    /** What comes from an engine, in order, on a thread of its own. Nothing comes after [ended]. */
    interface Listener {
        fun received(message: ByteArray)

        /** The engine is gone: a word of [GoAppEngineEnd]. */
        fun ended(reason: String)
    }

    /** One open engine. Messages that are sent before its page is ready wait for it. */
    interface Engine {
        fun send(message: ByteArray)

        fun close()
    }

    private val pipes = AppProcessPipes(context, GoAppEngineService::class.java, "goapp")

    /**
     * Opens an engine that loads [page], the sdk's. Only one that is opened to build gets the [toolchain]'s files: the
     * app's own, or with a [pack] those of that download.
     */
    fun open(page: ByteArray, toolchain: Boolean, pack: String, listener: Listener): Engine {
        val engine = OpenEngine(toolchain, pack, listener)
        engine.pipe.send(GoAppFrame.PAGE, page)
        return engine
    }

    private inner class OpenEngine(toolchain: Boolean, pack: String, private val listener: Listener) : Engine {
        @Volatile
        private var closing = false

        // both on the pipe's reader
        private var reason = GoAppEngineEnd.LOST

        val pipe = pipes.open(
            Bundle().apply {
                putBoolean(GoAppEngineService.TOOLCHAIN, toolchain)
                putString(GoAppEngineService.PACK, pack)
            },
            received = { kind, bytes ->
                if (kind == GoAppFrame.MESSAGE && !closing) {
                    listener.received(bytes)
                } else if (kind == GoAppFrame.ENDED) {
                    reason = String(bytes)
                }
            },
            ended = {
                listener.ended(if (closing) GoAppEngineEnd.CLOSED else reason)
            },
        )

        override fun send(message: ByteArray) = pipe.send(GoAppFrame.MESSAGE, message)

        override fun close() {
            closing = true
            pipe.close()
        }
    }
}
