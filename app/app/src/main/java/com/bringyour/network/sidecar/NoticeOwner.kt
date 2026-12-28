package com.bringyour.network.sidecar

import java.security.MessageDigest

/**
 * Whose notices the system still shows. It keeps them while the app is in the
 * background and after its process ends, so each one carries its member
 * ([id]), and they go as that person signs out or loses the Sidecar, or as
 * another member is followed. One thread.
 */
internal class NoticeOwner(
    // takes away what is shown, but for the members to keep
    private val withdraw: (keep: (ownerId: String) -> Boolean) -> Unit,
) {
    var id = ""
        private set
    private var signedIn = false

    /** The host's state, and its word for whether the person it was for has left (SidecarHost.forgets). */
    fun host(state: SidecarHostState, forgets: Boolean) {
        // so it is as the app starts too, before the sign-in is read
        val nobody = state == SidecarHostState.Off || state == SidecarHostState.NotSignedIn
        if (forgets && (signedIn || !nobody)) {
            id = ""
            withdraw { false }
        }
        signedIn = !nobody
    }

    fun member(networkId: String, memberId: String) {
        id = noticeOwnerId(networkId, memberId)
        withdraw { it == id }
    }
}

/** A member as a notice names them: other apps may read a notice, so it holds no id of theirs. */
internal fun noticeOwnerId(networkId: String, memberId: String): String =
    MessageDigest.getInstance("SHA-256").digest("$networkId\n$memberId".toByteArray()).joinToString("") { "%02x".format(it) }
