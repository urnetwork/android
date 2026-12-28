package com.bringyour.network.screenshots

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.account.setup.WaitingActions
import com.bringyour.network.ui.account.setup.WaitingFrame
import com.bringyour.network.ui.account.setup.WaitingUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** A device that waits to be let into its network (INTEGRATION.md START-1), drawn from fixed states. */
class WaitingScreenshotTest : ScreenshotTest() {

    private val waits = WaitingUi(
        Sdk.SidecarWaitingToBeLetIn,
        byId = Sdk.SidecarWaitingByDevice,
        safetyNumber = "30418 95627 11840 72935\n66021 48317 90254 13786\n57409 28163 84950 61327",
        urCommand = "ur approve device 0198c1d2-3e4f-7a5b-8c6d-7e8f90a1b2c3",
        canEnterCode = true,
        codeWaitHours = 72,
    )
    private val unsigned = waits.copy(canEnterCode = false, codeId = Sdk.SidecarWaitingCodeSignature)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anotherDevice() = draw("waiting-device-compact", waits)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun theLargestText() = draw("waiting-device-large-font", waits)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun aWideWindow() = draw("waiting-device-expanded", waits)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anAdmin() = draw("waiting-admin-compact", waits.copy(byId = Sdk.SidecarWaitingByAdmin, urCommand = "", canEnterCode = false))

    // its auth key was used up or ended, so it waits like any other
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun itsKeyWasRefused() = draw(
        "waiting-key-refused-compact",
        waits.copy(byId = Sdk.SidecarWaitingByAdmin, urCommand = "", canEnterCode = false, keyRefused = true),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theCode() = draw(
        "waiting-code-compact",
        waits.copy(byId = Sdk.SidecarWaitingByCode, errorId = Sdk.SidecarWaitingErrorWords, wordPosition = 7),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theCodeCounts() = draw(
        "waiting-code-counts-compact",
        waits.copy(canEnterCode = false, codeId = Sdk.SidecarWaitingCodeCounts, codeAtMillis = 1_766_780_400_000),
    )

    // the code alone isn't enough: somebody has to sign, and until then there is no time to name
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theCodeNeedsASignature() = draw("waiting-code-signature-compact", unsigned)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun theCodeNeedsASignatureInAWideWindow() = draw("waiting-code-signature-expanded", unsigned)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theDeviceWithTheStorageLetsItIn() = draw(
        "waiting-code-counts-holder-compact",
        waits.copy(
            canEnterCode = false,
            codeId = Sdk.SidecarWaitingCodeCountsByHolder,
            codeAtMillis = 1_798_286_400_000,
            codeUntilMillis = 1_798_632_000_000,
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRequestThatLooksUnanswered() = draw(
        "waiting-code-unanswered-compact",
        waits.copy(codeId = Sdk.SidecarWaitingCodeExpired, canLookAgain = true, codeWaitHours = 72, errorId = Sdk.SidecarWaitingErrorUnread),
    )

    private fun draw(name: String, ui: WaitingUi) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                WaitingFrame(ui, SidecarHostState.Waiting(ui.byId), TypedCode(), object : WaitingActions {}, onBack = {})
            }
        }
        compose.captureWindow(name)
    }
}
