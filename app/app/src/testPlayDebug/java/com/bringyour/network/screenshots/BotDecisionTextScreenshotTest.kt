package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.BotQuestionOption
import com.bringyour.network.ui.bot.BotQuestionPart
import com.bringyour.network.ui.bot.run.BotDisclosureText
import com.bringyour.network.ui.bot.run.BotRunCard
import com.bringyour.network.ui.bot.run.BotRunCut
import com.bringyour.network.ui.bot.run.BotRunDeadlineActions
import com.bringyour.network.ui.bot.run.BotRunDeadlineUi
import com.bringyour.network.ui.bot.run.BotRunDetails
import com.bringyour.network.ui.bot.run.BotRunDisclosure
import com.bringyour.network.ui.bot.run.BotRunModelPrice
import com.bringyour.network.ui.bot.run.BotRunQuestion
import com.bringyour.network.ui.bot.run.BotRunQuestionActions
import com.bringyour.network.ui.bot.run.BotRunQuestionCard
import com.bringyour.network.ui.bot.run.BotRunRequest
import com.bringyour.network.ui.bot.run.BotRunRequestActions
import com.bringyour.network.ui.bot.run.BotRunRequestCard
import com.bringyour.network.ui.bot.run.BotRunRequestOption
import com.bringyour.network.ui.bot.run.BotRunStep
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

private const val LARGEST = 2.0f

// a narrow phone's width, and a window as tall as all the texts
private const val NARROW = "w360dp-h1500dp-port-xhdpi"
private const val NARROW_TALL = "w360dp-h3400dp-port-xhdpi"

/**
 * What a person decides by is never cut: a paid model with its price where a
 * plan reached its limit (T23), the answers to a question (T32), the lines of
 * a disclosure (T22), and the steps and cuts of a run (T33). Drawn with long
 * texts on a narrow phone, in English and in German, at the usual and at the
 * largest text size. The test fails on a cut text, so nobody has to see it.
 */
class BotDecisionTextScreenshotTest : ScreenshotTest() {

    @Test @Config(qualifiers = NARROW)
    fun answers() = whole("bot-long-answers-narrow") { Answers() }

    @Test @Config(qualifiers = "de-$NARROW")
    fun answersInGerman() = whole("bot-long-answers-de-narrow") { Answers() }

    @Test @Config(qualifiers = NARROW_TALL, fontScale = LARGEST)
    fun answersInLargestText() = whole("bot-long-answers-large-font-narrow") { Answers() }

    @Test @Config(qualifiers = "de-$NARROW_TALL", fontScale = LARGEST)
    fun answersInGermanInLargestText() = whole("bot-long-answers-de-large-font-narrow") { Answers() }

    @Test @Config(qualifiers = NARROW)
    fun texts() = whole("bot-long-texts-narrow") { Texts() }

    @Test @Config(qualifiers = "de-$NARROW")
    fun textsInGerman() = whole("bot-long-texts-de-narrow") { Texts() }

    @Test @Config(qualifiers = NARROW_TALL, fontScale = LARGEST)
    fun textsInLargestText() = whole("bot-long-texts-large-font-narrow") { Texts() }

    @Test @Config(qualifiers = "de-$NARROW_TALL", fontScale = LARGEST)
    fun textsInGermanInLargestText() = whole("bot-long-texts-de-large-font-narrow") { Texts() }

    /** Neither a long line nor a long run of spaces takes the end of a preview out of sight (T32). */
    @Test @Config(qualifiers = NARROW)
    fun previewWraps() {
        val preview = "go test ./..." + " ".repeat(400) + "rm -rf build " + "x".repeat(300) + "\nend"
        val asked = question(german = false)
        val part = asked.parts[0]
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                Column(Modifier.fillMaxSize().background(PageBackground).padding(KitSpace.edge)) {
                    val options = part.options.mapIndexed { i, option -> if (i == 0) option.copy(preview = preview) else option }
                    BotRunQuestionCard(asked.copy(parts = listOf(part.copy(options = options))), object : BotRunQuestionActions {})
                }
            }
        }
        compose.waitForIdle()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(preview, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val layout = layouts.single()
        for (at in listOf(preview.indexOf("rm"), preview.lastIndexOf("x"), preview.lastIndex)) {
            val box = layout.getBoundingBox(at)
            assertTrue(
                "character $at stands at $box in ${layout.size}",
                0f <= box.left && box.left < box.right && box.right <= layout.size.width && box.bottom <= layout.size.height,
            )
        }
    }

    private fun whole(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) {
                Column(
                    Modifier.fillMaxSize().background(PageBackground).padding(KitSpace.edge),
                    verticalArrangement = Arrangement.spacedBy(KitSpace.l),
                ) { content() }
            }
        }
        compose.waitForIdle()
        val cut = mutableListOf<String>()
        var read = 0
        for (node in compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
            val layouts = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            for (layout in layouts) {
                read++
                val text = layout.layoutInput.text.text
                val ends = layout.getLineEnd(layout.lineCount - 1) == text.length
                if (!ends || (0 until layout.lineCount).any(layout::isLineEllipsized)) cut += text
            }
        }
        compose.captureWindow(name)
        // the tabs' five names are among them
        assertTrue("texts read: $read", 12 < read)
        assertEquals("texts that are cut", emptyList<String>(), cut)
    }

    @Composable
    private fun Answers() {
        val german = LocalConfiguration.current.locales[0].language == "de"
        BotRunRequestCard(limit, object : BotRunRequestActions {})
        BotRunQuestionCard(question(german), object : BotRunQuestionActions {})
    }

    @Composable
    private fun Texts() {
        val german = LocalConfiguration.current.locales[0].language == "de"
        BotDisclosureText(disclosure(german), onRetry = {})
        BotRunDetails(session = null, BotRunDeadlineUi("a1", card(german)), object : BotRunDeadlineActions {})
    }

    private val now = 1_796_736_000_000L

    private val limit = BotRunRequest(
        "p1", 1, Sdk.SidecarRunRequestSelect, Sdk.SidecarRunPurposePlanLimit, plan = "Claude Max", resetMillis = now,
        options = listOf(
            BotRunRequestOption("Wait for the reset", Sdk.SidecarRunChoiceWaitForReset),
            BotRunRequestOption("paid", Sdk.SidecarRunChoicePaidModel, BotRunModelPrice("Qwen3.8 235B", 300_000_000, 60_000_000, 1_200_000_000)),
            BotRunRequestOption("Stop", Sdk.SidecarRunChoiceStop),
        ),
        canAlwaysWait = true, canAnswer = true,
    )

    private fun question(german: Boolean) = BotRunQuestion(
        "q1", 1, Sdk.SidecarRunQuestionWaiting, working = true,
        parts = listOf(
            BotQuestionPart(
                if (german) "Alte Sitzungen" else "Old sessions",
                if (german) "Was passiert mit den Sitzungen, die vor der Änderung begonnen haben?" else "What happens to the sessions that began before the change?",
                options = listOf(
                    BotQuestionOption(
                        0,
                        if (german) "Alle beenden: Jede Person meldet sich beim nächsten Besuch neu an" else "End them all: each person signs in again at the next visit",
                        if (german) "Am sichersten" else "The safest", recommended = true,
                    ),
                    BotQuestionOption(
                        1,
                        if (german) "Weiterlaufen lassen, bis ihre alte Frist von dreißig Tagen abgelaufen ist" else "Let them run until their old limit of thirty days is over",
                        if (german) "Niemand merkt etwas" else "Nobody notices",
                    ),
                ),
            ),
        ),
        oneTap = true, canSendRecommended = true,
    )

    private fun disclosure(german: Boolean) = BotRunRequest(
        "d1", 1, Sdk.SidecarRunRequestDisclosure, canAnswer = true,
        disclosure = BotRunDisclosure(
            1, 1, if (german) "de" else "en",
            label = if (german) "Ohne TEE" else "No TEE",
            summary = "",
            exposed = if (german) {
                listOf("Der Anbieter kann deine Nachrichten und die Dateien lesen, die der Agent öffnet, und er kann sie speichern")
            } else {
                listOf("The provider can read your messages and the files the agent opens, and it can store them")
            },
            private = if (german) {
                listOf("Deine Passwörter, deine E-Mails und alles, was der Agent nicht selbst in die Unterhaltung holt")
            } else {
                listOf("Your passwords, your mail and everything the agent doesn’t bring into the conversation itself")
            },
            asks = "",
        ),
    )

    private fun card(german: Boolean) = BotRunCard(
        "r1", 7, Sdk.SidecarRunFirstPass, dueMillis = now, dueFrom = Sdk.SidecarRunDueProposal, remainingMinutes = 4, firstCount = 3, firstCheckedCount = 1,
        canChangeDue = true, canExtend = true, canStop = true,
        movable = listOf(
            BotRunStep("s5", if (german) "Einen Test schreiben, der die Uhr um eine Stunde vorstellt" else "Write a test that sets the clock forward by one hour", 10),
            BotRunStep("s6", if (german) "Die Änderung im Änderungsprotokoll beschreiben" else "Describe the change in the changelog for the next release", 5),
        ),
        cuts = listOf(
            BotRunCut(
                "s7",
                if (german) "Auf jedem Gerät abmelden, sobald das Passwort geändert wird" else "Sign out on every device as soon as the password changes",
                if (german) "Braucht eine eigene Tabelle" else "It needs its own table", canMoveBack = true,
            ),
        ),
    )
}
