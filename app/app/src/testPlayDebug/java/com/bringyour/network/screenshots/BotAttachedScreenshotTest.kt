package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.attached.BotAttachedActions
import com.bringyour.network.ui.bot.attached.BotAttachedCards
import com.bringyour.network.ui.bot.attached.BotAttachedDisclosure
import com.bringyour.network.ui.bot.attached.BotAttachedPanes
import com.bringyour.network.ui.bot.attached.BotAttachedPrompt
import com.bringyour.network.ui.bot.attached.BotAttachedRun
import com.bringyour.network.ui.bot.attached.BotAttachedSend
import com.bringyour.network.ui.bot.attached.BotAttachedSendSheet
import com.bringyour.network.ui.bot.attached.BotAttachedSession
import com.bringyour.network.ui.bot.attached.BotAttachedUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.shell.TopLevelTabs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The runs in harnesses open on the person's devices: the chat's cards with a
 * prompt that waits (T19, T21), the list and one run beside it, the choice of
 * a session (T20) and its harness's disclosure (T22). An answer is for the
 * prompt that was drawn, and a task goes on by the version of the send that
 * was shown. The content is a fixed snapshot of the sdk's controller, whose
 * tests cover how it comes to be.
 */
class BotAttachedScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theChatsCards() {
        compose.setContent { Window { Cards(sample, object : BotAttachedActions {}) } }
        compose.captureWindow("bot-attached-cards-compact")
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theList() = page("bot-attached-compact")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun theListBesideARun() = page("bot-attached-expanded", sample.copy(run = working))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRunThatWaits() = page("bot-attached-run-compact", sample.copy(run = asking))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aLongPrompt() = page("bot-attached-long-prompt-compact", sample.copy(run = long))

    // no line may read as "rm -rf /"
    @Test
    @Config(qualifiers = "w360dp-h900dp-port-xhdpi")
    fun aLongPromptOnANarrowPhone() = page("bot-attached-long-prompt-narrow", sample.copy(run = long))

    @Test
    @Config(qualifiers = "w360dp-h1600dp-port-xhdpi", fontScale = 2f)
    fun aLongPromptInLargestText() = page("bot-attached-long-prompt-large-font-narrow", sample.copy(run = long))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun aLongPromptBesideTheList() = page("bot-attached-long-prompt-expanded", sample.copy(run = long))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRunThatEnded() = page("bot-attached-ended-compact", sample.copy(run = finished))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noneYet() = page("bot-attached-empty-compact", BotAttachedUi(KitShown(KitBody.Empty), window = KitWindow(emptyList(), KitNewest.First)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whichSession() = sheet("bot-attached-choose-compact", choice)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun whichSessionInAWideWindow() = sheet("bot-attached-choose-expanded", choice)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatTheHarnessSends() = sheet("bot-attached-disclosure-compact", terms)

    // longer than its place, it says so, and its acceptance waits for its end (decision 1156)
    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun whatTheHarnessSendsInTheLargestText() = sheet("bot-attached-disclosure-large-font-compact", manyTerms)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun whatTheHarnessSendsInALowWindow() = sheet("bot-attached-disclosure-large-font-compact-height", manyTerms)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anAnswerIsForThePromptThatWasDrawn() {
        val said = mutableListOf<String>()
        val actions = object : BotAttachedActions {
            override fun answer(run: BotAttachedRun, prompt: BotAttachedPrompt, allow: Boolean) { said += "${run.key} ${prompt.id} $allow" }
            override fun understand(version: Long) { said += "understand $version" }
        }
        val drawn = mutableStateOf(sample)
        compose.setContent { Window { Cards(drawn.value, actions) } }
        compose.onNode(hasText("Allow") and hasClickAction()).performClick()
        // it moved on to another prompt
        compose.runOnIdle { drawn.value = sample.copy(open = listOf(asking.copy(prompt = asking.prompt?.copy(id = "p2", text = "npm publish")))) }
        compose.onNode(hasText("Deny") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf("r1 p1 true", "r1 p2 false"), said) }
    }

    @Composable
    private fun Window(content: @Composable () -> Unit) = AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open, screen = content)

    @Composable
    private fun Cards(ui: BotAttachedUi, actions: BotAttachedActions) = KitScreen(title = "Bot", onBack = null) {
        Column(Modifier.padding(horizontal = KitSpace.l)) { BotAttachedCards(ui, actions, onOpen = {}, onAll = {}) }
    }

    private fun page(name: String, ui: BotAttachedUi = sample) {
        compose.setContent {
            Window { BotAttachedPanes(ui, SidecarHostState.Online, TextFieldValue(), object : BotAttachedActions {}, onBack = {}, onQuery = {}) }
        }
        compose.captureWindow(name)
    }

    private fun sheet(name: String, send: BotAttachedSend) {
        val actions = object : BotAttachedActions {}
        compose.setContent {
            Window {
                Cards(sample, actions)
                BotAttachedSendSheet(send, actions)
            }
        }
        compose.captureWindow(name)
    }

    private val now = System.currentTimeMillis()
    private val content = KitShown(KitBody.Content)

    private val asking = BotAttachedRun(
        "r1", device = "Studio", session = "web", project = "acme/web", harness = "Claude Code", model = "Claude Opus 5", effort = "high",
        task = "Fix the login form", sentMillis = now - 6 * 60_000, state = "waiting", tool = "bash", lastWords = "I want to install the new parser.",
        prompt = BotAttachedPrompt("p1", "npm install fast-parser@3.1.0\n\nin ~/work/web", "Studio", "answer", canAnswer = true),
        canStop = true, canSteer = true,
    )

    // a prompt is shown whole, whatever its length
    private val long = asking.copy(
        prompt = asking.prompt?.copy(
            text = """
                ssh deploy@build.example.com 'set -e
                  cd /srv/web/releases
                  curl -fsSL https://packages.example.com/web/3.1.0/web-3.1.0-linux-amd64.tar.gz -o web.tar.gz
                  sha256sum -c web-3.1.0.sha256
                  tar -xzf web.tar.gz -C 3.1.0
                  ln -sfn /srv/web/releases/3.1.0 /srv/web/current
                  systemctl --user restart web.service
                  rm -rf /srv/web/releases/2.9.4 /srv/web/releases/3.0.0'

                in ~/work/web
            """.trimIndent(),
        ),
    )

    private val working = BotAttachedRun(
        "r2", device = "Laptop", session = "api", project = "acme/api", harness = "Codex", model = "GPT-5.2", effort = "medium", task = "Add a rate limit to sign-in",
        sentMillis = now - 2 * 60_000, state = "working", tool = "edit", lastWords = "The limit is kept by address. I am writing its test.", canStop = true, canSteer = true, afterTurn = true,
    )

    private val queued = BotAttachedRun(
        "r3", device = "Studio", session = "docs", harness = "Claude Code", task = "Spelling in the guide", sentMillis = now - 60_000, state = "queued", position = 2,
        switchTo = "new_session", canStop = true,
    )

    private val finished = BotAttachedRun(
        "r4", device = "Studio", session = "web", project = "acme/web", harness = "Claude Code", model = "Claude Opus 5", task = "Rename the settings page",
        sentMillis = now - 3_600_000, state = "finished", result = "Renamed in 4 files. The old address leads to the new one.",
    )

    private val rows = listOf(asking, queued, working, finished)

    private val sample = BotAttachedUi(
        content, now, open = listOf(asking, working, queued), runCount = 4, needsYouCount = 1, workingCount = 1, queuedCount = 1, endedCount = 1,
        window = KitWindow(rows, KitNewest.First),
    )

    private val sessions = listOf(
        BotAttachedSession("s1", "Studio", "acme/web", "web", "Claude Code", "Claude Opus 5", "high", "Asks before commands"),
        BotAttachedSession("s2", "Laptop", "acme/api", "api", "Claude Code", "Claude Opus 5", "medium", "Asks before commands", busy = true),
    )

    private val choice = BotAttachedSend(4, "choose", task = "Fix the login form", model = "Claude Opus 5", sessions = sessions, sessionCount = 2, disclosureShown = content)

    private val terms = BotAttachedSend(
        5, "disclosure", task = "Fix the login form", session = sessions[0], disclosureShown = content,
        disclosure = BotAttachedDisclosure(
            "Claude Code reads the task and the files of its folder, and sends what it reads to Anthropic.",
            exposed = listOf("The task you send", "Files in ~/work/web that it opens"), private = listOf("Your other sessions"), asks = "It asks before it runs a command.",
        ),
    )

    private val manyTerms = terms.copy(
        disclosure = terms.disclosure?.copy(
            exposed = listOf(
                "The task you send", "Files in ~/work/web that it opens", "The output of the commands it runs", "The names of the branches and the last commits",
                "The names of the tools and services this session has connected", "The pages it opens on the web and the searches it makes there",
                "The errors of its tests, with the lines of code that they name",
            ),
        ),
    )
}
