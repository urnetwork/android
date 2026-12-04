package com.bringyour.network.ui.burner

import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.shell.TabSelection
import com.bringyour.network.ui.shell.tabForDestination
import com.bringyour.network.ui.shell.tabSelection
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
        BurnerRoute.NewCategory,
        BurnerRoute.NewGroup,
        BurnerRoute.Group("family@net.example"),
        BurnerRoute.Indexer,
        BurnerRoute.Compose,
        BurnerRoute.Reply("202611/4d010000-0000-0000-0000-000000000000"),
        BurnerRoute.Forward("202611/4d010000-0000-0000-0000-000000000000"),
    )

    @Test
    fun everyScreenHasItsNameAndItsLineUntilItIsBuilt() {
        assertEquals(
            listOf(
                // the lists of mail and a message are built
                null,
                null,
                null,
                R.string.burner_search_title,
                R.string.burner_category,
                R.string.burner_new_category,
                R.string.burner_new_group,
                R.string.burner_group,
                R.string.burner_indexer,
                R.string.burner_new_message,
                R.string.burner_reply,
                R.string.burner_forward,
            ),
            routes.map { burnerComing(it)?.titleId },
        )
        // an answer and a message passed on will be written as a new one is;
        // every other line is its own
        val lines = routes.mapNotNull { burnerComing(it)?.lineId }
        assertEquals(1, lines.takeLast(3).toSet().size)
        assertEquals(lines.size - 2, lines.toSet().size)
    }

    @Test
    fun aSearchIsOfEverythingUnlessItNamesAnInbox() {
        assertEquals("", BurnerRoute.Search().address)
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
