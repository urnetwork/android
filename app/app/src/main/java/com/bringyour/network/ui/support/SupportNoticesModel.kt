package com.bringyour.network.ui.support

import com.bringyour.network.sidecar.SidecarHostState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the Support tab's badge and notifications ask of one open Sidecar (the sdk's Unread and AddNotificationListener). */
internal interface SupportNoticesController {
    // this sidecar's id: whose replies it counts
    val owner: String

    // the person's unread replies, null where they could not be read; answers
    // once, on any thread
    fun unread(answer: (Int?) -> Unit)

    // ends its listeners
    fun close()
}

/** What an open [SupportNoticesController] tells, on any thread. */
internal interface SupportNoticesListener {
    // support replied on an item, or moved it
    fun onNotification(notification: SupportNotification)

    // the conversation changed
    fun onUpdate()
}

/** Shows and withdraws the local notifications. Main thread. */
internal interface SupportNotifier {
    fun show(notification: SupportNotification)

    fun withdrawAll()
}

/**
 * The Support tab's badge, and the local notification of a reply that comes
 * while the conversation is off screen (DESIGN-COMPUTE §28.9). Main-thread
 * confined.
 *
 * It opens no conversation, since reading one marks it read: the count is the
 * sdk's, read as the sidecar opens, at each update and after each read of the
 * conversation, one read at a time. A notification is the app's own words
 * over an item's number, never a reply's text. The sidecar runs only while
 * the app is in the foreground (owner decision 197), so these come while the
 * app is open on another tab; with the app closed a vendor wake's window
 * shows them ([SupportWakeHandler]), once the play flavor has a push service.
 */
internal class SupportNoticesModel<S : Any>(
    private val openController: (sidecar: S, listener: SupportNoticesListener) -> SupportNoticesController,
    private val notifier: SupportNotifier,
    private val post: (() -> Unit) -> Unit,
) {
    private val unreadState = MutableStateFlow(0)

    /** The badge's count. */
    val unread: StateFlow<Int> = unreadState.asStateFlow()

    private var host: SidecarHostState = SidecarHostState.Off
    private var sidecar: S? = null
    private var showing = false
    private var closed = false

    private var controller: SupportNoticesController? = null
    private var openSidecar: S? = null
    private var generation = 0L
    private var owner = ""
    private var reading = false
    private var readAgain = false

    fun setHost(next: SidecarHostState) {
        host = next
        reconcile()
    }

    fun setSidecar(next: S?) {
        sidecar = next
        reconcile()
    }

    /** Whether the conversation is on screen. What it shows needs no notification. */
    fun setShowing(next: Boolean) {
        showing = next
        if (next) {
            notifier.withdrawAll()
        }
    }

    /** The conversation was read: the replies in it are no longer unread. */
    fun onRead() = readUnread()

    fun close() {
        if (closed) {
            return
        }
        closed = true
        closeController()
    }

    private fun reconcile() {
        if (closed) {
            return
        }
        val wanted = if (supportRuns(host)) sidecar else null
        if (wanted !== openSidecar) {
            closeController()
            if (wanted != null) {
                open(wanted)
            }
        }
        if (supportForgets(host)) {
            forget("")
        }
    }

    private fun open(next: S) {
        generation += 1
        val opened = generation
        val listener = object : SupportNoticesListener {
            override fun onNotification(notification: SupportNotification) =
                post { if (opened == generation) take(notification) }

            override fun onUpdate() = post { if (opened == generation) readUnread() }
        }
        val nextController = openController(next, listener)
        controller = nextController
        openSidecar = next
        if (nextController.owner != owner) {
            forget(nextController.owner)
        }
        readUnread()
    }

    // a background keeps the count and what was notified
    private fun closeController() {
        val opened = controller ?: return
        controller = null
        openSidecar = null
        generation += 1
        reading = false
        readAgain = false
        opened.close()
    }

    // another person's replies are not this one's, nor are their notifications
    private fun forget(nextOwner: String) {
        if (owner.isNotEmpty()) {
            notifier.withdrawAll()
        }
        owner = nextOwner
        unreadState.value = 0
    }

    private fun take(notification: SupportNotification) {
        if (!showing) {
            notifier.show(notification)
        }
        // a count the sdk could not read with it is read now
        if (notification.unread != null) {
            unreadState.value = notification.unread
        } else {
            readUnread()
        }
    }

    private fun readUnread() {
        val opened = controller ?: return
        if (reading) {
            readAgain = true
            return
        }
        reading = true
        val asked = generation
        opened.unread { count ->
            post {
                if (asked == generation) {
                    reading = false
                    // a count that could not be read keeps the one before it
                    count?.let { unreadState.value = it }
                    if (readAgain) {
                        readAgain = false
                        readUnread()
                    }
                }
            }
        }
    }
}
