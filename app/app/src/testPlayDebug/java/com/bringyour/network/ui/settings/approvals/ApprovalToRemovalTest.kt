package com.bringyour.network.ui.settings.approvals

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An alarm whose answer would lose files leads to its device's removal, once for each answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ApprovalToRemovalTest {
    @get:Rule val compose = createComposeRule()
    private val nothing = ApprovalsUi(PageRead(KitShown(KitBody.Content)), KitWindow(emptyList(), KitNewest.First))
    private val loses = nothing.copy(outcomeId = Sdk.SidecarApprovalsOutcomeLosesFiles, outcomeAlarmId = "a1", outcomeDeviceKey = "d1")

    @Test
    fun itOpensOnceForEachAnswer() {
        var ui by mutableStateOf<ApprovalsUi?>(nothing)
        val opened = mutableListOf<String>()
        compose.setContent { ApprovalToRemoval(ui) { alarm, device -> opened += "$alarm $device" } }
        // the way back finds nothing yet, then the same answer
        for (next in listOf(loses, null, loses)) {
            compose.runOnIdle { ui = next }
            compose.waitForIdle()
        }
        compose.runOnIdle { assertEquals(listOf("a1 d1"), opened) }
        for (next in listOf(nothing, loses)) {
            compose.runOnIdle { ui = next }
            compose.waitForIdle()
        }
        compose.runOnIdle { assertEquals(listOf("a1 d1", "a1 d1"), opened) }
        // without the ids there is nothing to open
        compose.runOnIdle { ui = nothing }
        compose.waitForIdle()
        compose.runOnIdle { ui = loses.copy(outcomeAlarmId = "") }
        compose.runOnIdle { assertEquals(2, opened.size) }
    }
}
