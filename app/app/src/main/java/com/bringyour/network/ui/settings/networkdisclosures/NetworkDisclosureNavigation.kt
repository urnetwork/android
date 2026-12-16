package com.bringyour.network.ui.settings.networkdisclosures

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@HiltViewModel
internal class NetworkDisclosureAccess @Inject constructor(
    private val access: SidecarSdkAccess,
    private val host: SidecarHost,
    private val gate: SidecarAppGate,
) : ViewModel() {
    suspend fun capture(current: () -> Boolean) = NetworkDisclosureRoute.capture(access, host, gate, current)
}

// Neither a restored route name nor another entry of the same type carries the person's selection.
internal class NetworkDisclosureNavigation(private val nav: NavController) {
    private class Selection(val entry: NavBackStackEntry, val route: NetworkDisclosureRoute, val opening: NetworkDisclosureOpening)
    private var disposed = false
    private var selected by mutableStateOf<Selection?>(null)

    private val listener = NavController.OnDestinationChangedListener { controller, _, _ ->
        if (controller.currentBackStackEntry !== selected?.entry) clear()
    }

    fun open(settings: NavBackStackEntry, route: NetworkDisclosureRoute, opening: NetworkDisclosureOpening): Boolean {
        if (disposed || nav.currentBackStackEntry !== settings || !route.source.current()) return false
        clear()
        try {
            nav.navigate(Route.NetworkDisclosures)
        } catch (_: IllegalStateException) {
            return false
        }
        val entry = nav.currentBackStackEntry ?: return false
        if (disposed || !entry.destination.hasRoute<Route.NetworkDisclosures>() || nav.previousBackStackEntry !== settings) return false
        selected = Selection(entry, route, opening)
        nav.addOnDestinationChangedListener(listener)
        return true
    }

    fun routeFor(entry: NavBackStackEntry) = selected?.takeIf { it.entry === entry }?.route

    fun dispose() {
        disposed = true
        clear()
    }

    private fun clear() {
        val previous = selected ?: return
        selected = null
        previous.opening.close()
        nav.removeOnDestinationChangedListener(listener)
    }
}

@Composable
internal fun rememberNetworkDisclosureNavigation(nav: NavController, shellOpen: Boolean): NetworkDisclosureNavigation {
    val selection = remember(nav, shellOpen) { NetworkDisclosureNavigation(nav) }
    DisposableEffect(selection) { onDispose { selection.dispose() } }
    return selection
}

@Composable
internal fun networkDisclosureSettingsAction(
    nav: NavController,
    entry: NavBackStackEntry,
    navigation: NetworkDisclosureNavigation,
    access: NetworkDisclosureAccess = hiltViewModel(viewModelStoreOwner = entry),
): (() -> Unit)? {
    val locale = LocalConfiguration.current.locales[0].toLanguageTag()
    val settings = remember { NetworkDisclosureSettings() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var action by remember(navigation, entry, locale) { mutableStateOf<(() -> Unit)?>(null) }
    LifecycleResumeEffect(navigation, entry, locale, lifecycleOwner = entry) {
        fun visible() = nav.currentBackStackEntry === entry && entry.lifecycle.currentState == Lifecycle.State.RESUMED &&
            context.resources.configuration.locales[0].toLanguageTag() == locale

        var pending: NetworkDisclosureOpening? = null
        val watching = scope.launch {
            while (isActive && visible()) {
                val opening = NetworkDisclosureOpening()
                pending = opening
                var transferred = false
                try {
                    val bound = access.capture(opening::current)
                    if (bound == null || !opening.observe(bound.observe)) {
                        delay(settings.refreshMillis)
                        continue
                    }
                    val tapped = opening.awaitTap(bound.source, bound.changes, locale, Dispatchers.IO, settings, ::visible) {
                        action = it
                    }
                    if (tapped && visible() && opening.current() && bound.source.current()) {
                        // navigate may synchronously pause Settings. Hand the observer over first.
                        pending = null
                        transferred = navigation.open(entry, bound, opening)
                        if (transferred) return@launch
                    }
                } finally {
                    if (isActive) action = null
                    if (!transferred) opening.close()
                    pending = null
                }
            }
        }
        onPauseOrDispose {
            action = null
            pending?.close()
            watching.cancel()
        }
    }
    return action
}
