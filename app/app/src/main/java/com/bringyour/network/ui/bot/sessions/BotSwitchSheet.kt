package com.bringyour.network.ui.bot.sessions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.sdk.Sdk

/** T10 over T9, or over the page a run was opened from. A switch that was sent stays until it is answered. */
@Composable
internal fun BotSwitchSheet(switching: BotSessionSwitch, onModel: () -> Unit, actions: BotSessionsActions) {
    val asked = if (switching.state == "refused") null else rememberKitAsked(remember(switching) { switching.asked })
    KitSheet(
        title = if (switching.notCheckedRefusal) {
            stringResource(R.string.sessions_not_checked_title)
        } else {
            stringResource(R.string.bot_sessions_switch_title, botSessionName(switching.label, switching.key))
        },
        onDismiss = actions::dismissSwitch,
        foot = { BotSwitchFoot(switching, actions, read = asked == null || asked.read) },
        asked = asked,
    ) {
        BotSwitchContent(switching, onModel, actions)
    }
}

// what comes over, whatever model the person picks and however the switch goes; nothing before there is a plan
private val BotSessionSwitch.asked: String
    get() = if (state == "finding" || state == "planning") "" else copy(state = "", errorId = "", plan = 0, canSwitch = false, model = "").toString()

/** Refused because a removed device wrote what none of the person's devices had checked. */
private val BotSessionSwitch.notCheckedRefusal: Boolean
    get() = state == "refused" && errorId == Sdk.SidecarSessionErrorNotChecked

@Composable
internal fun BotSwitchFoot(switching: BotSessionSwitch, actions: BotSessionsActions, read: Boolean = true) {
    val sending = switching.state == "sending"
    val cancel = @Composable {
        KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = actions::dismissSwitch), KitWeight.Secondary, fill = true)
    }
    val lastChecked = switching.lastCheckedMillis
    // a press of the person's own: nothing plans from there by itself
    if (switching.notCheckedRefusal && lastChecked != null && !switching.fromLastChecked) {
        KitButtonPair(
            secondary = cancel,
            primary = {
                KitButton(
                    KitAction(stringResource(R.string.sessions_not_checked_start, pageDate(lastChecked, time = true)), onClick = actions::planFromLastChecked),
                    KitWeight.Primary,
                    fill = true,
                )
            },
        )
        return
    }
    if (switching.state == "refused") {
        cancel()
        return
    }
    KitButtonPair(
        secondary = cancel,
        primary = {
            KitButton(
                KitAction(stringResource(R.string.bot_sessions_switch_action), enabled = switching.canSwitch && read) { actions.switch(switching.plan) },
                KitWeight.Primary,
                fill = true,
                busy = sending,
            )
        },
    )
}

/**
 * T10: where the session last ran and where it will, the model it goes on
 * with, offered again where the old one can't run here, and everything that
 * comes over with it, before the person agrees to exactly that plan.
 */
@Composable
internal fun ColumnScope.BotSwitchContent(switching: BotSessionSwitch, onModel: () -> Unit, actions: BotSessionsActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        when (switching.state) {
            "finding", "planning" -> KitSkeleton(3)
            "refused" -> if (switching.notCheckedRefusal) BotSwitchNotChecked(switching) else KitMessage(
                if (switching.errorId == "session_live" && !switching.here && switching.deviceName.isNotEmpty()) {
                    stringResource(R.string.bot_sessions_switch_live_on, switching.deviceName)
                } else {
                    stringResource(botSessionErrorWords(switching.errorId, R.string.bot_sessions_switch_failed))
                },
                inCard = true,
            )
            else -> BotSwitchPlan(switching, onModel, actions)
        }
    }
}

/** Why the session can't go on from here, and from when a new one can. The device's name is its owner's text. */
@Composable
private fun BotSwitchNotChecked(switching: BotSessionSwitch) {
    KitNote(stringResource(R.string.sessions_not_checked_body, pageName(switching.notCheckedDeviceName)))
    val lastChecked = switching.lastCheckedMillis
    KitNote(
        if (lastChecked == null) {
            stringResource(R.string.sessions_not_checked_none)
        } else {
            stringResource(R.string.sessions_not_checked_last, pageDate(lastChecked, time = true))
        },
    )
}

@Composable
private fun BotSwitchPlan(switching: BotSessionSwitch, onModel: () -> Unit, actions: BotSessionsActions) {
    val here = stringResource(R.string.bot_run_this_device)
    val from = if (switching.here) here else switching.deviceName.ifEmpty { stringResource(R.string.bot_sessions_another_device) }
    if (switching.state == "failed") {
        KitMessage(stringResource(botSessionErrorWords(switching.errorId, R.string.bot_run_start_failed)), inCard = true)
    }
    // the plan is of a new session, which starts at the last part that was checked
    val lastChecked = switching.lastCheckedMillis
    if (switching.fromLastChecked && lastChecked != null) {
        KitNote(stringResource(R.string.sessions_not_checked_last, pageDate(lastChecked, time = true)))
    }
    KitGroup {
        KitFacts(
            listOf(
                KitFact(stringResource(R.string.bot_sessions_switch_from), from),
                KitFact(stringResource(R.string.bot_sessions_switch_to), here),
            ),
        )
        KitRow(
            title = stringResource(R.string.bot_run_models_title),
            supporting = switching.model.ifEmpty { null },
            end = KitEnd.Go(),
            enabled = switching.state != "sending",
            onClick = onModel,
        )
    }
    KitNote(stringResource(R.string.bot_sessions_switch_line))
    if (!switching.oldModelHere) {
        KitNote(stringResource(R.string.bot_sessions_switch_model_elsewhere, switching.oldModel))
    }
    if (switching.tainted) KitNote(stringResource(R.string.bot_sessions_switch_tainted))
    if (switching.private) KitNote(stringResource(R.string.bot_sessions_switch_private))
    if (switching.limitedUse) KitNote(stringResource(R.string.bot_sessions_switch_limited))
    if (switching.cut) KitNote(stringResource(R.string.bot_sessions_switch_cut))
}
