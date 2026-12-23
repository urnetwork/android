package com.bringyour.network.ui.account.team

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * An invitation to a Team that a link opened the app with
 * (https://ur.io/c#ur-invite-…), from the activity that links open to the page
 * that joins (TM2), which takes it once. It is a secret: held for the process
 * alone, and in no intent, saved state or log. It waits while someone signs in.
 */
internal object TeamInviteLinks {
    private val _waiting = MutableStateFlow<String?>(null)
    val waiting: StateFlow<String?> = _waiting.asStateFlow()

    /** Keeps the invitation of [link]. Any other link is none of this page's. */
    fun deliver(link: Uri) {
        // the sdk says whether it is a whole one: here it is only told from the other links to the same place
        link.fragment?.takeIf { it.startsWith(INVITE_PREFIX) && it.length <= MAX_LENGTH }?.let { _waiting.value = it }
    }

    fun take(): String? = _waiting.value.also { _waiting.value = null }

    private const val INVITE_PREFIX = "ur-invite-"
    private const val MAX_LENGTH = 4096
}
