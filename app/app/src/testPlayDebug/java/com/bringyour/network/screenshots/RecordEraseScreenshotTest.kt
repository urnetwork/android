package com.bringyour.network.screenshots

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseActions
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseLine
import com.bringyour.network.ui.settings.privacy.erase.RecordErasePage
import com.bringyour.network.ui.settings.privacy.erase.RecordErasePlan
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseRow
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

// in an earlier year, so that a time is drawn as its whole date
private const val AT = 1_735_819_200_000L
private const val TALL = "w411dp-h2000dp-port-xhdpi"
private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-$TALL"

/** Privacy > Erase from the record, drawn from invented sessions: found, reviewed with all of what stays, and what came of it. */
class RecordEraseScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content))

    private val find = RecordEraseUi(
        Sdk.SidecarRecordEraseStepFind, content,
        rows = listOf(
            RecordEraseRow("a", label = "Fix the start page", deviceName = "laptop", lastMillis = AT, byteCount = 4_200_000, inUse = true),
            RecordEraseRow("b", label = "Plan the trip to the coast with the two of them and the dog", deviceName = "nas", lastMillis = AT, byteCount = 310_000),
            RecordEraseRow("c", deviceName = "laptop", lastMillis = AT, byteCount = 12_000, helper = true),
        ),
        moreCount = 41,
    )

    private val review = RecordEraseUi(
        Sdk.SidecarRecordEraseStepReview, content, canErase = true,
        plan = RecordErasePlan(
            1, Sdk.SidecarRecordEraseSession, "Fix the start page", "laptop", AT, scopeId = Sdk.SidecarRecordEraseScopeAll, canChooseScope = true,
            helperCount = 2, withHelpers = true, othersCount = 1, beforeCount = 3,
            goes = listOf(
                RecordEraseLine(Sdk.SidecarRecordEraseGoesMessages, 48), RecordEraseLine(Sdk.SidecarRecordEraseGoesFiles, 6),
                RecordEraseLine(Sdk.SidecarRecordEraseGoesTools, 31), RecordEraseLine(Sdk.SidecarRecordEraseGoesModels, 52),
            ),
            stays = listOf(
                RecordEraseLine(Sdk.SidecarRecordEraseStaysRuns, 1), RecordEraseLine(Sdk.SidecarRecordEraseStaysSearch, 2), RecordEraseLine(Sdk.SidecarRecordEraseStaysOpen),
                RecordEraseLine(Sdk.SidecarRecordEraseStaysTeam), RecordEraseLine(Sdk.SidecarRecordEraseStaysMemory), RecordEraseLine(Sdk.SidecarRecordEraseStaysCopies),
                RecordEraseLine(Sdk.SidecarRecordEraseStaysFacts),
            ),
            canTakeTeam = true,
        ),
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun finds() = draw("record-erase-find-compact", find)

    @Test @Config(qualifiers = TALL)
    fun reviews() = draw("record-erase-review", review)

    @Test @Config(qualifiers = TALL)
    fun reviewsLight() = draw("record-erase-review-light", review, light = true)

    @Test @Config(qualifiers = RIGHT_TO_LEFT)
    fun reviewsRightToLeft() = draw("record-erase-review-rtl", review)

    @Test @Config(qualifiers = TALL)
    fun countsAgain() = draw("record-erase-counting", review.copy(step = Sdk.SidecarRecordEraseStepPlanning, canErase = false))

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun erasesAPart() = draw(
        "record-erase-partial-compact",
        RecordEraseUi(
            Sdk.SidecarRecordEraseStepPartial, content, erasedCount = 90, pendingCount = 12, leftCount = 35,
            errorId = Sdk.SidecarRecordEraseErrorIndex, canRetry = true,
        ),
    )

    private fun draw(name: String, ui: RecordEraseUi, light: Boolean = false) {
        if (light) URTheme.colors = LightURColors
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                RecordErasePage(ui, SidecarHostState.Online, isForOne = false, object : RecordEraseActions {}) {}
            }
        }
        compose.captureWindow(name)
    }
}
