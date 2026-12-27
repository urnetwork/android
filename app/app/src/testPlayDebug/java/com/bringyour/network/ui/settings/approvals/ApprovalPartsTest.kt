package com.bringyour.network.ui.settings.approvals

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.agents.BotApproval
import com.bringyour.network.ui.bot.agents.BotApprovalCard
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What a request says beside its name, on its page in Settings (S5) and on
 * the Bot's cards (T1, T5): every id in words, and whatever this build has no
 * words for in the core's own English, never as an id and never left out.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h640dp")
class ApprovalPartsTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        URNetworkTheme { Column(Modifier.verticalScroll(rememberScrollState())) { content() } }
    }

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    private fun content(id: String, text: String) = ApprovalValue(id, Sdk.SidecarApprovalValueContent, text)

    /** The strings of [prefix], by their ids, without the labels that the pages themselves use. */
    private fun strings(prefix: String): Map<String, Int> = R.string::class.java.fields
        .filter { it.name.startsWith(prefix) }
        .associate { it.name.removePrefix(prefix) to it.getInt(null) }

    // a word that nobody asks for is a word that was forgotten here
    @Test
    fun everyIdHasItsWords() {
        val pages = setOf("act", "confirm", "raised", "device_id", "details")
        assertEquals(strings("approval_field_") - pages, approvalFieldLabels)
        assertEquals(strings("approval_note_"), approvalNoteWords)
        val counted = R.plurals::class.java.fields.filter { it.name.startsWith("approval_note_") }
        assertEquals(counted.associate { it.name.removePrefix("approval_note_") to it.getInt(null) }, approvalCountedNoteWords)
        assertEquals(strings("approval_word_"), approvalValueWords)
    }

    // one that asked for more would end the app where it is drawn
    @Test
    fun aSentenceAsksForNothingButItsLineOrADeviceAndATime() {
        for ((note, id) in approvalNoteWords) {
            val words = context.getString(id)
            val asks = when {
                '%' !in words -> emptyList()
                note.startsWith("act_") && note != Sdk.SidecarApprovalNoteActOffline -> listOf("%1\$s", "%2\$s")
                note.startsWith("signs_out_") -> listOf("%1\$s", "%2\$s")
                else -> listOf("%1\$s")
            }
            assertEquals(words, asks, Regex("%[0-9$]*[a-z%]").findAll(words).map { it.value }.sorted().toList())
        }
    }

    // what may already have been done stands in the person's language, with the device and when it began
    @Test
    fun whatADeviceMayAlreadyHaveDoneNamesItAndTheTime() {
        val device = ApprovalValue("device", Sdk.SidecarApprovalValueDevice, "sam-laptop")
        val time = ApprovalValue("time", Sdk.SidecarApprovalValueTime, number = 1_766_000_000_000)
        var at = ""
        show {
            at = approvalTime(time.number)
            ApprovalNotes(
                listOf(
                    ApprovalNote("it was done", id = Sdk.SidecarApprovalNoteActDone, values = listOf(device, time)),
                    ApprovalNote("it was away", id = Sdk.SidecarApprovalNoteActOffline, values = listOf(device)),
                    // without the time that its words ask for, the core's own sentence stands
                    ApprovalNote("it was tried", id = Sdk.SidecarApprovalNoteActUncertain, values = listOf(device)),
                ),
            )
        }
        assertEquals(1, count("sam-laptop already did exactly this action ($at), before the session went on here. If you approve, it happens again."))
        assertEquals(1, count("sam-laptop was offline when you went on here. It may have done this already."))
        assertEquals(1, count("it was tried"))
        for (own in listOf("it was done", "it was away")) assertEquals(own, 0, count(own))
    }

    // which browsers letting one in signs out: the only one in the sentence, several each on a line, and the day without a time
    @Test
    fun whatAYesSignsOutIsSaid() {
        fun browser(name: String) = listOf(
            ApprovalValue("device", Sdk.SidecarApprovalValueDevice, name),
            ApprovalValue("day", Sdk.SidecarApprovalValueDay, number = 1_766_059_200_000),
        )
        val many = listOf(
            ApprovalValue("count", Sdk.SidecarApprovalValueCount, number = 2),
            ApprovalValue("days", Sdk.SidecarApprovalValueCount, number = 90),
        )
        show {
            ApprovalNotes(
                listOf(
                    ApprovalNote("one goes", Sdk.SidecarApprovalNoteSignsOutBrowser, values = browser("Firefox on sam-laptop")),
                    ApprovalNote("two go", Sdk.SidecarApprovalNoteSignsOutTheirBrowsers, values = many),
                    // without how many days, the core's own sentence stands
                    ApprovalNote("some go", Sdk.SidecarApprovalNoteSignsOutBrowsers, values = many.take(1)),
                ),
            )
            ApprovalFields(listOf(ApprovalField(Sdk.SidecarApprovalFieldSignsOut, "Chrome, long ago", values = browser("Chrome on sam-desk"))))
        }
        assertEquals(1, count("This also signs out Firefox on sam-laptop, last used on Dec 18, 2025."))
        assertEquals(1, count("This also signs out 2 browsers they haven't used for 90 days."))
        assertEquals(1, count("some go"))
        assertEquals(1, count("Also signs out"))
        assertEquals(1, count("Chrome on sam-desk"))
        for (words in listOf("one goes", "two go", "long ago")) assertEquals(words, 0, count(words))
    }

    @Test
    fun whatThisBuildDoesNotKnowSaysItselfInEnglish() {
        show {
            ApprovalPageParts(
                ApprovalPage(
                    meanings = listOf(ApprovalNote("It sends a letter by post.", id = "does_post")),
                    fields = listOf(
                        ApprovalField("postage", "2 stamps", name = "Postage"),
                        ApprovalField("stamp_color", "red"),
                        // a kind of value that a later version sends, without a text
                        ApprovalField("path", "4 of 9", values = listOf(ApprovalValue("part", "fraction", number = 4))),
                    ),
                    warnings = listOf(ApprovalNote("The letter is heavy.", id = "heavy")),
                ),
                text = "post the letter",
            )
        }
        for (words in listOf("It sends a letter by post.", "Postage", "2 stamps", "Details", "red", "4 of 9", "The letter is heavy.", "post the letter")) {
            assertEquals(words, 1, count(words))
        }
        for (id in listOf("does_post", "stamp_color", "postage", "fraction")) assertEquals(id, 0, count(id))
    }

    // its own text is in English, and is drawn unless the rest says all of it
    @Test
    fun theTextGivesWayOnlyToAWholePage() {
        val page = ApprovalPage(fields = listOf(ApprovalField("path", "notes.md")))
        show {
            Column {
                ApprovalPageParts(page, text = "write the first file")
                ApprovalPageParts(page.copy(worded = true), text = "write the second file")
            }
        }
        assertEquals(1, count("write the first file"))
        assertEquals(0, count("write the second file"))
    }

    @Test
    fun aValueIsWrittenAsItsKindIs() {
        val values = listOf(
            ApprovalValue("uses", Sdk.SidecarApprovalValueCount, number = 12_000),
            ApprovalValue("budget", Sdk.SidecarApprovalValueAmount, text = "USD", number = 12_500_000_001),
            ApprovalValue("read_outside", Sdk.SidecarApprovalValueWord, text = "outside content"),
            ApprovalValue("a_later_word", Sdk.SidecarApprovalValueWord, text = "a later choice"),
            ApprovalValue("content_hash", Sdk.SidecarApprovalValueCode, text = "9f86d081"),
            content("to", ""),
        )
        val shown = mutableListOf<String?>()
        val other = mutableListOf<String?>()
        show {
            shown += values.map { approvalValueText(it) }
            other += approvalValueText(ApprovalValue("budget", Sdk.SidecarApprovalValueAmount, text = "EUR", number = 1))
        }
        compose.runOnIdle {
            assertEquals(
                listOf("12,000", "$12.500000001", context.getString(R.string.approval_word_read_outside), "a later choice", "9f86d081", "None"),
                shown.take(values.size),
            )
            // the line then stands as the core wrote it
            assertNull(other.first())
        }
    }

    // in the sentence it could pass for the app's own words
    @Test
    fun whatASentenceIsAboutStandsUnderIt() {
        val note = ApprovalNote(
            "The event holds hidden characters in its title: x", id = Sdk.SidecarApprovalNoteEventAddress, fieldId = Sdk.SidecarApprovalFieldLocation,
            values = listOf(content(Sdk.SidecarApprovalFieldUrl, "https://example.com/approve")),
        )
        show { ApprovalNotes(listOf(note)) }
        val sentence = context.getString(R.string.approval_note_event_address, context.getString(R.string.settings_calendar_location))
        val above = compose.onNodeWithText(sentence).getUnclippedBoundsInRoot()
        val under = compose.onNodeWithText("https://example.com/approve", substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(above.bottom <= under.top)
        assertEquals(1, count("https://example.com/approve"))
    }

    @Test
    fun severalFilesAreCountedAndTheAgentsWordsMarked() {
        show {
            ApprovalFields(
                listOf(
                    ApprovalField("path", "a.md", entry = 1),
                    ApprovalField("path", "b.md", entry = 2),
                    ApprovalField("agent_reason", "the build is red", outside = true),
                ),
            )
        }
        val path = context.getString(R.string.approval_field_path)
        assertEquals(1, count("$path (1)"))
        assertEquals(1, count("$path (2)"))
        assertEquals(1, count(context.getString(R.string.bot_run_untrusted_text)))
        assertEquals(1, count(context.getString(R.string.approval_field_agent_reason)))
    }

    @Test
    fun theBotsCardSaysTheRequestInWordsAndTheOutsideMarkOnce() {
        val outside = ApprovalNote("the run read untrusted data", id = Sdk.SidecarApprovalNoteRequestReadOutside)
        show {
            BotApprovalCard(
                BotApproval(
                    "p1", version = 1, text = "mail_send", tainted = true, canApprove = true, canDeny = true,
                    page = ApprovalPage(worded = true, fields = listOf(ApprovalField("to", "sam@example.com")), warnings = listOf(outside)),
                ),
                onDecide = {},
            )
        }
        assertEquals(1, count("sam@example.com"))
        assertEquals(0, count("mail_send"))
        assertEquals(1, count(context.getString(R.string.approval_note_request_read_outside)))
        assertEquals(0, count(context.getString(R.string.private_outside)))
        val warning = compose.onNodeWithText(context.getString(R.string.approval_note_request_read_outside)).getUnclippedBoundsInRoot()
        assertTrue(warning.bottom <= compose.onNodeWithText("Approve").getUnclippedBoundsInRoot().top)
    }

    // the reason stands where Approve would be, also one that this build has no words for
    @Test
    fun thePageSaysWhyThereIsNoApprove() {
        val detail = ApprovalDetail(
            version = 1, key = "b", kindId = Sdk.SidecarApprovalKindRequest, actionId = "publish",
            text = "publish notes", page = ApprovalPage(reasons = listOf(ApprovalNote("The moon is full.", id = "full_moon"))), canDeny = true,
        )
        compose.setContent {
            URNetworkTheme {
                ApprovalsFrame(
                    ApprovalsUi(PageRead(KitShown(KitBody.Content)), KitWindow(emptyList(), KitNewest.First), detail = detail),
                    SidecarHostState.Online, object : ApprovalsActions {}, onBack = {},
                )
            }
        }
        compose.onAllNodesWithText("Approve").assertCountEquals(0)
        val reason = compose.onNodeWithText("The moon is full.").getUnclippedBoundsInRoot()
        assertTrue(reason.bottom <= compose.onNodeWithText("Deny").getUnclippedBoundsInRoot().top)
    }
}
