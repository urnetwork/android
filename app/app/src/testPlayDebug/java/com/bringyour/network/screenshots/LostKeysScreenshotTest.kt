package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.lostkeys.LostKeysActions
import com.bringyour.network.ui.account.lostkeys.LostKeysFrame
import com.bringyour.network.ui.account.lostkeys.LostKeysUi
import com.bringyour.network.ui.account.lostkeys.TakeBackActions
import com.bringyour.network.ui.account.lostkeys.TakeBackFrame
import com.bringyour.network.ui.account.lostkeys.TakeBackUi
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** A device that lost its keys (DESIGN.md 5.9), and the way back from having started new, drawn from fixed states. */
class LostKeysScreenshotTest : ScreenshotTest() {

    private val lost = LostKeysUi(PageRead(KitShown(KitBody.Content)), Sdk.SidecarLostKeysChoose)
    private val withCode = lost.copy(
        hasCodeField = true, codeErrorId = Sdk.SidecarCodeRecoveryWords, codeWordPosition = 4,
        admitterId = Sdk.SidecarLostKeysAdmitterDevice, offersStartNew = true, canStartNew = true,
    )
    private val kept = TakeBackUi(
        PageRead(KitShown(KitBody.Content)),
        Sdk.SidecarTakeBackChoose,
        startedAtMillis = 1_766_780_400_000,
        staysSince = true,
        hasCodeField = true,
        canTakeBack = true,
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aCodeOpensWhatIsHere() = draw("lost-keys-code-compact") { Lost(withCode) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun theLargestText() = draw("lost-keys-code-large-font") { Lost(withCode) }

    @Test
    @Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT)
    fun inGerman() = draw("lost-keys-code-german") { Lost(withCode) }

    @Test
    @Config(qualifiers = "ar-rEG-" + WindowSizes.COMPACT)
    fun inArabic() = draw("lost-keys-code-arabic") { Lost(withCode) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nobodyLetsItIn() = draw("lost-keys-nobody-compact") { Lost(lost.copy(admitterId = Sdk.SidecarLostKeysAdmitterNobody)) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun itCantTell() = draw("lost-keys-unknown-expanded") {
        Lost(lost.copy(admitterId = Sdk.SidecarLostKeysAdmitterUnknown, offersStartNew = true, canStartNew = true))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun goingBack() = draw("take-back-compact") { TakeBack(kept) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun goingBackInTheLargestText() = draw("take-back-large-font") { TakeBack(kept) }

    @Test
    @Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT)
    fun goingBackInGerman() = draw("take-back-german") { TakeBack(kept) }

    @Test
    @Config(qualifiers = "ar-rEG-" + WindowSizes.COMPACT)
    fun goingBackInArabic() = draw("take-back-arabic") { TakeBack(kept) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun usedByOthers() = draw("take-back-shared-compact") {
        TakeBack(kept.copy(refusalId = Sdk.SidecarCodeTakeBackShared, canTakeBack = false))
    }

    @Test
    @Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT, fontScale = 2f)
    fun setAsideInGerman() = draw("take-back-aside-german-large-font") { TakeBack(kept.copy(hasCodeField = false, needsNothing = true)) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun noWayBack() = draw("take-back-admitted-expanded") {
        TakeBack(TakeBackUi(PageRead(KitShown(KitBody.Empty)), Sdk.SidecarTakeBackChoose, errorId = Sdk.SidecarCodeTakeBackAdmitted))
    }

    @Composable
    private fun Lost(ui: LostKeysUi) =
        LostKeysFrame(ui, SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_KEYSTORE_LOST), TypedCode(), object : LostKeysActions {}, onBack = {})

    @Composable
    private fun TakeBack(ui: TakeBackUi) =
        TakeBackFrame(ui, SidecarHostState.Waiting(""), TypedCode(), object : TakeBackActions {}, onBack = {})

    private fun draw(name: String, page: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { page() } }
        compose.captureWindow(name)
    }
}
