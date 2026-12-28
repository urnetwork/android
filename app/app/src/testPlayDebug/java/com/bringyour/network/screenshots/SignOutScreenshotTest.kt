package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.signout.LocalSignOutLinks
import com.bringyour.network.ui.account.signout.SignOutActions
import com.bringyour.network.ui.account.signout.SignOutLinks
import com.bringyour.network.ui.account.signout.SignOutQuestionContent
import com.bringyour.network.ui.account.signout.SignOutUi
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** The question before a sign-out (DESIGN-UI.md D-UI-151), drawn from fixed states. */
class SignOutScreenshotTest : ScreenshotTest() {

    private val ask = SignOutUi(
        version = 1, stepId = Sdk.SidecarSignOutStepAsk, unsavedId = Sdk.SidecarSignOutUnsavedKnown,
        unsavedSessionCount = 2, storageDevice = "nas",
    )
    private val lastDevice = ask.copy(unsavedSessionCount = 0, storageDevice = "", storageHosted = true, lastDevice = true)
    private val storage = ask.copy(
        stepId = Sdk.SidecarSignOutStepStorage, folderCount = 12, mailboxCount = 2, vaultCount = 1, byteCount = 3_400_000_000,
    )
    private val shared = ask.copy(stepId = Sdk.SidecarSignOutStepShared, otherNames = listOf("nas", "sam-phone"), moreDeviceCount = 1)
    private val unreadable = ask.copy(stepId = Sdk.SidecarSignOutStepUnreadable)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatGoes() = draw("sign-out-ask-compact", ask)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun theLargestText() = draw("sign-out-ask-large-font", ask)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theOnlyDevice() = draw("sign-out-last-device-compact", lastDevice)

    @Test
    @Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT)
    fun theOnlyDeviceInGerman() = draw("sign-out-last-device-german", lastDevice)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theStorage() = draw("sign-out-storage-compact", storage)

    @Test
    @Config(qualifiers = "ar-rEG-" + WindowSizes.COMPACT)
    fun theStorageInArabic() = draw("sign-out-storage-arabic", storage)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun othersUseIt() = draw("sign-out-shared-expanded", shared)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun itCantBeReadInTheLargestText() = draw("sign-out-unreadable-large-font", unreadable)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun offline() = draw("sign-out-offline-compact", ask.copy(stepId = Sdk.SidecarSignOutStepFailed, errorId = Sdk.SidecarSignOutOffline))

    private fun draw(name: String, ui: SignOutUi) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { Question(ui) } }
        compose.captureWindow(name)
    }

    @Composable
    private fun Question(ui: SignOutUi) = CompositionLocalProvider(LocalSignOutLinks provides SignOutLinks(recoveryCode = {}, devices = {}, unsavedWork = {})) {
        Box(Modifier.fillMaxSize().background(PageBackground), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(KitSpace.edge).background(SheetBackground)) { SignOutQuestionContent(ui, object : SignOutActions {}) }
        }
    }
}
