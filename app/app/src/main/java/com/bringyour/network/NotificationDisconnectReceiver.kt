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
        // this tap it runs once the startup has restored the device, the
        // broadcast held until then, without holding the main thread
        // (MainApplication's applicationStartup)
        val pending = goAsync()
        app.whenApplicationStateReady(null) {
            try {
                app.disconnectVpnConnection("notification")
            } finally {
                pending.finish()
            }
        }
    }
}
