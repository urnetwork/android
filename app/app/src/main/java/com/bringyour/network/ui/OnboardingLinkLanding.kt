package com.bringyour.network.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.flow.StateFlow

/**
 * The screen [asked] names, for the main screen in front alone; null while
 * anything covers it. A covered screen goes on recomposing, so of two main
 * screens the hidden one took a campaign email's step and opened its page
 * where nobody saw it.
 */
@Composable
internal fun askedInFront(asked: StateFlow<String?>): String? {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val route by asked.collectAsState()
    return route?.takeIf { state.isAtLeast(Lifecycle.State.RESUMED) }
}
