package com.bringyour.network.ui.bot.intent

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.bot.BotAnswerField
import com.bringyour.network.ui.bot.leftopen.botLeftOpenFailureWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarAgentInstructionsSnapshot
import com.bringyour.sdk.SidecarAgentInstructionsViewController
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import javax.inject.Inject

/** T34. The route has no vault, draft or text of the person's. */
@Serializable
internal data object BotAgentInstructionsRoute

/** What T34 draws: the sdk's SidecarAgentInstructionsSnapshot. */
@Immutable
internal data class BotAgentInstructionsUi(
    val read: PageRead,
    val instructions: BotAgentInstructions? = null,
    val saving: Boolean = false,
    // a SidecarAgentInstructions* reason of the last save that was not taken
    val failedReason: String = "",
)

/** The person's own instructions, which every run of theirs starts with. */
@Immutable
internal data class BotAgentInstructions(
    val text: String,
    val revision: String,
    val changedMillis: Long = 0,
    val draft: String = text,
    val hasDraft: Boolean = false,
    val byteCount: Int = 0,
    val maxByteCount: Int = 0,
    // the text is newer than what the draft began from
    val hasNewer: Boolean = false,
    val canEdit: Boolean = false,
    val canSave: Boolean = false,
)

/** What T34 lets the person do. A save names the revision that was shown. */
internal interface BotAgentInstructionsActions {
    fun retry() = Unit
    fun setDraft(text: String) = Unit
    fun discardDraft() = Unit
    fun save(revision: String) = Unit
}

/** The sdk's controller of T34 (SidecarAgentInstructionsViewController). */
internal class SdkBotAgentInstructionsController(
    override val viewController: SidecarAgentInstructionsViewController,
) : KitController<SidecarAgentInstructionsSnapshot, BotAgentInstructionsUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarAgentInstructionsSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarAgentInstructionsSnapshot): Long = snapshot.version

    override fun close() = viewController.close()

    override fun read(snapshot: SidecarAgentInstructionsSnapshot, previous: BotAgentInstructionsUi?) = BotAgentInstructionsUi(
        read = snapshot.read.toPage(),
        instructions = snapshot.instructions?.let {
            BotAgentInstructions(
                it.text, it.revision, it.changedMillis, it.draft, it.hasDraft, it.byteCount.toInt(), it.maxByteCount.toInt(), it.hasNewer, it.canEdit, it.canSave,
            )
        },
        saving = snapshot.isSaving,
        failedReason = snapshot.failedReason,
    )
}

@HiltViewModel
class BotAgentInstructionsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    internal val sidecar = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotAgentInstructionsUi -> ui.read.isLoading },
        adapt = ::SdkBotAgentInstructionsController,
        open = { sidecar, api -> sidecar.openAgentInstructionsViewController(api) },
    )

    internal val actions: BotAgentInstructionsActions = object : BotAgentInstructionsActions {
        private val controller get() = sidecar.controller

        override fun retry() = controller?.retry() ?: Unit
        override fun setDraft(text: String) = controller?.setDraft(text) ?: Unit
        override fun discardDraft() = controller?.discardDraft() ?: Unit
        override fun save(revision: String) = controller?.save(revision) ?: Unit
    }
}

@Composable
internal fun BotAgentInstructionsScreen(viewModel: BotAgentInstructionsViewModel, onBack: () -> Unit) {
    val host by viewModel.host.collectAsStateWithLifecycle()
    BotAgentInstructionsFrame(viewModel.sidecar.shown(), host, viewModel.actions, onBack)
}

/** T34 drawn from state alone: the person's words, with Save where they changed them. */
@Composable
internal fun BotAgentInstructionsFrame(ui: BotAgentInstructionsUi?, host: SidecarHostState, actions: BotAgentInstructionsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val unavailable = stringResource(R.string.agent_prefs_unavailable)
    val words = pageWords(read, host, empty = unavailable, failed = unavailable)
    val title = stringResource(R.string.agent_prefs_instructions)
    val explanation = stringResource(R.string.agent_prefs_explanation)
    val newer = stringResource(R.string.bot_thr_changed)
    val failure = ui?.failedReason?.takeIf { it.isNotEmpty() }?.let { stringResource(botLeftOpenFailureWords(it)) }
    val instructions = ui?.instructions
    KitScreen(
        title = title,
        onBack = onBack,
        foot = if (instructions == null || !instructions.hasDraft) null else ({ BotAgentInstructionsFoot(instructions, ui.saving, actions) }),
    ) {
        // the person's own words: neither a screen share nor the system's assistant reads them
        Column(Modifier.fillMaxSize().semantics { isSensitiveData = true }) {
            KitColumn {
                read(read.shown, words, onRetry = actions::retry) {
                    if (instructions == null) return@read
                    note(explanation)
                    block("text") {
                        BotAnswerField(instructions.draft, title, enabled = instructions.canEdit, onChange = actions::setDraft)
                        KitNote(botAgentInstructionsFacts(instructions))
                    }
                    if (failure != null) block("failed") { KitNote(failure, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    // what a save would replace, whole, for the person to take from
                    if (instructions.hasNewer) {
                        block("newer") {
                            if (failure == null) KitNote(newer, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            KitCode(instructions.text, words = true)
                        }
                    }
                }
            }
        }
    }
}

/** How large the text is, and when it last changed. */
@Composable
private fun botAgentInstructionsFacts(instructions: BotAgentInstructions): String {
    val size = stringResource(R.string.agent_prefs_byte_count, instructions.byteCount, instructions.maxByteCount)
    if (instructions.changedMillis <= 0) return size
    return kitFacts(size, stringResource(R.string.agent_prefs_changed) + " " + pageTime(instructions.changedMillis)) ?: size
}

@Composable
private fun BotAgentInstructionsFoot(instructions: BotAgentInstructions, saving: Boolean, actions: BotAgentInstructionsActions) {
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !saving, onClick = actions::discardDraft), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.save), enabled = instructions.canSave) { actions.save(instructions.revision) },
                KitWeight.Primary, fill = true, busy = saving,
            )
        },
    )
}
