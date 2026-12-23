package com.bringyour.network.ui.support

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Whether the conversation is on the screen, so a reply the person is looking at raises no notification. */
@Singleton
class SupportPresence @Inject constructor() {
    private val showingState = MutableStateFlow(false)

    val showing: StateFlow<Boolean> = showingState.asStateFlow()

    fun setShowing(showing: Boolean) {
        showingState.value = showing
    }
}
