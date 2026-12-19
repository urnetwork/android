package com.bringyour.network.ui.account.plans

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class MachineAction { CONNECT, SETUP, DISCONNECT, SANDBOX_ON, SANDBOX_OFF }

internal fun GoogleMachine.allows(action: MachineAction): Boolean = when (action) {
    MachineAction.CONNECT -> status in listOf(GooglePresence.SIGNED_OUT, GooglePresence.RESTARTED)
    MachineAction.SETUP -> enclave && canSetup && status in listOf(GooglePresence.MISSING, GooglePresence.OUTDATED)
    MachineAction.DISCONNECT -> status == GooglePresence.CONNECTED && offer != null
    MachineAction.SANDBOX_ON -> status == GooglePresence.CONNECTED && sandbox == false
    MachineAction.SANDBOX_OFF -> status == GooglePresence.CONNECTED && sandbox == true
}

internal sealed interface GooglePage {
    data object Loading : GooglePage
    data object Unavailable : GooglePage
    class Current(val data: GoogleMachines) : GooglePage
    class Relay(val challenge: GoogleChallenge) : GooglePage
}

/** One current host. All operations are against the precise machine id, never a display name. */
internal interface GooglePlanSource {
    fun read(): GoogleMachines?
    fun acknowledge(shown: PlanDisclosure)
    fun start(shown: GoogleMachines, machine: GoogleMachine): GoogleChallenge?
    fun code(machineId: String, value: String)
    fun setup(shown: GoogleMachines, machine: GoogleMachine): GoogleChallenge?
    fun disconnect(machineId: String)
    fun sandbox(machineId: String, enabled: Boolean)
}

/** All member and device checks are repeated on the worker before a confirmed action. */
internal class GoogleMachineFlow(private val dispatch: (() -> GooglePage, (GooglePage) -> Unit) -> Unit) {
    var page: GooglePage by mutableStateOf(GooglePage.Loading)
        private set

    private var controller: GooglePlanSource? = null
    @Volatile
    private var request = Any()

    fun bind(next: GooglePlanSource?) {
        controller = next
        reload()
    }

    fun reload() = readOrChange(loadOnly = true) { _, _, _ -> null }

    fun accept(shown: GooglePage.Current) {
        if (page !== shown || shown.data.accepted) return
        readOrChange { source, current, live ->
            check(shown.data.observation == current.observation && current.disclosure == shown.data.disclosure)
            check(!current.accepted && live())
            source.acknowledge(current.disclosure)
            null
        }
    }

    fun confirm(shown: GooglePage.Current, machine: GoogleMachine, action: MachineAction) {
        if (page !== shown || !shown.data.matches(machine) || !machine.allows(action)) return
        readOrChange { source, current, live ->
            check(shown.data.observation == current.observation && current.disclosure == shown.data.disclosure)
            check(current.matches(machine) && machine.allows(action) && live())
            when (action) {
                MachineAction.CONNECT -> {
                    val reply = source.start(current, machine)
                    if (reply != null) {
                        check(reply.machine == machine && reply.owner == current && live())
                        return@readOrChange reply
                    }
                }
                MachineAction.SETUP -> {
                    val reply = source.setup(current, machine)
                    if (reply != null) {
                        check(reply.machine.id == machine.id && reply.machine.incarnation == machine.incarnation)
                        check(reply.owner.observation == current.observation && reply.owner.disclosure == current.disclosure)
                        check(live())
                        return@readOrChange reply
                    }
                }
                MachineAction.DISCONNECT -> source.disconnect(machine.id)
                MachineAction.SANDBOX_ON -> source.sandbox(machine.id, true)
                MachineAction.SANDBOX_OFF -> source.sandbox(machine.id, false)
            }
            null
        }
    }

    fun send(shown: GooglePage.Relay, code: String) {
        if (page !== shown || !validGoogleCode(code)) return
        readOrChange(retain = shown.challenge) { source, current, live ->
            check(shown.challenge.claim(current, code) && live())
            source.code(shown.challenge.machine.id, code)
            null
        }
    }

    private fun readOrChange(
        retain: GoogleChallenge? = null,
        loadOnly: Boolean = false,
        operation: (GooglePlanSource, GoogleMachines, () -> Boolean) -> GoogleChallenge?,
    ) {
        val ticket = Any()
        request = ticket
        val before = (page as? GooglePage.Relay)?.challenge
        if (before !== retain) before?.retire()
        page = GooglePage.Loading
        val source = controller ?: return
        val live = { ticket === request }
        dispatch(
            {
                try {
                    check(live())
                    val current = checkNotNull(source.read()?.takeIf { it.valid() })
                    check(live())
                    val challenge = operation(source, current, live)
                    check(live())
                    val after = if (loadOnly) current else checkNotNull(source.read()?.takeIf { it.valid() })
                    check(after.observation == current.observation && live())
                    if (challenge != null) {
                        check(after.matches(challenge.machine) && after.disclosure == current.disclosure)
                        GooglePage.Relay(challenge)
                    } else GooglePage.Current(after)
                } catch (_: Exception) {
                    GooglePage.Unavailable
                } finally {
                    retain?.retire()
                }
            },
            { response ->
                if (live()) page = response else (response as? GooglePage.Relay)?.challenge?.retire()
            },
        )
    }
}
