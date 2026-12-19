package com.bringyour.network.ui.account.plans

import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.sdk.SidecarPlanMachineListener

/** The SDK has already verified device ownership and the enrolled machine identity. */
internal class SdkGooglePlans(private val binding: SdkPlans) : GooglePlanSource {
    override fun read(): GoogleMachines {
        val item = BotRunJson.disclosures(binding.disclosures()).single { it.id == "plan:google" }
        val text = PlanDisclosure(
            item.id, item.version, item.revision, item.locale, item.summary, item.exposedLines, item.privateLines,
        )
        val accepted = item.acknowledged == item.version
        val directory = binding.request { it.machines() }
        // Before acknowledgment, show the entire disclosure without offering
        // an action, revealing an account or interpreting the stored offers.
        val rows = if (accepted) googleDirectory(directory, binding.request { it.list() }) else emptyList()
        return GoogleMachines(binding.observation, text, accepted, rows).also { check(it.valid()) }
    }

    override fun acknowledge(shown: PlanDisclosure) {
        check(shown.id == "plan:google")
        binding.acknowledge(shown)
    }

    override fun start(shown: GoogleMachines, machine: GoogleMachine) = present(shown, machine, setup = false)

    override fun setup(shown: GoogleMachines, machine: GoogleMachine) = present(shown, machine, setup = true)

    // PlanMachine delivers the challenge synchronously before the request
    // returns. One listener lives only for this confirmed operation.
    private fun present(
        shown: GoogleMachines,
        machine: GoogleMachine,
        setup: Boolean,
    ): GoogleChallenge? = synchronized(relayLock) {
        val reply = GoogleMachineReply(shown, machine, setup)
        binding.request { handle ->
            val receiver = object : SidecarPlanMachineListener {
                override fun planMachine(eventJson: String) = reply.receive(eventJson)
            }
            val subscription = checkNotNull(handle.addMachineListener(receiver))
            try {
                val current = read()
                check(current.observation == shown.observation && current.disclosure == shown.disclosure)
                check(current.matches(machine) && binding.current())
                if (setup) handle.setupMachine("google", machine.id) else handle.connect("google", machine.id)
            } finally {
                subscription.close()
            }
        }
        reply.finish(read())
    }

    override fun code(machineId: String, value: String) {
        check(googleMachineId(machineId) && validGoogleCode(value))
        binding.request { it.sendCode("google", machineId, value) }
    }

    override fun disconnect(machineId: String) {
        check(googleMachineId(machineId))
        binding.request { it.disconnectMachine("google", machineId) }
    }

    override fun sandbox(machineId: String, enabled: Boolean) {
        check(googleMachineId(machineId))
        binding.request { it.setMachineSandbox("google", machineId, enabled) }
    }

    private companion object {
        val relayLock = Any()
    }
}
