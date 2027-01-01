package com.bringyour.network.ui.burner

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailTask

/** What became of one thing the person asked of their mail (sdk, sidecar_mail_task.go). */
@Immutable
internal data class MailTask(
    // an Sdk.SidecarMailTask*
    val state: String = "",
    val errorId: String = "",
) {
    val running: Boolean get() = state == Sdk.SidecarMailTaskRunning
}

internal fun SidecarMailTask.toUi() = MailTask(state, errorId)

/**
 * What the person is told of it, null where nothing needs saying. [refused]
 * is what was not done, by the refusal's id; [unknown] is for an answer that
 * never came, which is never said to have failed.
 */
@Composable
internal fun taskWords(task: MailTask, unknown: Int, refused: (errorId: String) -> Int): String? = when (task.state) {
    Sdk.SidecarMailTaskWaiting -> stringResource(R.string.waiting_for_approval)
    Sdk.SidecarMailTaskRefused -> stringResource(refused(task.errorId))
    Sdk.SidecarMailTaskUnknown -> stringResource(unknown)
    else -> null
}

/** Why a change to mail that was asked for wasn't made. Whoever refused it isn't said: the id doesn't tell. */
@StringRes
internal fun mailChangeRefusal(errorId: String): Int = if (errorId == "MAIL_REFUSED") R.string.storage_act_refused else R.string.burner_unavailable
