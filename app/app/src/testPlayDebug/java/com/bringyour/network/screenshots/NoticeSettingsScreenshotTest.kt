package com.bringyour.network.screenshots

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.settings.notifications.NoticeSetting
import com.bringyour.network.ui.settings.notifications.NoticeSettingsActions
import com.bringyour.network.ui.settings.notifications.NoticeSettingsFrame
import com.bringyour.network.ui.settings.notifications.NoticeSettingsUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.DarkURColors
import com.bringyour.network.ui.theme.LightURColors
import com.bringyour.network.ui.theme.URTheme
import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

/** Settings > Notifications: what a closed phone tells its person, and the hours without a sound. */
class NoticeSettingsScreenshotTest : ScreenshotTest() {
    private val some = NoticeSettingsUi(
        listOf(Sdk.SidecarNoticeRowApproval, Sdk.SidecarNoticeRowFinish, Sdk.SidecarNoticeRowMail, Sdk.SidecarNoticeRowSecurity)
            .map { NoticeSetting(it, on = it != Sdk.SidecarNoticeRowMail) },
        quietOn = true, quietFromMinute = 22 * 60, quietToMinute = 7 * 60 + 30,
    )
    private val blocked = some.copy(
        rows = some.rows.map { if (it.kindId == Sdk.SidecarNoticeRowSecurity) it.copy(blockedId = Sdk.SidecarNoticeBlockedOs) else it },
        quietOn = false, errorId = Sdk.SidecarNoticeErrorNotSaved,
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun page() = draw("settings-notices-compact", some)

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun pageLight() = draw("settings-notices-light", some, light = true)

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun pageExpanded() = draw("settings-notices-expanded", some)

    @Test @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun pageRightToLeft() = draw("settings-notices-rtl", some)

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun blockedLargeText() = draw("settings-notices-blocked-large", blocked)

    @Test @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun blockedLowWindow() = draw("settings-notices-blocked-low", blocked)

    private fun draw(name: String, ui: NoticeSettingsUi, light: Boolean = false) {
        if (light) URTheme.colors = LightURColors
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                NoticeSettingsFrame(ui, SidecarHostState.Online, object : NoticeSettingsActions {}, onBack = {})
            }
        }
        compose.captureWindow(name)
    }
}
