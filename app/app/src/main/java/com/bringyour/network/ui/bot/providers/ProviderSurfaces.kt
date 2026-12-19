package com.bringyour.network.ui.bot.providers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.MainApplication

/** A view can only be created from an already running, signed-in Sidecar. */
@Composable
private fun providerInbox(): ProviderInbox? =
    (LocalContext.current.applicationContext as? MainApplication)?.providerInbox

@Composable
internal fun ProviderSettingsRow(content: @Composable (() -> Unit) -> Unit) {
    val inbox = providerInbox() ?: return
    val owner by inbox.owner.collectAsState()
    if (owner != null) content { inbox.show(null) }
}

@Composable
internal fun ProviderCards(needsYouOnly: Boolean = false) {
    val inbox = providerInbox() ?: return
    val held = inbox.owner.collectAsState().value ?: return
    val revision by held.changed.collectAsState()
    val pages = remember(held) { inbox.pages(held) }
    LifecycleResumeEffect(held, revision) {
        pages.bind(held.source)
        onPauseOrDispose { pages.bind(null) }
    }
    BalanceOverruns(pages, inbox::show, needsYouOnly)
}

/** Leave the existing navigation stack untouched. No claim or confirmation survives recreation. */
@Composable
internal fun ProviderDialog(inbox: ProviderInbox) {
    val opened = inbox.window.collectAsState().value ?: return
    val held = inbox.owner.collectAsState().value ?: return
    if (held !== opened.owner) return
    key(opened) {
        val pages = remember { inbox.pages(held) }
        val close = { inbox.dismiss(opened) }
        var pending by remember { mutableStateOf(opened.link) }
        LifecycleResumeEffect(opened) {
            pages.bind(held.source)
            pending?.let { pages.open(held.alerts, it.alert, it.stop) }
            pending = null
            onPauseOrDispose { pages.bind(null) }
        }
        Dialog(
            onDismissRequest = close,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            ProviderScreen(pages, opened.focus, close)
        }
    }
}
