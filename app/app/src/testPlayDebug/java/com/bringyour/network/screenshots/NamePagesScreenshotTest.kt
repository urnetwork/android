package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.account.name.NameAddressUi
import com.bringyour.network.ui.account.name.NameCaseActions
import com.bringyour.network.ui.account.name.NameCaseEntryUi
import com.bringyour.network.ui.account.name.NameCaseFrame
import com.bringyour.network.ui.account.name.NameCaseRowUi
import com.bringyour.network.ui.account.name.NameCaseUi
import com.bringyour.network.ui.account.name.NameNoticeUi
import com.bringyour.network.ui.account.name.NamePageActions
import com.bringyour.network.ui.account.name.NamePageFrame
import com.bringyour.network.ui.account.name.NamePageUi
import com.bringyour.network.ui.account.name.NamePageWays
import com.bringyour.network.ui.account.name.NameReportActions
import com.bringyour.network.ui.account.name.NameReportFrame
import com.bringyour.network.ui.account.name.NameReportUi
import com.bringyour.network.ui.account.name.NameRightsActions
import com.bringyour.network.ui.account.name.NameRightsFrame
import com.bringyour.network.ui.account.name.NameRightsUi
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Account > Profile > Name (DESIGN-UI N1 to N6) over sample values. */
class NamePagesScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun name() = capture("name-page") { page(owned) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun wide() = capture("name-page-expanded") { page(owned) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun claimed() = capture("name-page-notice") {
        page(
            owned.copy(
                canClaim = false,
                notice = NameNoticeUi(
                    "example", Sdk.SidecarNameClaimWaiting, DAY, 9, nextName = "example-two", labelHost = "quiet-heron-4821.ur.network",
                    addressHost = "example.ur.network", canHandOver = true, canObject = true,
                ),
            ),
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun case() = capture("name-case") {
        NameCaseFrame(
            NameCaseUi(
                content, "example", Sdk.SidecarNameCaseRoleHolder, Sdk.SidecarNameCaseAnswering, Sdk.SidecarNameGroundRegistered, "EXAMPLE", "EUIPO", "012345678",
                links = listOf("https://example.com/mark"), answerByMillis = DAY,
                entries = listOf(
                    NameCaseEntryUi("e1", DAY - WEEK, Sdk.SidecarNameCaseByOther, Sdk.SidecarNameCaseEntryOpened, "We sell under this name.", listOf("https://example.com")),
                    NameCaseEntryUi("e2", DAY - WEEK / 2, Sdk.SidecarNameCaseByTeam, Sdk.SidecarNameCaseEntryNotice),
                ),
                sizeId = Sdk.SidecarNameSizeSmall, writesId = Sdk.SidecarNameWritesAnswer, leftOver = 4000, canExtend = true,
            ),
            object : NameCaseActions {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun rights() = capture("name-rights") {
        NameRightsFrame(NameRightsUi(Sdk.SidecarNameFormWriting), object : NameRightsActions {}, openCase = {}, onBack = {})
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun report() = capture("name-report") {
        val categories = listOf(Sdk.SidecarNameReportImpersonation, Sdk.SidecarNameReportPhishing, Sdk.SidecarNameReportHate, Sdk.SidecarNameReportOther)
        NameReportFrame(NameReportUi(Sdk.SidecarNameFormWriting, "example", nameFixed = true, categoryIds = categories, leftOver = 4000), object : NameReportActions {}, onBack = {})
    }

    @Composable
    private fun page(ui: NamePageUi) = NamePageFrame(ui, runsSidecar = true, object : NamePageActions {}, object : NamePageWays {}, onBack = {})

    private fun capture(name: String, page: @Composable () -> Unit) {
        compose.setContent { AccountPageWindow(viewModels, Route.Profile) { page() } }
        compose.captureWindow(name)
    }

    private companion object {
        // Monday the 4th of January 2027, noon in UTC
        const val DAY = 1_799_064_000_000
        const val WEEK = 7 * 86_400_000L
        val content = PageRead(kitShown("content", "", false))
        val owned = NamePageUi(
            content, "example", "quiet-heron-4821.ur.network", Sdk.SidecarNameBindingX, "example", canAct = true, canClaim = true, canShowHandle = true,
            address = NameAddressUi("example.ur.network", Sdk.SidecarNameAddressOff, canPublish = true),
            cases = listOf(NameCaseRowUi("c1", Sdk.SidecarNameCaseRights, "example", Sdk.SidecarNameCaseAnswering, Sdk.SidecarNameCaseRoleHolder, DAY, waitsForAnswer = true)),
        )
    }
}
