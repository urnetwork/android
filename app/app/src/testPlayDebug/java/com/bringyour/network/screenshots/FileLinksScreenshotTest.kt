package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.filelinks.FileGetting
import com.bringyour.network.ui.account.filelinks.FileLinkChoice
import com.bringyour.network.ui.account.filelinks.FileLinkGetContent
import com.bringyour.network.ui.account.filelinks.FileLinkGetFoot
import com.bringyour.network.ui.account.filelinks.FileLinkMadeContent
import com.bringyour.network.ui.account.filelinks.FileLinkMadeFoot
import com.bringyour.network.ui.account.filelinks.FileLinkMakeContent
import com.bringyour.network.ui.account.filelinks.FileLinkMakeFoot
import com.bringyour.network.ui.account.filelinks.FileLinkUi
import com.bringyour.network.ui.account.filelinks.FileLinksActions
import com.bringyour.network.ui.account.filelinks.FileLinksFrame
import com.bringyour.network.ui.account.filelinks.FileLinksUi
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

/** Bridge > File links, drawn from invented links: the list, the sheet that makes one and the sheet that gets a file. */
class FileLinksScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content))

    // in an earlier year, so that an end is drawn with its whole date
    private val links = FileLinksUi(
        content,
        whileId = Sdk.SidecarFileLinkWhileAppOpen,
        links = listOf(
            FileLinkUi("a", "Quarterly report.pdf", useLeftCount = 1, endsAtMillis = 1_740_996_000_000),
            FileLinkUi("b", "holiday.jpg", useLeftCount = -1, endsAtMillis = 1_741_600_800_000, serving = false),
            FileLinkUi("c", "notes.txt", useLeftCount = 0, endsAtMillis = 0, unread = true),
        ),
        madeUseCount = 1, madeEndsAtMillis = 1_740_996_000_000,
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = draw("file-links-compact") { Page(links) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun listLight() = draw("file-links-light-expanded", light = true) { Page(links) }

    @Test @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun listRightToLeft() = draw("file-links-rtl") { Page(links) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun none() = draw("file-links-none-light-compact", light = true) { Page(FileLinksUi(PageRead(KitShown(KitBody.Empty)))) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun make() = draw("file-link-make-compact") { Make(links) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun makeLight() = draw("file-link-make-light-expanded", light = true) { Make(links) }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun makeLargeFont() = draw("file-link-make-large-font-compact") { Make(links) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun makeFailed() = draw("file-link-make-failed-compact") {
        Make(links.copy(makeStepId = Sdk.SidecarFileLinkStepFailed, makeErrorId = Sdk.SidecarFileLinkErrorOffline))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun made() = draw("file-link-made-compact") { Made() }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun madeLight() = draw("file-link-made-light-expanded", light = true) { Made() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun open() = draw("file-link-open-compact") { Get(getting(), links) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun opening() = draw("file-link-opening-expanded") {
        Get(
            getting().apply { paste("link") },
            links.copy(openStepId = Sdk.SidecarFileLinkStepRuns, openByteCount = 3_000_000, openTotalByteCount = 12_000_000),
        )
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ending() = draw("file-link-end-compact") {
        DialogOver(page = { Page(links) }) {
            KitConfirmContent(
                title = stringResource(R.string.filelink_end_title),
                body = stringResource(R.string.filelink_end_line),
                confirm = KitAction(stringResource(R.string.filelink_end), danger = true) {},
                onDismiss = {},
            )
        }
    }

    private fun getting() = FileGetting(File("none")) { it == "link" }.apply { name = TextFieldValue("Quarterly report.pdf") }

    @Composable
    private fun Page(ui: FileLinksUi) = FileLinksFrame(ui, SidecarHostState.Online, object : FileLinksActions {}, onBack = {})

    @Composable
    private fun Make(ui: FileLinksUi) = SheetOver(page = { Page(links) }) {
        KitSheetContent(
            stringResource(R.string.filelink_make),
            foot = { FileLinkMakeFoot(ui, preparing = false, copyErrorId = "", onClose = {}, onMake = {}) },
        ) { FileLinkMakeContent("Quarterly report.pdf", ui, preparing = false, copyErrorId = "", FileLinkChoice()) }
    }

    @Composable
    private fun Made() = SheetOver(page = { Page(links) }) {
        KitSheetContent(stringResource(R.string.filelink_made), foot = { FileLinkMadeFoot(onCopy = {}, onSend = {}) }) {
            FileLinkMadeContent("Quarterly report.pdf", links)
        }
    }

    @Composable
    private fun Get(getting: FileGetting, ui: FileLinksUi) = SheetOver(page = { Page(links) }) {
        KitSheetContent(stringResource(R.string.filelink_open), foot = { FileLinkGetFoot(getting, ui, onGet = {}, onSave = {}, onClose = {}) }) {
            FileLinkGetContent(getting, ui)
        }
    }

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
