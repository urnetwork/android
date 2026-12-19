package com.bringyour.network.ui.account.plans

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.botSanitize
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

@Serializable
private data class MachineWire(
    @SerialName("machine_id") val id: String,
    @SerialName("managed_host") val name: String,
    val local: Boolean,
    val enclave: Boolean,
    val incarnation: String? = null,
    val restarted: Boolean = false,
    val state: String,
    val version: String = "",
    val account: String = "",
    val plan: String = "",
    @SerialName("can_setup") val setup: Boolean = false,
    @SerialName("sandbox_enabled") val sandbox: Boolean? = null,
)

@Serializable
private data class OfferWire(
    val session: String,
    val harness: String,
    val kind: String,
    @SerialName("machine_id") val id: String,
    val host: String,
    val enclave: Boolean = false,
    val incarnation: String? = null,
    @SerialName("updated_at_ms") val updated: Long,
    val version: String,
    val account: String,
    val plan: String = "",
    val workspace: Boolean = false,
    val credits: Boolean = false,
    @SerialName("sandbox_enabled") val sandbox: Boolean? = null,
    val models: List<Model>?,
    val limits: List<Limit> = emptyList(),
    val unavailable: String = "",
) {
    @Serializable
    data class Model(val id: String, val name: String)
    @Serializable
    data class Limit(val group: String, val window: String, val left: Double, val resets: String)

    fun present(machine: MachineWire): GoogleOffer {
        require(session == "plan:google" && harness == "agy" && kind == "managed" && unavailable.isEmpty())
        require(id == machine.id && host == machine.name && enclave == machine.enclave)
        require(!enclave || incarnation == machine.incarnation)
        require(machine.version == version && account.isNotBlank() && machine.account == account)
        require(machine.plan.isEmpty() || machine.plan == plan)
        require(sandbox == machine.sandbox)
        val named = models.orEmpty()
        require(named.distinctBy { it.id }.size == named.size && named.none { it.id.isBlank() })
        return GoogleOffer(
            botSanitize(account), botSanitize(plan), named.map { botSanitize(it.name) },
            limits.map {
                GoogleLimit(botSanitize(it.group), botSanitize(it.window), it.left, Instant.parse(it.resets))
            },
            credits, workspace, updated,
        )
    }
}

@Serializable
private data class PlanWire(val id: String, val state: String, val managed: OfferWire? = null)

/** The directory and the connected plan list are distinct. Never join by a human-readable label. */
internal fun googleDirectory(
    directoryJson: String,
    plansJson: String,
    approvedCommand: (id: String, version: String) -> String? = { _, _ -> null },
): List<GoogleMachine> {
    val directory = SidecarJson.decodeFromString<List<MachineWire>>(directoryJson)
    val offers = SidecarJson.decodeFromString<List<PlanWire>>(plansJson)
        .filter { it.id == "google" && it.state == "active" }.map { checkNotNull(it.managed) }
    require(directory.map { it.id }.distinct().size == directory.size)
    require(offers.map { it.id }.distinct().size == offers.size)
    return directory.map { row ->
        // A phone can use the other computers and its own enclave. It cannot run a local Antigravity.
        require(!row.local && googleMachineId(row.id))
        require(row.enclave == (row.incarnation != null))
        require(row.state == "signed_in" || row.account.isEmpty() && row.plan.isEmpty())
        require(!row.setup || row.enclave && row.state in setOf("not_found", "too_old"))
        val state = when (row.state) {
            "not_found" -> GooglePresence.MISSING
            "too_old" -> GooglePresence.OUTDATED
            "signed_out" -> GooglePresence.SIGNED_OUT
            "signed_in" -> GooglePresence.CONNECTED
            "stopped", "unavailable" -> GooglePresence.UNAVAILABLE
            else -> error("unknown machine status")
        }
        val status = if (row.restarted) {
            require(row.enclave && state != GooglePresence.CONNECTED)
            // The restart explains a lost login. It cannot authorize a stopped host or skip required setup.
            if (state == GooglePresence.SIGNED_OUT) GooglePresence.RESTARTED else state
        } else state
        val offer = if (status == GooglePresence.CONNECTED) {
            offers.singleOrNull { it.id == row.id }?.present(row)
        } else null
        val install = if (state in setOf(GooglePresence.MISSING, GooglePresence.OUTDATED)) {
            approvedCommand(row.id, row.version)
        } else null
        GoogleMachine(
            row.id, botSanitize(row.name), botSanitize(row.version), row.enclave,
            row.incarnation?.takeIf { row.enclave }, status, row.sandbox, offer, install, row.setup,
        ).also { require(it.valid()) }
    }
}

@Serializable
private class ChallengeWire(
    val host: String,
    @SerialName("needs_code") val code: Boolean = false,
    val url: String = "",
    val install: String = "",
)

internal fun relayPresentation(
    owner: GoogleMachines,
    chosen: GoogleMachine,
    raw: String,
): GoogleChallenge? = runCatching {
    val event = SidecarJson.decodeFromString<ChallengeWire>(raw)
    GoogleChallenge.receive(owner, chosen, event.host, event.code, event.url, event.install)
}.getOrNull()

/** Scope even a synchronously returned challenge to its reviewed machine and current enrollment. */
internal class GoogleMachineReply(
    private val shown: GoogleMachines,
    private val machine: GoogleMachine,
    private val setup: Boolean,
) {
    private var value: String? = null
    private var refused = false
    private var finished = false

    @Synchronized
    fun receive(raw: String) {
        if (finished || value != null) {
            refused = true
            return
        }
        value = raw
    }

    @Synchronized
    fun finish(current: GoogleMachines): GoogleChallenge? {
        check(!finished)
        finished = true
        val raw = value
        value = null
        check(!refused && current.valid() && current.accepted && shown.matches(machine))
        check(current.observation == shown.observation && current.disclosure == shown.disclosure)
        check(machine.allows(if (setup) MachineAction.SETUP else MachineAction.CONNECT))
        val next = current.machines.single { it.id == machine.id }
        check(machine.incarnation == next.incarnation && machine.enclave == next.enclave)
        if (raw == null) return null
        if (!setup) check(machine == next)
        val owner = if (setup) current else shown
        return checkNotNull(relayPresentation(owner, next, raw))
    }
}
