package com.bringyour.network.ui.login

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.bot.balance.PlansKept
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitKeepsScreenOn
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSurface
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarLeftNetwork
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.launch

/** How far the person is with the erase of what earlier sign-ins left. */
internal enum class LeftDataStep { Offered, Asked, Erasing, Failed, Erased }

/** One network that something is left of, a row of the question. */
@Immutable
internal data class LeftNetwork(
    // what the erase takes for it
    val id: String,
    // both "" for data that can't be read
    val networkId: String = "",
    val name: String = "",
    // each 0 where it isn't known
    val byteCount: Long = 0,
    val lastUsedAtMillis: Long = 0,
    // it goes with the red button
    val chosen: Boolean = true,
) {
    // nothing of it belongs in a log
    override fun toString() = "LeftNetwork"
}

/** What earlier sign-ins left on this phone (sdk, sidecar_left_data.go), by network. Whose it is, nothing says. */
@Immutable
internal data class LeftDataUi(
    val networks: List<LeftNetwork> = emptyList(),
    val step: LeftDataStep = LeftDataStep.Offered,
)

/**
 * The erase of what earlier sign-ins left here, for whoever can't sign in any
 * more (owner decision 1471). [look] asks what is left, null for nothing, and
 * [take] erases the chosen of the networks it is given, "" once they are gone or
 * the sdk's code. Only [erase] calls that, which is the red button of the
 * question. Main thread.
 */
internal class LeftData(
    private val look: (answer: (LeftDataUi?) -> Unit) -> Unit,
    private val take: (networks: List<LeftNetwork>, answer: (code: String) -> Unit) -> Unit,
) {
    var ui by mutableStateOf<LeftDataUi?>(null)
        private set

    // an answer from before the last act says nothing any more
    private var asked = 0

    /** What the person was asked, or waits for, stays as it is. */
    fun refresh() {
        if (ui.let { it != null && it.step != LeftDataStep.Offered }) return
        asked += 1
        val at = asked
        look { if (at == asked) ui = it }
    }

    /** The question, with every network chosen as it opens. */
    fun ask() {
        val now = ui ?: return
        if (now.step != LeftDataStep.Offered) return
        ui = now.copy(networks = now.networks.map { it.copy(chosen = true) })
        go(LeftDataStep.Asked)
    }

    /** A network that is left out stays on this phone as it is. */
    fun choose(id: String, chosen: Boolean) {
        val now = ui?.takeIf { it.step == LeftDataStep.Asked || it.step == LeftDataStep.Failed } ?: return
        ui = now.copy(networks = now.networks.map { if (it.id == id) it.copy(chosen = chosen) else it })
    }

    /** Leaves it, but for an erase that runs. */
    fun close() {
        when (ui?.step) {
            LeftDataStep.Asked -> go(LeftDataStep.Offered)
            // some of it may be gone
            LeftDataStep.Failed -> {
                go(LeftDataStep.Offered)
                refresh()
            }
            // one that was left out is offered again
            LeftDataStep.Erased -> {
                ui = null
                refresh()
            }
            else -> Unit
        }
    }

    /** The chosen ones alone. The same again goes on with what an erase that failed left. */
    fun erase() {
        val networks = ui?.takeIf { it.step == LeftDataStep.Asked || it.step == LeftDataStep.Failed }?.networks.orEmpty()
        if (networks.none { it.chosen }) return
        go(LeftDataStep.Erasing)
        take(networks) { code ->
            when (code) {
                "" -> go(LeftDataStep.Erased)
                // somebody signed in, and it is theirs
                Sdk.SidecarLeftDataInUse -> {
                    ui = null
                    refresh()
                }
                else -> go(LeftDataStep.Failed)
            }
        }
    }

    private fun go(step: LeftDataStep) {
        asked += 1
        ui = ui?.copy(step = step)
    }
}

/**
 * What this phone keeps of the erased networks beside the sdk. A network that was left out keeps its own, also where
 * what another person left of the same one was erased: a payment may wait there.
 */
internal fun forgetErased(kept: PlansKept, networks: List<LeftNetwork>) {
    val stay = networks.filterNot { it.chosen }.map { it.networkId }
    if (stay.isEmpty()) kept.eraseAll() else networks.map { it.networkId }.filterNot { it in stay }.forEach(kept::eraseNetwork)
}

private fun leftNetwork(network: SidecarLeftNetwork) =
    LeftNetwork(network.id, network.networkId, network.networkName, network.byteCount, network.lastUsedAtMillis)

@HiltViewModel
internal class LeftDataViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val access: SidecarSdkAccess,
    private val networkSpaces: NetworkSpaceManagerProvider,
) : ViewModel() {
    val left = LeftData(
        look = { answer ->
            networkSpaces.getNetworkSpace()?.let { space ->
                access.leftData(space) { data ->
                    val networks = data?.networks?.let { sdkValues(it.len(), it::get, ::leftNetwork) }.orEmpty()
                    // without a row there is nothing to ask about
                    viewModelScope.launch { answer(if (networks.isEmpty()) null else LeftDataUi(networks)) }
                }
            }
        },
        take = { networks, answer ->
            fun refused(code: String) {
                viewModelScope.launch { answer(code) }
            }
            // without one nothing can say that nobody is signed in
            networkSpaces.getNetworkSpace()?.let { space ->
                access.eraseLeftData(space, networks.filter { it.chosen }.map { it.id }) {
                    // the app's own part, once the sdk says that nobody is signed in and the chosen ones are gone
                    if (it is SidecarAnswer.Done) forgetErased(PlansKept(context), networks)
                    refused(if (it is SidecarAnswer.Done) "" else (it as? SidecarAnswer.Refused)?.code.orEmpty().ifEmpty { REFUSED })
                }
            } ?: refused(REFUSED)
        },
    )

    private companion object {
        const val REFUSED = "refused"
    }
}

/** The quiet way to it below the sign-in, there only while something is left. It is asked again each time the screen comes up. */
@Composable
internal fun LeftDataControl(modifier: Modifier = Modifier, viewModel: LeftDataViewModel = hiltViewModel()) {
    LifecycleResumeEffect(viewModel) {
        viewModel.left.refresh()
        onPauseOrDispose {}
    }
    LeftDataOffer(viewModel.left, modifier)
}

@Composable
internal fun LeftDataOffer(left: LeftData, modifier: Modifier = Modifier) {
    val ui = left.ui ?: return
    KitButton(KitAction(stringResource(R.string.left_data_erase), onClick = left::ask), KitWeight.Text, modifier)
    if (ui.step != LeftDataStep.Offered) FoldSafeBasicAlertDialog(onDismissRequest = left::close) { LeftDataDialog(ui, left::choose, left::erase, left::close) }
    if (ui.step == LeftDataStep.Erasing) KitKeepsScreenOn()
}

/** The question, and that it is done: apart for a screenshot. */
@Composable
internal fun LeftDataDialog(ui: LeftDataUi, onChoose: (id: String, chosen: Boolean) -> Unit, onErase: () -> Unit, onClose: () -> Unit) {
    if (ui.step == LeftDataStep.Erased) {
        KitFrame(KitSurface.Sheet) {
            Column(Modifier.fillMaxWidth().padding(KitSpace.edge)) {
                KitText(
                    stringResource(R.string.deleted_network_erased),
                    KitType.heading,
                    TextPrimary,
                    Modifier.padding(bottom = KitSpace.l).semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
                )
                KitButton(KitAction(stringResource(R.string.done), onClick = onClose), KitWeight.Primary, fill = true)
            }
        }
        return
    }
    KitConfirmContent(
        title = stringResource(R.string.left_data_title),
        body = stringResource(R.string.left_data_body),
        confirm = KitAction(stringResource(R.string.deleted_network_erase), enabled = ui.networks.any { it.chosen }, danger = true, onClick = onErase),
        onDismiss = onClose,
        busy = ui.step == LeftDataStep.Erasing,
    ) {
        val only = ui.networks.singleOrNull()
        if (only != null) {
            // a single one has nothing to choose
            KitText(leftName(only), KitType.body, TextPrimary)
            leftFacts(only)?.let { KitNote(it) }
        } else {
            KitGroup {
                for (network in ui.networks) {
                    KitRow(
                        title = leftName(network),
                        supporting = leftFacts(network),
                        end = KitEnd.Switch(network.chosen) { onChoose(network.id, it) },
                        enabled = ui.step != LeftDataStep.Erasing,
                        titleLines = KIT_WHOLE,
                    )
                }
            }
        }
        if (ui.step == LeftDataStep.Failed) {
            KitNote(
                stringResource(R.string.storage_restore_retry),
                Modifier.padding(top = KitSpace.s).semantics { liveRegion = LiveRegionMode.Polite },
                KitTone.Danger,
            )
        }
    }
}

/** Two networks can have one name, so the first characters of the id tell them apart. */
@Composable
private fun leftName(network: LeftNetwork): String = when {
    network.name.isNotEmpty() -> kitFacts(pageName(network.name), network.networkId.take(SHORT_ID).ifEmpty { null }?.let(::pageAddress)).orEmpty()
    network.networkId.isNotEmpty() -> pageAddress(network.networkId)
    else -> stringResource(R.string.left_data_unknown)
}

@Composable
private fun leftFacts(network: LeftNetwork): String? = kitFacts(
    if (network.lastUsedAtMillis == 0L) null else stringResource(R.string.sessions_last_used, pageDate(network.lastUsedAtMillis)),
    if (network.byteCount <= 0L) null else storageSize(network.byteCount),
)

private const val SHORT_ID = 8
