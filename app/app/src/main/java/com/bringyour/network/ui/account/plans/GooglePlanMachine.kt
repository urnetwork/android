package com.bringyour.network.ui.account.plans

import java.net.URI
import java.net.URLDecoder
import java.time.Instant
import java.util.UUID

internal enum class GooglePresence { MISSING, OUTDATED, RESTARTED, SIGNED_OUT, CONNECTED, UNAVAILABLE }

internal data class GoogleLimit(val group: String, val window: String, val left: Double, val resets: Instant) {
    fun valid() = group.isNotBlank() && window.isNotBlank() && left in 0.0..1.0
}

internal data class GoogleOffer(
    val account: String,
    val plan: String,
    val models: List<String>,
    val limits: List<GoogleLimit>,
    val credits: Boolean,
    val workspace: Boolean,
    val updated: Long,
) {
    fun valid() = account.isNotBlank() && models.distinct().size == models.size && updated > 0 &&
        models.none { it.isBlank() } && limits.all { it.valid() }
}

internal data class GoogleMachine(
    val id: String,
    val name: String,
    val version: String,
    val enclave: Boolean,
    val incarnation: String?,
    val status: GooglePresence,
    val sandbox: Boolean?,
    val offer: GoogleOffer?,
    val approvedCommand: String?,
    val canSetup: Boolean = false,
) {
    fun valid(): Boolean {
        if (!googleMachineId(id) || name.isBlank() || name.any(Char::isISOControl)) return false
        if (enclave != (incarnation != null) || incarnation != null && !googleMachineId(incarnation)) return false
        if (canSetup && !enclave) return false
        if (status == GooglePresence.RESTARTED && !enclave) return false
        if (status in setOf(GooglePresence.CONNECTED, GooglePresence.OUTDATED) && version.isBlank()) return false
        if (offer != null && !offer.valid()) return false
        if (status == GooglePresence.CONNECTED && offer == null) return false
        if (approvedCommand != null &&
            (approvedCommand.isBlank() || approvedCommand.any(Char::isISOControl) ||
                status !in setOf(GooglePresence.MISSING, GooglePresence.OUTDATED))) return false
        return true
    }
}

/** Access is scoped to a current, approved person and untagged device, supplied by the source. */
internal data class GoogleMachines(
    val observation: String,
    val disclosure: PlanDisclosure,
    val accepted: Boolean,
    val machines: List<GoogleMachine>,
) {
    fun valid() = observation.isNotBlank() && disclosure.id == "plan:google" && disclosure.version > 0 &&
        disclosure.revision > 0 && disclosure.locale.isNotBlank() && disclosure.summary.isNotBlank() &&
        machines.all { it.valid() } && machines.distinctBy { it.id }.size == machines.size

    fun matches(machine: GoogleMachine): Boolean =
        valid() && accepted && machines.singleOrNull { it.id == machine.id } == machine
}

internal fun googleMachineId(id: String): Boolean = runCatching {
    val parsed = UUID.fromString(id)
    parsed != UUID(0L, 0L) && parsed.toString() == id
}.getOrDefault(false)

private val credentialKeys = setOf("code", "access_token", "refresh_token", "id_token")

/** Keep only the provider's exact original HTTPS sign-in page. Never log the parse exception. */
internal fun safeGoogleAddress(text: String): Boolean = runCatching {
    if (text.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return@runCatching false
    val uri = URI(text)
    if (uri.scheme != "https" || uri.rawAuthority != "accounts.google.com" || uri.rawPath.isNullOrEmpty() ||
        uri.rawUserInfo != null || uri.rawFragment != null || uri.port != -1) return@runCatching false
    val query = uri.rawQuery.orEmpty()
    if (query.contains(';')) return@runCatching false
    query.split('&').none {
        val name = URLDecoder.decode(it.substringBefore('='), "UTF-8").lowercase()
        name in credentialKeys
    }
}.getOrDefault(false)

internal fun validGoogleCode(code: String) = code.length in 1..1024 && code.all { it in '!'..'~' }

/** A transient challenge, with no credentials in equality, logs, saved state or route arguments. */
internal class GoogleChallenge private constructor(
    val owner: GoogleMachines,
    val machine: GoogleMachine,
    val address: String,
) {
    private var active = true

    @Synchronized
    fun retire() {
        active = false
    }

    /** Consume before dispatch. A failed or lost answer cannot be replayed with the same page. */
    @Synchronized
    fun claim(current: GoogleMachines, code: String): Boolean {
        if (!active) return false
        active = false
        return owner.observation == current.observation && owner.disclosure == current.disclosure &&
            current.matches(machine) && validGoogleCode(code)
    }

    companion object {
        fun receive(
            current: GoogleMachines,
            machine: GoogleMachine,
            host: String,
            needsCode: Boolean,
            url: String,
            install: String,
        ): GoogleChallenge? {
            if (!current.matches(machine) || machine.id != host || !needsCode || install.isNotEmpty()) return null
            if (machine.status !in setOf(GooglePresence.SIGNED_OUT, GooglePresence.RESTARTED)) return null
            if (!safeGoogleAddress(url)) return null
            return GoogleChallenge(current, machine, url)
        }
    }
}
