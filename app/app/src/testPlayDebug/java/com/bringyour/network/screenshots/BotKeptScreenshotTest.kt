package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.kept.KeptActions
import com.bringyour.network.ui.bot.kept.KeptFolder
import com.bringyour.network.ui.bot.kept.KeptFrame
import com.bringyour.network.ui.bot.kept.KeptLost
import com.bringyour.network.ui.bot.kept.KeptNotice
import com.bringyour.network.ui.bot.kept.KeptPush
import com.bringyour.network.ui.bot.kept.KeptPushFoot
import com.bringyour.network.ui.bot.kept.KeptRepository
import com.bringyour.network.ui.bot.kept.KeptUi
import com.bringyour.network.ui.bot.kept.KeptWait
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalPageParts
import com.bringyour.network.ui.settings.approvals.ApprovalValue
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Unsaved work, from Left open (T85), over sample values: no session, host or repository here is anybody's. */
class BotKeptScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun page() = page("bot-kept-compact", sample)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun pageExpanded() = page("bot-kept-expanded", sample)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun pageRightToLeft() = page("bot-kept-rtl", sample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nothing() = page("bot-kept-empty", KeptUi(PageRead(kitShown("empty", "", false))))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unavailable() = page("bot-kept-unavailable", KeptUi(PageRead(KitShown(KitBody.Unavailable), errorId = Sdk.SidecarGitRefusedNotEnrolled)))

    // the repository went off the person's list since
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun refused() = page("bot-kept-refused", sample.copy(notice = KeptNotice(Sdk.SidecarKeptNoticeRefused, notes, refusalId = Sdk.SidecarKeptRefusedNotListed)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun push() = window("bot-kept-push") {
        val asked = rememberKitAsked(remember { push.toString() })
        Box(Modifier.fillMaxSize().background(PageBackground)) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(SheetBackground).padding(vertical = KitSpace.l)) {
                KitSheetContent(
                    stringResource(R.string.kept_push_review),
                    foot = { KeptPushFoot(push, sample, NoKeptActions, read = asked.read) },
                    asked = asked,
                ) { ApprovalPageParts(push.page, text = "") }
            }
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun delete() = window("bot-kept-delete") {
        Box(Modifier.fillMaxSize().background(PageBackground), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(KitSpace.edge).background(SheetBackground)) {
                KitConfirmContent(
                    title = stringResource(R.string.kept_delete_ask),
                    body = stringResource(R.string.kept_delete_note),
                    confirm = KitAction(stringResource(R.string.delete), danger = true) {},
                    onDismiss = {},
                    extra = { KeptLost(sample.folders[0]) },
                )
            }
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun rowInLeftOpen() = window("bot-kept-row") {
        Box(Modifier.fillMaxSize().background(PageBackground).padding(KitSpace.edge)) { KeptWait(sample) {} }
    }

    private fun page(name: String, ui: KeptUi) = window(name) { KeptFrame(ui, NoKeptActions, onBack = {}) }

    private fun window(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }

    private companion object {
        const val notes = "git.example/dana/notes"
        val twoHoursAgo = System.currentTimeMillis() - 7_200_000
        val sample = KeptUi(
            read = PageRead(kitShown("content", "", false)),
            count = 2,
            diskLow = true,
            folders = listOf(
                KeptFolder(
                    "f1", name = "Tidy the notes", keptAtMillis = twoHoursAgo, unread = true,
                    repositories = listOf(
                        KeptRepository("notes", notes, commitCount = 2, fileCount = 1, wayId = Sdk.SidecarKeptPushes),
                        KeptRepository("site", "ur://dana/site", commitCount = 1, wayId = Sdk.SidecarKeptSaves),
                        KeptRepository(".", fileCount = 3, wayId = Sdk.SidecarKeptStays),
                    ),
                ),
                KeptFolder("f2", keptAtMillis = twoHoursAgo, former = true, repositories = listOf(KeptRepository(".", commitCount = 4, wayId = Sdk.SidecarKeptStays))),
            ),
        )
        val push = KeptPush(
            "d1",
            ApprovalPage(
                worded = true,
                fields = listOf(
                    line(Sdk.SidecarApprovalFieldRepository, notes),
                    line(Sdk.SidecarApprovalFieldBranch, "main"),
                    line(Sdk.SidecarApprovalFieldCommitNow, "1".repeat(40), Sdk.SidecarApprovalValueCode),
                    line(Sdk.SidecarApprovalFieldCommitAfter, "2".repeat(40), Sdk.SidecarApprovalValueCode),
                ),
            ),
        )

        fun line(labelId: String, text: String, kindId: String = Sdk.SidecarApprovalValueContent) =
            ApprovalField(labelId, text, values = listOf(ApprovalValue("", kindId, text)))
    }
}

private object NoKeptActions : KeptActions
