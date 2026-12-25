package com.bringyour.network

import android.os.ParcelFileDescriptor
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/** What a holder does with its end of an [AppProcessPipe]. Any thread, and both return at once. */
internal interface AppProcessEnd {
    fun send(kind: Int, bytes: ByteArray)

    /** Ends both ends once what was sent before has gone out. */
    fun close()
}

/**
 * One end of the way between the app and a process of its own beside it (AppProcessPipes): frames of a kind, a length and
 * bytes, in order, both ways. It is two pipes in memory, one for each direction, without a name or an address that another
 * program could find: no socket, port or file joins a Go app to its app (sidecar DESIGN-COMPUTE.md section 58). Binder
 * carries at most a megabyte at a time, and a Go app's file is larger.
 *
 * [send] and [close] return at once, on any thread: a writer of its own sends, so nobody waits for the other process.
 * [received] and then, once, [ended] run on the reader's thread. Each end closes its own writing side, after [ended] at the
 * latest, and ends when the other's is closed, by [close] or with its process.
 */
internal class AppProcessPipe(
    private val input: ParcelFileDescriptor,
    private val output: ParcelFileDescriptor,
    name: String,
    private val received: (kind: Int, bytes: ByteArray) -> Unit,
    private val ended: () -> Unit,
) : AppProcessEnd {
    private class Frame(val kind: Int, val bytes: ByteArray)

    private val frames = LinkedBlockingQueue<Frame>()

    init {
        thread(name = "$name-out", isDaemon = true) { write() }
        thread(name = "$name-in", isDaemon = true) {
            read()
            try {
                ended()
            } finally {
                frames.put(END)
            }
        }
    }

    override fun send(kind: Int, bytes: ByteArray) {
        frames.put(Frame(kind, bytes))
    }

    override fun close() {
        frames.put(END)
    }

    private fun write() {
        try {
            DataOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(output).buffered()).use { output ->
                while (true) {
                    val frame = frames.take()
                    if (frame === END) {
                        break
                    }
                    output.writeInt(frame.kind)
                    output.writeInt(frame.bytes.size)
                    output.write(frame.bytes)
                    if (frames.isEmpty()) {
                        output.flush()
                    }
                }
            }
        } catch (_: IOException) {
            // the other end is gone; the reader sees it too
        }
    }

    private fun read() {
        try {
            DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(input).buffered()).use { input ->
                while (true) {
                    val kind = input.readInt()
                    val byteCount = input.readInt()
                    if (byteCount < 0 || MAX_FRAME_BYTE_COUNT < byteCount) {
                        break
                    }
                    received(kind, ByteArray(byteCount).also(input::readFully))
                }
            }
        } catch (_: IOException) {
            // the other end is closed
        }
    }

    companion object {
        private val END = Frame(0, ByteArray(0))
        private const val MAX_FRAME_BYTE_COUNT = 128 * 1024 * 1024
    }
}
