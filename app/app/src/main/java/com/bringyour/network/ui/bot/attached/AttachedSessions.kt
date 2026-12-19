package com.bringyour.network.ui.bot.attached

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotDeadlineAction
import com.bringyour.network.ui.bot.BotDeadlineCard
import com.bringyour.network.ui.bot.BotRunDeadline
import kotlinx.coroutines.delay

/** T4 opens one session for review. Its id never enters model selection, saved state or navigation URLs. */
@Composable
internal fun AttachedTask(offerId: String, onBack: () -> Unit) {
    val viewModel: AttachedRunsViewModel = hiltViewModel(key = "attached-task")
    val page = viewModel.page?.takeIf { it.current() }
    var now by remember(offerId) { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleResumeEffect(viewModel, offerId) {
        viewModel.visible(true)
        onPauseOrDispose { viewModel.visible(false) }
    }
    LaunchedEffect(offerId) {
        while (true) {
            delay(1_000L)
            now = System.currentTimeMillis()
        }
    }
    key(page?.owner, offerId) {
        AttachedTaskReview(
            page, offerId, now, viewModel.reading, viewModel.pending, onBack,
            send = { action -> if (page != null) viewModel.send(page, action) },
        )
    }
}

@Composable
internal fun AttachedSessions(
    model: String,
    deadline: BotDeadlineCard?,
    changing: Boolean,
    error: String?,
    change: (BotDeadlineAction) -> Unit,
    viewModel: AttachedRunsViewModel = hiltViewModel(),
) {
    LifecycleResumeEffect(viewModel) {
        viewModel.visible(true)
        onPauseOrDispose { viewModel.visible(false) }
    }
    if (viewModel.failed) {
        TextButton(onClick = viewModel::refresh) { Text(stringResource(R.string.bot_sessions_list_failed)) }
    }
    val page = viewModel.page?.takeIf { it.current() } ?: return
    key(page.owner, model) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(page.owner) {
            while (true) {
                delay(1_000L)
                now = System.currentTimeMillis()
            }
        }
        AttachedRunCards(page, model, now, viewModel.pending, { viewModel.send(page, it) }) { run ->
            if (deadline != null && deadline.pair.run == run.id) {
                BotRunDeadline(deadline, changing, error, change)
            }
        }
    }
}
