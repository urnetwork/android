package com.bringyour.network.ui.bot.git

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.botPageViewModel
import com.bringyour.network.ui.bot.controller
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/**
 * The name for commits, asked in Bot once an agent's commit was refused for
 * the want of it, and gone once there is one. A page of the back stack shows
 * it: it needs the page's view model.
 */
@Composable
internal fun GitPersonWaits(onOpen: () -> Unit) {
    val page = botPageViewModel().controller("git", { sidecar, api -> sidecar.openGitViewController(api) }, ::SdkGitController, isLoading = { it.read.isLoading })
    if (page.shown()?.askPersonId == Sdk.SidecarGitAskPersonCommit) GitPersonWait(onOpen)
}

@Composable
internal fun GitPersonWait(onOpen: () -> Unit) {
    KitAttention(
        title = stringResource(R.string.git_person_wait),
        actions = listOf(KitAction(stringResource(R.string.git_person_choose), onClick = onOpen)),
        body = stringResource(R.string.git_person_wait_note),
    )
}
