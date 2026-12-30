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
 *
 * A start the app has withdrawn meanwhile (vpnStartStillWanted) is promoted and
 * stopped the same way, and not handed back.
 */
internal fun answerStartWhileStopping(
    promote: () -> Unit,
    leaveForeground: () -> Unit,
    stopForThisStart: () -> Unit,
    /**
     * the command asks for the VPN, and the app still wants it; a stop is
     * already being carried out. Asked last: it reads the device, and the
     * promotion must not wait for that
     */
    startWanted: () -> Boolean,
    handBack: () -> Unit,
): Throwable? {
    val failure = runCatching(promote).exceptionOrNull()
    leaveForeground()
    stopForThisStart()
    if (startWanted()) handBack()
    return failure
}

/**
 * Whether a start that ran no service is still wanted when the stopping service
 * answers it. A disconnect withdraws the app's start before Android delivers it
 * (stopVpnService): handed back then, it would leave a start request behind
 * that nobody asks for, and the main screen's next start would act on it.
 */
internal fun vpnStartStillWanted(
    /** the app's own start, neither answered nor withdrawn; also one for a connect the device does not hold yet */
    startPending: Boolean,
    /** the retry's rule (vpnServiceStartRetryEligible), for a start the system made */
    vpnRequired: Boolean,
): Boolean = startPending || vpnRequired
