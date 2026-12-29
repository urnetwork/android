package com.bringyour.network.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import com.bringyour.network.analytics.OnboardingLink
import com.bringyour.sdk.Sdk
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

/**
 * Opens the page of a campaign email's [step], leaving what is open as it is:
 * the widgets page and the Get Pro screen (which shows the welcome offer while
 * it is active) go over Account's open page, which a tap on the tab would
 * close with what was typed there, and a second link opens no second page. The
 * feedback screen opens on its own tab: a page kept there takes the email's
 * rating or reason, which a second page would then miss.
 */
internal fun NavController.openOnboardingStep(
    step: String,
    onAccount: Boolean,
    select: (TopLevelScaffoldRoutes) -> Unit,
) {
    if (step == OnboardingLink.STEP_FEEDBACK) {
        select(TopLevelScaffoldRoutes.SUPPORT)
        return
    }
    if (!onAccount) {
        select(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
    }
    when (step) {
        OnboardingLink.STEP_WIDGETS ->
            navigate(Route.Widgets) { launchSingleTop = true }
        OnboardingLink.STEP_OFFER ->
            if (currentDestination?.hasRoute<Route.Upgrade>() != true) {
                navigateToUpgrade(Sdk.PaywallEntryPointEmailLink)
            }
    }
}
