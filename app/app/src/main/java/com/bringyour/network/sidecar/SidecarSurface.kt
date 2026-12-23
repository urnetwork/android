package com.bringyour.network.sidecar

/*
 * What a tab over the sidecar may do for each state of the host, in one place
 * for every tab. Plain functions, so the JVM tests cover every state.
 */

/** Whether the sidecar's calls can run: it is set up, online or off. */
fun sidecarSurfaceRuns(host: SidecarHostState): Boolean =
    host == SidecarHostState.Online || host is SidecarHostState.Offline

/**
 * Whether what a screen already holds may show: where the calls run, and over
 * a background, so the screen does not go blank on the way back. While another
 * person's sidecar starts, that is a screen with nothing yet. Every other state
 * hides it.
 */
fun sidecarSurfaceShows(host: SidecarHostState): Boolean = when (host) {
    SidecarHostState.Online,
    is SidecarHostState.Offline,
    SidecarHostState.Paused,
    SidecarHostState.Starting,
    SidecarHostState.StartingForAnother -> true
    else -> false
}

/**
 * Whether the person whose data a screen holds has left the device: a
 * sign-out, a sign-in of somebody else or of nobody it names, a removal from
 * the network, the gate closed. What the screen holds of them goes.
 */
fun sidecarSurfaceForgets(host: SidecarHostState): Boolean = when (host) {
    SidecarHostState.Off,
    SidecarHostState.NotSignedIn,
    SidecarHostState.StartingForAnother,
    SidecarHostState.Revoked -> true
    is SidecarHostState.Unenrolled -> host.reason == SidecarHostState.CORE_REASON_SESSION_ENDED
    is SidecarHostState.Unavailable -> host.code == SidecarHostState.UNAVAILABLE_PERSON_UNKNOWN
    else -> false
}
