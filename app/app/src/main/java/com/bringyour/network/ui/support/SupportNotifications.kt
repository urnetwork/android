package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the sdk says of an item support replied on or moved: its number and never a word of the reply. */
internal data class SupportNotification(val entry: String, val reply: Boolean)

/** Shows and withdraws the local notifications. Main thread. */
internal interface SupportNotifier {
    fun show(notification: SupportNotification)

    fun withdrawAll()
}

private val supportEntryPattern = Regex("^[1-9][0-9]{5,11}$")
private val notificationJson = Json { ignoreUnknownKeys = true }

@Serializable
private class NotificationJson(val entry: String = "", val kind: String = "")

/** The sdk's SupportNotification, null for one that names no item. */
internal fun supportNotificationOf(json: String): SupportNotification? = runCatching {
    val read = notificationJson.decodeFromString<NotificationJson>(json)
    if (supportEntryPattern.matches(read.entry)) SupportNotification(read.entry, reply = read.kind == "reply") else null
}.getOrNull()

/**
 * The local notification of a reply that comes while the conversation is off
 * the screen (DESIGN-COMPUTE §28.9), with the app open on another tab; in the
 * background a vendor wake's window shows them ([SupportWakeHandler]). The
 * tab's badge is the shell controller's. Main-thread confined.
 */
internal class SupportNotifications(private val notifier: SupportNotifier) {
    private var showing = false
    private var owner = ""

    /** Whether the conversation is on the screen. What it shows needs no notification. */
    fun setShowing(next: Boolean) {
        showing = next
        if (next) notifier.withdrawAll()
    }

    /** The state of the host: what was notified goes with the person it was for. */
    fun setHost(host: SidecarHostState) {
        if (sidecarSurfaceForgets(host)) setOwner("")
    }

    /** Whose Sidecar is open, by its id. */
    fun setOwner(next: String) {
        if (owner.isNotEmpty() && owner != next) notifier.withdrawAll()
        owner = next
    }

    fun take(notification: SupportNotification) {
        if (!showing) notifier.show(notification)
    }
}
