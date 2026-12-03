package com.bringyour.network.sidecar

import kotlinx.serialization.json.Json

/**
 * The one decoder of the sidecar surfaces' JSON answers (ANDROID-UI.md 1.4):
 * a field the app does not read yet is skipped, never refused, since the sdk
 * adds fields as its surfaces grow, and a field the sdk leaves out takes its
 * class's default. A shape the app relies on is checked where it is read.
 */
val SidecarJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}
