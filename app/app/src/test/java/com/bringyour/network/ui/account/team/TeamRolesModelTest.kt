package com.bringyour.network.ui.account.team

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeamRolesModelTest {
    private val roleId = "00000000-0000-0000-0000-000000000001"
    private val laptop = "00000000-0000-0000-0000-000000000010"
    private val server = "00000000-0000-0000-0000-000000000020"
    private val anaId = "00000000-0000-0000-0000-0000000000a1"
    private val benId = "00000000-0000-0000-0000-0000000000b1"
    private val digest = "ab".repeat(32)

    private val ana = TeamRolePerson("ana@acme.example", anaId, "it_admin", rightsDue = false)
    private val build = TeamRoleReach(listOf("tag:build"), listOf("tcp:22"), listOf("dial"))
    private val support = TeamOwnRole(
        roleId, "support", "100.64.4.0/24", hostCount = 254, heldCount = 1, managementName = "it_admin",
        people = listOf(ana), reach = listOf(build), further = false,
        devices = listOf(TeamRoleDevice(laptop, "100.64.4.7", inRange = true)),
    )
    private val plan = TeamRolePlan(
        digest, previewOnly = false, previous = support, role = support, moves = null, failedTests = 0, names = emptyList(),
        readers = emptyList(), unseated = emptyList(), enclaves = emptyList(), rulesAdded = 1, rulesRemoved = 0,
    )

    private inner class Controller(
        var listed: TeamRolesAnswer<TeamOwnRoles> = TeamRolesAnswer.Done(TeamOwnRoles(listOf(support))),
        var planned: TeamRolesAnswer<TeamRolePlan> = TeamRolesAnswer.Done(plan),
        var saved: TeamRolesAnswer<Unit> = TeamRolesAnswer.Done(Unit),
    ) : TeamRolesController {
        override var current = true
        var gate: CompletableDeferred<Unit>? = null
        val plans = mutableListOf<TeamRoleChange>()
        val saves = mutableListOf<Pair<TeamRoleChange, String>>()

        override suspend fun roles() = listed
        override suspend fun plan(change: TeamRoleChange): TeamRolesAnswer<TeamRolePlan> {
            plans += change
            gate?.await()
            return planned
        }
        override suspend fun save(change: TeamRoleChange, digest: String): TeamRolesAnswer<Unit> {
            saves += change to digest
            gate?.await()
            return saved
        }
    }

    private fun <Value> done(answer: TeamRolesAnswer<Value>): Value = (answer as TeamRolesAnswer.Done).value

    private suspend fun editing(source: Controller, draft: TeamRoleDraft): TeamRolesModel {
        val model = TeamRolesModel()
        model.open(source)
        model.show(support)
        model.edit(support)
        model.draft(draft)
        return model
    }

    private fun rolesJson(moves: String) = """{"ok":true,"roles":[{"role_id":"$roleId","name":"support","group":"support",
        "tag":"support","range":"100.64.4.0/24","host_count":254,"held_count":2,"management_role":"it_admin",
        "people":[{"email":"ana@acme.example","member_id":"$anaId","role":"it_admin"},
          {"email":"ben@acme.example","member_id":"$benId","role":"member","management_due":true},{"email":"cleo@acme.example"}],
        "reach":[{"to":["tag:build","tag:web"],"ports":["tcp:22","tcp:443"],"allow":["dial"]},{"to":["tag:db"],"allow":["dial","ssh"]}],
        "further":true,"devices":[{"sidecar_id":"$laptop","address":"100.64.4.7","in_range":true},
          {"sidecar_id":"$server","address":"100.64.200.9"},{"sidecar_id":"$benId"}]}]$moves}"""

    @Test
    fun `a role shows its range its people what it reaches and which of its devices stand outside it`() {
        val all = done(decodeTeamOwnRoles(rolesJson(""","address_moves":{"state":"waiting","devices":["$server"],"devices_more":true}""")))
        val role = all.roles.single()
        assertEquals("support", role.name)
        assertEquals("100.64.4.0/24", role.range)
        assertEquals(2 to 254, role.heldCount to role.hostCount)
        assertEquals(TeamPeopleRole.ItAdmin, teamRoleOf(role.managementName))
        assertEquals(listOf(anaId, benId, null), role.people.map { it.memberId })
        assertEquals(listOf(false, true, false), role.people.map { it.rightsDue })
        assertEquals(listOf("tag:build,tag:web#tcp:22,tcp:443", "tag:db (dial, ssh)"), role.reach.map { it.line })
        assertTrue(role.further)
        assertEquals(
            listOf(TeamRoleDeviceNotice.None, TeamRoleDeviceNotice.Outside, TeamRoleDeviceNotice.NoAddress),
            role.devices.map { role.deviceNotice(it, all.moves) },
        )
        assertEquals(TeamAddressMoves(TeamAddressMovesState.Waiting, listOf(server), more = true), all.moves)
        // a daemon from before the moves says nothing of them
        assertNull(done(decodeTeamOwnRoles(rolesJson(""))).moves)
    }

    @Test
    fun `a device outside the range is on its way only once addresses move and waits for room in a full range`() {
        val outside = TeamRoleDevice(server, "100.64.200.9", inRange = false)
        val on = TeamAddressMoves(TeamAddressMovesState.On)
        assertEquals(TeamRoleDeviceNotice.MovesOnceOn, support.deviceNotice(outside, on))
        assertEquals(TeamRoleDeviceNotice.MovesWithRoom, support.copy(heldCount = 254).deviceNotice(outside, on))
        for (moves in listOf(null, TeamAddressMoves(TeamAddressMovesState.Ready), TeamAddressMoves(TeamAddressMovesState.Waiting))) {
            assertEquals(TeamRoleDeviceNotice.Outside, support.deviceNotice(outside, moves))
        }
    }

    @Test
    fun `the person reads until when devices keep their addresses`() {
        val ready = TeamAddressMoves(TeamAddressMovesState.Ready)
        assertEquals(TeamMovesNotice.FromNextChange, teamMovesNotice(ready, planned = false))
        assertEquals(TeamMovesNotice.FromThisSave, teamMovesNotice(ready, planned = true))
        for (planned in listOf(false, true)) {
            assertEquals(TeamMovesNotice.None, teamMovesNotice(null, planned))
            assertEquals(TeamMovesNotice.None, teamMovesNotice(TeamAddressMoves(TeamAddressMovesState.On), planned))
            assertEquals(TeamMovesNotice.Unknown, teamMovesNotice(TeamAddressMoves(TeamAddressMovesState.Waiting), planned))
            assertEquals(
                TeamMovesNotice.UpdateFirst,
                teamMovesNotice(TeamAddressMoves(TeamAddressMovesState.Waiting, listOf(server)), planned),
            )
        }
        // a state from a later version promises no move
        val later = done(decodeTeamOwnRoles("""{"ok":true,"roles":[],"address_moves":{"state":"later"}}"""))
        assertEquals(TeamMovesNotice.Unknown, teamMovesNotice(later.moves, planned = true))
    }

    @Test
    fun `a draft becomes the request the sdk takes and keeps what the person did not touch`() {
        val added = TeamRoleDraft(
            name = " support ", group = "staff@idp.example", range = "/23", people = "ana@acme.example, ben@acme.example\nana@acme.example",
            reach = "tag:build#tcp:22\n\n tag:web , tag:db \n", management = "auditor",
        ).change(null)
        assertEquals(
            Json.parseToJsonElement(
                """{"name":"support","new":true,"group":"staff@idp.example","range":"/23",
                  "add_people":["ana@acme.example","ben@acme.example"],
                  "add_reach":[{"to":["tag:build"],"ports":["tcp:22"]},{"to":["tag:web","tag:db"]}],"management_role":"auditor"}""",
            ),
            Json.parseToJsonElement(checkNotNull(added).json()),
        )
        val changed = TeamRoleDraft(leaving = setOf(ana.email, "gone@acme.example"), dropped = setOf(build)).change(support)
        assertEquals(
            Json.parseToJsonElement(
                """{"name":"support","remove_people":["ana@acme.example"],
                  "remove_reach":[{"to":["tag:build"],"ports":["tcp:22"],"allow":["dial"]}],"management_role":"none","digest":"$digest"}""",
            ),
            Json.parseToJsonElement(checkNotNull(changed).json(digest)),
        )
        // nothing asked, no name, and an access that is none
        assertNull(TeamRoleDraft(management = "it_admin").change(support))
        assertNull(TeamRoleDraft(name = "  ").change(null))
        for (line in listOf("#tcp:22", "tag:build#", "tag:build#tcp:22#tcp:80", "tag:build,", "tag build")) {
            val draft = TeamRoleDraft(name = "support", reach = line)
            assertFalse(line, draft.reachReads)
            assertNull(line, draft.change(null))
        }
    }

    private fun planJson(fields: String) = """{"ok":true,"plan":{$fields}}"""

    private val roleJson = """{"role_id":"$roleId","name":"support","range":"100.64.4.0/24","people":[],"reach":[]}"""

    @Test
    fun `a plan shows the member each email stands for and is refused where it is not whole`() {
        val whole = done(decodeTeamRolePlan(planJson(
            """"digest":"$digest","role":$roleJson,"failed_test_count":2,"preview_only":true,"address_moves":{"state":"ready"},
              "rules":{"resolutions":[{"kind":"user","text":"ben@acme.example","id":"$benId","previous_id":"$anaId","role":"member",
                "sidecar_ids":["$laptop"]},{"kind":"user","text":"eve@acme.example","id":"$server","member_unknown":true}],
              "readers":[{"repo_id":"$roleId","added":["$laptop"],"removed":[]}],"unseated":[{"repo_id":"$roleId","reader_count":3,
                "sidecar_ids":["$server"]}],"enclave_checks":[{"dst":["tag:sidecar"],"users":["dev"],"check":"12h"}],
              "rules_added":["$anaId"],"rules_removed":[]}""",
        )))
        assertEquals(
            listOf(
                TeamRoleName("ben@acme.example", benId, anaId, "member", 1, person = true, stranger = false),
                TeamRoleName("eve@acme.example", server, null, "", 0, person = true, stranger = true),
            ),
            whole.names,
        )
        assertEquals(listOf(TeamRoleReaders(roleId, 1, 0)), whole.readers)
        assertEquals(listOf(TeamRoleUnseated(roleId, 1)), whole.unseated)
        assertEquals(listOf("tag:sidecar"), whole.enclaves)
        assertEquals(1 to 0, whole.rulesAdded to whole.rulesRemoved)
        assertFalse(whole.canSave)
        assertFalse(whole.copy(failedTests = 0).canSave)
        assertFalse(whole.copy(previewOnly = false).canSave)
        assertTrue(whole.copy(failedTests = 0, previewOnly = false).canSave)

        for (fields in listOf(
            """"role":$roleJson,"rules":{}""",
            """"digest":"$digest","role":$roleJson""",
            """"digest":"$digest","rules":{}""",
            """"digest":"$digest","role":$roleJson,"rules":{"resolutions":[7]}""",
        )) {
            assertEquals(fields, TeamRolesAnswer.Refused(""), decodeTeamRolePlan(planJson(fields)))
        }
        assertEquals(
            TeamRolesAnswer.Refused("the team has no member eve@acme.example: invite them first"),
            decodeTeamRolePlan("""{"ok":false,"code":"request","message":"the team has no member eve@acme.example: invite them first"}"""),
        )
        assertEquals(TeamRolesAnswer.Refused(""), decodeTeamRoleSaved("""{"ok":true}"""))
        assertEquals(TeamRolesAnswer.Refused(""), decodeTeamRoleSaved("saved"))
    }

    @Test
    fun `whoever keeps management rights the role no longer gives is named`() {
        assertEquals(emptyList<TeamRolePerson>(), plan.rightsKept)
        assertEquals(listOf(ana), plan.copy(role = support.copy(people = emptyList())).rightsKept)
        assertEquals(listOf(ana), plan.copy(role = support.copy(managementName = "auditor")).rightsKept)
        assertEquals(listOf(ana), plan.copy(role = null).rightsKept)
        val due = support.copy(people = listOf(ana.copy(roleName = "member", rightsDue = true)))
        assertEquals(emptyList<TeamRolePerson>(), plan.copy(previous = due, role = null).rightsKept)
    }

    @Test
    fun `nothing is signed but the plan on the screen with its own digest`() = runBlocking {
        val source = Controller()
        val model = editing(source, TeamRoleDraft(range = "/23", management = "it_admin"))
        model.save()
        assertTrue(source.saves.isEmpty())
        model.review()
        assertTrue(source.saves.isEmpty())
        val review = model.ui.page as TeamRolesPage.Review
        assertEquals(TeamRoleChange("support", range = "/23"), review.change)
        model.save()
        assertEquals(listOf(TeamRoleChange("support", range = "/23") to digest), source.saves)
        assertEquals(TeamRolesPage.Roles(TeamOwnRoles(listOf(support)), saved = true), model.ui.page)
    }

    @Test
    fun `a plan that cannot be saved is shown and never sent`() = runBlocking {
        for (kept in listOf(plan.copy(failedTests = 1), plan.copy(previewOnly = true))) {
            val source = Controller(planned = TeamRolesAnswer.Done(kept))
            val model = editing(source, TeamRoleDraft(range = "/23", management = "it_admin"))
            model.review()
            assertEquals(kept, (model.ui.page as TeamRolesPage.Review).plan)
            model.save()
            assertTrue(source.saves.isEmpty())
        }
    }

    @Test
    fun `a refused plan or save leaves what the person typed and says why`() = runBlocking {
        val draft = TeamRoleDraft(people = "eve@acme.example", management = "it_admin")
        val source = Controller(planned = TeamRolesAnswer.Refused("invite them first"))
        val model = editing(source, draft)
        model.review()
        val edit = TeamRolesPage.Edit(TeamOwnRoles(listOf(support)), support, draft)
        assertEquals(TeamRolesUi(edit, refusal = "invite them first"), model.ui)
        source.planned = TeamRolesAnswer.Done(plan)
        source.saved = TeamRolesAnswer.Refused("the rules changed since")
        model.review()
        model.save()
        assertEquals(TeamRolesUi(edit, refusal = "the rules changed since"), model.ui)
    }

    @Test
    fun `a preview of another role or of a role left standing is not taken for the change`() = runBlocking {
        val source = Controller(planned = TeamRolesAnswer.Done(plan.copy(role = support.copy(name = "ops"))))
        val model = editing(source, TeamRoleDraft(range = "/23", management = "it_admin"))
        model.review()
        assertEquals("", model.ui.refusal)
        assertTrue(model.ui.page is TeamRolesPage.Edit)
        assertTrue(model.back())
        source.planned = TeamRolesAnswer.Done(plan)
        model.takeAway(support)
        assertEquals("", model.ui.refusal)
        source.planned = TeamRolesAnswer.Done(plan.copy(role = null))
        model.takeAway(support)
        assertEquals(TeamRoleChange("support", remove = true), (model.ui.page as TeamRolesPage.Review).change)
    }

    @Test
    fun `going back drops a plan on its way and waits for a save on its way`() = runTest {
        val source = Controller()
        val model = editing(source, TeamRoleDraft(range = "/23", management = "it_admin"))
        source.gate = CompletableDeferred()
        val planning = launch { model.review() }
        runCurrent()
        assertTrue(model.ui.busy)
        assertTrue(model.back())
        source.gate?.complete(Unit)
        planning.join()
        assertEquals(TeamRolesPage.Role(TeamOwnRoles(listOf(support)), support), model.ui.page)

        source.gate = null
        model.edit(support)
        model.draft(TeamRoleDraft(range = "/23", management = "it_admin"))
        model.review()
        source.gate = CompletableDeferred()
        val saving = launch { model.save() }
        runCurrent()
        assertTrue(model.back())
        assertTrue(model.ui.page is TeamRolesPage.Review)
        model.save()
        assertEquals(1, source.saves.size)
        source.gate?.complete(Unit)
        saving.join()
        assertEquals(TeamRolesPage.Roles(TeamOwnRoles(listOf(support)), saved = true), model.ui.page)
        assertFalse(model.back())
    }

    @Test
    fun `a lost sign-in or standing shows no role and a failed list is not an empty one`() = runBlocking {
        val model = TeamRolesModel()
        model.open(null)
        assertEquals(TeamRolesPage.Failed(), model.ui.page)
        val source = Controller()
        model.open(source)
        assertEquals(TeamRolesPage.Roles(TeamOwnRoles(listOf(support))), model.ui.page)
        source.current = false
        assertEquals(TeamRolesPage.Failed(), model.ui.page)
        assertFalse(model.back())
        source.current = true
        source.listed = TeamRolesAnswer.Refused("no verified log yet")
        model.open(source)
        assertEquals(TeamRolesPage.Failed("no verified log yet"), model.ui.page)
        source.listed = TeamRolesAnswer.ScopeLost
        model.open(source)
        assertEquals(TeamRolesPage.Failed(), model.ui.page)
    }
}
