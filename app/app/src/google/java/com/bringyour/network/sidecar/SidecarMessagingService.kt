package com.bringyour.network.sidecar

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * The play flavor's FCM messages (ANDROID-UI.md L26). A new token is told to
 * the push token source's watchers ([SidecarPushTokenEvents.fcm]), which ask
 * Firebase for it again and post it through the app's open Sidecar; the token
 * this call carries is not kept, logged or passed on. A data message of
 * §18.7's wake form ({"t": class, "v": version}) becomes a wake's work
 * ([SidecarWakeWorker]), whose window outlasts this call. Without the owner's
 * Firebase project in the build nothing is handed on (SidecarPushSupport.kt).
 */
class SidecarMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        if (SidecarFirebaseProject.fromBuildConfig() == null) {
            return
        }
        SidecarPushTokenEvents.fcm.changed()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val queued = sidecarVendorMessage(SidecarFirebaseProject.fromBuildConfig(), message.data) { data ->
            SidecarWakeWorker.enqueue(applicationContext, data)
        }
        Log.i(TAG, "[push]vendor message: ${if (queued) "wake queued" else "dropped"}")
    }

    private companion object {
        const val TAG = "SidecarMessagingService"
    }
}

/**
 * Hands a vendor data message to a wake's work ([enqueue]), only with the
 * owner's project in the build and only in §18.7's wake form; whether it did.
 */
internal fun sidecarVendorMessage(
    project: SidecarFirebaseProject?,
    data: Map<String, String>,
    enqueue: (Map<String, String>) -> Boolean,
): Boolean {
    if (project == null || classifyWake(data) == null) {
        return false
    }
    return enqueue(data)
}
