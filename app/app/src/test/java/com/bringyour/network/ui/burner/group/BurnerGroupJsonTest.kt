package com.bringyour.network.ui.burner.group

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.burner.BurnerCount
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerMailJson
import com.bringyour.network.ui.burner.BurnerMailSettings
import com.bringyour.network.ui.burner.BurnerRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerGroupJsonTest {
    private val member = "02000000-0000-0000-0000-000000000000"
    private val refused = "09000000-0000-0000-0000-000000000000"
    private val group = GroupTarget("cabin@net.example", "cabin", "group repo")

    @Test
    fun createsAGroupWithTheChosenMemberIdsAndKeepsThePartialReceipt() {
        // sdk/sidecar_mail_book_test.go, TestMailBookGroupActions.
        val action = GroupAction.Create("cabin", "Cabin trip", false, listOf(member, refused), actorId = member)
        assertJson(
            """{"local_part":"cabin","display_name":"Cabin trip","private":false,"member_ids":["$member","$refused"]}""",
            BurnerGroupJson.request(action),
        )
        val answer = BurnerGroupJson.result(
            action,
            """{"ok":true,"added":["$member"],"failed":[{"member_id":"$refused","code":"MAIL_REFUSED","message":"group full"}]}""",
        )
        assertEquals(SidecarAnswer.Done(""), answer.outcome)
        assertEquals(listOf(member), answer.added)
        assertEquals(listOf(GroupMemberResult(refused, SidecarAnswer.Refused("MAIL_REFUSED", "group full"))), answer.failed)
    }

    @Test
    fun aFailedMemberKeepsTheirApprovalAndOtherSuccessfulMembers() {
        val action = GroupAction.Add(group, listOf(member, refused), actorId = member)
        assertJson("""{"group":"cabin","member_ids":["$member","$refused"]}""", BurnerGroupJson.request(action))
        val answer = BurnerGroupJson.result(
            action,
            """{"ok":false,"added":["$member"],"failed":[{"member_id":"$refused","approval_id":"held"}]}""",
        )
        assertTrue(answer.outcome is SidecarAnswer.Refused)
        assertEquals(listOf(member), answer.added)
        assertEquals(listOf(GroupMemberResult(refused, SidecarAnswer.ApprovalPending("held"))), answer.failed)
        assertJson("""{"group":"cabin","member_id":"$member"}""", BurnerGroupJson.request(GroupAction.Remove(group, member)))
        assertJson("""{"local_part":"cabin"}""", BurnerGroupJson.request(GroupAction.Delete(group)))
    }

    @Test
    fun onlyMemberBoundPagesSupplyNamesAndOnlyTeamOwnersAndAdminsCanInvite() {
        val entry = """{"member_id":"$member","user_id":"account","email":"guest@example.test","role":"member"}"""
        val state = """{"signed_in":true,"team":true,"role":"admin","member_id":"$refused","members":[$entry]}"""
        val directory = BurnerGroupJson.directory(state)
        assertTrue(directory.canInvite)
        assertTrue(directory.belongsTo(refused))
        assertFalse(directory.belongsTo(member))
        assertTrue(directory.people.isEmpty())
        assertFalse(directory.copy(role = "network_admin").canInvite)
        assertFalse(directory.copy(team = false).canInvite)
        assertEquals(
            BurnerRead.Ok(GroupMemberPage(listOf(GroupTeamMember(member, "", "guest@example.test")), more = true)),
            BurnerGroupJson.members("""{"ok":true,"members":[$entry],"more":true}"""),
        )
        assertEquals(
            BurnerRead.Failed(BurnerFailure("wrong_member", "")),
            BurnerGroupJson.members("""{"ok":false,"code":"wrong_member","members":[$entry]}"""),
        )
        assertJson("""{"after":"$member"}""", BurnerGroupJson.teamPage(member))
    }

    @Test
    fun anInviteIsOnlyInThePrivateReceipt() {
        val action = GroupAction.Invite("owner-id", "guest@example.test")
        val result = BurnerGroupJson.result(action, """{"ok":true,"invite":"test-code","expire_millis":2000,"fragment":false}""")
        assertEquals("test-code", result.invitation?.code)
        assertEquals(2000L, result.invitation?.expiresMillis)
        assertFalse(result.toString().contains("test-code"))
        // an Owner's or Admin's device answers the link it made of the invite, which is what the person sends
        val linked = BurnerGroupJson.result(action, """{"ok":true,"invite":"test-code","link":"test-code#proof","expire_millis":2000,"fragment":true}""")
        assertEquals("test-code#proof", linked.invitation?.code)
        assertFalse(linked.toString().contains("proof"))
        assertEquals(SidecarAnswer.Done(""), result.outcome)
        val missing = BurnerGroupJson.result(action, """{"ok":true,"invite_id":"$member"}""")
        assertNull(missing.invitation)
        assertEquals(SidecarAnswers.CODE_MALFORMED_ANSWER, (missing.outcome as SidecarAnswer.Refused).code)
    }

    @Test
    fun theGroupPreviewSkipsFormerRowsAndCountsOnlyWithCompleteRepoEvidence() {
        for (missingRepo in listOf(false, true)) {
            val settings = GroupSettings.default()
            val old = """{"id":"old","repo_id":"former","address":"${group.address}","subject":"Former","seen":false,"spam":false}"""
            val unknown = """{"id":"unknown","address":"${group.address}","subject":"Unknown","seen":false,"spam":false}"""
            val first = listOfNotNull(old, unknown.takeIf { missingRepo }).joinToString(",")
            val current = """{"id":"current","repo_id":"${group.repoId}","address":"${group.address}","from":"Dana","subject":"Current","seen":false,"spam":false}"""
            val other = """{"id":"other","repo_id":"${group.repoId}","address":"other@net.example","subject":"Other","seen":false,"spam":false}"""
            val cursors = mutableListOf<String>()
            val read = readGroupPreview(group, settings, BurnerMailSettings.default()) { request ->
                assertEquals(group.address, request.address)
                cursors += request.cursor
                val json = if (request.cursor.isEmpty()) {
                    """{"ok":true,"messages":[$first],"next_cursor":"older","unreadable":0}"""
                } else {
                    """{"ok":true,"messages":[$current,$other],"unreadable":0}"""
                }
                BurnerMailJson.page(json)
            }
            assertEquals(listOf("", "older"), cursors)
            assertEquals(
                BurnerRead.Ok(
                    GroupPreview(
                        unread = if (missingRepo) null else BurnerCount(1, false),
                        latest = listOf(GroupPreviewMessage("current", "Dana", "Current", true)),
                    ),
                ),
                read,
            )
        }
    }

    private fun assertJson(expected: String, actual: String) {
        assertEquals(SidecarJson.parseToJsonElement(expected), SidecarJson.parseToJsonElement(actual))
    }
}
