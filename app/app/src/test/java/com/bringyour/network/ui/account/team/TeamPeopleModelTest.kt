package com.bringyour.network.ui.account.team

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamPeopleModelTest {
    @Test
    fun `decodes signed and mirror roles in server order and uses only the bound viewer`() {
        val page = decodePage(
            """{
              "ok":true,"more":true,"members":[
                {"member_id":"$first","email":"owner@example.invalid","role":"owner","role_signed":true,
                 "me":true,"user_id":"not displayed","server_role":"member"},
                {"member_id":"$second","role":"admin","pending":true},
                {"member_id":"$third","role":"future_role","role_signed":true},
                {"member_id":"$fourth"}]
            }""".trimIndent(),
        )
        assertEquals(listOf(first, second, third, fourth), page.people.map { it.id })
        assertEquals(fourth, page.next)
        val (owner, admin, future, unreported) = page.people
        assertEquals("owner@example.invalid", owner.email)
        assertEquals(TeamPeopleRole.Owner, owner.role)
        assertTrue(owner.roleSigned)
        assertTrue(owner.me)
        assertEquals(TeamPeopleRole.Admin, admin.role)
        assertFalse(admin.roleSigned)
        assertTrue(admin.pending)
        assertNull(admin.email)
        assertFalse(admin.me)
        assertNull(future.role)
        assertFalse(future.roleSigned)
        assertNull(unreported.role)

        val later = decodePage("""{"ok":true,"members":[{"member_id":"$third","role":"member"}]}""", after = second)
        assertFalse(later.people.single().me)
        assertFalse(later.people.single().roleSigned)
        assertNull(later.next)
        val unmarkedViewer = decodePage("""{"ok":true,"members":[{"member_id":"$first"}]}""")
        assertFalse(unmarkedViewer.people.single().me)
    }

    @Test
    fun `all supported wire roles have an independent signed label`() {
        TeamPeopleRole.entries.forEach { role ->
            val page = decodePage(
                """{"ok":true,"members":[{"member_id":"$first","role":"${role.wireName}","role_signed":true}]}""",
            )
            assertEquals(role, page.people.single().role)
            assertTrue(page.people.single().roleSigned)
        }
    }

    @Test
    fun `empty is available only after a successful final page`() {
        assertTrue(decodePage("""{"ok":true}""").people.isEmpty())
        assertTrue(decodePage("""{"ok":true,"members":[]}""", after = first).people.isEmpty())
        assertSame(TeamPeopleAnswer.RoleRefused, decode("""{"ok":false,"code":"role","message":"ignored"}"""))
        assertSame(TeamPeopleAnswer.SignedOut, decode("""{"ok":false,"code":"signed_out"}"""))
        assertSame(TeamPeopleAnswer.Retry, decode("""{"ok":false,"code":"error","message":"signed_out"}"""))
        listOf("credential", "wrong_member", "wrong_network", "closed", "unavailable", "session_changed", "upgrade").forEach { code ->
            assertSame(TeamPeopleAnswer.ScopeLost, decode("""{"ok":false,"code":"$code","message":"role"}"""))
        }
        listOf(
            """{}""",
            """{"ok":"true"}""",
            """{"ok":true,"members":null}""",
            """{"ok":true,"more":true}""",
            """{"ok":true,"members":[],"more":true}""",
            """{"ok":true,"code":"role"}""",
            """{"ok":true,"members":[null]}""",
            """{"ok":true,"members":[{"member_id":"$first","role_signed":"true"}]}""",
        ).forEach { assertSame(it, TeamPeopleAnswer.Retry, decode(it)) }
    }

    @Test
    fun `rejects invalid identical or backward UUIDs and contradictory viewer flags`() {
        val invalid = listOf(
            """{"member_id":"00000000-0000-0000-0000-000000000000"}""",
            """{"member_id":"not-an-id"}""",
            """{"member_id":"$first"},{"member_id":"$first"}""",
            """{"member_id":"$second"},{"member_id":"$first"}""",
            """{"member_id":"$first","me":true},{"member_id":"$second","me":true}""",
            """{"member_id":"$second","me":true}""",
        )
        invalid.forEach { rows -> assertSame(TeamPeopleAnswer.Retry, decode("""{"ok":true,"members":[$rows]}""")) }
        assertSame(TeamPeopleAnswer.Retry, decode("""{"ok":true,"members":[{"member_id":"$first"}]}""", after = first))
        assertSame(TeamPeopleAnswer.Retry, decode("""{"ok":true,"members":[{"member_id":"$first"}]}""", after = second))
        assertEquals("{}", teamPeopleRequestJson(null))
        assertEquals("""{"after":"$first"}""", teamPeopleRequestJson(first))
    }

    @Test
    fun `loads fresh pages in both directions and retains a page during a transient retry`() {
        val authority = Authority()
        val model = TeamPeopleModel(Authority::current)
        assertSame(TeamPeopleStatus.Loading, model.ui.status)
        assertNull(model.retry())
        val initial = model.start()
        assertSame(TeamPeopleStatus.Loading, model.ui.status)
        assertNull(model.openPeople())
        assertFalse(model.ui.peopleOpen)
        val firstPage = page(first, hasNext = true)
        model.complete(initial, TeamPeopleAnswer.Page(firstPage), authority)
        assertSame(TeamPeopleStatus.Ready, model.ui.status)
        assertNull(model.openPeople())
        assertTrue(model.ui.peopleOpen)
        val firstVersion = model.ui.pageVersion

        val next = checkNotNull(model.next())
        assertEquals(first, next.after)
        assertSame(authority, next.previousAuthority)
        assertSame(firstPage, model.ui.page)
        assertNull(model.next())
        assertNull(model.previous())
        assertNull(model.retry())
        model.complete(next, TeamPeopleAnswer.Retry, authority)
        assertSame(TeamPeopleStatus.Unavailable, model.ui.status)
        assertSame(firstPage, model.ui.page)
        assertEquals(firstVersion, model.ui.pageVersion)

        val retry = checkNotNull(model.retry())
        assertNotSame(next, retry)
        assertEquals(first, retry.after)
        val laterEmpty = TeamPeoplePage(emptyList(), null)
        model.complete(retry, TeamPeopleAnswer.Page(laterEmpty), authority)
        assertSame(laterEmpty, model.ui.page)
        assertTrue(model.ui.canGoBackPage)
        assertTrue(model.ui.pageVersion > firstVersion)
        assertNull(model.next())

        val previous = checkNotNull(model.previous())
        assertNull(previous.after)
        val changedFirst = page(second, hasNext = true)
        model.complete(previous, TeamPeopleAnswer.Page(changedFirst), authority)
        assertSame(changedFirst, model.ui.page)
        assertFalse(model.ui.canGoBackPage)
        assertEquals(second, checkNotNull(model.next()).after)
    }

    @Test
    fun `role refusal or unproved native authority destroys the page history`() {
        val authority = Authority()
        val model = TeamPeopleModel(Authority::current)
        val initial = model.start()
        model.complete(initial, TeamPeopleAnswer.Page(page(first, hasNext = true)), authority)
        model.openPeople()
        val next = checkNotNull(model.next())
        model.complete(next, TeamPeopleAnswer.RoleRefused, authority)
        assertSame(TeamPeopleStatus.RoleRefused, model.ui.status)
        assertNull(model.ui.page)
        assertNull(model.previous())
        assertNull(model.retry())

        model.reset(TeamPeopleStatus.Unavailable)
        model.complete(model.start(), TeamPeopleAnswer.Page(page(first, hasNext = true)), authority)
        model.openPeople()
        model.complete(checkNotNull(model.next()), TeamPeopleAnswer.Page(page(second, hasNext = true)), authority)
        model.complete(checkNotNull(model.next()), TeamPeopleAnswer.ScopeLost, authority)
        assertSame(TeamPeopleStatus.Unavailable, model.ui.status)
        assertNull(model.ui.page)
        assertFalse(model.ui.canGoBackPage)
        assertNull(checkNotNull(model.retry()).after)
    }

    @Test
    fun `observed scope changes fence publication before a flow notification and keep successor results`() {
        val original = Authority()
        val successor = Authority()
        val model = TeamPeopleModel(Authority::current)
        model.complete(model.start(), TeamPeopleAnswer.Page(page(first, hasNext = true)), original)
        model.openPeople()
        val oldRead = checkNotNull(model.next())
        original.current = false
        assertNull(model.ui.page)
        model.complete(oldRead, TeamPeopleAnswer.Page(page(second)), original)
        assertSame(TeamPeopleStatus.Unavailable, model.ui.status)
        assertNull(model.ui.page)

        val stale = checkNotNull(model.retry())
        model.reset(TeamPeopleStatus.Host(SidecarHostState.NotSignedIn))
        val current = model.start()
        assertFalse(stale.active)
        model.complete(stale, TeamPeopleAnswer.SignedOut)
        assertSame(TeamPeopleStatus.Loading, model.ui.status)
        model.complete(current, TeamPeopleAnswer.Page(page(first)), successor)
        assertSame(TeamPeopleStatus.Ready, model.ui.status)
        assertEquals(first, model.ui.page?.people?.single()?.id)

        model.reset(TeamPeopleStatus.Host(SidecarHostState.Locked))
        model.complete(current, TeamPeopleAnswer.Page(page(first)), successor)
        assertNull(model.ui.page)
        assertEquals(TeamPeopleStatus.Host(SidecarHostState.Locked), model.ui.status)
    }

    @Test
    fun `back cancels paging, restores the overview row, and reopens from the first page`() {
        val authority = Authority()
        val model = TeamPeopleModel(Authority::current)
        model.complete(model.start(), TeamPeopleAnswer.Page(page(first, hasNext = true)), authority)
        model.openPeople()
        model.complete(checkNotNull(model.next()), TeamPeopleAnswer.Page(page(second, hasNext = true)), authority)
        val pending = checkNotNull(model.next())
        assertTrue(model.closePeople())
        assertFalse(pending.active)
        assertFalse(model.ui.peopleOpen)
        assertEquals(1L, model.ui.peopleRowFocus)
        assertSame(TeamPeopleStatus.Ready, model.ui.status)
        model.complete(pending, TeamPeopleAnswer.Page(page(third)), authority)
        assertEquals(second, model.ui.page?.people?.single()?.id)

        val reopening = checkNotNull(model.openPeople())
        assertNull(reopening.after)
        assertTrue(model.ui.peopleOpen)
        assertNull(model.ui.page)
    }

    private fun decode(json: String, after: String? = null): TeamPeopleAnswer = decodeTeamPeopleAnswer(json, first, after)

    private fun decodePage(json: String, after: String? = null): TeamPeoplePage =
        (decode(json, after) as TeamPeopleAnswer.Page).value

    private fun page(id: String, hasNext: Boolean = false): TeamPeoplePage = TeamPeoplePage(
        listOf(TeamPerson(id, null, TeamPeopleRole.Member, roleSigned = false, pending = false, me = false)),
        next = id.takeIf { hasNext },
    )

    private class Authority(var current: Boolean = true)

    private companion object {
        const val first = "00000000-0000-0000-0000-000000000010"
        const val second = "00000000-0000-0000-0000-000000000020"
        const val third = "00000000-0000-0000-0000-000000000030"
        const val fourth = "00000000-0000-0000-0000-000000000040"
    }
}
