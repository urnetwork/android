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
 * Opens pipes to [service], a service of the app's in a process of its own, which takes its ends with [appProcessBinder].
 * The process is bound while a pipe is open, and ends after the last one closes. Any thread.
 */
internal class AppProcessPipes(context: Context, private val service: Class<out Service>, private val name: String) {
    // the service's end: closed here once the service has it, or nobody would see that its process ended
    private class Offer(val input: ParcelFileDescriptor, val output: ParcelFileDescriptor, val extras: Bundle) {
        fun close() {
            input.close()
            output.close()
        }
    }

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

        // its process ended: each pipe sees that by itself, and Android starts the process again for the next
        override fun onServiceDisconnected(name: ComponentName) {
            synchronized(stateLock) {
                messenger = null
            }
        }
    }

    /** See [AppProcessPipe]; the service gets [extras] with its end. What is sent before the service has it waits. */
    fun open(extras: Bundle, received: (kind: Int, bytes: ByteArray) -> Unit, ended: () -> Unit): AppProcessEnd {
        val (input, theirOutput) = ParcelFileDescriptor.createPipe()
        val (theirInput, output) = ParcelFileDescriptor.createPipe()
        val offer = Offer(theirInput, theirOutput, extras)
        synchronized(stateLock) {
            openCount += 1
            waiting.add(offer)
            handOver()
            if (!bound) {
                bound = context.bindService(Intent(context, service), connection, Context.BIND_AUTO_CREATE)
                if (!bound) {
                    waiting.forEach { it.close() }
                    waiting.clear()
                }
            }
        }
        val pipe = AppProcessPipe(input, output, name, received, ended = {
            closed(offer)
            ended()
        })
        return object : AppProcessEnd by pipe {
            override fun close() {
                pipe.close()
                synchronized(stateLock) { giveUp(offer) }
            }
        }
    }

    // Holds stateLock.
    private fun handOver() {
        val messenger = messenger ?: return
        while (waiting.isNotEmpty()) {
            val offer = waiting.removeFirst()
            val message = Message.obtain(null, OPEN)
            message.data = Bundle(offer.extras).apply {
                putParcelable(INPUT, offer.input)
                putParcelable(OUTPUT, offer.output)
            }
            try {
                messenger.send(message)
            } catch (_: RemoteException) {
                // the process has just ended: closing the only copies of its end says so
            }
            offer.close()
        }
    }

    // Where the service hasn't got its end yet, nobody else will close it. Holds stateLock.
    private fun giveUp(offer: Offer) {
        if (waiting.remove(offer)) {
            offer.close()
        }
    }

    private fun closed(offer: Offer) {
        synchronized(stateLock) {
            openCount -= 1
            giveUp(offer)
            if (openCount == 0 && bound) {
                bound = false
                messenger = null
                context.unbindService(connection)
            }
        }
    }
}

/** What such a service answers a bind with: [opened] gets its end of each pipe and the extras, on the main thread. */
internal fun appProcessBinder(opened: (input: ParcelFileDescriptor, output: ParcelFileDescriptor, extras: Bundle) -> Unit): IBinder =
    Messenger(Handler(Looper.getMainLooper()) { message ->
        if (message.what == OPEN) {
            val extras = message.data
            extras.classLoader = ParcelFileDescriptor::class.java.classLoader
            @Suppress("DEPRECATION")
            val input = extras.getParcelable<ParcelFileDescriptor>(INPUT)
            @Suppress("DEPRECATION")
            val output = extras.getParcelable<ParcelFileDescriptor>(OUTPUT)
            if (input != null && output != null) opened(input, output, extras)
        }
        true
    }).binder

private const val OPEN = 1
private const val INPUT = "input"
private const val OUTPUT = "output"
