package com.bringyour.network.ui.bot.sessions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotModels
import com.bringyour.network.ui.bot.botModelShortName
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
import com.bringyour.network.ui.kit.kitFacts

/** T10 over T9, or over the page a run was opened from. A switch that was sent stays until it is answered. */
@Composable
internal fun BotSwitchSheet(switching: BotSessionSwitch, models: BotModels?, actions: BotSessionsActions) {
    KitSheet(
        title = stringResource(R.string.bot_sessions_switch_title, botSessionName(switching.label, switching.key)),
        onDismiss = actions::dismissSwitch,
        foot = { BotSwitchFoot(switching, actions) },
    ) {
        BotSwitchContent(switching, models, actions)
    }
}

@Composable
internal fun BotSwitchFoot(switching: BotSessionSwitch, actions: BotSessionsActions) {
    val sending = switching.state == "sending"
    val cancel = @Composable {
        KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = actions::dismissSwitch), KitWeight.Secondary, fill = true)
    }
    if (switching.state == "refused") {
        cancel()
        return
    }
    KitButtonPair(
        secondary = cancel,
        primary = {
            KitButton(
                KitAction(stringResource(R.string.bot_sessions_switch_action), enabled = switching.canSwitch) { actions.switch(switching.plan) },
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
internal fun ColumnScope.BotSwitchContent(switching: BotSessionSwitch, models: BotModels?, actions: BotSessionsActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        when (switching.state) {
            "finding", "planning" -> KitSkeleton(3)
            "refused" -> KitMessage(
                stringResource(botSessionErrorWords(switching.errorId, R.string.bot_sessions_switch_failed)),
                inCard = true,
            )
            else -> BotSwitchPlan(switching, models, actions)
        }
    }
}

@Composable
private fun BotSwitchPlan(switching: BotSessionSwitch, models: BotModels?, actions: BotSessionsActions) {
    val here = stringResource(R.string.bot_run_this_device)
    val from = if (switching.here) here else switching.deviceName.ifEmpty { stringResource(R.string.bot_sessions_another_device) }
    if (switching.state == "failed") {
        KitMessage(stringResource(botSessionErrorWords(switching.errorId, R.string.bot_run_start_failed)), inCard = true)
    }
    var choosing by rememberSaveable(switching.key) { mutableStateOf(false) }
    KitGroup {
        KitFacts(
            listOf(
                KitFact(stringResource(R.string.bot_sessions_switch_from), from),
                KitFact(stringResource(R.string.bot_sessions_switch_to), here),
            ),
        )
        KitRow(
            title = stringResource(R.string.bot_run_models_title),
            end = KitEnd.Go(botModelShortName(switching.model, models?.entry(switching.model)).ifEmpty { null }),
            enabled = switching.state != "sending",
            onClick = { choosing = !choosing },
        )
    }
    if (choosing || switching.model.isEmpty()) {
        BotSwitchModels(models, switching.model) {
            choosing = false
            actions.chooseModel(it)
        }
    }
    KitNote(stringResource(R.string.bot_sessions_switch_line))
    if (!switching.oldModelHere) {
        KitNote(stringResource(R.string.bot_sessions_switch_model_elsewhere, botModelShortName(switching.oldModel, models?.entry(switching.oldModel))))
    }
    if (switching.tainted) KitNote(stringResource(R.string.bot_sessions_switch_tainted))
    if (switching.private) KitNote(stringResource(R.string.bot_sessions_switch_private))
    if (switching.limitedUse) KitNote(stringResource(R.string.bot_sessions_switch_limited))
    if (switching.cut) KitNote(stringResource(R.string.bot_sessions_switch_cut))
}

// the models this device may use, as T1's /model lists them
@Composable
private fun BotSwitchModels(models: BotModels?, current: String, onChoose: (String) -> Unit) {
    val choices = models?.choices
    when {
        choices == null -> KitSkeleton(2)
        choices.isEmpty() -> KitMessage(stringResource(R.string.bot_run_models_empty), inCard = true)
        else -> KitGroup {
            choices.forEach { entry ->
                KitRow(
                    title = botModelShortName(entry.name, entry),
                    supporting = kitFacts(entry.provider),
                    end = KitEnd.Choice(entry.answers(current)),
                    onClick = { onChoose(entry.name) },
                )
            }
        }
    }
}
