package com.bringyour.network.ui.burner

import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.shell.TabSelection
import com.bringyour.network.ui.shell.tabForDestination
import com.bringyour.network.ui.shell.tabSelection
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Burner's screens as routes: what each is until its track builds it, and
 * that the app's tab bar takes each for a screen pushed on the Burner tab.
 */
class BurnerRoutesTest {

    private val routes = listOf(
        BurnerRoute.AllInboxes,
        BurnerRoute.Inbox("sam@net.example"),
        BurnerRoute.Message("202611/4d010000-0000-0000-0000-000000000000"),
        BurnerRoute.Search("sam@net.example"),
        BurnerRoute.Category("otter-4821"),
        BurnerRoute.CategoryInbox("otter-4821"),
        BurnerRoute.CategoryLogin("otter-4821"),
        BurnerRoute.NewCategory,
        BurnerRoute.NewGroup,
        BurnerRoute.Group("family@net.example"),
        BurnerRoute.GroupPeople("family@net.example"),
        BurnerRoute.Indexer,
        BurnerRoute.Compose("sam@net.example"),
        BurnerRoute.Reply("202611/4d010000-0000-0000-0000-000000000000"),
        BurnerRoute.Forward("202611/4d010000-0000-0000-0000-000000000000"),
        BurnerRoute.Outbox,
        BurnerRoute.Kept("4d010000-0000-0000-0000-000000000000"),
        // B18's Mail tools, opened from the inbox entry that holds its launch, and their Calendars
        BurnerRoute.MailTools("inbox-entry", null),
        BurnerRoute.MailToolsCalendars,
    )

    @Test
    fun everyScreenHasItsNameAndItsLineUntilItIsBuilt() {
        assertEquals(
            listOf(
                // the lists of mail, a message and search are built
                null,
                null,
                null,
                null,
                // the category, its inbox and the two login flows are built
                null,
                null,
                null,
                null,
                // group creation, group details and adding people are built
                null,
                null,
                null,
                R.string.burner_indexer,
                // and so are writing a message, in its three ways, and the Outbox
                null,
                null,
                null,
                null,
                null,
                // and the Mail tools with their Calendars
                null,
                null,
            ),
            routes.map { burnerComing(it)?.titleId },
        )
        // every line is its own
        val lines = routes.mapNotNull { burnerComing(it)?.lineId }
        assertEquals(1, lines.size)
        assertEquals(lines.size, lines.toSet().size)
    }

    @Test
    fun aSearchIsOfEverythingAndAMessageFromNoAddressUnlessTheyNameAnInbox() {
        assertEquals("", BurnerRoute.Search().address)
        assertEquals("", BurnerRoute.Search().category)
        assertEquals("", BurnerRoute.Compose().from)
    }

    @Test
    fun groupInboxAndSearchKeepTheirRepoThroughSavedNavigation() {
        val inbox = BurnerRoute.Inbox("family@net.example", fromGroup = true, groupRepoId = "family-repo")
        val search = BurnerRoute.Search(address = inbox.address, groupRepoId = inbox.groupRepoId)
        val savedInbox = Json.encodeToString(BurnerRoute.Inbox.serializer(), inbox)
        val savedSearch = Json.encodeToString(BurnerRoute.Search.serializer(), search)
        assertEquals(inbox, Json.decodeFromString<BurnerRoute.Inbox>(savedInbox))
        assertEquals(search, Json.decodeFromString<BurnerRoute.Search>(savedSearch))
        val personal = Json.decodeFromString<BurnerRoute.Inbox>("""{"address":"sam@net.example"}""")
        assertEquals(BurnerRoute.Inbox("sam@net.example"), personal)
    }

    @Test
    fun everyScreenIsOneOfTheRoutes() {
        // a route the list above lacks would have no test here
        assertEquals(
            routes.map { it::class.simpleName }.toSet(),
            BurnerRoute::class.sealedSubclasses.map { it.simpleName }.toSet(),
        )
    }

    @Test
    fun theTabBarTakesThemForScreensPushedOnBurner() {
        val burner = TopLevelScaffoldRoutes.BURNER_CONTAINER
        for (route in routes) {
            // a destination's route string begins with its serial name
            val name = serializer(route::class.java).descriptor.serialName
            assertTrue(name, name.startsWith("com.bringyour.network.ui.burner.BurnerRoute."))
            val known = Route.fromString(name)
            assertNull(name, known)
            // it selects no other tab, and a tap on Burner returns to its home
            assertNull(name, tabForDestination(known))
            assertEquals(name, TabSelection.PopToRoot(Route.BurnerHome), tabSelection(burner, burner, known))
        }
    }
}
