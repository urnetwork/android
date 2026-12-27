package com.bringyour.network.ui.account.bridge

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarBridgeInternet

/** One way that an enclave reaches the internet. [name] is an exit's, "" for the others. */
@Immutable
internal data class InternetWay(val modeId: String, val name: String = "")

/** How the enclave reaches the internet (sidecar_bridge_view_controller.go). */
@Immutable
internal data class BridgeInternetUi(
    // an Sdk.SidecarBridgeInternet*, as every id here that nothing else is said of
    val stateId: String = Sdk.SidecarBridgeInternetReady,
    // what the enclave itself says that it has now; never what was only chosen
    val now: InternetWay = InternetWay(""),
    val chosen: InternetWay = InternetWay(""),
    // why the two differ
    val reasonId: String = "",
    val canChange: Boolean = false,
    val choices: List<InternetChoice> = emptyList(),
    // an Sdk.SidecarBridgeStep* or SidecarBridgeInternetChecking, and the choice it is about
    val stepId: String = "",
    val asked: InternetWay = InternetWay(""),
    val warningId: String = "",
)

@Immutable
internal data class InternetChoice(
    val key: String,
    val way: InternetWay,
    val chosen: Boolean = false,
    val available: Boolean = true,
    val whyNotId: String = "",
)

internal fun bridgeInternet(internet: SidecarBridgeInternet) = BridgeInternetUi(
    stateId = internet.stateId,
    now = InternetWay(internet.modeId, internet.modeName),
    chosen = InternetWay(internet.chosenId, internet.chosenName),
    reasonId = internet.reasonId,
    canChange = internet.canChange,
    choices = sdkValues(internet.choices.len(), internet.choices::get) {
        InternetChoice(it.key, InternetWay(it.modeId, it.name), it.isChosen, it.isAvailable, it.whyNotId)
    },
    stepId = internet.stepId,
    asked = InternetWay(internet.askedId, internet.askedName),
    warningId = internet.warningId,
)

/** Null for one that isn't known. */
@Composable
private fun internetWay(way: InternetWay): String? = when (way.modeId) {
    Sdk.SidecarBridgeInternetAuto -> stringResource(R.string.approval_word_internet_exits)
    Sdk.SidecarBridgeInternetExit -> stringResource(R.string.models_exits_exit, pageName(way.name))
    Sdk.SidecarBridgeInternetNone -> stringResource(R.string.approval_word_internet_none)
    Sdk.SidecarBridgeInternetDirect -> stringResource(R.string.approval_word_internet_straight)
    else -> null
}

/** What the enclave says of its internet now, and under it what was chosen where that is another way. */
@Composable
internal fun BridgeInternetRow(internet: BridgeInternetUi, onOpen: () -> Unit) {
    val title = stringResource(R.string.approval_field_internet)
    val waits = internet.stepId == Sdk.SidecarBridgeStepWorking
    val busy = waits || internet.stepId == Sdk.SidecarBridgeInternetChecking
    val now = internetWay(internet.now)
    val chosen = internetWay(internet.chosen)
    val opens = internet.canChange && !busy
    KitRow(
        title = title,
        supporting = when {
            // the person's approval comes as a request of its own, on any of their devices
            waits -> stringResource(R.string.bridge_internet_waits)
            internet.stepId == Sdk.SidecarBridgeStepFailed -> stringResource(R.string.compute_launch_failed)
            internet.stateId == Sdk.SidecarBridgeInternetUnasked -> chosen?.let { stringResource(R.string.bridge_internet_unasked, it) }
            internet.stateId == Sdk.SidecarBridgeInternetUnavailable -> stringResource(R.string.sidecar_state_unavailable)
            internet.reasonId == Sdk.SidecarBridgeInternetChanging -> chosen?.let { stringResource(R.string.bridge_internet_changing, it) }
            internet.reasonId == Sdk.SidecarBridgeInternetUnread -> stringResource(R.string.bridge_internet_unread)
            internet.reasonId == Sdk.SidecarBridgeInternetNotApplied -> stringResource(R.string.bridge_internet_not_applied)
            else -> null
        },
        end = when {
            busy -> KitEnd.Busy(title)
            opens -> KitEnd.Go(now)
            now != null -> KitEnd.Value(now)
            else -> KitEnd.None
        },
        onClick = if (opens) onOpen else null,
    )
}

/** The ways to choose from. A tap asks for one, and the sheet makes room for what comes of it. */
@Composable
internal fun BridgeInternetSheet(internet: BridgeInternetUi, onChoose: (key: String) -> Unit, onClose: () -> Unit) =
    KitSheet(title = stringResource(R.string.approval_field_internet), onDismiss = onClose) { BridgeInternetChoices(internet, onChoose) }

/** The sheet's inside, apart for a test and a picture. */
@Composable
internal fun ColumnScope.BridgeInternetChoices(internet: BridgeInternetUi, onChoose: (key: String) -> Unit) {
    KitGroup {
        internet.choices.forEach { choice ->
            KitRow(
                title = internetWay(choice.way) ?: return@forEach,
                titleLines = KIT_WHOLE,
                supporting = when (choice.whyNotId) {
                    Sdk.SidecarBridgeInternetPolicy -> stringResource(R.string.models_exits_refused_policy)
                    Sdk.SidecarBridgeInternetAfterInput -> stringResource(R.string.bridge_internet_after_input)
                    Sdk.SidecarBridgeInternetUnasked -> stringResource(R.string.bridge_internet_ask_later)
                    else -> null
                },
                end = KitEnd.Choice(choice.chosen),
                enabled = choice.available,
                onClick = { onChoose(choice.key) },
            )
        }
    }
    KitNote(stringResource(R.string.bridge_internet_note), Modifier.padding(top = KitSpace.s))
}

/** Which way, and what it means for what is on the enclave, before the person's request is made. */
@Composable
internal fun BridgeInternetConfirm(internet: BridgeInternetUi?, onConfirm: () -> Unit, onCancel: () -> Unit) {
    if (internet?.stepId != Sdk.SidecarBridgeStepConfirm) return
    val way = internetWay(internet.asked) ?: return
    val warning = when (internet.warningId) {
        Sdk.SidecarBridgeInternetTookInput -> stringResource(R.string.approval_note_does_internet_after)
        Sdk.SidecarBridgeInternetProviderSees -> stringResource(R.string.approval_note_does_straight)
        else -> null
    }
    KitConfirm(
        title = stringResource(R.string.approval_act_egress_change),
        body = listOfNotNull(way, warning).joinToString("\n\n"),
        confirm = KitAction(stringResource(R.string.change), onClick = onConfirm),
        onDismiss = onCancel,
    )
}
