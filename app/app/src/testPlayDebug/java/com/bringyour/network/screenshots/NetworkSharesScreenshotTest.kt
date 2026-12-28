package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.netshares.InviteContent
import com.bringyour.network.ui.account.netshares.InviteFoot
import com.bringyour.network.ui.account.netshares.LookContent
import com.bringyour.network.ui.account.netshares.LookFoot
import com.bringyour.network.ui.account.netshares.NetworkShareCode
import com.bringyour.network.ui.account.netshares.NetworkShareDraftUi
import com.bringyour.network.ui.account.netshares.NetworkShareInviteUi
import com.bringyour.network.ui.account.netshares.NetworkShareLookUi
import com.bringyour.network.ui.account.netshares.NetworkShareReviewUi
import com.bringyour.network.ui.account.netshares.NetworkShareTargetUi
import com.bringyour.network.ui.account.netshares.NetworkShareUi
import com.bringyour.network.ui.account.netshares.NetworkSharesActions
import com.bringyour.network.ui.account.netshares.NetworkSharesFrame
import com.bringyour.network.ui.account.netshares.NetworkSharesUi
import com.bringyour.network.ui.account.netshares.TurnOnContent
import com.bringyour.network.ui.account.netshares.TurnOnFoot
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
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config

/** Bridge > Shared with other networks, drawn from invented networks: the lists, one share, a new one, a code, and the questions. */
class NetworkSharesScreenshotTest : ScreenshotTest() {
    private val content = PageRead(KitShown(KitBody.Content))

    // in an earlier year, so that an end is drawn with its whole date
    private val ends = 1_740_996_000_000
    private val printer = NetworkShareTargetUi("t1", "Printer", "office", Sdk.SidecarNetworkShareKindService, "10.1.0.4", "tcp", "443, 8000-8080")
    private val lab = NetworkShareTargetUi("t2", "Lab", kindId = Sdk.SidecarNetworkShareKindSubnet, address = "10.1.8.0/24")

    private val accepted = NetworkShareUi(
        "s1", given = true, Sdk.SidecarNetworkShareStateAccepted, networkName = "Example Labs", networkId = "7f3a-91c2-55d0", targets = listOf(printer, lab),
        checkNumber = "481 902", actIds = listOf(Sdk.SidecarNetworkShareActTurnOn, Sdk.SidecarNetworkShareActWithdraw),
    )
    private val taken = NetworkShareUi(
        "s3", given = false, Sdk.SidecarNetworkShareStateOn, networkName = "Partner Studio", networkId = "c20b-1e77-08af",
        targets = listOf(NetworkShareTargetUi("t3", "Files", "studio", Sdk.SidecarNetworkShareKindService, protocol = "tcp", ports = "445", hereAddress = "10.9.0.7")),
        endsAtMillis = ends, checkNumber = "115 340", keyDeviceName = "laptop", dueAtMillis = ends, actIds = listOf(Sdk.SidecarNetworkShareActEnd),
    )
    private val shares = NetworkSharesUi(
        content, mayShare = true,
        given = listOf(
            accepted,
            NetworkShareUi("s2", given = true, Sdk.SidecarNetworkShareStateInvited, targets = listOf(lab), inviteEndsAtMillis = ends, actIds = listOf(Sdk.SidecarNetworkShareActWithdraw)),
        ),
        taken = listOf(taken),
    )

    @After
    fun dark() {
        URTheme.colors = DarkURColors
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = draw("network-shares-compact") { Page(shares) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun listLight() = draw("network-shares-light-compact", light = true) { Page(shares) }

    @Test @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun listRightToLeft() = draw("network-shares-rtl") { Page(shares) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun oneBeside() = draw("network-share-expanded") { Page(shares.copy(selected = accepted)) }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun oneBesideLight() = draw("network-share-light-expanded", light = true) { Page(shares.copy(selected = taken)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun one() = draw("network-share-compact") { Page(shares.copy(selected = taken)) }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun notAnAdmin() = draw("network-shares-blocked-compact") {
        Page(NetworkSharesUi(PageRead(KitShown(KitBody.Empty)), blockedId = Sdk.SidecarNetworkSharesBlockedNotAdmin))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun picking() = draw("network-share-new-compact") {
        Page(shares.copy(draft = NetworkShareDraftUi(1, listOf(printer.copy(isOn = true), lab), pickedCount = 1, canMake = true)))
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun invited() = draw("network-share-code-compact") {
        val invite = NetworkShareInviteUi("K7QF-2M9D-X4TB-8WLC", ends, listOf(printer))
        SheetOver(page = { Page(shares) }) {
            KitSheetContent(stringResource(R.string.netshare_code), foot = { InviteFoot(onCopy = {}, onSend = {}) }) { InviteContent(invite) }
        }
    }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun offered() = draw("network-share-offered-compact") { Offered() }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun offeredLight() = draw("network-share-offered-light-expanded", light = true) { Offered() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun turningOn() = draw("network-share-turn-on-compact") { TurningOn() }

    @Test @Config(qualifiers = WindowSizes.EXPANDED)
    fun turningOnLight() = draw("network-share-turn-on-light-expanded", light = true) { TurningOn() }

    @Test @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun turningOnLargeFont() = draw("network-share-turn-on-large-font-compact") { TurningOn() }

    @Test @Config(qualifiers = WindowSizes.COMPACT)
    fun ending() = draw("network-share-end-compact") {
        DialogOver(page = { Page(shares.copy(selected = taken)) }) {
            KitConfirmContent(
                title = stringResource(R.string.netshare_end),
                body = stringResource(R.string.netshare_end_line),
                confirm = KitAction(stringResource(R.string.netshare_end), danger = true) {},
                onDismiss = {},
            )
        }
    }

    @Composable
    private fun Page(ui: NetworkSharesUi) = NetworkSharesFrame(ui, SidecarHostState.Online, object : NetworkSharesActions {}, openApprovals = {}, onBack = {})

    @Composable
    private fun Offered() {
        val look = NetworkShareLookUi(1, Sdk.SidecarNetworkShareLookReady, "Example Labs", "7f3a-91c2-55d0", listOf(printer.copy(address = "")), ends)
        val code = NetworkShareCode()
        SheetOver(page = { Page(shares) }) {
            KitSheetContent(stringResource(R.string.netshare_enter_code), foot = { LookFoot(look, code, object : NetworkSharesActions {}, onClose = {}) }) { LookContent(look, code) }
        }
    }

    @Composable
    private fun TurningOn() {
        val review = NetworkShareReviewUi(
            1, Sdk.SidecarNetworkShareActTurnOn, accepted,
            listOf(Sdk.SidecarNetworkShareLifetimeHour, Sdk.SidecarNetworkShareLifetimeDay, Sdk.SidecarNetworkShareLifetimeWeek, Sdk.SidecarNetworkShareLifetimeMonth),
            Sdk.SidecarNetworkShareLifetimeWeek, serversLearnId = Sdk.SidecarNetworkShareServersLearnTurnOn,
        )
        SheetOver(page = { Page(shares.copy(selected = accepted)) }) {
            KitSheetContent(
                stringResource(R.string.netshare_turn_on), foot = { TurnOnFoot(review, KitAction(stringResource(R.string.netshare_turn_on)) {}, onCancel = {}) },
            ) { TurnOnContent(review, onLifetime = {}) }
        }
    }

    private fun draw(name: String, light: Boolean = false, content: @Composable () -> Unit) {
        if (light) URTheme.colors = LightURColors
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }
}
