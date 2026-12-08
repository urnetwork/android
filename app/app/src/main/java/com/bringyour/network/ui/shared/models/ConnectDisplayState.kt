package com.bringyour.network.ui.shared.models

/**
 * The sdk's display state (ConnectViewController.getSnapshot().displayState):
 * what the connect screen's status line says of the connection. The sdk
 * decides it, the same on every app (owner, 2026-12-08: "Extras for all
 * apps"): connected by its count-based rule, finding providers while
 * providers are active and the window is short of its minimum, its degrade
 * hold (connected for a few seconds after the window drops below its minimum)
 * and degraded after it, failed. The app only draws it.
 */
enum class ConnectDisplayState {
    DISCONNECTED,
    CONNECTING,
    FINDING_PROVIDERS,
    CONNECTED,
    DEGRADED,
    FAILED;

    companion object {
        /** The sdk's ConnectDisplay* value; null for one this build does not know. */
        fun fromString(value: String): ConnectDisplayState? {
            return when (value) {
                "DISCONNECTED" -> DISCONNECTED
                "CONNECTING" -> CONNECTING
                "FINDING_PROVIDERS" -> FINDING_PROVIDERS
                "CONNECTED" -> CONNECTED
                "DEGRADED" -> DEGRADED
                "FAILED" -> FAILED
                else -> null
            }
        }
    }
}
