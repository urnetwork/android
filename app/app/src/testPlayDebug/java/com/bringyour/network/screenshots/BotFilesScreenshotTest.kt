package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.files.BotFile
import com.bringyour.network.ui.bot.files.BotFileActions
import com.bringyour.network.ui.bot.files.BotFileCard
import com.bringyour.network.ui.bot.files.BotFileChange
import com.bringyour.network.ui.bot.files.BotFileConflict
import com.bringyour.network.ui.bot.files.BotFileFrame
import com.bringyour.network.ui.bot.files.BotFileMail
import com.bringyour.network.ui.bot.files.BotFileShown
import com.bringyour.network.ui.bot.files.BotFileText
import com.bringyour.network.ui.bot.files.BotFileUi
import com.bringyour.network.ui.bot.programs.DiffLine
import com.bringyour.network.ui.bot.review.DeliveriesActions
import com.bringyour.network.ui.bot.review.DeliveriesUi
import com.bringyour.network.ui.bot.review.Delivery
import com.bringyour.network.ui.bot.review.DeliveryAct
import com.bringyour.network.ui.bot.review.DeliveryReason
import com.bringyour.network.ui.bot.review.DeliveryVerdict
import com.bringyour.network.ui.bot.review.deliveries
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import java.time.Instant
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

private const val LARGEST_FONT_SCALE = 2.0f

/**
 * A run's files over sample state: which file is meant (T43), its text (T44),
 * someone else's change to it (T45), and what an agent asks to send out after
 * a review (T71). The editing itself is the sdk's tests' to cover.
 */
class BotFilesScreenshotTest : ScreenshotTest() {

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun which() = page("bot-files-compact") { File(BotFileShown(found)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun foundByMail() = page("bot-files-mail-compact") { File(BotFileShown(byMail)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun editor() = page("bot-file-compact") { File(opened) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun editorLargestFont() = page("bot-file-large-font-compact") { File(opened) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun editorNotSaved() = page("bot-file-offline-compact") {
        File(opened.copy(ui = opened.ui.copy(failedId = Sdk.FileEditorActSave, offline = true)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun conflict() = page("bot-file-conflict-compact") {
        File(
            opened.copy(
                ui = opened.ui.copy(
                    conflict = BotFileConflict(
                        BotFileChange(Sdk.FileEditorByAgent, writer = "limiter-fix", atMillis = now - 2 * MINUTE),
                        changes = listOf(
                            DiffLine(Sdk.SidecarDiffFold, "", 6),
                            DiffLine(Sdk.SidecarDiffSame, "func (self *Bucket) Take(count int) bool {", 0),
                            DiffLine(Sdk.SidecarDiffRemoved, "\tself.refill(time.Now())", 0),
                            DiffLine(Sdk.SidecarDiffAdded, "\tself.refill(self.clock.Now())", 0),
                            DiffLine(Sdk.SidecarDiffSame, "\tif self.tokens < count {", 0),
                        ),
                    ),
                ),
            ),
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun heldDeliveries() = page("bot-deliveries-compact") {
        KitScreen(title = "Needs you", onBack = {}) { KitColumn { deliveries(held, object : DeliveriesActions {}) } }
    }

    @Composable
    private fun File(shown: BotFileShown) = BotFileFrame(shown, object : BotFileActions {})

    private fun page(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { content() }
        }
        compose.captureWindow(name)
    }

    // a time of day shows in local time: the samples are drawn in UTC on every machine
    private var zone: TimeZone? = null

    @Before
    fun drawInUtc() {
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreZone() {
        zone?.let(TimeZone::setDefault)
    }

    private val now = System.currentTimeMillis()
    // a day and a time of day are the same at every run; an age counts back from now by whole days
    private val later = Instant.parse("2031-01-05T02:00:00Z").toEpochMilli()

    private fun card(key: String, location: String, preview: String, readOnly: String = "", drafts: List<String> = emptyList()) = BotFileCard(
        key = key, name = "bucket.go", path = "limiter/bucket.go", location = location, preview = preview, why = "", readOnly = readOnly,
        change = BotFileChange(Sdk.FileEditorByAgent, writer = "limiter-fix", device = "studio-laptop", atMillis = now - 12 * MINUTE),
        byteCount = 3_240, draftIds = drafts,
    )

    private val found = BotFileUi(
        version = 1, closed = false, path = "bucket.go", canSearch = true,
        cards = listOf(
            card("f1", "This device", "package limiter\n\n// Bucket holds the tokens of one caller", drafts = listOf("d1", "d2")),
            card("f2", "studio-laptop", "package limiter\n\nimport \"time\"", readOnly = "The device is offline"),
        ),
        coverage = listOf("work-enclave couldn't be reached"),
    )

    private val byMail = BotFileUi(
        version = 1, closed = false, path = "", words = "annual", canSearch = true,
        cards = listOf(
            card("f1", "This device", "Annual plan").copy(name = "annual-plan.pdf", path = "~/Documents/annual-plan.pdf"),
            card("f2", "studio-laptop", "").copy(
                name = "figures-7.xlsx", path = "~/Downloads/figures-7.xlsx",
                mail = BotFileMail("m1", own = false, from = "Marta", words = "The annual figures are in the table", marks = listOf(4 until 10), atMillis = later),
            ),
        ),
        deletedCards = listOf(
            card("f3", "studio-laptop", "").copy(
                name = "draft.docx", path = "~/Downloads/draft.docx",
                mail = BotFileMail("m2", own = true, from = "", words = "An annual draft", marks = listOf(3 until 9), atMillis = later),
            ),
        ),
        deletedCount = 1,
    )

    private val source = """
        package limiter

        import "time"

        // Bucket holds the tokens of one caller
        type Bucket struct {
            tokens int
            clock  Clock
        }

        func (self *Bucket) Take(count int) bool {
            self.refill(self.clock.Now())
            if self.tokens < count {
                return false
            }
            self.tokens -= count
            return true
        }
    """.trimIndent().replace("    ", "\t")

    private val opened = BotFileShown(
        BotFileUi(
            version = 2, closed = false, path = "limiter/bucket.go",
            file = BotFile("limiter/bucket.go", readOnly = "", stateId = "opened", change = BotFileChange(Sdk.FileEditorByYou, now = true), editByteCount = 0),
            textRevision = 1, dirty = true, editable = true, canUndo = true, canSave = true, canDiscard = true, canExport = true, canSearch = true,
        ),
        BotFileText(1, source, 0),
    )

    private val held = DeliveriesUi(
        read = PageRead(KitShown(KitBody.Content), updatedAtMillis = now),
        deliveries = listOf(
            Delivery(
                key = "q1", revision = 1, runId = "run-1",
                review = DeliveryVerdict(
                    severityId = Sdk.SidecarReviewSeverityMajor, model = "claude-opus-5",
                    reasons = listOf(
                        DeliveryReason("Says only what the run did", "The pull request says every test passes.", "TestBurstAfterIdle still fails"),
                    ),
                    actions = listOf(
                        DeliveryAct(
                            kind = "Pull request", fields = listOf("Repository" to "urnetwork/limiter", "Branch" to "bot/clock"),
                            subject = "Inject the limiter's clock", text = listOf("Every test passes 100 times."), sections = emptyList(),
                        ),
                    ),
                    actionText = "", result = emptyList(),
                ),
                text = "", expiresAtMillis = later, canSend = true, canRefuse = true, acting = false, problemId = "",
            ),
        ),
    )
}

private const val MINUTE = 60_000L
