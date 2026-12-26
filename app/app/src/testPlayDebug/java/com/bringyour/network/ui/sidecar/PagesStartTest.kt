package com.bringyour.network.ui.sidecar

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.DeviceManager
import com.bringyour.network.JwtManager
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.screenshots.ShadowSdk
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.ui.account.bridge.BridgeViewModel
import com.bringyour.network.ui.account.cloud.CloudMachinesViewModel
import com.bringyour.network.ui.account.cloud.CloudSetupViewModel
import com.bringyour.network.ui.account.storage.StorageMoveViewModel
import com.bringyour.network.ui.account.storage.StoragePairViewModel
import com.bringyour.network.ui.account.storage.StorageViewModel
import com.bringyour.network.ui.account.team.TeamPlanViewModel
import com.bringyour.network.ui.account.team.TeamViewModel
import com.bringyour.network.ui.bot.BotRunViewModel
import com.bringyour.network.ui.bot.agents.BotAgentsViewModel
import com.bringyour.network.ui.bot.attached.BotAttachedViewModel
import com.bringyour.network.ui.bot.balance.ComputeBalanceViewModel
import com.bringyour.network.ui.bot.balance.PlansViewModel
import com.bringyour.network.ui.bot.harnesses.BotHarnessesViewModel
import com.bringyour.network.ui.bot.intent.AgentSettingsViewModel
import com.bringyour.network.ui.bot.intent.BotAgentInstructionsViewModel
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenViewModel
import com.bringyour.network.ui.bot.models.ModelSettingsViewModel
import com.bringyour.network.ui.bot.models.PickerViewModel
import com.bringyour.network.ui.bot.sessions.BotSessionsViewModel
import com.bringyour.network.ui.burner.BurnerHomeViewModel
import com.bringyour.network.ui.burner.category.CategoryViewModel
import com.bringyour.network.ui.burner.compose.ComposeViewModel
import com.bringyour.network.ui.burner.deletions.RemovedDeletionsViewModel
import com.bringyour.network.ui.burner.mail.MailListViewModel
import com.bringyour.network.ui.burner.records.RecordsViewModel
import com.bringyour.network.ui.burner.rules.RulesViewModel
import com.bringyour.network.ui.settings.approvals.ApprovalsViewModel
import com.bringyour.network.ui.settings.connections.ConnectionsViewModel
import com.bringyour.network.ui.settings.devices.OtherDevicesViewModel
import com.bringyour.network.ui.settings.disclosures.DisclosuresViewModel
import com.bringyour.network.ui.support.SupportPresence
import com.bringyour.network.ui.support.SupportViewModel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Every tab's and page's view model, made as the app makes it: what it listens
 * to answers while it is being made, on the main thread. The sdk is inert, as
 * in the screenshot tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    application = Application::class,
    instrumentedPackages = ["go.", "com.bringyour.sdk."],
    shadows = [ShadowSdk::class],
)
class PagesStartTest {
    private val pages: List<Class<out ViewModel>> = listOf(
        BotRunViewModel::class.java, BotAgentsViewModel::class.java, BotAttachedViewModel::class.java, BotHarnessesViewModel::class.java,
        BotSessionsViewModel::class.java, BotLeftOpenViewModel::class.java, BotAgentInstructionsViewModel::class.java, AgentSettingsViewModel::class.java,
        ModelSettingsViewModel::class.java, PickerViewModel::class.java, ComputeBalanceViewModel::class.java, PlansViewModel::class.java,
        BurnerHomeViewModel::class.java, CategoryViewModel::class.java, MailListViewModel::class.java, RecordsViewModel::class.java, RulesViewModel::class.java,
        ComposeViewModel::class.java, RemovedDeletionsViewModel::class.java,
        SupportViewModel::class.java, StorageViewModel::class.java, StoragePairViewModel::class.java, StorageMoveViewModel::class.java,
        CloudSetupViewModel::class.java, CloudMachinesViewModel::class.java, BridgeViewModel::class.java, TeamViewModel::class.java,
        TeamPlanViewModel::class.java,
        ApprovalsViewModel::class.java, ConnectionsViewModel::class.java, OtherDevicesViewModel::class.java, DisclosuresViewModel::class.java,
    )

    @Test
    fun everyPageStarts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deviceManager = DeviceManager(JwtManager(), NetworkSpaceManagerProvider())
        val gate = SidecarAppGate(context, deviceManager)
        val host = SdkSidecarHost(context, deviceManager, gate)
        val parts = listOf(context, deviceManager, gate, host, SupportPresence(), SavedStateHandle())
        // a coroutine's failure goes to its thread's handler and not to the one who made the page
        val thread = Thread.currentThread()
        val handler = thread.uncaughtExceptionHandler
        val failed = mutableListOf<String>()
        try {
            for (page in pages) {
                thread.setUncaughtExceptionHandler { _, error -> failed.add("${page.simpleName}: $error") }
                val constructor = page.constructors.first { made -> made.parameterTypes.all { type -> parts.any(type::isInstance) } }
                runCatching { constructor.newInstance(*constructor.parameterTypes.map { type -> parts.first(type::isInstance) }.toTypedArray()) }
                    .onFailure { failed.add("${page.simpleName}: ${it.cause ?: it}") }
                shadowOf(Looper.getMainLooper()).idle()
            }
        } finally {
            thread.setUncaughtExceptionHandler(handler)
        }
        assertEquals("", failed.joinToString("\n"))
    }
}
