package com.bringyour.network.ui.burner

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
 * Burner's screens as routes: what each opens with unless it is told, and
 * that the app's tab bar takes each for a screen pushed on the Burner tab.
 */
class BurnerRoutesTest {

    private val message = "202611/4d010000-0000-0000-0000-000000000000"

    private val routes = listOf(
        BurnerRoute.AllInboxes,
        BurnerRoute.Inbox("sam@net.example"),
        BurnerRoute.Message(message),
        BurnerRoute.Search("sam@net.example"),
        BurnerRoute.Category("otter-4821"),
        BurnerRoute.CategoryInbox("otter-4821"),
        BurnerRoute.NewCategory,
        BurnerRoute.NewGroup,
        BurnerRoute.Group("family@net.example"),
        BurnerRoute.MailTools("sam@net.example"),
        BurnerRoute.Cleanup(spam = true),
        BurnerRoute.BlockSender(message),
        BurnerRoute.Blocked,
        BurnerRoute.ChangeSender("sender", "block"),
        BurnerRoute.Records,
        BurnerRoute.Indexer,
        BurnerRoute.Compose("sam@net.example"),
        BurnerRoute.Reply(message),
        BurnerRoute.Forward(message),
        BurnerRoute.Outbox,
        BurnerRoute.Kept("4d010000-0000-0000-0000-000000000000"),
    )

    @Test
    fun aSearchIsOfEverythingAndAMessageFromNoAddressUnlessTheyNameAnInbox() {
        assertEquals("", BurnerRoute.Search().address)
        assertEquals("", BurnerRoute.Search().category)
        assertEquals("", BurnerRoute.Compose().from)
        assertEquals("", BurnerRoute.MailTools().address)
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
