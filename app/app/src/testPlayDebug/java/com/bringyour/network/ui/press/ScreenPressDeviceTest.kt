package com.bringyour.network.ui.press

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.settings.devices.OtherDevicesActions
import com.bringyour.network.ui.settings.devices.OtherDevicesFrame
import com.bringyour.network.ui.settings.devices.OtherDevicesUi
import com.bringyour.network.ui.settings.devices.RevocationUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Letting a device of one's own in, and taking one away. */
@Config(qualifiers = "en-rUS-w411dp-h1600dp")
class ScreenPressDeviceTest : ScreenPressTest() {

    // the yes waits until the person says that both devices show the same number
    @Test
    fun aWaitingDeviceIsLetInByTheNumberThatBothShow() {
        val waiting = ApprovalDetail(
            version = 1, key = "a", kindId = Sdk.SidecarApprovalKindAdmission, approvalId = "p1", deviceId = "d1", text = "admit",
            safetyNumber = NUMBER, asksCompare = true, offersApprove = true, canApprove = false, canDeny = true,
        )
        val page = ApprovalsUi(shown(), KitWindow(emptyList(), KitNewest.First), detail = waiting)
        var ui by mutableStateOf(page)
        val actions = object : ApprovalsActions {
            override fun compare(detail: ApprovalDetail, compared: Boolean) { calls += "compare ${detail.version} $compared" }
            override fun decide(detail: ApprovalDetail, decision: String) { calls += "decide ${detail.version} $decision" }
        }
        compose.setContent { URNetworkTheme { ApprovalsFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        says(NUMBER)
        node(hasText(words(R.string.bot_run_approve)) and hasClickAction()).assertIsNotEnabled()
        press(R.string.team_wait_compare)
        called("compare 1 true")
        set { ui = page.copy(detail = waiting.copy(version = 2, compared = true, canApprove = true)) }
        press(R.string.bot_run_approve)
        called("decide 2 ${Sdk.SidecarDecisionApprove}")
        set { ui = page.copy(detail = null, outcomeId = Sdk.SidecarApprovalsOutcomeDone) }
        says(R.string.settings_approvals_recorded)
        set { ui = page.copy(detail = null, outcomeId = Sdk.SidecarApprovalsOutcomeEnded) }
        says(R.string.approval_outcome_ended)
    }

    @Test
    fun aLostDeviceIsRemovedAfterAYesAndARefusalIsSaid() {
        val plan = RevocationUi(3, "one", "Old phone", Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeLost, canRevoke = true)
        val page = OtherDevicesUi(shown(), KitWindow(emptyList(), KitNewest.First), plan)
        var ui by mutableStateOf(page)
        val actions = object : OtherDevicesActions {
            override fun revoke(revocation: RevocationUi) { calls += "revoke ${revocation.version} ${revocation.deviceKey}" }
            override fun previewAgain() { calls += "again" }
        }
        compose.setContent { URNetworkTheme { OtherDevicesFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
        press(R.string.agent_prefs_revoke)
        called()
        press(R.string.agent_prefs_revoke)
        called("revoke 3 one")
        set { ui = page.copy(revocation = plan.copy(stepId = Sdk.SidecarRevokeStepRefused, refusalId = Sdk.SidecarCodeRevokeStale)) }
        says(R.string.other_device_stale_plan)
        press(R.string.retry)
        called("again")
        set { ui = page.copy(revocation = null, outcomeId = Sdk.SidecarRevokeOutcomeDone, outcomeName = "Old phone") }
        says("Old phone")
    }

    private companion object {
        const val NUMBER = "12345 12345 12345 12345\n12345 12345 12345 12345\n12345 12345 12345 12345"
    }
}
