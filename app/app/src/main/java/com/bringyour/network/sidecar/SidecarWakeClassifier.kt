package com.bringyour.network.sidecar

internal enum class WakeClass {
    MAIL,
    TEAM,
    EVS,
    CORE,
    SUPPORT,
}

internal data class WakeHint(
    val topicClass: WakeClass,
    val version: String,
)

private const val MAX_WAKE_VERSION = "18446744073709551615"

/** Reads the two application data fields of a vendor wake. Each call is independent. */
internal fun classifyWake(data: Map<String, String>): WakeHint? {
    if (data.size != 2) return null

    val topicClass = when (data["t"]) {
        "mail" -> WakeClass.MAIL
        "team" -> WakeClass.TEAM
        "evs" -> WakeClass.EVS
        "core" -> WakeClass.CORE
        "support" -> WakeClass.SUPPORT
        else -> return null
    }
    val version = data["v"] ?: return null
    if (version.isEmpty() || version.length > MAX_WAKE_VERSION.length || version[0] !in '1'..'9') {
        return null
    }
    if (version.any { it !in '0'..'9' }) return null
    if (version.length == MAX_WAKE_VERSION.length && version > MAX_WAKE_VERSION) return null

    return WakeHint(topicClass = topicClass, version = version)
}
