package com.bringyour.network.ui.bot

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.ui.account.cloud.CloudUnfinishedViewModel
import com.bringyour.network.ui.account.cloud.unfinishedEnclaves
import com.bringyour.network.ui.account.storage.StorageEnclaveLine
import com.bringyour.network.ui.account.storage.StorageEnclaveViewModel
import com.bringyour.network.ui.account.storage.rememberEnclaveActions
import com.bringyour.network.ui.bot.attached.BotAttachedCards
import com.bringyour.network.ui.bot.attached.BotAttachedRunsRoute
import com.bringyour.network.ui.bot.attached.BotAttachedSendSheet
import com.bringyour.network.ui.bot.attached.BotAttachedViewModel
import com.bringyour.network.ui.bot.balance.FirstSuggestion
import com.bringyour.network.ui.bot.files.BotFileScreen
import com.bringyour.network.ui.bot.leftopen.leftOpenNoticeRow
import com.bringyour.network.ui.bot.run.BotRunHere
import com.bringyour.network.ui.bot.run.BotRunOpen
import com.bringyour.network.ui.bot.run.BotRunPlanRoute
import com.bringyour.network.ui.bot.run.BotRunRoutes
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.burner.deletions.rememberHiddenTextReview
import com.bringyour.network.ui.bot.run.botRunWork
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.privacy.RunPrivacy
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmPlace
import com.bringyour.network.ui.settings.toconfirm.settingsToConfirmRow
import com.bringyour.sdk.Sdk

/** Where T1 leads. */
internal class BotRunDestinations(
    val routes: BotRunRoutes,
    val privacy: (() -> Unit)? = null,
    val sessions: (words: String) -> Unit = {},
    val skills: (words: String) -> Unit = {},
    val templates: (words: String) -> Unit = {},
    val leftOpenItem: (runId: String, agentId: String, itemKey: String) -> Unit = { _, _, _ -> },
    val attachedRuns: (BotAttachedRunsRoute) -> Unit = {},
    val plan: (BotRunPlanRoute) -> Unit = {},
    // a machine in the person's own cloud, by its key
    val cloudMachine: (key: String) -> Unit = {},
    // the network's storage to another place, where the enclave that has it ends
    val moveStorage: () -> Unit = {},
    // a message of the person's, by its id: the one that a file was found by
    val mail: (messageId: String) -> Unit = {},
    // the Go app that a file of the source is of (T73)
    val build: ((path: String) -> Unit)? = null,
    // what the models wait for since a device was removed
    val settingsToConfirm: () -> Unit = {},
    val calendars: (() -> Unit)? = null,
)

/**
 * The Bot tab's run (T1), over the sdk's controllers of [viewModel], with the
 * secrets found in it (T38) and the runs in other harnesses (T19 to T22) over
 * the composer. A file of the run opens over it, in the editor.
 */
@Composable
internal fun BotRunScreen(
    destinations: BotRunDestinations,
    viewModel: BotRunViewModel = hiltViewModel(),
    attached: BotAttachedViewModel = hiltViewModel(),
    cloud: CloudUnfinishedViewModel = hiltViewModel(),
    storage: StorageEnclaveViewModel = hiltViewModel(),
) {
    val file by viewModel.files.shown.collectAsStateWithLifecycle()
    if (!file.ui.closed) {
        BotFileScreen(viewModel.files, viewModel.fileHost, destinations.build, destinations.mail)
        return
    }
    val context = LocalContext.current
    val host by viewModel.hostState.collectAsStateWithLifecycle()
    val session = viewModel.pages.run.snapshot?.session
    val elsewhere = attached.sidecar.shown()
    val openPlan = { if (session != null) destinations.plan(BotRunPlanRoute(session.agentId, session.runId)) }
    val answerFiles = remember(session?.agentId, viewModel.filesOf) { viewModel.answerFiles(session?.agentId.orEmpty()) }
    val reviewText = rememberHiddenTextReview()
    val links = remember(destinations, session?.runId, answerFiles) {
        object : BotThreadLinks {
            override val files = answerFiles
            override val calendars = destinations.calendars
            override val offers = viewModel.offers
            override fun link(url: String) = context.openWeb(url)
            override fun output(rowKey: String) = viewModel.calls.readOutput(rowKey, 0)
            override fun leftOpen(itemKey: String) = destinations.leftOpenItem(session?.runId.orEmpty(), session?.agentId.orEmpty(), itemKey)
            override fun plan() = openPlan()
            override fun model() = destinations.routes.models?.invoke() ?: Unit
            override val erase = destinations.routes.erase
            override val reviewHidden = reviewText
        }
    }
    val ready = viewModel.pages.run.snapshot?.read?.shown?.body == KitBody.Content
    val unfinished = unfinishedEnclaves(cloud, open = destinations.cloudMachine)
    val enclave = storage.enclave.shown()?.takeIf { it.stateId.isNotEmpty() }
    val enclaveActions = rememberEnclaveActions(storage.enclave)
    val weekly = leftOpenNoticeRow(onOpen = { destinations.routes.leftOpen?.invoke() })
    val toConfirm = settingsToConfirmRow(SettingsToConfirmPlace.Bot, onOpen = destinations.settingsToConfirm)
    val plan = botRunWork(viewModel.pages.plan?.shown(), onOpen = openPlan)
    RunPrivacy(run = session?.runId.orEmpty(), runName = session?.name.orEmpty(), openPrivacy = destinations.privacy) { secrets ->
        val runs = elsewhere?.open.orEmpty()
        BotRunHere(
            pages = viewModel.pages, calls = viewModel.calls, host = host, routes = destinations.routes, links = links,
            work = { low ->
                // the first use of the app's parts, until this one is used (T68)
                if (ready) FirstSuggestion(burner = false, used = session != null) { destinations.routes.models?.invoke() }
                plan?.invoke(low)
            },
            onOpen = {
                if (it.id == Sdk.SidecarBotOpenFile) viewModel.findFile(it.text, session?.agentId.orEmpty()) else destinations.open(it)
            },
            onFirstPass = { viewModel.tellFirstPass() },
            aside = if (enclave == null && toConfirm == null && secrets == null && unfinished == null && weekly == null && runs.isEmpty()) null else ({
                Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                    // first: nothing of the network's opens until then
                    if (enclave != null) StorageEnclaveLine(enclave, enclaveActions, onMove = destinations.moveStorage, onMachine = destinations.cloudMachine)
                    toConfirm?.invoke()
                    secrets?.invoke()
                    unfinished?.invoke()
                    weekly?.invoke()
                    BotAttachedCards(
                        elsewhere, attached.actions,
                        onOpen = { destinations.attachedRuns(BotAttachedRunsRoute(it.key)) },
                        onAll = { destinations.attachedRuns(BotAttachedRunsRoute()) },
                    )
                }
            }),
        )
    }
    BotAttachedSendSheet(elsewhere?.send, attached.actions)
}

/** The page of a command that was typed, with what it looks for. */
private fun BotRunDestinations.open(page: BotRunOpen) = when (page.id) {
    Sdk.SidecarBotCommandModel -> routes.models?.invoke() ?: Unit
    Sdk.SidecarBotCommandOpen -> sessions(page.text)
    Sdk.SidecarBotCommandSkills -> skills(page.text)
    Sdk.SidecarBotCommandTemplates -> templates(page.text)
    else -> Unit
}

/** A search's result opens only when the person taps it, in their own browser, and only a web page. */
private fun Context.openWeb(url: String) {
    val page = url.toUri()
    if (page.scheme == "https" || page.scheme == "http") runCatching { startActivity(Intent(Intent.ACTION_VIEW, page)) }
}
