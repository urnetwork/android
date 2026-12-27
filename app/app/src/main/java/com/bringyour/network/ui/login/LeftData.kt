package com.bringyour.network.ui.login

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
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitHolder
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
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarLeftDataSnapshot
import com.bringyour.sdk.SidecarLeftDataViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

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

/** What earlier sign-ins left on this phone, by network: the sdk's SidecarLeftDataSnapshot. Whose it is, nothing says. */
@Immutable
internal data class LeftDataUi(
    // Sdk.SidecarLeftData*, SidecarLeftDataNone where nothing shows
    val stateId: String = Sdk.SidecarLeftDataNone,
    val networks: List<LeftNetwork> = emptyList(),
    val canChoose: Boolean = false,
    val canErase: Boolean = false,
)

/** The person's taps, each the sdk's own act. Only [erase] erases, which is the red button of the question. */
internal interface LeftDataActions {
    fun ask() = Unit
    fun choose(id: String, chosen: Boolean) = Unit
    fun erase() = Unit
    fun dismiss() = Unit
}

/**
 * The erase of what earlier sign-ins left here, for whoever can't sign in any
 * more (owner decision 1471). What is left, and when none of it may go, the
 * sdk's controller decides. The app itself keeps by network only payout keys
 * and the keys of their Top 200 spots: they stay, since the question names no
 * money, and go with a deletion of their account alone.
 */
@HiltViewModel
internal class LeftDataViewModel @Inject constructor(
    private val access: SidecarSdkAccess,
    private val networkSpaces: NetworkSpaceManagerProvider,
) : ViewModel(), LeftDataActions {
    var page by mutableStateOf<KitHolder<*, LeftDataUi>?>(null)
        private set
    private var controller: SidecarLeftDataViewController? = null

    // the network space the page is of, which says whether anybody is signed in
    private var space: NetworkSpace? = null

    /** Opens it for the app's own network space, and anew once that is another one. Main thread. */
    fun open() {
        val now = networkSpaces.getNetworkSpace()
        if (page != null && now === space) return
        close()
        controller = now?.let(access::openLeftData)
        page = controller?.let { KitHolder(viewModelScope, leftDataController(it)) }
        space = now
    }

    override fun ask() {
        controller?.ask()
    }

    override fun choose(id: String, chosen: Boolean) {
        controller?.choose(id, chosen)
    }

    override fun erase() {
        controller?.erase()
    }

    override fun dismiss() {
        controller?.dismiss()
    }

    private fun close() {
        page?.close()
        page = null
        controller = null
    }

    override fun onCleared() = close()
}

private fun leftDataController(controller: SidecarLeftDataViewController) = object : KitController<SidecarLeftDataSnapshot, LeftDataUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarLeftDataSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarLeftDataSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarLeftDataSnapshot, previous: LeftDataUi?) = LeftDataUi(
        snapshot.stateId,
        sdkValues(snapshot.rows.len(), snapshot.rows::get) { row ->
            LeftNetwork(row.id, row.networkId, row.networkName, row.byteCount, row.lastUsedAtMillis, row.chosen)
        },
        snapshot.canChoose,
        snapshot.canErase,
    )
}

/** The quiet way to it below the sign-in, there only while something is left. */
@Composable
internal fun LeftDataControl(modifier: Modifier = Modifier, viewModel: LeftDataViewModel = hiltViewModel()) {
    LifecycleResumeEffect(viewModel) {
        viewModel.open()
        onPauseOrDispose {}
    }
    LeftDataOffer(viewModel.page?.shown() ?: return, viewModel, modifier)
}

@Composable
internal fun LeftDataOffer(ui: LeftDataUi, actions: LeftDataActions, modifier: Modifier = Modifier) {
    // one that this app doesn't know shows nothing
    if (ui.stateId !in SHOWN) return
    KitButton(KitAction(stringResource(R.string.left_data_erase), onClick = actions::ask), KitWeight.Text, modifier)
    if (ui.stateId != Sdk.SidecarLeftDataOffer) FoldSafeBasicAlertDialog(onDismissRequest = actions::dismiss) { LeftDataDialog(ui, actions) }
    if (ui.stateId == Sdk.SidecarLeftDataErasing) KitKeepsScreenOn()
}

private val SHOWN = setOf(
    Sdk.SidecarLeftDataOffer, Sdk.SidecarLeftDataAsked, Sdk.SidecarLeftDataFailed, Sdk.SidecarLeftDataErasing, Sdk.SidecarLeftDataErased,
)

/** The question, and that it is done: apart for a screenshot. */
@Composable
internal fun LeftDataDialog(ui: LeftDataUi, actions: LeftDataActions) {
    if (ui.stateId == Sdk.SidecarLeftDataErased) {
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
                KitButton(KitAction(stringResource(R.string.done), onClick = actions::dismiss), KitWeight.Primary, fill = true)
            }
        }
        return
    }
    KitConfirmContent(
        title = stringResource(R.string.left_data_title),
        body = stringResource(R.string.left_data_body),
        confirm = KitAction(stringResource(R.string.deleted_network_erase), enabled = ui.canErase, danger = true, onClick = actions::erase),
        onDismiss = actions::dismiss,
        busy = ui.stateId == Sdk.SidecarLeftDataErasing,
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
                        end = KitEnd.Switch(network.chosen) { actions.choose(network.id, it) },
                        enabled = ui.canChoose,
                        titleLines = KIT_WHOLE,
                    )
                }
            }
        }
        if (ui.stateId == Sdk.SidecarLeftDataFailed) {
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
