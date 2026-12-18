package com.bringyour.network

/**
 * Whether a quick connect surface's connect (the Quick Settings tile, a
 * launcher shortcut, a widget's button) still needs the user's consent to the
 * app's VPN, asked off the main thread.
 *
 * [prepare] is VpnService.prepare: a binder call to the system server that can
 * wait seconds on a busy one. QuickConnect asked it on the main thread, in the
 * tile's tap and the trampoline's request, after the app's own start and
 * consent had moved to the VPN start queue (Play Android vitals: the main
 * thread in IVpnManager.prepareVpn; factury crash/android A7, android
 * 09f974baf). It runs on that queue ([queue]), one at a time with the starts'
 * prepares and the tunnel's establishes, in the order asked, and its answer
 * reaches [onResult] on the main thread: NEEDS_CONSENT for a consent intent,
 * so the surface opens the app, whose start asks Android for the consent
 * (MainApplication.vpnRequestStart); APPLIED for none. A check that throws is
 * told to [onFailure] and answers NEEDS_CONSENT: the app's own start asks
 * again, and on the main thread the throw had ended the process. Every ask is
 * answered once: the shortcuts' trampoline finishes only on its answer.
 *
 * Main thread only.
 */
internal fun askQuickConnectConsent(
    queue: VpnStartQueue,
    prepare: () -> Any?,
    onFailure: (Throwable) -> Unit,
    onResult: (QuickConnect.Result) -> Unit,
) {
    queue.submit(work = prepare) { answer ->
        val result = answer.fold(
            onSuccess = { consentIntent ->
                if (consentIntent != null) QuickConnect.Result.NEEDS_CONSENT else QuickConnect.Result.APPLIED
            },
            onFailure = { e ->
                onFailure(e)
                QuickConnect.Result.NEEDS_CONSENT
            },
        )
        onResult(result)
    }
}
