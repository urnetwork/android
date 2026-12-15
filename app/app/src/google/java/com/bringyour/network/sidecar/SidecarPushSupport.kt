package com.bringyour.network.sidecar

import android.content.Context

/**
 * The play flavor's push token source (ANDROID-UI.md L26). Its vendor is FCM,
 * through Firebase Messaging, which needs the owner's Firebase project for the
 * app (its google-services configuration and key) and the library in the
 * build; neither is here yet (ANDROID-UI.md section 8's owner steps), so it
 * answers none, posts nothing, and the sidecar stays foreground-only, as on
 * the flavors without Play services. Firebase Messaging's source, and the
 * messaging service that hands SidecarPushHost.onVendorWake each data
 * message, replace this.
 */
internal fun sidecarPushTokenSource(context: Context): SidecarPushTokenSource =
    NoSidecarPushTokens(NoSidecarPushTokens.REASON_NO_FIREBASE)
