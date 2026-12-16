package com.bringyour.network

import com.bringyour.sdk.PhysicalFootprintSource
import com.bringyour.sdk.Sdk

/**
 * The footprint the debug v4 iOS surrogate's memory brake samples, four times a
 * second, in place of the iOS extension's phys_footprint (ios-memory-audit-v4,
 * MainApplication.IOS_MEMORY_POLICY). Only that debug profile installs it.
 *
 * The brake's thresholds (engage at 42 MiB, release at 38) are sized against
 * the extension's process, which is the Go runtime and a few MiB of native code
 * beside it, so its phys_footprint is mostly the Go runtime's resident memory.
 * This app's process also holds ART's heap, the UI and the test
 * instrumentation: its total PSS read 384-420 MiB in the 2026-12-15 storm
 * receipts, and Go (30-35 MiB) and the native heap (25-33 MiB) alone already
 * pass 42 MiB in every sample. A whole-process count (Debug.MemoryInfo total
 * PSS, /proc/self/status RssAnon) would hold the brake engaged for the whole
 * session, a permanently halved transfer root rather than the iOS policy. Total
 * PSS also walks smaps, too slow at 4 Hz, and counts clean file pages that
 * phys_footprint leaves out.
 *
 * So the stand-in is the part of this process that is the extension's: the Go
 * runtime's mapped memory less the heap it has released
 * (Sdk.getTotalRuntimeByteCount: runtime/metrics, no stop of the world, a few
 * microseconds). On Android the runtime releases with MADV_DONTNEED, so this
 * tracks the resident size of Go's own mappings. It leaves out the extension's
 * non-Go native memory, so this brake engages a few MiB of Go memory later than
 * the extension's would: the surrogate understates the brake rather than
 * overstating it.
 */
internal object IosSurrogateFootprintSource : PhysicalFootprintSource {
    override fun physicalFootprintByteCount(): Long = Sdk.getTotalRuntimeByteCount()
}
