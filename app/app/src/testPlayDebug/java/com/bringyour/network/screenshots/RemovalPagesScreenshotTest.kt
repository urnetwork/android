package com.bringyour.network.screenshots

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.burner.deletions.RemovedDeletion
import com.bringyour.network.ui.burner.deletions.RemovedDeletionsActions
import com.bringyour.network.ui.burner.deletions.RemovedDeletionsFrame
import com.bringyour.network.ui.burner.deletions.RemovedDeletionsUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.settings.devices.OtherDevicesActions
import com.bringyour.network.ui.settings.devices.OtherDevicesFrame
import com.bringyour.network.ui.settings.devices.OtherDevicesUi
import com.bringyour.network.ui.settings.devices.RevocationUi
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Taking a device away and an empty list of approvals, in the languages and text sizes that need the most room. */
abstract class RemovalPagesScreenshots(private val name: String) : ScreenshotTest() {

    @Test
    fun whetherThePersonStillHasIt() = device("question", RevocationUi(1, "2", NAME, Sdk.SidecarRevokeStepReason))

    @Test
    fun sinceWhenItIsGone() =
        device("gone", RevocationUi(1, "2", NAME, Sdk.SidecarRevokeStepReason, reasonId = Sdk.SidecarRevokeCompromise))

    @Test
    fun itWouldPauseThisDevice() = device(
        "parks-self",
        RevocationUi(
            1, "2", NAME, Sdk.SidecarRevokeStepRefused, reasonId = Sdk.SidecarRevokeCompromise, heldAtMillis = 1_700_000_000_000,
            refusalId = Sdk.SidecarCodeRevokeParksSelf, anotherCanRevoke = true,
        ),
    )

    @Test
    fun theStorageStillMovesFromIt() = device(
        "moving",
        RevocationUi(1, "2", NAME, Sdk.SidecarRevokeStepRefused, reasonId = Sdk.SidecarRevokeLost, refusalId = Sdk.SidecarCodeRevokeMoving),
    )

    @Test
    fun filesWouldNoLongerOpen() = device(
        "loses-files",
        RevocationUi(
            1, "2", NAME, Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeCompromise, heldAtMillis = 1_700_000_000_000, canRevoke = true,
            keepsFromMillis = 1_700_086_400_000, lossId = "ab12", lostProjects = 12, lostVaults = 1, lostOthers = 3,
            lossHintId = Sdk.SidecarRevokeLossHintLater,
        ),
    )

    @Test
    fun itsNotesAndSettings() = device(
        "keep",
        RevocationUi(
            1, "2", NAME, Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeLost, asksKeep = true, keepAtMillis = 1_700_000_000_000,
        ),
    )

    @Test
    fun noApprovals() {
        val read = PageRead(KitShown(KitBody.Empty, KitStale.Offline, retry = true))
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                ApprovalsFrame(ApprovalsUi(read, KitWindow(emptyList(), KitNewest.First)), SidecarHostState.Online, object : ApprovalsActions {}, onBack = {})
            }
        }
        compose.captureWindow("removal-empty-$name")
    }

    @Test
    fun deletionsToCheck() {
        val rows = listOf(
            RemovedDeletion("k1", "r1", NAME, loginCount = 5, messageCount = 12, loginNames = listOf("shop.example", "post.example", "bank.example"), loginMoreCount = 2),
            RemovedDeletion("k2", "r2", shortId = "1a2b3c4d", messageCount = 1),
        )
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                RemovedDeletionsFrame(
                    RemovedDeletionsUi(PageRead(KitShown(KitBody.Content)), rows), SidecarHostState.Online, object : RemovedDeletionsActions {}, onBack = {},
                )
            }
        }
        compose.captureWindow("removal-deletions-$name")
    }

    private fun device(page: String, revocation: RevocationUi) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) {
                OtherDevicesFrame(
                    OtherDevicesUi(PageRead(KitShown(KitBody.Content)), KitWindow(emptyList(), KitNewest.First), revocation),
                    SidecarHostState.Online,
                    object : OtherDevicesActions {},
                    onBack = {},
                )
            }
        }
        compose.captureWindow("removal-$page-$name")
    }

    private companion object {
        const val NAME = "Studio desktop"
    }
}

@Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
class RemovalPagesLargeScreenshotTest : RemovalPagesScreenshots("large")

@Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT)
class RemovalPagesGermanScreenshotTest : RemovalPagesScreenshots("de")

@Config(qualifiers = "de-rDE-" + WindowSizes.COMPACT, fontScale = 2f)
class RemovalPagesGermanLargeScreenshotTest : RemovalPagesScreenshots("de-large")

@Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
class RemovalPagesArabicScreenshotTest : RemovalPagesScreenshots("ar")

@Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 2f)
class RemovalPagesArabicLargeScreenshotTest : RemovalPagesScreenshots("ar-large")
