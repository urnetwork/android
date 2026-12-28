package com.bringyour.network

/**
 * Answers a start that reaches the VPN service while it is stopping.
 *
 * The system holds a VPN service with a binding of its own from establish()
 * until the tunnel's interface is gone, so a service that stopped itself lives
 * on for a moment. A start made in that moment goes to the same instance:
 * Android calls onStartCommand, not onCreate, where the service promotes. The
 * start owes its promotion all the same (Context.startForegroundService), and
 * Android ends the app without it. The stopping instance has given its tunnel
 * up, so it does not take the start: it promotes, leaves the foreground again,
 * stops for this start too, and hands the start back, for the next instance.
 *
 * The promotion comes first: a service that stops while it owes one ends the
 * app as well. A promotion that fails still stops the service and hands the
 * start back; it is returned for the log.
 */
internal fun answerStartWhileStopping(
    /** the command asks for the VPN; a stop is already being carried out */
    startRequested: Boolean,
    promote: () -> Unit,
    leaveForeground: () -> Unit,
    stopForThisStart: () -> Unit,
    handBack: () -> Unit,
): Throwable? {
    val failure = runCatching(promote).exceptionOrNull()
    leaveForeground()
    stopForThisStart()
    if (startRequested) handBack()
    return failure
}
