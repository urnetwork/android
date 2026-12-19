package com.bringyour.network.ui.account.plans

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleMachineFlowTest {
    private val laptop = "00000000-0000-4000-8000-000000000001"
    private val other = "00000000-0000-4000-8000-000000000002"
    private val incarnation = "00000000-0000-4000-8000-000000000003"
    private val address = "https://accounts.google.com/test?state=first"
    private val terms = PlanDisclosure("plan:google", 1L, 2L, "en", "Terms", listOf("Workspace"), listOf("Login"))
    private val laptopJson = """{"machine_id":"$laptop","managed_host":"Desk","enclave":false,"local":false,
        "state":"signed_out","version":"1.5.4","sandbox_enabled":true}"""
    private val enclaveJson = """{"machine_id":"$other","managed_host":"Desk","enclave":true,"local":false,
        "incarnation":"$incarnation","version":"1.5.4","state":"signed_out","restarted":true}"""
    private val plans = """[{"id":"chatgpt","state":"active"},{"id":"google","state":"active",
        "managed":{"session":"plan:google","harness":"agy","kind":"managed","machine_id":"$laptop",
        "host":"Desk","version":"1.5.4","updated_at_ms":1797465600000,"account":"A","plan":"Ultra",
        "credits":true,"sandbox_enabled":true,"models":[{"id":"alpha","name":"Alpha"}],
        "limits":[{"group":"flash","window":"day","left":0.25,"resets":"2026-12-18T07:00:00Z"}]}}]"""
    private val machines = GoogleMachines(
        "owner", terms, true, googleDirectory("[$laptopJson,$enclaveJson]", "[]"),
    )
    private val chosen = machines.machines.first()
    private val connected = laptopJson.replace("signed_out", "signed_in").replace("{", """{"account":"A",""")

    @Test
    fun exactVerifiedWriterJoinsTheManagedOfferAndNeverAName() {
        val all = googleDirectory("[$connected,$enclaveJson]", plans)
        assertEquals(GooglePresence.RESTARTED, all.last().status)
        assertNull(all.last().offer)
        val offer = requireNotNull(all.first().offer)
        assertEquals("A", offer.account)
        assertEquals("Ultra", offer.plan)
        assertEquals("Alpha", offer.models.single())
        assertTrue(offer.credits)
        assertEquals(0.25, offer.limits.single().left, 0.0)
        for (bad in listOf(
            plans.replace(laptop, other), plans.replace("managed\"", "changed\""),
            plans.replace("0.25", "1.25"), plans.replace("active", "off"),
        )) {
            assertTrue(runCatching { googleDirectory("[$connected]", bad) }.isFailure)
        }
        assertTrue(runCatching { googleDirectory("[$connected,$connected]", plans) }.isFailure)
        assertTrue(runCatching { googleDirectory("[" + connected.replace("local\":false", "local\":true") + "]", plans) }.isFailure)
    }

    @Test
    fun anEnclaveRestartNeverOpensSignInWhileUnavailableOrBeforeSetup() {
        for (state in listOf("stopped", "unavailable")) {
            val raw = enclaveJson.replace("signed_out", state)
            val row = googleDirectory("[$raw]", "[]").single()
            assertEquals(GooglePresence.UNAVAILABLE, row.status)
            assertFalse(row.allows(MachineAction.CONNECT))
            assertNull(GoogleChallenge.receive(machines.copy(machines = listOf(row)), row, row.id, true, address, ""))
        }
        for (state in listOf("not_found", "too_old")) {
            val raw = enclaveJson.replace("signed_out", state).replace("{", """{"can_setup":true,""")
            val row = googleDirectory("[$raw]", "[]").single()
            assertFalse(row.allows(MachineAction.CONNECT))
            assertTrue(row.allows(MachineAction.SETUP))
        }
    }

    @Test
    fun oneChallengeForTheObservedHolderAndMachineOnly() {
        val reply = """{"host":"$laptop","url":"$address","needs_code":true}"""
        fun fresh() = GoogleMachineReply(machines, chosen, false).apply { receive(reply) }
        val single = fresh()
        assertEquals(address, single.finish(machines)?.address)
        assertTrue(runCatching { single.finish(machines) }.isFailure)
        val duplicate = fresh().apply { receive(reply) }
        assertTrue(runCatching { duplicate.finish(machines) }.isFailure)
        val wrong = GoogleMachineReply(machines, chosen, false).apply { receive(reply.replace(laptop, other)) }
        assertTrue(runCatching { wrong.finish(machines) }.isFailure)
        for (changed in listOf(
            machines.copy(observation = "next"),
            machines.copy(accepted = false),
            machines.copy(disclosure = terms.copy(revision = 3L)),
            machines.copy(machines = emptyList()),
            machines.copy(machines = listOf(chosen.copy(version = "1.9.0"))),
        )) assertTrue(runCatching { fresh().finish(changed) }.isFailure)
    }

    @Test
    fun setupMayChangeStatusButNeverTheEnclaveIncarnation() {
        val fresh = machines.machines.last()
        val missing = fresh.copy(status = GooglePresence.MISSING, canSetup = true)
        val shown = machines.copy(machines = listOf(missing))
        val reply = """{"host":"$other","url":"$address","needs_code":true}"""
        fun ready() = GoogleMachineReply(shown, missing, true).apply { receive(reply) }
        assertEquals(fresh, ready().finish(machines)?.machine)
        val changed = machines.copy(machines = listOf(fresh.copy(incarnation = laptop)))
        assertTrue(runCatching { ready().finish(changed) }.isFailure)
    }

    @Test
    fun noInstallCommandFromAnOfferAndNoSetupOnAnOrdinaryComputer() {
        val missing = laptopJson.replace("signed_out", "not_found")
            .replace("\"version\"", "\"install\":\"unknown command\",\"version\"")
        val read = googleDirectory("[$missing]", "[]").single()
        assertEquals(GooglePresence.MISSING, read.status)
        assertNull(read.approvedCommand)
        assertFalse(read.allows(MachineAction.SETUP))
        assertFalse(read.allows(MachineAction.CONNECT))
        val old = googleDirectory("[" + missing.replace("not_found", "too_old") + "]", "[]").single()
        assertEquals(GooglePresence.OUTDATED, old.status)
    }

    @Test
    fun setupAndSandboxRequireTheCurrentMachineControlState() {
        val missing = enclaveJson.replace("signed_out", "not_found")
            .replace("\"restarted\":true", "\"restarted\":false,\"can_setup\":true")
        val row = googleDirectory("[$missing]", "[]").single()
        assertTrue(row.allows(MachineAction.SETUP))
        assertFalse(row.copy(canSetup = false).allows(MachineAction.SETUP))
        assertFalse(row.allows(MachineAction.SANDBOX_OFF))
        val active = googleDirectory("[$connected]", plans).single()
        assertTrue(active.allows(MachineAction.SANDBOX_OFF))
        assertFalse(active.allows(MachineAction.SANDBOX_ON))
        assertFalse(active.copy(sandbox = null).allows(MachineAction.SANDBOX_OFF))
        assertTrue(runCatching { googleDirectory("[$connected]", plans.replace("sandbox_enabled\":true", "sandbox_enabled\":false")) }.isFailure)
    }

    @Test
    fun noCredentialsCallbacksOrAmbiguousCode() {
        assertTrue(safeGoogleAddress(address))
        for (unsafe in listOf(
            "http://accounts.google.com/test", "https://accounts.google.com:443/test",
            "https://accounts.google.com@other.invalid/test", "https://user@accounts.google.com/test",
            "https://accounts.google.com.evil.invalid/test", "$address#fragment",
            "$address&%63ode=1", "$address&access_token=x", "$address&refresh_token=x", "$address&id_token=x",
        )) assertFalse(safeGoogleAddress(unsafe))
        for (code in listOf("", "two words", "a\rb", "a\nb", "a\tb", "x".repeat(1025), "🙂")) {
            assertFalse(validGoogleCode(code))
        }
        assertTrue(validGoogleCode("x".repeat(1024)))
    }

    @Test
    fun relayCannotMoveToAnotherHostOrSurviveAnotherIncarnation() {
        val raw = """{"host":"$laptop","url":"$address","needs_code":true}"""
        assertNull(relayPresentation(machines, chosen, raw.replace(laptop, other)))
        assertNull(relayPresentation(machines.copy(accepted = false), chosen, raw))
        assertNull(relayPresentation(machines, chosen, raw.replace("true", "false")))
        assertNull(relayPresentation(machines, chosen, raw.replace("{", """{"install":"unexpected",""" )))
        val challenge = requireNotNull(relayPresentation(machines, chosen, raw))
        assertTrue(challenge.claim(machines, "single"))
        assertFalse(challenge.claim(machines, "again"))
        val remote = machines.machines.last()
        val old = requireNotNull(relayPresentation(machines, remote, raw.replace(laptop, other)))
        assertFalse(old.claim(machines.copy(machines = listOf(chosen, remote.copy(incarnation = laptop))), "single"))
    }

    @Test
    fun stalePendingInstructionAndUnapprovedDisclosureNeverStart() {
        var live = machines.copy(accepted = false)
        val sent = mutableListOf<String>()
        val source = object : GooglePlanSource {
            override fun read() = live
            override fun acknowledge(shown: PlanDisclosure) {
                check(shown == terms)
                sent.add("ack")
                live = live.copy(accepted = true)
            }
            override fun start(shown: GoogleMachines, machine: GoogleMachine): GoogleChallenge? {
                sent.add(machine.id)
                return GoogleChallenge.receive(shown, machine, machine.id, true, address, "")
            }
            override fun code(machineId: String, value: String) { sent.add("code") }
            override fun setup(shown: GoogleMachines, machine: GoogleMachine) = error("unexpected")
            override fun disconnect(machineId: String) = error("unexpected")
            override fun sandbox(machineId: String, enabled: Boolean) = error("unexpected")
        }
        val work = mutableListOf<() -> Unit>()
        val flow = GoogleMachineFlow { request, reply -> work.add { reply(request()) } }
        fun next() = work.removeAt(0).invoke()
        flow.bind(source)
        next()
        flow.confirm(flow.page as GooglePage.Current, chosen, MachineAction.CONNECT)
        assertTrue(work.isEmpty())
        flow.accept(flow.page as GooglePage.Current)
        next()
        flow.confirm(flow.page as GooglePage.Current, chosen, MachineAction.CONNECT)
        next()
        val page = flow.page as GooglePage.Relay
        flow.send(page, "single")
        flow.send(page, "again")
        assertEquals(1, work.size)
        live = live.copy(observation = "different user")
        next()
        assertEquals(listOf("ack", laptop), sent)
        assertEquals(GooglePage.Unavailable, flow.page)
    }
}
