package com.bringyour.network.ui.account.team

import com.bringyour.network.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamProvidersModelTest {
    private val idp = "0193f2a4-0000-7000-8000-00000000d001"
    private val next = "0193f2a4-0000-7000-8000-00000000d002"
    private val priya = "0193f2a4-0000-7000-8000-00000000c001"
    private val omar = "0193f2a4-0000-7000-8000-00000000c002"
    private val provider = TeamProvider(idp, "https://idp.example")

    private class Controller : TeamProvidersController {
        override var current = true
        var owner = true
        var state: suspend () -> String = { error("not asked") }
        var plan: suspend () -> String = { error("not asked") }
        var remove: suspend () -> String = { error("not asked") }
        val plans = mutableListOf<String>()
        val removals = mutableListOf<String>()
        var refreshes = 0

        override suspend fun owner() = owner
        override suspend fun state() = state.invoke()
        override suspend fun plan(requestJson: String): String {
            plans += requestJson
            return plan.invoke()
        }
        override suspend fun remove(requestJson: String): String {
            removals += requestJson
            return remove.invoke()
        }
        override fun refresh() {
            refreshes++
        }
    }

    private fun model(controller: Controller) = TeamProvidersModel().apply { bind(controller) }

    private fun state(vararg ids: String, required: Boolean = false, more: Boolean = false) =
        """{"signed_in":true,"team":true,"idp":{"connected":${ids.isNotEmpty()},"sso_required":$required,"more":$more,"providers":[${
            ids.joinToString(",") { """{"idp_id":"$it","issuer":"https://idp.example","client_id":"team-test","client_auth":"private_key_jwt"}""" }
        }],"idp_id":null,"issuer":"","client_id":""},"read_millis":5}"""

    private fun effect(removed: Boolean) =
        """{"ok":true,"removed":$removed,"providers":[],"sso_required":false,"scim_removed":true,"open_count":2,"bounded_count":0,"over_count":1,"members":[""" +
            """{"member_id":"$priya","email":"priya@team-test.example","role":"member","access":"open","reauth_deadline_millis":1796644800000},""" +
            """{"member_id":"$omar","role":"admin","access":"over","reauth_deadline_millis":1764590400000}],"more_members":true}"""

    @Test
    fun `an owner reads whose access stays open before the provider goes and after`() = runBlocking {
        val controller = Controller()
        controller.state = { state(idp) }
        controller.plan = { effect(removed = false) }
        val model = model(controller)
        model.load()
        assertEquals(TeamProvidersRead.Listed(listOf(provider), more = false, signInRequired = false), model.ui.read)
        assertTrue(model.ui.owner)

        model.open(provider)
        val prompt = requireNotNull(model.ui.prompt)
        assertEquals(listOf("""{"idp_id":"$idp"}"""), controller.plans)
        assertEquals("a plan removes nothing", emptyList<String>(), controller.removals)
        assertEquals(listOf(TeamProviderMember(priya, "priya@team-test.example", TeamProviderAccess.Open)), prompt.effect.open)
        assertTrue("a second person of an open access is not named", prompt.effect.moreOpen)
        assertEquals(1, prompt.effect.overCount)
        assertTrue(prompt.effect.syncEnds)

        controller.remove = { effect(removed = true) }
        controller.state = { state() }
        model.confirm(prompt)
        assertEquals(listOf("""{"idp_id":"$idp"}"""), controller.removals)
        assertEquals(1, controller.refreshes)
        assertNull(model.ui.prompt)
        val done = model.ui.outcome?.answer as TeamProviderAnswer.Done
        assertEquals("the owner still reads who to go through", prompt.effect.open, done.effect.open)
        assertEquals(R.string.team_idp_removed, teamProviderOutcomeLine(done))
        model.load()
        assertEquals(TeamProvidersRead.Listed(emptyList(), more = false, signInRequired = false), model.ui.read)
        assertNotNull("reading the list again keeps the names", model.ui.outcome)
    }

    @Test
    fun `a removal without an answer says the provider may be gone`() = runBlocking {
        val lost = listOf<suspend () -> String>(
            { """{"ok":false,"code":"ambiguous","message":"No answer came","removed":false,"providers":[],"members":[]}""" },
            { "" },
            { """{"ok":true,"removed":""" },
            { effect(removed = false) },
            { error("closed") },
        )
        for (answer in lost) {
            val controller = Controller()
            controller.plan = { effect(removed = false) }
            controller.remove = answer
            val model = model(controller)
            model.open(provider)
            model.confirm(requireNotNull(model.ui.prompt))
            assertEquals(TeamProviderOutcome(provider, TeamProviderAnswer.Unknown), model.ui.outcome)
            assertEquals("the list is read again", 1, controller.refreshes)
        }
        assertEquals(R.string.team_idp_unknown, teamProviderOutcomeLine(TeamProviderAnswer.Unknown))
    }

    @Test
    fun `a refused plan opens no question and shows the reason`() = runBlocking {
        val controller = Controller()
        controller.plan = { """{"ok":false,"code":"refused","message":"Stop requiring it before you remove it.","removed":false,"providers":[],"members":[]}""" }
        val model = model(controller)
        model.open(provider)
        assertNull(model.ui.prompt)
        assertFalse(model.ui.busy)
        assertEquals(TeamProviderAnswer.Refused("Stop requiring it before you remove it."), model.ui.outcome?.answer)

        // a plan that cannot be read, or claims a removal, asks for no yes either
        for (answer in listOf("", effect(removed = true), effect(removed = false).replace("\"open\"", "\"unheard\""))) {
            controller.plan = { answer }
            model.open(provider)
            assertNull(answer, model.ui.prompt)
            assertEquals(answer, TeamProviderAnswer.Refused(""), model.ui.outcome?.answer)
        }
    }

    @Test
    fun `only an owner is asked, and one demoted meanwhile removes nothing`() = runBlocking {
        val controller = Controller()
        controller.state = { state(idp) }
        controller.owner = false
        val model = model(controller)
        model.load()
        assertFalse(model.ui.owner)
        model.open(provider)
        assertEquals(TeamProviderAnswer.NotOwner, model.ui.outcome?.answer)
        assertEquals(emptyList<String>(), controller.plans)

        controller.owner = true
        controller.plan = { effect(removed = false) }
        model.open(provider)
        val prompt = requireNotNull(model.ui.prompt)
        controller.owner = false
        model.confirm(prompt)
        assertEquals(TeamProviderAnswer.NotOwner, model.ui.outcome?.answer)
        assertEquals(emptyList<String>(), controller.removals)
    }

    @Test
    fun `a yes counts once and for its own question alone`() = runBlocking {
        val controller = Controller()
        controller.plan = { effect(removed = false) }
        val answer = CompletableDeferred<String>()
        controller.remove = { answer.await() }
        val model = model(controller)
        model.open(provider)
        val old = requireNotNull(model.ui.prompt)
        model.cancel()
        model.confirm(old)
        assertEquals("a question put away takes no yes", emptyList<String>(), controller.removals)

        model.open(provider)
        val prompt = requireNotNull(model.ui.prompt)
        val first = async { model.confirm(prompt) }
        yield()
        assertTrue(model.ui.busy)
        model.confirm(prompt)
        model.open(TeamProvider(next, "https://next.example"))
        answer.complete(effect(removed = true))
        first.await()
        assertEquals(1, controller.removals.size)
        assertEquals("nothing else was planned while it ran", 2, controller.plans.size)
        assertFalse(model.ui.busy)
    }

    @Test
    fun `an answer after the sign-in changed is dropped`() = runBlocking {
        val controller = Controller()
        val answer = CompletableDeferred<String>()
        controller.plan = { answer.await() }
        val model = model(controller)
        val asked = async { model.open(provider) }
        yield()
        controller.current = false
        assertEquals("nothing of the last sign-in shows", TeamProvidersUi(), model.ui)
        val other = Controller()
        model.bind(other)
        answer.complete(effect(removed = false))
        asked.await()
        assertEquals(TeamProvidersUi(), model.ui)
        assertEquals(0, other.refreshes)
    }

    @Test
    fun `the state's providers show as read, and a part that was refused with its reason`() {
        assertEquals(
            TeamProvidersRead.Listed(listOf(provider, provider.copy(id = next)), more = true, signInRequired = true),
            decodeTeamProviders(state(idp, next, required = true, more = true)),
        )
        assertEquals(TeamProvidersRead.Loading, decodeTeamProviders("""{"signed_in":true,"team":true,"read_millis":0}"""))
        assertEquals(TeamProvidersRead.Loading, decodeTeamProviders("""{"signed_in":true,"idp":{"idp_id":"$idp","issuer":"https://idp.example","client_id":"a"},"read_millis":0}"""))
        assertEquals(
            TeamProvidersRead.Unavailable("Only Owners and Admins read this."),
            decodeTeamProviders("""{"signed_in":true,"unavailable":[{"part":"usage","code":"error","message":"no"},{"part":"team_settings","code":"role","message":"Only Owners and Admins read this."}],"read_millis":5}"""),
        )
        assertEquals(TeamProvidersRead.Unavailable(""), decodeTeamProviders("""{"signed_in":true,"team":true,"read_millis":5}"""))
        assertEquals(TeamProvidersRead.Unavailable(""), decodeTeamProviders("not json"))
        assertEquals("an id that is none never becomes a request", TeamProvidersRead.Unavailable(""), decodeTeamProviders(state("nope")))
    }

    @Test
    fun `a state that cannot be read says so and keeps what a removal answered`() = runBlocking {
        val controller = Controller()
        controller.plan = { effect(removed = false) }
        controller.remove = { effect(removed = true) }
        val model = model(controller)
        model.open(provider)
        model.confirm(requireNotNull(model.ui.prompt))
        val outcome = model.ui.outcome
        model.load()
        assertEquals(TeamProvidersRead.Unavailable(""), model.ui.read)
        assertSame(outcome, model.ui.outcome)
    }
}
