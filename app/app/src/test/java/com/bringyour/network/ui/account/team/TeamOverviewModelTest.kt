package com.bringyour.network.ui.account.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamOverviewModelTest {
    private class SignIn(var current: Boolean = true)

    @Test
    fun `only a freshly verified admin in the opening membership may open Team admin methods`() {
        val model = TeamOverviewModel(SignIn::current)
        val signIn = SignIn()
        model.bind(signIn, TeamOverviewAccount.Member("Work"))
        assertFalse(model.open(TeamSection.Add))
        assertFalse(model.openAdmin(TeamSection.Add, verified = false))
        assertTrue(model.openAdmin(TeamSection.Add, verified = true))
        assertTrue(model.ui.needsAdmin)
        assertFalse(model.open(TeamSection.Waiting))
        assertFalse(model.openAdmin(TeamSection.Waiting, verified = false))
        assertTrue(model.openAdmin(TeamSection.Waiting, verified = true))
        assertEquals(TeamSection.Add, model.ui.parent)
        assertTrue(model.back())
        assertEquals(TeamSection.Add, model.ui.section)
        assertTrue(model.openAdmin(TeamSection.AuthKeys, verified = true))
        model.leaveAdmin()
        assertEquals(TeamSection.Overview, model.ui.section)
        assertFalse(model.back())
        assertTrue(model.openAdmin(TeamSection.IdentityProvider, verified = true))
        assertTrue(model.back())
        assertTrue(model.openAdmin(TeamSection.Domain, verified = true))
        assertTrue(model.back())
        assertFalse(model.open(TeamSection.Roles))
        assertFalse(model.openAdmin(TeamSection.Roles, verified = false))
        assertTrue(model.openAdmin(TeamSection.Roles, verified = true))
        assertTrue(model.ui.needsAdmin)
        signIn.current = false
        assertNull(model.ui.account)
        assertFalse(model.openAdmin(TeamSection.Add, verified = true))
    }

    @Test
    fun `admin entry never elevates a memberless or standing account and direct Waiting stays member scoped`() {
        val model = TeamOverviewModel(SignIn::current)
        for (account in listOf(TeamOverviewAccount.Memberless, TeamOverviewAccount.Standing("Team"))) {
            model.bind(SignIn(), account)
            assertFalse(model.openAdmin(TeamSection.Add, verified = true))
        }
        model.bind(SignIn(), TeamOverviewAccount.Member("Work"))
        assertFalse(model.openAdmin(TeamSection.Waiting, verified = true))
        assertTrue(model.open(TeamSection.Waiting))
        assertFalse(model.ui.needsAdmin)
        model.leaveAdmin()
        assertEquals(TeamSection.Waiting, model.ui.section)
    }

    @Test
    fun `a standing team directory without a member claim cannot enter People Waiting or the personal plan`() {
        val model = TeamOverviewModel(SignIn::current)
        model.bind(SignIn(), TeamOverviewAccount.Standing("Converted"))
        assertFalse(model.open(TeamSection.People))
        assertFalse(model.open(TeamSection.Waiting))
        assertFalse(model.open(TeamSection.Plan))
    }

    @Test
    fun `a signed team member lands on the overview and opens People explicitly`() {
        val model = TeamOverviewModel(SignIn::current)
        val member = TeamOverviewAccount.Member("Work")
        model.bind(SignIn(), member)
        assertEquals(TeamOverviewUi(account = member), model.ui)
        assertFalse(model.open(TeamSection.Plan))
        assertTrue(model.open(TeamSection.People))
        assertFalse(model.open(TeamSection.People))
        assertTrue(model.back())
        assertEquals(TeamSection.Overview, model.ui.section)
        assertEquals(member, model.ui.account)
        assertEquals(1L, model.ui.peopleFocus)
    }

    @Test
    fun `a valid memberless sign-in can read the personal plan without entering People`() {
        val model = TeamOverviewModel(SignIn::current)
        model.bind(SignIn(), TeamOverviewAccount.Memberless)
        assertFalse(model.open(TeamSection.People))
        assertTrue(model.open(TeamSection.Plan))
        assertEquals(TeamSection.Plan, model.ui.section)
        assertTrue(model.back())
        assertFalse(model.back())
        assertEquals(0L, model.ui.peopleFocus)
    }

    @Test
    fun `unknown and superseded sign-ins cannot open either section or retain the team name`() {
        val model = TeamOverviewModel(SignIn::current)
        assertFalse(model.open(TeamSection.Plan))
        assertFalse(model.open(TeamSection.People))
        val old = SignIn()
        model.bind(old, TeamOverviewAccount.Member("Former team"))
        assertTrue(model.open(TeamSection.People))
        old.current = false
        assertEquals(TeamOverviewUi(), model.ui)
        assertFalse(model.open(TeamSection.Plan))
        model.bind(SignIn(), TeamOverviewAccount.Memberless)
        assertEquals(TeamSection.Overview, model.ui.section)
        model.clear()
        assertNull(model.ui.account)
    }

    @Test
    fun `absent native enrollment clears the directory but a matching sign-in retains Back and Retry`() {
        val model = TeamOverviewModel(SignIn::current)
        val people = TeamPeopleModel(SignIn::current)
        val original = SignIn()
        val team = TeamOverviewAccount.Member("Work")
        model.bind(original, team)
        assertTrue(model.open(TeamSection.People))
        people.complete(people.start(), TeamPeopleAnswer.ScopeLost)
        model.directoryScopeLost(original, sameClaim = true)
        assertNull(people.ui.page)
        assertNull(checkNotNull(people.retry()).after)
        assertEquals(TeamSection.People, model.ui.section)
        assertTrue(model.back())
        assertEquals(team, model.ui.account)

        val replacement = SignIn()
        model.bind(replacement, TeamOverviewAccount.Memberless)
        model.directoryScopeLost(original, sameClaim = false)
        assertEquals(TeamOverviewAccount.Memberless, model.ui.account)
        model.directoryScopeLost(replacement, sameClaim = false)
        assertEquals(TeamOverviewUi(), model.ui)
    }

    @Test
    fun `directory role refusal stays within People and Back returns to the same team`() {
        val owner = SignIn()
        val overview = TeamOverviewModel(SignIn::current)
        val people = TeamPeopleModel(SignIn::current)
        val account = TeamOverviewAccount.Member("Work")
        overview.bind(owner, account)
        assertTrue(overview.open(TeamSection.People))
        people.complete(people.start(), TeamPeopleAnswer.RoleRefused, owner)
        assertEquals(TeamPeopleStatus.RoleRefused, people.ui.status)
        assertEquals(TeamSection.People, overview.ui.section)
        assertTrue(overview.back())
        assertEquals(account, overview.ui.account)
    }
}
