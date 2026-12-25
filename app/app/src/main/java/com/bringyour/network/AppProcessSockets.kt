package com.bringyour.network

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.RemoteException

/**
 * Opens sockets to [service], a service of the app's in a process of its own, which takes its ends with [appProcessBinder].
 * The process is bound while a socket is open, and ends after the last one closes. Any thread.
 */
internal class AppProcessSockets(context: Context, private val service: Class<out Service>, private val name: String) {
    private class Offer(val theirs: ParcelFileDescriptor, val extras: Bundle)

    private val context = context.applicationContext
    private val stateLock = Any()
    private var messenger: Messenger? = null
    private var bound = false
    private var openCount = 0

    // opened, but the service hasn't been told yet
    private val waiting = ArrayDeque<Offer>()

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            synchronized(stateLock) {
                messenger = Messenger(binder)
                handOver()
            }
        }

        // its process ended: each socket sees that by itself, and Android starts the process again for the next
        override fun onServiceDisconnected(name: ComponentName) {
            synchronized(stateLock) {
                messenger = null
            }
        }
    }

    /** See [AppProcessSocket]; the service gets [extras] with its end. What is sent before the service has it waits. */
    fun open(extras: Bundle, received: (kind: Int, bytes: ByteArray) -> Unit, ended: () -> Unit): AppProcessSocket {
        val (own, theirs) = ParcelFileDescriptor.createReliableSocketPair()
        val offer = Offer(theirs, extras)
        synchronized(stateLock) {
            openCount += 1
            waiting.add(offer)
            handOver()
            if (!bound) {
                bound = context.bindService(Intent(context, service), connection, Context.BIND_AUTO_CREATE)
                if (!bound) {
                    waiting.forEach { it.theirs.close() }
                    waiting.clear()
                }
            }
        }
        return AppProcessSocket(own, name, received, ended = {
            closed(offer)
            ended()
        })
    }

    // Holds stateLock.
    private fun handOver() {
        val messenger = messenger ?: return
        while (waiting.isNotEmpty()) {
            val offer = waiting.removeFirst()
            val message = Message.obtain(null, OPEN)
            message.data = Bundle(offer.extras).apply { putParcelable(DESCRIPTOR, offer.theirs) }
            try {
                messenger.send(message)
            } catch (_: RemoteException) {
                // the process has just ended: closing the only copy of its end says so
            }
            offer.theirs.close()
        }
    }

    private fun closed(offer: Offer) {
        synchronized(stateLock) {
            openCount -= 1
            if (waiting.remove(offer)) {
                offer.theirs.close()
            }
            if (openCount == 0 && bound) {
                bound = false
                messenger = null
                context.unbindService(connection)
            }
        }
    }
}

/** What such a service answers a bind with: [opened] gets its end of each socket and the extras, on the main thread. */
internal fun appProcessBinder(opened: (descriptor: ParcelFileDescriptor, extras: Bundle) -> Unit): IBinder =
    Messenger(Handler(Looper.getMainLooper()) { message ->
        if (message.what == OPEN) {
            val extras = message.data
            extras.classLoader = ParcelFileDescriptor::class.java.classLoader
            @Suppress("DEPRECATION")
            extras.getParcelable<ParcelFileDescriptor>(DESCRIPTOR)?.let { opened(it, extras) }
        }
        true
    }).binder

private const val OPEN = 1
private const val DESCRIPTOR = "descriptor"
