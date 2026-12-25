package com.bringyour.network.ui.account.team

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamAdmissionsModelTest {
    private class Controller(var rows: List<TeamAdmission>?) : TeamAdmissionsController {
        override var current = true
        var reject: String? = null
        var afterDecision: () -> Unit = {}
        val decisions = mutableListOf<Pair<String, AdmissionDecision>>()

        override suspend fun pending() = rows
        override suspend fun decide(expected: TeamAdmission, decision: AdmissionDecision): Boolean {
            decisions += expected.id to decision
            if (expected.id == reject || rows?.contains(expected) != true) return false
            rows = rows?.minus(expected)
            afterDecision()
            return true
        }
    }

    private val format = TeamSafetyNumberSettings.default()
    private val number = "0123456789".repeat(6)
    private val first = TeamAdmission("1", "d1", "m", number, canApprove = true, canRefuse = true)
    private val second = first.copy(id = "2", deviceId = "d2")
    private val dismissOnly = first.copy(id = "3", canApprove = false)

    @Test
    fun `only the exact native member with an approval offer owns a waiting device row`() {
        assertTrue(verifiedTeamAdmission("m", "admission", "m") { true })
        assertFalse(verifiedTeamAdmission("m", "admission", "m") { false })
        assertFalse(verifiedTeamAdmission("m", "admission", "other") { error("foreign row") })
        assertFalse(verifiedTeamAdmission("m", "admission_alarm", "m") { error("different kind") })
        assertFalse(verifiedTeamAdmission("m", "request", null) { error("agent request") })
    }

    @Test
    fun `an invited person's first device is shown to the device that invited them, with the role it signs`() = runBlocking {
        assertTrue(verifiedTeamAdmission("m", "admission", "invited", joinsAs = "member") { true })
        assertFalse(verifiedTeamAdmission("m", "admission", "invited", joinsAs = "member") { false })
        assertFalse(verifiedTeamAdmission("m", "admission_alarm", "invited", joinsAs = "member") { error("different kind") })
        assertEquals(TeamInviteRole.entries, listOf("member", "billing_admin", "auditor").map { TeamInviteRole.of(it) })
        assertNull(TeamInviteRole.of("owner"))
        assertNull(TeamInviteRole.of(""))

        // a role that changed under the card is another card: the one the person read is no longer there to approve
        val model = TeamAdmissionsModel()
        val invited = first.copy(memberId = "invited", joinsAs = "member")
        val source = Controller(listOf(invited))
        model.open(source)
        model.compare(invited, true)
        source.rows = listOf(invited.copy(joinsAs = "billing_admin"))
        model.decide(invited, AdmissionDecision.Approve)
        assertTrue(model.ui.failed)
        assertEquals("billing_admin", model.ui.rows?.single()?.joinsAs)
        assertTrue(model.ui.compared.isEmpty())
    }

    @Test
    fun `the displayed safety number keeps leading zeroes and rejects alternate digits and lengths`() {
        val lines = checkNotNull(teamSafetyNumber(number, format)).lines()
        assertEquals(3, lines.size)
        assertTrue(lines.all { it.split(" ").size == 4 && it.split(" ").all { group -> group.length == 5 } })
        assertEquals(number, lines.joinToString("").replace(" ", ""))
        assertNull(teamSafetyNumber(number.dropLast(1), format))
        assertNull(teamSafetyNumber("０" + number.drop(1), format))
    }

    @Test
    fun `opening the waiting queue never acts and a failed listing is distinct from no admissions`() = runBlocking {
        val model = TeamAdmissionsModel()
        model.open(null)
        assertTrue(model.ui.failed)
        assertNull(model.ui.rows)
        val source = Controller(emptyList())
        model.open(source)
        assertEquals(emptyList<TeamAdmission>(), model.ui.rows)
        assertFalse(model.ui.failed)
        source.rows = listOf(first, first)
        model.open(source)
        assertTrue(model.ui.failed)
        assertNull(model.ui.rows)
        assertTrue(source.decisions.isEmpty())
    }

    @Test
    fun `only offered decisions on current displayed cards are sent`() = runBlocking {
        val model = TeamAdmissionsModel()
        val noNumber = first.copy(safetyNumber = null)
        val source = Controller(listOf(noNumber, dismissOnly))
        model.open(source)
        model.compare(noNumber, true)
        model.compare(dismissOnly, true)
        model.decide(noNumber, AdmissionDecision.Approve)
        model.decide(dismissOnly, AdmissionDecision.Approve)
        model.decide(first, AdmissionDecision.Refuse)
        assertTrue(source.decisions.isEmpty())
        model.decide(noNumber, AdmissionDecision.Refuse)
        assertEquals(listOf(noNumber.id to AdmissionDecision.Refuse), source.decisions)
        assertEquals(listOf(dismissOnly), model.ui.rows)
    }

    @Test
    fun `bulk approval requires every offered safety comparison and reconciles partial success`() = runBlocking {
        val model = TeamAdmissionsModel()
        val source = Controller(listOf(first, second, dismissOnly))
        model.open(source)
        model.compare(first, true)
        model.decide(null, AdmissionDecision.Approve)
        assertTrue(source.decisions.isEmpty())
        model.compare(second, true)
        assertTrue(model.ui.canApproveAll)
        source.reject = second.id
        model.decide(null, AdmissionDecision.Approve)
        assertEquals(listOf(first.id, second.id), source.decisions.map { it.first })
        assertEquals(listOf(second, dismissOnly), model.ui.rows)
        assertTrue(model.ui.failed)
        assertFalse(model.ui.canApproveAll)
    }

    @Test
    fun `a complete comparison admits only the offered devices and reads back the remaining queue`() = runBlocking {
        val model = TeamAdmissionsModel()
        val source = Controller(listOf(first, dismissOnly, second))
        model.open(source)
        model.compare(first, true)
        model.compare(second, true)
        model.decide(null, AdmissionDecision.Approve)
        assertEquals(listOf(first.id to AdmissionDecision.Approve, second.id to AdmissionDecision.Approve), source.decisions)
        assertEquals(listOf(dismissOnly), model.ui.rows)
        assertTrue(model.ui.compared.isEmpty())
        assertFalse(model.ui.failed)
        assertFalse(model.ui.canApproveAll)
    }

    @Test
    fun `a changed safety number or a retiring scope stops a batch`() = runBlocking {
        val model = TeamAdmissionsModel()
        val source = Controller(listOf(first, second))
        model.open(source)
        model.compare(first, true)
        source.rows = listOf(first.copy(safetyNumber = number.reversed()), second)
        model.decide(first, AdmissionDecision.Approve)
        assertTrue(model.ui.failed)
        assertTrue(model.ui.compared.isEmpty())
        assertEquals(number.reversed(), model.ui.rows?.first()?.safetyNumber)

        source.rows = listOf(first, second)
        source.decisions.clear()
        model.open(source)
        model.compare(first, true)
        model.compare(second, true)
        source.afterDecision = { source.current = false }
        model.decide(null, AdmissionDecision.Approve)
        assertEquals(listOf(first.id), source.decisions.map { it.first })
        assertNull(model.ui.rows)
        model.clear()
        assertNull(model.ui.rows)
    }
}
