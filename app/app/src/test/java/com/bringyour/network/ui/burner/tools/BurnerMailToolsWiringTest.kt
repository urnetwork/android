package com.bringyour.network.ui.burner.tools

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Compose wiring that complements BurnerMailToolsScopeTest's member and Book checks. */
class BurnerMailToolsWiringTest {
    private val screen = listOf("", "app/", "app/app/")
        .map { File(it + "src/main/java/com/bringyour/network/ui/burner/tools/BurnerMailToolsScreen.kt") }
        .first { it.isFile }.readText()

    @Test
    fun onlyTheReviewedInboxOrGroupShowsTheFourComingRows() {
        assertTrue(screen.contains("launch?.current != true -> BurnerMailToolsStatus.Unavailable"))
        assertTrue(screen.contains("check == null -> BurnerMailToolsStatus.Checking"))
        assertTrue(screen.contains(
            "check.status == BurnerMailToolsStatus.Available && review?.allows(check) != true -> BurnerMailToolsStatus.Unavailable",
        ))
        val available = screen.substringAfter("if (status == BurnerMailToolsStatus.Available) {", "")
            .substringBefore("\n        }")
        val rows = Regex("""BurnerComingRow\(titleId = R\.string\.(\w+)\)""")
        assertEquals(
            listOf(
                "burner_mail_tools_unsubscribe", "burner_spam_model",
                "burner_mail_tools_auto_report", "burner_mail_tools_events",
            ),
            rows.findAll(available).map { it.groupValues[1] }.toList(),
        )
        assertEquals(4, rows.findAll(screen).count())
        for (action in listOf(
            "clickable", "onClick", "Button", "Switch", "Checkbox", "toggleable", "openUri", "viewModel.",
        )) {
            assertFalse(action, available.contains(action))
        }
    }

    @Test
    fun calendarsStillRequiresThePresentedReviewAndCheck() {
        assertTrue(screen.contains("BurnerMailToolsAction(status = status, unavailable = unavailable)"))
        assertTrue(screen.contains("viewModel.openCalendars(review, check, openCalendars)"))
        assertTrue(screen.contains("val available = status == BurnerMailToolsStatus.Available"))
        assertTrue(screen.contains("enabled = available"))
        assertTrue(screen.contains("Text(stringResource(id = R.string.calendar_links_title))"))
    }
}
