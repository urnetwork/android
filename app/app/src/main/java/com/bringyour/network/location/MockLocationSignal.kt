package com.bringyour.network.location

// The guard around each setup signal the mock location engine reads from the
// framework (MockLocationEligibility.kt). Pure, with no Android dependencies,
// so it is testable on the JVM.
//
// Vendor builds break the framework under these reads. A Galaxy S23 FE on
// Android 16 throws NoSuchMethodError from inside
// LocationManager.isLocationEnabled (factury crash C17). That is an Error, not
// an Exception, thrown on the controller's own thread, and it killed the
// process at start. So every read catches Throwable.
//
// The reads are tried in order, and the first that returns answers. A read
// that throws is reported to `onFailure` and the next one is tried. When every
// read throws, the signal reads false, i.e. not set up: mock location does not
// arm, and the guide asks for the step.
fun readMockLocationSignal(
    reads: List<() -> Boolean>,
    onFailure: (Throwable) -> Unit,
): Boolean {
    for (read in reads) {
        try {
            return read()
        } catch (e: Throwable) {
            onFailure(e)
        }
    }
    return false
}
