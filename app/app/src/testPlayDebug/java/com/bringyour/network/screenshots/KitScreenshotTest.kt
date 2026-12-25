package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.bringyour.network.R
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.kit.KIT_TAB_MARK
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitBotMark
import com.bringyour.network.ui.kit.KitBotMotion
import com.bringyour.network.ui.kit.KitBurnerMark
import com.bringyour.network.ui.kit.KitBurnerMotion
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitCodeText
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitCount
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMarkMotion
import com.bringyour.network.ui.kit.KitMenuContent
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitPart
import com.bringyour.network.ui.kit.KitProgress
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowIcon
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitTabText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMark
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.network.ui.settings.privacy.RunSelectableText
import com.bringyour.network.ui.settings.privacy.RunSelection
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.BarBackground
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.NavSelected
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.URTheme
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT
private const val LARGEST_FONT_SCALE = 2.0f

/**
 * Every part of the kit (ui/kit) as it draws, over invented things: rows and
 * their ends, the states of a read, the controls, a list past each size, a
 * windowed one, and the sheet and the confirmation. Each page in both themes
 * at the compact width, the list beside its detail at the expanded one, and
 * the pages with the most words at the largest font and right to left. The
 * words are the test's own: the kit has none but Retry, Cancel, Back and
 * Loading.
 */
class KitScreenshotTest : ScreenshotTest() {

    @After
    fun restoreTheme() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun rows() = page("kit-rows-compact") { Rows() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun tabs() = page("kit-tabs-compact") { Tabs() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun tabsLargeFont() = page("kit-tabs-large-font-compact") { Tabs() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun rowsLight() = page("kit-rows-compact-light", light = true) { Rows() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun rowsLargeFont() = page("kit-rows-large-font-compact") { Rows() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun rowsRightToLeft() = page("kit-rows-rtl-compact") { Rows() }

    @Test @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun rowsShortWindow() = page("kit-rows-compact-height") { Rows() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun states() = page("kit-states-compact") { States() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun statesLight() = page("kit-states-compact-light", light = true) { States() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun statesLargeFont() = page("kit-states-large-font-compact") { States() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun controls() = page("kit-controls-compact") { Controls() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun controlsLight() = page("kit-controls-compact-light", light = true) { Controls() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = LARGEST_FONT_SCALE)
    fun controlsLargeFont() = page("kit-controls-large-font-compact") { Controls() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun progress() = page("kit-progress-compact") { Progress() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun progressLight() = page("kit-progress-compact-light", light = true) { Progress() }

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun progressRightToLeft() = page("kit-progress-rtl-compact") { Progress() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun mediumListFolds() = page("kit-list-medium-compact") { MediumList() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun largeListCounts() = page("kit-list-large-compact") { LargeList() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun windowedList() = page("kit-list-window-compact") { WindowedList() }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun listBesideItsDetail() = page("kit-panes-expanded") { Panes() }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun listBesideItsDetailLight() = page("kit-panes-expanded-light", light = true) { Panes() }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun listWithNothingOpen() = page("kit-panes-closed-expanded") { Panes(open = false) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun sheetAndConfirm() = page("kit-sheet-compact") { Sheets() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun sheetAndConfirmLight() = page("kit-sheet-compact-light", light = true) { Sheets() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun menu() = page("kit-menu-compact") { Menus() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun marks() = page("kit-marks-compact") { Marks() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun marksLight() = page("kit-marks-compact-light", light = true) { Marks() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun marksWorking() = page("kit-marks-working-compact") { MarksWorking() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun marksWorkingLight() = page("kit-marks-working-compact-light", light = true) { MarksWorking() }

    private fun page(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        URTheme.colors = if (light) LightURColors else DarkURColors
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { content() }
        }
        compose.captureWindow(name)
    }

    private fun act(label: String, danger: Boolean = false) = KitAction(label, danger = danger, onClick = {})

    @Composable
    private fun Rows() = KitScreen(
        title = "Harnesses",
        onBack = {},
        action = KitAction("Search harnesses", icon = Icons.Outlined.Search, onClick = {}),
        overflow = listOf(act("Add skills")),
        foot = { KitButton(act("Create remote harness"), KitWeight.Primary, fill = true) },
    ) {
        KitColumn {
            group("this") {
                KitRow(
                    "This device",
                    supporting = "3 agents",
                    end = KitEnd.Status(KitDot.Working, "Working"),
                    onClick = {},
                    leading = { KitRowIcon(Icons.Outlined.Memory) },
                )
            }
            title("Every end", action = act("Refresh"))
            group("ends") {
                KitRow("Compute balance", end = KitEnd.Go("$12.40"), onClick = {}, leading = { KitRowIcon(Icons.Outlined.Storage) })
                KitRow("Mail", supporting = kitFacts("sam-phone", "42 unread"), end = KitEnd.Go(), onClick = {}, leading = { KitRowIcon(Icons.Outlined.Email) })
                KitRow("release-notes", supporting = kitFacts("Another device", "1 hr. ago"), end = KitEnd.Act(act("Switch")))
                KitRow("TEE only", supporting = "Remote models run only in a TEE.", end = KitEnd.Switch(true) {})
                KitRow("docs-sync", supporting = "Push 2 commits", end = KitEnd.Chip("Needs you", KitTone.Caution), selected = true, onClick = {})
                KitRow("A session with a very long name that has no room", end = KitEnd.Menu(listOf(act("Delete", danger = true)), "More options"), onClick = {})
                KitRow("Region", supporting = "Your plan keeps it in one region.", end = KitEnd.Value("Unavailable"), enabled = false)
            }
            note("A note keeps to its card and is never cut.")
            title("Facts")
            group("facts") {
                KitFacts(
                    listOf(
                        KitFact("Available", "$11.90"),
                        KitFact("Promotional credit, which isn’t for web search or calendars", "$2.00"),
                        KitFact("Endpoint", "wss://relay.build1.example/agents/limiter-fix/attach"),
                    ),
                )
            }
        }
    }

    private val words = KitReadWords(
        empty = "No sessions yet. Start a new one on this device.",
        failed = "Sessions couldn’t be read.",
        unavailable = "Sessions aren’t available in this app yet.",
        notAllowed = "An owner has to let you see these sessions.",
        locked = "Unlock to see your passwords.",
        stale = "Offline · Updated 3 hr. ago",
        emptyAction = act("New session"),
        unlock = act("Unlock"),
    )

    @Composable
    private fun States() = KitScreen(title = "States", onBack = {}) {
        KitColumn {
            block("attention") {
                KitAttention(
                    title = "Approval needed",
                    body = "limiter-fix wants to push 2 commits.",
                    command = "git push origin limiter-fix --force-with-lease",
                    actions = listOf(act("Approve")),
                    refuse = act("Deny"),
                )
            }
            title("Loading")
            read(KitShown(KitBody.Skeleton), words, {}, key = "loading", skeletonRows = 2) {}
            title("Failed, locked, unavailable")
            read(KitShown(KitBody.Failed, retry = true), words, {}, key = "failed", inCard = true) {}
            read(KitShown(KitBody.Locked), words, {}, key = "locked", inCard = true) {}
            read(KitShown(KitBody.Unavailable), words, {}, key = "unavailable", inCard = true) {}
            title("Offline")
            read(KitShown(KitBody.Content, KitStale.Offline), words, {}, key = "offline") {
                group("kept") { KitRow("limiter-fix", supporting = "This device · 1 min. ago", end = KitEnd.Act(act("Switch"))) }
            }
            read(KitShown(KitBody.Empty), words, {}, key = "empty") {}
        }
    }

    @Composable
    private fun Controls() = KitScreen(title = "Controls", onBack = {}) {
        KitColumn {
            block("search") { KitSearch(TextFieldValue(""), {}, "Search sessions") }
            block("choice") {
                KitChoice(listOf(KitOption(0, "All"), KitOption(1, "Local"), KitOption(2, "TEE")), selected = 0, onSelect = {})
            }
            block("long") {
                KitChoice(
                    listOf(
                        KitOption(0, "Ask every time", "You approve each command before it runs."),
                        KitOption(1, "Ask for what leaves", "Reads and edits here run; a push or a send asks."),
                    ),
                    selected = 1,
                    onSelect = {},
                )
            }
            title("Weights")
            block("primary") { KitButton(act("Start"), KitWeight.Primary, fill = true) }
            block("inline") {
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s), verticalAlignment = Alignment.CenterVertically) {
                    KitButton(act("Approve"), KitWeight.Secondary)
                    KitButton(act("Deny"), KitWeight.Text)
                    KitButton(act("Stop", danger = true), KitWeight.Text)
                }
            }
            block("off") {
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s), verticalAlignment = Alignment.CenterVertically) {
                    KitButton(KitAction("Send", enabled = false, onClick = {}), KitWeight.Secondary)
                    KitButton(KitAction("Later", enabled = false, onClick = {}), KitWeight.Text)
                    KitButton(act("Saving"), KitWeight.Text, busy = true)
                }
            }
            title("Chips")
            block("chips") {
                KitGroup {
                    Row(Modifier.fillMaxWidth().padding(KitSpace.l), horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                        KitChip("Current")
                        KitChip("New", KitTone.Info)
                        KitChip("Verified", KitTone.Good)
                        KitChip("Ask", KitTone.Caution)
                        KitChip("Failed", KitTone.Danger)
                    }
                }
            }
        }
    }

    @Composable
    private fun Progress() = KitScreen(title = "Progress", onBack = {}) {
        KitColumn {
            title("Programs")
            group("programs") {
                ProgressLine(
                    kitProgress(listOf(KitPart(1f), KitPart(1f, 1f), KitPart(0.4f), KitPart(0f))),
                    KitDot.Working, "2 of 4 · 1 failed · about 10 min left", "Working · running go test",
                )
                ProgressLine(kitProgress(done = 340, failed = 3, total = 500), KitDot.Waiting, "343 of 500 · 3 failed", "Waiting on your approval to push · 4 min")
                ProgressLine(KitProgress.Indefinite, KitDot.Idle, "5 open · 31 done in 24 h", "Idle · active 5 min ago")
                ProgressLine(null, KitDot.Offline, "Last seen 20 min ago", null)
            }
            title("Dots")
            group("dots") {
                KitDot.entries.forEach { KitRow(it.name, end = KitEnd.Status(it, it.name)) }
            }
        }
    }

    @Composable
    private fun ProgressLine(progress: KitProgress?, dot: KitDot, words: String, activity: String?) =
        Column(Modifier.padding(horizontal = KitSpace.l, vertical = KitSpace.m)) {
            KitProgressLines(progress, dot, words, activity = activity)
        }

    private data class Thing(val id: Int, val name: String, val state: String, override val group: String = "") : KitRowValue {
        override val key get() = "thing:$id"
    }

    private fun things(count: Int, from: Int, state: String, group: String = "") =
        List(count) { Thing(from + it, listOf("fuzz-dns", "triage", "bench-quic", "notes", "vault-sync")[it % 5] + "-" + (from + it), state, group) }

    private val medium = listOf(
        KitSection("today", "Today", things(9, 0, "Done")),
        KitSection("failed", "Needs you", things(3, 10, "Waiting on you"), urgent = true),
        KitSection("week", "Past week", things(14, 20, "Done")),
        KitSection("earlier", "Earlier", things(31, 40, "Done")),
    )

    @Composable
    private fun MediumList() = KitScreen(title = "Runs", onBack = {}) {
        val folds = rememberKitFolds(medium.sumOf { it.items.size })
        KitColumn {
            sections(medium, folds, key = { it.key }) { KitRow(it.name, supporting = it.state, end = KitEnd.Go(), onClick = {}) }
        }
    }

    @Composable
    private fun LargeList() = KitScreen(title = "Items", onBack = {}) {
        val folds = rememberKitFolds(500)
        KitColumn {
            block("search") { KitSearch(TextFieldValue(""), {}, "Search items") }
            counts(
                listOf(
                    KitCount("failed", "Failed", 3, KitTone.Danger),
                    KitCount("doing", "Doing", 12, KitTone.Info),
                    KitCount("done", "Done", 340, KitTone.Good),
                    KitCount("todo", "To do", 145),
                ),
                selected = setOf("failed"),
            ) {}
            sections(listOf(KitSection("failed", "Failed", things(3, 0, "Tests time out"), urgent = true)), folds, key = { it.key }) {
                KitRow(it.name, supporting = it.state, end = KitEnd.Go(), onClick = {})
            }
            more(KitMore.Failed, "The next items couldn’t be read.") {}
        }
    }

    // a mailbox: the newest first, in days, its older rows on their way
    @Composable
    private fun WindowedList() = KitScreen(title = "Inbox", onBack = {}) {
        KitWindowList(
            window = KitWindow(
                things(3, 0, "Your receipt", "Today") + things(4, 5, "Weekly notes", "Yesterday"), KitNewest.First, older = KitMore.Loading,
            ),
            failed = "Older messages couldn’t be read.",
            onOlder = {},
            onNewer = {},
            head = { block("search") { KitSearch(TextFieldValue(""), {}, "Search messages") } },
        ) { KitRow(it.name, supporting = it.state, end = KitEnd.Go(), onClick = {}) }
    }

    @Composable
    private fun Panes(open: Boolean = true) = KitPanes(
        onCloseDetail = {},
        detail = if (open) ({ PanesDetail() }) else null,
    ) {
        KitScreen(title = "Sessions", onBack = {}) {
            KitColumn {
                rows(things(6, 0, "Done"), key = { it.key }) {
                    KitRow(it.name, supporting = it.state, end = KitEnd.Go(), selected = open && it.id == 1, onClick = {})
                }
            }
        }
    }

    @Composable
    private fun PanesDetail() =
        KitScreen(title = "docs-sync", onBack = null, foot = { KitButton(act("Open"), KitWeight.Primary, fill = true) }) {
            KitColumn {
                group("facts") { KitFacts(listOf(KitFact("Last used", "1 hr. ago"), KitFact("Model", "qwen3.8-27b"))) }
            }
        }

    // Bot's and Burner's marks as screens of 1, 1.25, 1.5, 2 and 3 pixels a dp draw them: the selected tab's, another tab's, and the one in
    // the head of Bot's page
    @Composable
    private fun Marks() = Column(
        Modifier.fillMaxSize().background(BarBackground).padding(KitSpace.xl),
        verticalArrangement = Arrangement.spacedBy(KitSpace.l),
    ) {
        for (scale in listOf(1f, 1.25f, 1.5f, 2f, 3f)) {
            CompositionLocalProvider(LocalDensity provides Density(scale)) {
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s), verticalAlignment = Alignment.CenterVertically) {
                    for (icon in listOf(R.drawable.main_nav_burner, R.drawable.main_nav_bot)) {
                        for (tint in listOf(NavSelected, MaterialTheme.colorScheme.onSurfaceVariant)) {
                            Icon(painterResource(kitMark(icon)), contentDescription = null, Modifier.size(KIT_TAB_MARK), tint)
                        }
                        Icon(painterResource(kitMark(icon, KitSpace.l)), contentDescription = null, Modifier.size(KitSpace.l), TextPrimary)
                    }
                }
            }
        }
    }

    // the same marks while they work: as they start, on their way, and after a while, then Bot's with reduced motion; a frame shows their box
    @Composable
    private fun MarksWorking() = Column(
        Modifier.fillMaxSize().background(BarBackground).padding(KitSpace.xl),
        verticalArrangement = Arrangement.spacedBy(KitSpace.l),
    ) {
        for (scale in listOf(1f, 1.5f, 2f, 3f)) {
            CompositionLocalProvider(LocalDensity provides Density(scale)) {
                for (tint in listOf(NavSelected, MaterialTheme.colorScheme.onSurfaceVariant)) {
                    // the largest ones take two lines
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpace.m), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                        val frame = Modifier.border(KitSpace.hairline, MainBorderBase)
                        for (seconds in listOf(0.2f, 0.6f, 2f)) {
                            KitBurnerMark(remember { KitBurnerMotion().after(seconds) }, contentDescription = null, frame, tint = tint)
                            KitBotMark(remember { KitBotMotion().after(seconds) }, contentDescription = null, frame, tint = tint)
                        }
                        KitBotMark(remember { KitBotMotion() }, contentDescription = null, frame, tint = tint, level = true)
                    }
                }
            }
        }
    }

    private fun <M : KitMarkMotion> M.after(seconds: Float): M = apply { repeat((seconds * 60).toInt()) { step(1 / 60f, working = true) } }

    // a menu's inside in place, left to right and right to left, as the sheet's below
    @Composable
    private fun Menus() = Column(
        Modifier.fillMaxSize().background(PageBackground).padding(KitSpace.xl),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xl),
    ) {
        for (direction in LayoutDirection.entries) {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Column(Modifier.width(IntrinsicSize.Max).clip(KitShape.group).background(MainTintedBackgroundBase)) {
                    KitMenuContent(
                        listOf(
                            KitAction("Send when approved", checked = true) {},
                            KitAction("Request a receipt", checked = false) {},
                            KitAction("Encrypt", enabled = false, checked = true) {},
                            act("Save as a template"),
                            act("Discard", danger = true),
                        ),
                        onDone = {},
                    )
                }
            }
        }
    }

    // the sheet's and the dialog's insides in place, since their own windows are not in the capture
    @Composable
    private fun Sheets() = Box(Modifier.fillMaxSize().background(PageBackground)) {
        Box(Modifier.align(Alignment.TopCenter).padding(KitSpace.xl).clip(KitShape.group).background(SheetBackground)) {
            KitConfirmContent(
                title = "Delete limiter-fix?",
                body = "Its messages and files go from every device. Its commits stay where they were pushed.",
                confirm = act("Delete", danger = true),
                onDismiss = {},
            )
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(SheetBackground).padding(vertical = KitSpace.l)) {
            KitSheetContent(
                title = "Switch to notes",
                foot = { KitButton(act("Switch this device to it"), KitWeight.Primary, fill = true) },
            ) {
                KitGroup {
                    KitFacts(listOf(KitFact("From", "Another device"), KitFact("To", "This device")))
                    KitRow("Model", end = KitEnd.Go("qwen3.8-27b"), onClick = {})
                }
            }
        }
    }
}

/** What a program wrote with tabs, wherever the app draws that: each line's indent is four columns a tab, after its sign too. */
@Composable
private fun Tabs() = Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
    val diff = "-func limit(n int) bool {\n-\treturn n < 10\n+func limit(n int) bool {\n+\tif n < 0 {\n+\t\treturn false\n+\t}\n+\treturn n < maxCount\n }"
    val table = "name\tsize\tchanged\t\nlimits.go\t2310\ttoday\t\nlimits_test.go\t5120\ttoday\t"
    KitCodeText(diff)
    KitTabText(AnnotatedString(diff), KitType.command, TextMuted)
    KitCodeText("printf 'a\tb\n' | cut -f2 > /srv/web/releases/3.0.0/columns.txt\tthen\tthe\trest")
    RunSelectableText(table, TextMuted, KitType.command)
    RunSelection({}) { RunSelectableText(table, TextMuted, KitType.command) }
}
