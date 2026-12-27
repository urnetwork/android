package com.bringyour.network.ui.account.cloud

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a machine in the person's own cloud consists of, what a delete leaves there, and AWS's way back by hand. No cloud: made-up state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h2400dp")
class CloudPartsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val asked = mutableListOf<String>()

    private val vm = CloudPart(Sdk.SidecarCloudPartVm, "ur-vm-1", Sdk.SidecarCloudPartThere, costs = true)
    private val network = CloudPart(Sdk.SidecarCloudPartNetwork, "ur-net-1", Sdk.SidecarCloudPartThere)
    private val running = CloudMachine(
        "k", Sdk.SidecarCloudGoogle, "sam-home", "us-central1", Sdk.SidecarCloudKindIndexer, "cpu-2", 50,
        stateId = Sdk.SidecarCloudMachineRunning, monthlyMicros = 31_000_000, parts = listOf(vm, network),
    )
    private var machines by mutableStateOf(
        CloudMachinesUi(read = content, machineRead = content, priceRead = content, machines = listOf(running), openKey = "k", machine = running, canSignIn = true),
    )
    private var setup by mutableStateOf(CloudSetupUi(content, Sdk.SidecarCloudSetupCloud, regionsRead = content, priceRead = content))

    private fun words(id: Int, vararg with: Any) = application.getString(id, *with)
    private fun has(text: String) = compose.onNodeWithText(text, substring = true).assertExists()
    private fun hasNot(text: String) = compose.onNodeWithText(text, substring = true).assertDoesNotExist()
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())
    private fun answer(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun showMachines() = compose.setContent {
        URNetworkTheme {
            CloudMachinesFrame(
                machines, SidecarHostState.Online,
                object : CloudMachinesActions {
                    override fun finishDelete(machine: CloudMachine) { asked += "finish ${machine.key}" }
                    override fun forget(machine: CloudMachine) { asked += "forget ${machine.key}" }
                    override fun cancelSignIn() { asked += "cancel" }
                    override fun setConsoleLink(link: String) { asked += "link $link" }
                },
                CloudMachineLinks(), onBack = {},
            )
        }
    }

    private fun showSetup() = compose.setContent {
        URNetworkTheme {
            CloudSetupFrame(
                setup, SidecarHostState.Online,
                object : CloudSetupActions {
                    override fun openConsoleAgain() { asked += "again" }
                    override fun setConsoleLink(link: String) { asked += "link $link" }
                },
                CloudLinks(), onBack = {},
            )
        }
    }

    private fun becomes(next: CloudMachinesUi) {
        compose.runOnIdle { machines = next }
        compose.waitForIdle()
    }

    private fun View.field(): EditText? = when (this) {
        is EditText -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).field() }
        else -> null
    }

    private fun field(): EditText = compose.activity.window.decorView.field()!!

    @Test
    fun eachPartHasItsNameAndSaysWhetherItCosts() {
        val kinds = listOf(
            Sdk.SidecarCloudPartVm to R.string.cloud_part_vm, Sdk.SidecarCloudPartDisk to R.string.cloud_part_disk,
            Sdk.SidecarCloudPartBootDisk to R.string.cloud_part_boot_disk, Sdk.SidecarCloudPartAddress to R.string.cloud_part_address,
            Sdk.SidecarCloudPartNetwork to R.string.cloud_part_network, Sdk.SidecarCloudPartAccess to R.string.cloud_part_access,
            Sdk.SidecarCloudPartStack to R.string.cloud_part_stack,
        )
        showMachines()
        has(words(R.string.cloud_parts_title, words(R.string.cloud_google)))
        has("ur-vm-1")
        has(words(R.string.cloud_part_costs))
        for ((kindId, name) in kinds) {
            becomes(machines.copy(machine = running.copy(parts = listOf(CloudPart(kindId, "its-name", Sdk.SidecarCloudPartGone, costs = true)))))
            compose.onNodeWithText(words(name)).assertExists()
            // one that is gone costs nothing
            hasNot(words(R.string.cloud_part_costs))
        }
        becomes(machines.copy(machine = running.copy(parts = listOf(CloudPart("later", "its-name", Sdk.SidecarCloudPartThere)))))
        compose.onNodeWithText("its-name").assertExists()
        becomes(machines.copy(machine = running.copy(parts = emptyList())))
        hasNot(words(R.string.cloud_parts_title, words(R.string.cloud_google)))
    }

    @Test
    fun anEmptiedMachineHasOneButtonAndNoPrice() {
        val emptied = running.copy(stateId = Sdk.SidecarCloudMachineEmptied, parts = listOf(network))
        machines = machines.copy(machine = emptied, machines = listOf(emptied), sizeIds = listOf("cpu-2"), sizeId = "cpu-2", canFinishDelete = true, finishSignsIn = true)
        showMachines()
        has(words(R.string.cloud_emptied_line, words(R.string.cloud_google)))
        has(words(R.string.cloud_emptied_google_line))
        for (id in listOf(R.string.svc_start_action, R.string.bot_run_stop, R.string.delete)) button(id).assertDoesNotExist()
        hasNot(words(R.string.storage_move_size))
        hasNot(words(R.string.cloud_cost))
        button(R.string.cloud_finish_delete).performClick()
        // Google's page comes first, and can be left
        becomes(machines.copy(actId = Sdk.SidecarCloudMachineActSignIn, canFinishDelete = false, finishSignsIn = false))
        button(R.string.cloud_finish_delete).assertDoesNotExist()
        button(R.string.cancel).performClick()
        assertEquals(listOf("finish k", "cancel"), asked)
    }

    @Test
    fun whatADeleteLeavesIsSaidUntilThePageIsLeft() {
        val left = CloudLeft(
            Sdk.SidecarCloudAmazon,
            listOf(
                CloudPart(Sdk.SidecarCloudPartDisk, "vol-1", Sdk.SidecarCloudPartMaybe, costs = true, consoleUrl = "https://console.example/vol-1"),
                CloudPart(Sdk.SidecarCloudPartStack, "ur-stack", Sdk.SidecarCloudPartMaybe),
                CloudPart(Sdk.SidecarCloudPartAccess, "ur-role", Sdk.SidecarCloudPartThere),
            ),
            indexerStands = true,
        )
        machines = machines.copy(
            openKey = "", machine = null, machines = emptyList(), notice = CloudNotice(Sdk.SidecarCloudMachineNoticeDeleted), left = left, leftCloudId = left.cloudId,
        )
        showMachines()
        has(words(R.string.cloud_notice_deleted))
        has(words(R.string.cloud_left_title, words(R.string.cloud_aws)))
        for (id in listOf(R.string.cloud_left_costs, R.string.cloud_left_maybe, R.string.cloud_left_free, R.string.cloud_left_indexer)) has(words(id))
        compose.onNode(hasText(words(R.string.cloud_left_open, words(R.string.cloud_aws))) and hasClickAction()).assertExists()
        // nobody but the sdk takes it away
        compose.mainClock.advanceTimeBy(60_000)
        has(words(R.string.cloud_left_costs))
        becomes(machines.copy(notice = CloudNotice(Sdk.SidecarCloudMachineNoticeRefused, Sdk.SidecarCloudErrorLeft, "from the core"), left = null))
        has(words(R.string.cloud_error_left, words(R.string.cloud_aws)))
        hasNot("from the core")
    }

    @Test
    fun theQuestionSaysThatTheNetworkLosesItsIndexer() {
        machines = machines.copy(machine = running.copy(isUnfinished = true, endsIndexer = true))
        showMachines()
        button(R.string.delete).performClick()
        has(words(R.string.cloud_delete_ends_indexer))
    }

    /** Only a removed device wrote it down: nothing here can start, stop or delete it, and it goes off the list only after the question. */
    @Test
    fun aServerNobodyCheckedIsOnlyTakenOffTheList() {
        val unchecked = CloudMachine(
            "k", Sdk.SidecarCloudGoogle, stateId = Sdk.SidecarCloudMachineFailed, isUnchecked = true, byDeviceName = "Old phone", consoleUrl = "https://console.example/vm",
        )
        machines = machines.copy(machine = unchecked, machines = listOf(unchecked))
        showMachines()
        has(words(R.string.cloud_unchecked_line, "Old phone"))
        button(R.string.cloud_unchecked_console).assertExists()
        for (id in listOf(R.string.svc_start_action, R.string.bot_run_stop, R.string.delete)) button(id).assertDoesNotExist()
        button(R.string.cloud_forget).performClick()
        assertEquals(emptyList<String>(), asked)
        answer(R.string.cloud_forget).performClick()
        assertEquals(listOf("forget k"), asked)
        becomes(machines.copy(machine = unchecked.copy(byDeviceName = "", byDeviceRemoved = true)))
        has(words(R.string.cloud_unchecked_removed_line, words(R.string.settings_confirm_no_device)))
    }

    @Test
    fun aTestVersionSaysSoWithoutAButton() {
        setup = setup.copy(read = PageRead(KitShown(KitBody.Empty)), missingId = Sdk.SidecarCloudMissingTestVersion)
        showSetup()
        compose.onNodeWithText(words(R.string.cloud_setup_test_version)).assertExists()
        for (id in listOf(R.string.retry, R.string.continue_txt, R.string.create)) button(id).assertDoesNotExist()
    }

    @Test
    fun thePriceNamesItsPartsAndTheDayOfTheList() {
        setup = setup.copy(
            stepId = Sdk.SidecarCloudSetupPlace, choice = CloudChoice(Sdk.SidecarCloudGoogle, Sdk.SidecarCloudKindIndexer, regionId = "us-central1", sizeId = "cpu-2", diskGib = 50),
            price = CloudPrice(1, 31_000_000, 24_000_000, 5_000_000, bootDiskMicros = 400_000, pricesDate = "2026-12-24"),
        )
        showSetup()
        has(words(R.string.cloud_price_boot_disk))
        hasNot(words(R.string.cloud_price_address))
        has("Dec 24, 2026")
        compose.runOnIdle { setup = setup.copy(price = setup.price!!.copy(addressMicros = 3_600_000, pricesDate = "")) }
        has(words(R.string.cloud_price_address))
        hasNot("Dec 24, 2026")
    }

    @Test
    fun theConsolesLinkIsHandedInByHand() {
        val making = running.copy(cloudId = Sdk.SidecarCloudAmazon, stateId = Sdk.SidecarCloudMachineCreating)
        setup = setup.copy(stepId = Sdk.SidecarCloudSetupMaking, machine = making, waitsForConsole = true, canPasteLink = true)
        showSetup()
        button(R.string.cloud_console_open_again).performClick()
        button(R.string.cloud_link_hand_in).performClick()
        button(R.string.continue_txt).assertIsNotEnabled()
        compose.runOnIdle { field().setText("ur://cloud/aws#other") }
        button(R.string.continue_txt).assertIsEnabled().performClick()
        compose.runOnIdle { setup = setup.copy(linkErrorId = Sdk.SidecarCloudErrorConsoleLink) }
        has(words(R.string.cloud_error_console_link))
        // what was typed stays, to be put right
        compose.runOnIdle { assertEquals("ur://cloud/aws#other", field().text.toString()) }
        compose.runOnIdle { setup = setup.copy(waitsForConsole = false, canPasteLink = false) }
        button(R.string.cloud_link_hand_in).assertDoesNotExist()
        assertEquals(listOf("again", "link ur://cloud/aws#other"), asked)
    }
}
