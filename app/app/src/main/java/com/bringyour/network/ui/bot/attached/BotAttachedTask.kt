package com.bringyour.network.ui.bot.attached

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotAnswerField
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.shown

/**
 * A task for the one open session that a list of models (T4) offers: an open
 * harness takes a whole task, so its row chooses no model. The offer's id
 * stays here: it is no route, no choice of a model and never saved. What the
 * send needs first (T20, T22) takes this sheet's place, and [onDone] is called
 * when the session has the task or the person left it.
 */
@Composable
internal fun AttachedTask(offerId: String, viewModel: BotAttachedViewModel = hiltViewModel(key = "attached-task"), onDone: () -> Unit) {
    val send = viewModel.sidecar.shown()?.send
    var task by rememberSaveable(offerId) { mutableStateOf("") }
    // it was given to the controller, which says nothing more of it once the session took it
    var given by remember(offerId) { mutableStateOf(false) }
    val busy = send != null && (send.step == "reading" || send.step == "sending")
    LaunchedEffect(send != null) { if (send != null) given = true else if (given) onDone() }
    if (send != null && !busy) {
        BotAttachedSendSheet(send, viewModel.actions)
        return
    }
    KitSheet(
        title = stringResource(R.string.attached_title),
        onDismiss = {
            // one that is on its way goes on
            viewModel.actions.cancelSend()
            onDone()
        },
        foot = {
            KitButtonPair(
                secondary = { KitButton(KitAction(stringResource(R.string.cancel), enabled = send?.step != "sending", onClick = onDone), KitWeight.Secondary, fill = true) },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.send), enabled = task.isNotBlank() && !busy && viewModel.sidecar.controller != null) {
                            viewModel.send(offerId, "", "", "", task)
                        },
                        KitWeight.Primary, fill = true, busy = busy,
                    )
                },
            )
        },
    ) {
        BotAnswerField(task, stringResource(R.string.bot_run_ask), enabled = !busy) { task = it }
    }
}
