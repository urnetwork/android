package com.bringyour.network.acceptance

/**
 * The connect storm launch: a private debug hosted H1 session that the runner
 * drives through tunnel starts, restarts, reconnects and FreeMemory under load
 * while a separate fast sampler records Go memory. The scoped qualification
 * never enables it, so its command set stays exact.
 */
internal const val CONNECT_STORM_ARGUMENT = "connectStorm"

/** The storm sampler period: four runtime reads a second. */
internal const val STORM_SAMPLE_INTERVAL_MILLIS = 250L

/** Absent is off; only "1" with the unscoped hosted H1 policy in a debug build opts in. */
internal fun physicalConnectStormRequested(argument: String?, policy: String, privateDebug: Boolean): Boolean {
    require(argument == null || argument == "1") { "invalid connect storm option" }
    if (argument == null) return false
    require(policy == HOSTED_H1_POLICY) { "connect storm requires the unscoped hosted H1 policy" }
    check(privateDebug) { "connect storm requires a private debug build" }
    return true
}

/** The storm verbs exist only in a session that opted in at launch. */
internal fun requirePhysicalConnectStormCommand(connectStorm: Boolean, verb: String, argument: String) {
    when (verb) {
        "storm-sampler" -> require(connectStorm && (argument == "start" || argument == "stop")) {
            "storm sampler requires the connect storm launch"
        }
        "storm-reconnect" -> require(connectStorm && argument.isEmpty()) {
            "storm reconnect requires the connect storm launch"
        }
        PHYSICAL_LINK_HTTPS_VERB -> require(connectStorm && argument.isEmpty()) {
            "link https requires the connect storm launch"
        }
    }
}

/** One start and one stop per session; a second start would mix two streams. */
internal class PhysicalStormSamplerState {
    private var started = false
    private var stopped = false

    @Synchronized
    fun start() {
        check(!started) { "storm sampler already started" }
        started = true
    }

    @Synchronized
    fun stop(): Boolean {
        check(started && !stopped) { "storm sampler is not running" }
        stopped = true
        return true
    }

    /** True while a started sampler still needs its stop, as finish requires. */
    @Synchronized
    fun running(): Boolean = started && !stopped
}
