package com.bringyour.network.ui.settings.devices

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** One inventory read of the native reader: its opaque handle and the rows copied from it on the worker. */
internal class OtherDeviceOffer(val handle: Any, val rows: List<MemberDevice>)

/**
 * The SDK's actor-bound reader (SidecarOtherDeviceReader) as the adapter uses it. Every call runs on the read worker
 * and may block; a null answer is a withheld read. The JVM tests give a fake, since the gomobile classes load the
 * native library as they initialize.
 */
internal interface OtherDeviceNative {
    /** The acting device of this opening, null once the opening is gone. */
    val actingId: String?
    /** False once the native opening ended for good. */
    val isActive: Boolean
    fun devices(): OtherDeviceOffer?
    fun preview(offer: OtherDeviceOffer, targetId: String, reason: String, lostAtMillis: Long, sinceN: Long): DevicePreview?
    /** Calls [ended] once when the native opening ends, possibly on a Go thread, already ended included. */
    fun onEnded(ended: () -> Unit): AutoCloseable
    fun close()
}

/**
 * An [OtherDeviceReader] over one native opening, for the sign-in, network, member and acting device it was opened
 * for. [owner] is the opening session as the app sees it (gate, host, the same Sidecar, the same sign-in and observed
 * enrollment), checked before and after every worker read; [verified] the worker's stored sign-in check. Any failed
 * check, the native invalidation or [end] makes it inactive for good, and its answers are dropped. It forwards only the
 * exact offered non-self row of its latest inventory to a preview.
 */
internal class ActorBoundOtherDeviceReader private constructor(
    private val native: OtherDeviceNative,
    override val thisDeviceId: String,
    private val owner: () -> Boolean,
    private val verified: () -> Boolean,
    private val worker: CoroutineContext,
) : OtherDeviceReader() {
    private val mutableActive = MutableStateFlow(true)
    override val active: StateFlow<Boolean> = mutableActive.asStateFlow()
    private val stateLock = Any()
    private var offer: OtherDeviceOffer? = null
    private var offered: List<MemberDevice> = emptyList()
    private var ending: AutoCloseable? = null

    companion object {
        /**
         * Adopts an opened native reader when its acting device is the one the app expects; closes it otherwise. Call
         * on the worker.
         */
        fun adopt(
            native: OtherDeviceNative, expectedSidecarId: String, owner: () -> Boolean, verified: () -> Boolean,
            worker: CoroutineContext,
        ): ActorBoundOtherDeviceReader? {
            val acting = native.actingId
            if (acting == null || acting != expectedSidecarId || !native.isActive || !owner() || !verified()) {
                native.close()
                return null
            }
            val reader = ActorBoundOtherDeviceReader(native, acting, owner, verified, worker)
            val ending = native.onEnded { reader.end() }
            synchronized(reader.stateLock) { reader.ending = ending }
            if (!reader.current) ending.close()
            return reader
        }
    }

    /** Ends this opening for good: the native reader closes and [active] publishes false. */
    fun end() {
        mutableActive.value = false
        val closing = synchronized(stateLock) {
            offer = null
            offered = emptyList()
            ending.also { ending = null }
        }
        runCatching { native.close() }
        runCatching { closing?.close() }
    }

    /** Checks the opening session without a native read, ending the reader once it changed. For the main thread. */
    fun sessionCurrent(): Boolean {
        if (mutableActive.value && owner()) return true
        end()
        return false
    }

    private fun opening(): Boolean {
        if (mutableActive.value && owner() && native.isActive && verified() && mutableActive.value) return true
        end()
        return false
    }

    override suspend fun devices(): List<MemberDevice>? = withContext(worker) {
        if (!opening()) return@withContext null
        val read = native.devices()
        if (read == null || !opening()) return@withContext null
        synchronized(stateLock) {
            if (!mutableActive.value) return@withContext null
            offer = read
            offered = read.rows
        }
        read.rows
    }

    override suspend fun preview(target: MemberDevice, loss: DeviceLoss): DevicePreview? = withContext(worker) {
        if (!loss.valid() || target.thisDevice || target.id == thisDeviceId) return@withContext null
        val read = synchronized(stateLock) { offer?.takeIf { offered.any { it === target } } } ?: return@withContext null
        if (!opening()) return@withContext null
        val answer = native.preview(read, target.id, loss.reason.wireName, loss.lostAtMillis, loss.sinceN)
        if (answer == null || !opening()) return@withContext null
        synchronized(stateLock) { if (offer !== read) return@withContext null }
        answer
    }
}
