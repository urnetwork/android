package com.bringyour.network.ui.support

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the conversation is on screen, and how often it has been read: the
 * Support screen says both, and the tab's badge and notifications
 * ([SupportNoticesModel]) follow them, so a reply the person is looking at
 * raises no notification and its count goes as it is read.
 */
@Singleton
class SupportPresence @Inject constructor() {
    private val showingState = MutableStateFlow(false)
    private val readCountState = MutableStateFlow(0L)

    val showing: StateFlow<Boolean> = showingState.asStateFlow()

    val readCount: StateFlow<Long> = readCountState.asStateFlow()

    fun setShowing(showing: Boolean) {
        showingState.value = showing
    }

    fun read() {
        readCountState.update { it + 1 }
    }
}
