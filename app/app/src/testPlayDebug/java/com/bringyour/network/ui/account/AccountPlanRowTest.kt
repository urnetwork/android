package com.bringyour.network.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.ShownPlan
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.viewmodels.Plan
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.upgrade.BuyProSnapshot
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The Account card's plan row on a phone. */
class AccountPlanRowTest : ScreenshotTest() {

    /** A plan that couldn't be read is a sentence with a retry: Get Pro beside it was a letter wide. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun getProStandsWholeBesideThePlansError() {
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.padding(KitSpace.xl)) {
                    AccountRootSubscription(
                        loginMode = LoginMode.Authenticated,
                        currentPlan = Plan.Basic,
                        currentStore = null,
                        isProcessingUpgrade = false,
                        isCheckingSolanaTransaction = false,
                        isPollingSubscriptionBalance = false,
                        createAccount = {},
                        navController = rememberNavController(),
                        shownPlan = ShownPlan.Unreachable,
                        buyPro = BuyProSnapshot(kind = "", labelKey = Sdk.BuyProLabelGetPro, noteKey = "", cryptoOnly = false),
                    )
                }
            }
        }
        val window = compose.onRoot().getUnclippedBoundsInRoot()
        val getPro = compose.onNodeWithTag("acceptance.buy_pro").getUnclippedBoundsInRoot()
        assertTrue("Get Pro is ${getPro.width} wide and ${getPro.height} high", getPro.width > 40.dp && getPro.height < 30.dp)
        assertTrue("Get Pro ends at ${getPro.right} of ${window.right}", getPro.right <= window.right - KitSpace.xl)
    }
}
