package com.bringyour.network.ui.stats

/**
 * The always use extenders switch of the connect drawer's extender section
 * (sdk EXTENDER-ALWAYS.md, owner 2026-12-04). While it is on the device
 * connects only through extenders, never directly. The setting is the
 * device's: it saves it and applies it in the device, so this only shows it
 * and passes a tap on.
 *
 * The switch reads the device when the section appears, then each extender
 * status, which carries the setting in force. A status can be older than what
 * the switch already knows: one computed before a tap landed, or one the
 * remote device reported before a queued write reached it. So the device's
 * answer and a tap are held until a status agrees with them, and a status
 * that disagrees meanwhile is the older value and is not shown.
 *
 * Pure, with no Android types, so the unit tests run it as is.
 */
data class AlwaysUseExtendersUi(
    // what the switch shows
    val on: Boolean = false,
    // the device's answer or the tap that no status has agreed with yet
    val held: Boolean? = null,
) {

    /** The device's answer, read when the section appears. */
    fun seeded(deviceValue: Boolean): AlwaysUseExtendersUi =
        AlwaysUseExtendersUi(on = deviceValue, held = deviceValue)

    /** A tap, which the device is told. */
    fun tapped(value: Boolean): AlwaysUseExtendersUi =
        AlwaysUseExtendersUi(on = value, held = value)

    /** One extender status, with the setting the device has in force. */
    fun withStatus(statusValue: Boolean): AlwaysUseExtendersUi = when (held) {
        null -> copy(on = statusValue)
        statusValue -> AlwaysUseExtendersUi(on = statusValue, held = null)
        else -> this
    }

    /**
     * Whether the extender section shows: with any extender network, and
     * whenever the switch is on, even with no extender known, so the reason
     * nothing connects and the way to turn it off are always on screen.
     */
    fun sectionShown(extendersPresent: Boolean): Boolean = extendersPresent || on

    /**
     * Whether "No extender reachable" shows: the status says so and the
     * switch is on. A switch just turned off drops the line at once, before
     * the next status.
     */
    fun noExtenderReachableShown(statusNoExtenderReachable: Boolean): Boolean =
        on && statusNoExtenderReachable
}
