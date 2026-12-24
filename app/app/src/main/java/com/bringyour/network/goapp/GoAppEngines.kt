package com.bringyour.network.goapp

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.RemoteException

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

    private val context = context.applicationContext
    private val stateLock = Any()
    private var service: Messenger? = null
    private var bound = false

    // opened, but the service hasn't been told yet
    private val waiting = ArrayDeque<OpenEngine>()
    private val engines = HashSet<OpenEngine>()

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            synchronized(stateLock) {
                service = Messenger(binder)
                while (waiting.isNotEmpty()) {
                    offer(waiting.removeFirst())
                }
            }
        }

        // its process ended: each engine sees that on its socket, and Android starts the process again for the next
        override fun onServiceDisconnected(name: ComponentName) {
            synchronized(stateLock) {
                service = null
            }
        }
    }

    /**
     * Opens an engine that loads [page], the sdk's. Only one that is opened to build gets the [toolchain]'s files.
     */
    fun open(page: ByteArray, toolchain: Boolean, listener: Listener): Engine {
        val (own, theirs) = ParcelFileDescriptor.createReliableSocketPair()
        val engine = OpenEngine(own, theirs, toolchain, listener)
        engine.socket.send(GoAppSocket.PAGE, page)
        synchronized(stateLock) {
            engines.add(engine)
            if (service == null) {
                waiting.add(engine)
            } else {
                offer(engine)
            }
            if (!bound) {
                bound = context.bindService(Intent(context, GoAppEngineService::class.java), connection, Context.BIND_AUTO_CREATE)
                if (!bound) {
                    waiting.clear()
                    theirs.close()
                }
            }
        }
        return engine
    }

    // Hands the engine's end of the socket over. Holds stateLock.
    private fun offer(engine: OpenEngine) {
        val message = Message.obtain(null, GoAppEngineService.OPEN)
        message.data = Bundle().apply {
            putParcelable(GoAppEngineService.DESCRIPTOR, engine.theirs)
            putBoolean(GoAppEngineService.TOOLCHAIN, engine.toolchain)
        }
        try {
            service?.send(message)
        } catch (_: RemoteException) {
            // the process has just ended: closing the only copy of the engine's end says so
        }
        engine.theirs.close()
    }

    private fun closed(engine: OpenEngine) {
        synchronized(stateLock) {
            engines.remove(engine)
            if (waiting.remove(engine)) {
                engine.theirs.close()
            }
            if (engines.isEmpty() && bound) {
                bound = false
                service = null
                context.unbindService(connection)
            }
        }
    }

    private inner class OpenEngine(
        own: ParcelFileDescriptor,
        val theirs: ParcelFileDescriptor,
        val toolchain: Boolean,
        private val listener: Listener,
    ) : Engine {
        @Volatile
        private var closing = false

        // both on the socket's reader
        private var reason = GoAppEngineEnd.LOST

        val socket = GoAppSocket(
            own,
            "goapp",
            received = { kind, bytes ->
                if (kind == GoAppSocket.MESSAGE && !closing) {
                    listener.received(bytes)
                } else if (kind == GoAppSocket.ENDED) {
                    reason = String(bytes)
                }
            },
            ended = {
                closed(this)
                listener.ended(if (closing) GoAppEngineEnd.CLOSED else reason)
            },
        )

        override fun send(message: ByteArray) = socket.send(GoAppSocket.MESSAGE, message)

        override fun close() {
            closing = true
            socket.close()
        }
    }
}
