package com.bringyour.network

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/** What either end of an [AppProcessSocket] does with it. Any thread, and both return at once. */
internal interface AppProcessPipe {
    fun send(kind: Int, bytes: ByteArray)

    /** Ends the socket once what was sent before has gone out. */
    fun close()
}

/**
 * One end of the socket between the app and a process of its own beside it (AppProcessSockets): frames of a kind, a length
 * and bytes, in order, both ways. Binder carries at most a megabyte at a time, and a Go app's file is larger.
 *
 * [send] and [close] return at once, on any thread: a writer of its own sends, so nobody waits for the other process.
 * [received] and then, once, [ended] run on the reader's thread. The other end's process ending ends this end too.
 */
internal class AppProcessSocket(
    private val descriptor: ParcelFileDescriptor,
    name: String,
    private val received: (kind: Int, bytes: ByteArray) -> Unit,
    private val ended: () -> Unit,
) : AppProcessPipe {
    private class Frame(val kind: Int, val bytes: ByteArray)

    private val frames = LinkedBlockingQueue<Frame>()

    init {
        val writer = thread(name = "$name-out", isDaemon = true) { write() }
        thread(name = "$name-in", isDaemon = true) {
            read()
            frames.put(END)
            writer.join()
            descriptor.close()
            ended()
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
            val output = DataOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(descriptor.dup()).buffered())
            output.use {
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
        // the reader may be waiting for the other end, and closing alone doesn't wake it
        try {
            Os.shutdown(descriptor.fileDescriptor, OsConstants.SHUT_RDWR)
        } catch (_: ErrnoException) {
        }
    }

    private fun read() {
        try {
            val input = DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(descriptor.dup()).buffered())
            input.use {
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
            // the end of the socket
        }
    }

    companion object {
        private val END = Frame(0, ByteArray(0))
        private const val MAX_FRAME_BYTE_COUNT = 128 * 1024 * 1024
    }
}
