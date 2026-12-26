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
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitKeepsScreenOn
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSurface
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.launch

/** How far the person is with the erase of what earlier sign-ins left. */
internal enum class LeftDataStep { Offered, Asked, Erasing, Failed, Erased }

/** What earlier sign-ins left on this phone (sdk, sidecar_left_data.go). It says neither whose it is nor of which network. */
@Immutable
internal data class LeftDataUi(
    // each 0 where it isn't known
    val byteCount: Long = 0,
    val lastUsedAtMillis: Long = 0,
    val step: LeftDataStep = LeftDataStep.Offered,
)

/**
 * The erase of what earlier sign-ins left here, for whoever can't sign in any
 * more (owner decision 1471). [look] asks whether anything is left, null for
 * nothing, and [take] erases it, "" once it is gone or the sdk's code. Only
 * [erase] calls that, which is the red button of the question. Main thread.
 */
internal class LeftData(
    private val look: (answer: (LeftDataUi?) -> Unit) -> Unit,
    private val take: (answer: (code: String) -> Unit) -> Unit,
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

    fun ask() {
        if (ui?.step == LeftDataStep.Offered) go(LeftDataStep.Asked)
    }

    /** Leaves it, but for an erase that runs. */
    fun close() {
        when (ui?.step) {
            LeftDataStep.Asked, LeftDataStep.Failed -> go(LeftDataStep.Offered)
            LeftDataStep.Erased -> ui = null
            else -> Unit
        }
    }

    /** The same again goes on with what an erase that failed left. */
    fun erase() {
        if (ui?.step != LeftDataStep.Asked && ui?.step != LeftDataStep.Failed) return
        go(LeftDataStep.Erasing)
        take { code ->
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

@HiltViewModel
internal class LeftDataViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val access: SidecarSdkAccess,
    private val networkSpaces: NetworkSpaceManagerProvider,
) : ViewModel() {
    val left = LeftData(
        look = { answer ->
            networkSpaces.getNetworkSpace()?.let { space ->
                access.leftData(space) { data -> viewModelScope.launch { answer(data?.let { LeftDataUi(it.byteCount, it.lastUsedAtMillis) }) } }
            }
        },
        take = { answer ->
            fun refused(code: String) {
                viewModelScope.launch { answer(code) }
            }
            // without one nothing can say that nobody is signed in
            networkSpaces.getNetworkSpace()?.let { space ->
                access.eraseLeftData(space) {
                    // the app's own part, once the sdk says that nobody is signed in and all is gone
                    if (it is SidecarAnswer.Done) PlansKept(context).eraseAll()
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
    if (ui.step != LeftDataStep.Offered) FoldSafeBasicAlertDialog(onDismissRequest = left::close) { LeftDataDialog(ui, left::erase, left::close) }
    if (ui.step == LeftDataStep.Erasing) KitKeepsScreenOn()
}

/** The question, and that it is done: apart for a screenshot. */
@Composable
internal fun LeftDataDialog(ui: LeftDataUi, onErase: () -> Unit, onClose: () -> Unit) {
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
    val facts = kitFacts(
        if (ui.lastUsedAtMillis == 0L) null else stringResource(R.string.sessions_last_used, pageDate(ui.lastUsedAtMillis)),
        if (ui.byteCount <= 0L) null else storageSize(ui.byteCount),
    )
    KitConfirmContent(
        title = stringResource(R.string.left_data_title),
        body = stringResource(R.string.left_data_body),
        confirm = KitAction(stringResource(R.string.deleted_network_erase), danger = true, onClick = onErase),
        onDismiss = onClose,
        busy = ui.step == LeftDataStep.Erasing,
    ) {
        if (facts != null) KitNote(facts)
        if (ui.step == LeftDataStep.Failed) {
            KitNote(
                stringResource(R.string.storage_restore_retry),
                Modifier.padding(top = KitSpace.s).semantics { liveRegion = LiveRegionMode.Polite },
                KitTone.Danger,
            )
        }
    }
}
