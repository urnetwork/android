package com.bringyour.network.ui.bot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Holds the sdk controllers of one page of the Bot tab for as long as the
 * page is on the back stack. A page is a controller and its drawing, so a
 * view model of its own for each would say nothing more than this one.
 */
@HiltViewModel
internal class BotPageViewModel @Inject constructor(private val host: SidecarHost, private val access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state

    private class Slot(val target: String, val page: SidecarPage<*, *, *>)

    private val slots = mutableMapOf<String, Slot>()

    /** The controller of [slot] for [target], what it was opened for. Another target closes the one before it. */
    @Suppress("UNCHECKED_CAST")
    fun <C : Any, S : Any> page(
        slot: String,
        target: String,
        open: (Sidecar, Api) -> C?,
        adapt: (C) -> KitController<*, S>,
        isLoading: ((S) -> Boolean)?,
    ): SidecarPage<*, C, S> {
        val held = slots[slot]
        if (held?.target == target) return held.page as SidecarPage<*, C, S>
        held?.page?.close()
        val page = sidecarPage(viewModelScope, host, access, open, adapt, isLoading = isLoading)
        slots[slot] = Slot(target, page)
        return page
    }

    override fun onCleared() {
        slots.values.forEach { it.page.close() }
        slots.clear()
    }
}

/** The host's state, for the words of a page whose controller is not open. */
@Composable
internal fun BotPageViewModel.host(): SidecarHostState {
    val state by hostState.collectAsState()
    return state
}

/**
 * A page's controller: [open] is called once for each sign-in while the page
 * is on the back stack. Where [isLoading] tells a snapshot that has nothing
 * yet, what the same person saw stays until there is something. Without it
 * nothing is kept over a background, as of a page that holds a file or a link.
 */
@Composable
internal fun <C : Any, S : Any> BotPageViewModel.controller(
    slot: String,
    open: (Sidecar, Api) -> C?,
    adapt: (C) -> KitController<*, S>,
    target: String = "",
    isLoading: ((S) -> Boolean)? = null,
): SidecarPage<*, C, S> = remember(this, slot, target) { page(slot, target, open, adapt, isLoading) }

/** The page's view model, one for each entry of the back stack. */
@Composable
internal fun botPageViewModel(): BotPageViewModel = hiltViewModel()
