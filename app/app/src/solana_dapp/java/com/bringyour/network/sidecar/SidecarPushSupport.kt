package com.bringyour.network.sidecar

import android.content.Context

/**
 * A flavor without Play services has no vendor push (ANDROID-UI.md L26): no
 * token is posted, no wake comes, and the sidecar runs only while the app is
 * open.
 */
internal fun sidecarPushTokenSource(context: Context): SidecarPushTokenSource =
    NoSidecarPushTokens(NoSidecarPushTokens.REASON_NO_PUSH_SERVICE)
