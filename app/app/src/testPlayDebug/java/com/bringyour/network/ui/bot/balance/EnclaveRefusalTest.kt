package com.bringyour.network.ui.bot.balance

import android.app.Application
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A cloud computer before it is started (T67): who can read the mail of the network's indexer, and why nothing was started. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class EnclaveRefusalTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(PlanSheetActions::class.java)) { _, method, values ->
        asked += (listOf(method.name) + values.orEmpty()).joinToString(" ")
        null
    } as PlanSheetActions

    private val terms = EnclaveTerms(
        "mail-indexer", true, "cpu-1", "cathedral", "Cathedral", "", "", "auto", 6_000_000, true, 4_320_000_000, false, mailReaders = Sdk.SidecarMailReadersCathedral,
    )
    private val form = EnclaveLaunch(
        read = kitShown("content", "", false), indexer = true, name = "mail-indexer", shape = "cpu-1", shapes = listOf("cpu-1"), provider = "cathedral",
        reserve = true, reserveNanoUsd = 4_320_000_000, sellerCount = 1,
        sellers = listOf(SellerRow("cathedral", "cathedral", "Cathedral", "", "", 6_000_000, 0, chosen = true)),
    )
    private var ui by mutableStateOf(PlansUi(sheet = Sdk.SidecarComputeSheetIndexer, action = "enclave", launch = form))

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.setContent {
            URNetworkTheme {
                Column {
                    PlanSheetBody(ui, actions, webLinks = true)
                    PlanFoot(ui, actions)
                }
            }
        }
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private fun show(launch: EnclaveLaunch, button: PlanButton = PlanButton()) {
        compose.runOnIdle { ui = ui.copy(launch = launch, button = button) }
        compose.waitForIdle()
    }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    @Test
    fun theIndexersWarningStandsOverItsButton() {
        val start = PlanButton(Sdk.SidecarComputeActStart, Sdk.SidecarComputeButtonReady, offerId = "terms", nanoUsd = 4_320_000_000)
        show(form.copy(state = Sdk.SidecarComputeLaunchReview, terms = terms), start)
        val button = compose.onNode(hasText("Start", substring = true) and hasClickAction()).fetchSemanticsNode().positionInRoot.y
        val warning = top(words(R.string.burner_indexer_readers_cathedral))
        val receives = top(words(R.string.burner_indexer_receives_now))
        assertEquals(listOf(warning, receives, button), listOf(warning, receives, button).sorted())
        // no other cloud computer has the network's mail
        show(form.copy(indexer = false, state = Sdk.SidecarComputeLaunchReview, terms = terms.copy(indexer = false, mailReaders = "")), start)
        compose.onNodeWithText(words(R.string.burner_indexer_readers_cathedral)).assertDoesNotExist()
        compose.onNodeWithText(words(R.string.burner_indexer_receives_now)).assertDoesNotExist()
    }

    /** The form stays as it is, so the 30 days can be left out, and the press on the button beside it is the person's own. */
    @Test
    fun aBalanceThatIsTooSmallLeadsToCredit() {
        show(form.copy(errorId = Sdk.SidecarComputeErrorCreditFirst))
        compose.onNodeWithText(words(R.string.compute_launch_credit_first)).assertExists()
        compose.onNode(isToggleable()).assertIsEnabled()
        compose.onNode(hasText(words(R.string.compute_add_credit)) and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf("open ${Sdk.SidecarComputeSheetCredits} enclave"), asked) }
    }

    /** Mail reaches no computer in the cloud of a network that keeps its storage itself; an agents' computer runs there all the same. */
    @Test
    fun ownStorageLeadsToNoCloudForMail() {
        val noRoom = form.copy(sellers = emptyList(), sellerCount = 0, provider = "", sellersReason = Sdk.SidecarComputeReasonNoRoom)
        show(noRoom)
        compose.onNodeWithText(words(R.string.cloud_setup_entry)).assertDoesNotExist()
        show(noRoom.copy(indexer = false))
        compose.onNodeWithText(words(R.string.cloud_setup_entry)).assertExists()
    }

    @Test
    fun everyDeviceOfThePlanInUseLeadsToThePlans() {
        show(form.copy(errorId = Sdk.SidecarComputeErrorDeviceLimit, deviceLimit = 8))
        compose.onNodeWithText(words(R.string.compute_launch_device_limit, "8")).assertExists()
        compose.onNode(hasText(words(R.string.compute_tier_plans)) and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf("open ${Sdk.SidecarComputeSheetPlans} enclave"), asked) }
        // a number that isn't known is not made up
        show(form.copy(errorId = Sdk.SidecarComputeErrorDeviceLimit))
        compose.onNodeWithText(words(R.string.compute_launch_failed)).assertExists()
    }
}
