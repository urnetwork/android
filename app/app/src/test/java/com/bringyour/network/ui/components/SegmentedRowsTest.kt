package com.bringyour.network.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rows of choices that share a phone's width: no label breaks inside a
 * word or is cut without an ellipsis, and the choice shows by more than a pale
 * fill. The wiring is read from the sources; the compose tree needs a device.
 */
class SegmentedRowsTest {

    private fun source(path: String): String =
        File("src/main/java/com/bringyour/network/ui/$path").readText()

    @Test
    fun oneWordTakesOneLineAndSeveralWordsWrapBetweenThem() {
        for (word in listOf("Auto", "Automatisch", "Automatycznie", "Автоматически", "自動", " Web ")) {
            assertEquals(word, 1, segmentLabelMaxLines(word))
        }
        for (words in listOf("Phát trực tuyến", "Moja kwa moja", "Tự động")) {
            assertEquals(words, 2, segmentLabelMaxLines(words))
        }
    }

    @Test
    fun everySegmentedRowDrawsItsLabelsWithTheSharedRule() {
        val rows = File("src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.readText().contains(Regex("""\bURSegmented\(""")) && it.name != "URSegmented.kt" }
            .map { it.name }
            .toSet()
        assertEquals(setOf("ConnectActions.kt", "AppearanceSettingsRow.kt", "PointsLeaderboardTab.kt", "DocumentView.kt", "KitControls.kt"), rows)
        assertTrue(source("connect/ConnectActions.kt").contains("SegmentLabel(displayName)"))
        assertTrue(source("settings/AppearanceSettingsRow.kt").contains("SegmentLabel(label)"))
        assertTrue(source("leaderboard/PointsLeaderboardTab.kt").contains("SegmentLabel(options[it].second)"))
    }

    @Test
    fun theAccountMenuShowsTheAppearanceAsIconsReadOutByTheirLabels() {
        val menu = source("components/AccountSwitcher.kt")
        val row = menu.substring(menu.indexOf("fun PopupAppearanceRow()"))
        assertTrue(row.substring(0, row.indexOf("\n}\n")).contains("iconsOnly = true,"))
        assertTrue(row.contains(".testTag(\"acceptance.account.appearance\")"))
        assertTrue(source("settings/AppearanceSettingsRow.kt").contains("contentDescription = label,"))
    }

    @Test
    fun theProvideModeIsAListOfRadioButtonsEverywhere() {
        // four labels side by side fit no phone, and only a pale fill showed the choice
        val picker = source("components/ProvideControlModePicker.kt")
        assertFalse(picker.contains("SegmentedButton"))
        assertTrue(picker.contains("role = Role.RadioButton,"))
        assertTrue(picker.contains("KitChoiceMark("))
    }

    @Test
    fun theOpenAccountRowHasAnEdgeThatShows() {
        // pink at 35% was 1.8 to 2.1:1 on the page
        assertTrue(source("components/URNavListItem.kt").contains(".border(1.dp, Pink)"))
    }
}
