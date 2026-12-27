package com.bringyour.network.ui.bot.balance

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.lang.reflect.Proxy
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A plan that a store bills is changed on the device whose account pays, so the sheet of the plan in force names that one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h1600dp")
class PlanPaidOnTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val row = PlanRow("mini", "Compute Mini", compute = true, monthNanoUsd = 5_000_000_000, credits = 5, current = true)
    private val plan = PlansUi(
        read = kitShown("content", "", false), sheet = Sdk.SidecarComputeSheetRenewal, currentPlan = "mini", plans = listOf(row), choices = listOf(row), paidMarket = "app_store",
    )
    private var ui by mutableStateOf(plan)

    // nothing here is pressed
    private val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(PlanSheetActions::class.java)) { _, _, _ -> null } as PlanSheetActions

    private fun count(id: Int, count: Int, vararg values: Any) =
        compose.onAllNodesWithText(application.getString(id, *values), substring = true).assertCountEquals(count)

    @Test
    fun thePlanNamesTheDeviceItIsChangedOn() {
        compose.setContent { URNetworkTheme { Column { PlanSheetBody(ui, actions, webLinks = false) } } }
        count(R.string.compute_monthly_app_store, 1)
        count(R.string.compute_monthly_device, 0, "Dana’s phone")
        compose.runOnIdle { ui = plan.copy(paidDeviceName = "Dana’s phone") }
        count(R.string.compute_monthly_app_store, 1)
        count(R.string.compute_monthly_device, 1, "Dana’s phone")
    }

    /** A plan whose renewal is off doesn't say that it renews. */
    @Test
    fun aCancelledPlanSaysWhenItEnds() {
        compose.setContent { URNetworkTheme { Column { PlanSheetBody(ui, actions, webLinks = false) } } }
        fun date(id: Int) = application.getString(id, "\u0000").substringBefore("\u0000")
        compose.runOnIdle { ui = plan.copy(paidEndMillis = 1_800_000_000_000) }
        compose.onAllNodesWithText(date(R.string.compute_tier_renews), substring = true).assertCountEquals(1)
        compose.runOnIdle { ui = plan.copy(paidEndMillis = 1_800_000_000_000, paidEnding = true) }
        compose.onAllNodesWithText(date(R.string.compute_tier_renews), substring = true).assertCountEquals(0)
        compose.onAllNodesWithText(date(R.string.site_sub_ends_on), substring = true).assertCountEquals(1)
    }
}
