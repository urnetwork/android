package com.bringyour.network

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Private PendingIntent target for the foreground notification's Disconnect action. */
class NotificationDisconnectReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_DISCONNECT = "com.bringyour.network.action.NOTIFICATION_DISCONNECT"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DISCONNECT) return
        val app = context.applicationContext as? MainApplication ?: return
        // before the user unlocks there is no state to wait for
        if (!app.isCredentialStorageUnlocked()) {
            app.disconnectVpnConnection("notification")
            return
        }
        // the disconnect acts on the device: in a process just started for
        // this tap it runs once the startup has restored the device, without
        // holding the main thread (MainApplication's applicationStartup). The
        // broadcast is held until then, but never past its bound
        // (BroadcastHold): the startup can outlast a broadcast's deadline
        // (crash cause A20), and the disconnect then runs after the release.
        val pending = goAsync()
        app.whenApplicationStateReadyForBroadcast(release = { pending.finish() }) {
            app.disconnectVpnConnection("notification")
        }
    }
}
