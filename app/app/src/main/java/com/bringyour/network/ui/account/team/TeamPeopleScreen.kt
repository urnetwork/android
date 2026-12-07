package com.bringyour.network.ui.account.team

import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireSemanticsInfo
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Black
import com.bringyour.network.ui.theme.TopBarTitleTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeamPeopleScreen(
    navController: NavController,
    entry: NavBackStackEntry,
    viewModel: TeamPeopleViewModel = hiltViewModel(entry),
) {
    val shellOpen by viewModel.shellOpen.collectAsState()
    val top by navController.currentBackStackEntryAsState()
    val destination = remember(navController, entry) {
        TeamPeopleDestination {
            navController.currentBackStackEntry === entry && entry.lifecycle.currentState == Lifecycle.State.RESUMED
        }
    }

    LaunchedEffect(top, shellOpen) {
        if (navController.currentBackStackEntry === entry && !viewModel.shellOpen.value) navController.popBackStack()
    }
    if (!shellOpen || top !== entry) return

    LifecycleResumeEffect(destination, lifecycleOwner = entry) {
        viewModel.show(destination)
        onPauseOrDispose { viewModel.hide(destination) }
    }
    val ui = viewModel.ui
    val back: () -> Unit = {
        if (viewModel.shellOpen.value && destination.current() && !viewModel.closePeople()) {
            navController.popBackStack()
        }
    }
    BackHandler(enabled = ui.peopleOpen, onBack = back)

    val people = stringResource(R.string.team_people)
    val page = ui.page
    val listState = remember(viewModel, ui.pageVersion) { LazyListState() }
    Scaffold(
        containerColor = Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    val focus = if (ui.peopleOpen && page != null) {
                        Modifier.teamPeopleAccessibilityFocus(ui.pageVersion) {
                            viewModel.shellOpen.value && destination.current() &&
                                viewModel.ui.peopleOpen && viewModel.ui.pageVersion == ui.pageVersion
                        }
                    } else {
                        Modifier
                    }
                    Text(
                        text = if (ui.peopleOpen) people else stringResource(R.string.account_team),
                        style = TopBarTitleTextStyle,
                        modifier = focus.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = back, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Black),
            )
        },
    ) { padding ->
        // Lazy item identity is the member ID. This subtree never participates in saved state.
        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
            LazyColumn(
                state = if (ui.peopleOpen) listState else remember { LazyListState() },
                modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!ui.peopleOpen || page == null) {
                    item {
                        TeamPeopleEntrySlot(
                            status = ui.status,
                            focusRequest = ui.peopleRowFocus,
                            current = {
                                viewModel.shellOpen.value && destination.current() && !viewModel.ui.peopleOpen &&
                                    viewModel.ui.status == TeamPeopleStatus.Ready
                            },
                            open = viewModel::openPeople,
                            retry = viewModel::retry,
                        )
                    }
                } else {
                    if (page.people.isEmpty()) {
                        item {
                            TeamPeopleStatusText(
                                if (ui.canGoBackPage) R.string.team_people_no_more else R.string.team_people_empty,
                            )
                        }
                    }
                    items(page.people, key = { it.id }) { person ->
                        TeamPersonRow(person)
                    }
                    if (ui.canGoBackPage || page.next != null || ui.status != TeamPeopleStatus.Ready) {
                        item {
                            TeamPeoplePaging(ui, viewModel::previous, viewModel::next, viewModel::retry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamPeopleEntrySlot(
    status: TeamPeopleStatus,
    focusRequest: Long,
    current: () -> Boolean,
    open: () -> Unit,
    retry: () -> Unit,
) {
    val label = stringResource(R.string.team_people)
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(status, focusRequest) {
        if (status == TeamPeopleStatus.Ready && focusRequest != 0L && current()) focusRequester.requestFocus()
    }

    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.teamPeopleMeasure()) {
                TeamPeopleEntryRow(label)
                TeamPeopleRetry({}, enabled = false)
            }
            when (status) {
                TeamPeopleStatus.Ready -> TeamPeopleEntryRow(
                    label = label,
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .focusRing(shape = MaterialTheme.shapes.medium)
                        .then(if (focusRequest == 0L) Modifier else Modifier.teamPeopleAccessibilityFocus(focusRequest, current))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(role = Role.Button, onClick = open),
                )
                TeamPeopleStatus.Loading -> TeamPeopleEntryRow(label, Modifier.teamPeopleProgress(label), loading = true)
                TeamPeopleStatus.Unavailable -> TeamPeopleRetry(retry)
                TeamPeopleStatus.RoleRefused -> TeamPeopleStatusText(
                    R.string.team_people_role_refused,
                    Modifier.padding(16.dp),
                )
                is TeamPeopleStatus.Host -> TeamPeopleStatusText(
                    sidecarStateWords(status.value).lineId,
                    Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun TeamPeopleEntryRow(label: String, modifier: Modifier = Modifier, loading: Boolean = false) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Group, contentDescription = null, modifier = Modifier.alpha(if (loading) 0f else 1f))
        Box(Modifier.weight(1f)) {
            if (loading) SkeletonText(label, MaterialTheme.typography.bodyLarge)
            else Text(label, style = MaterialTheme.typography.bodyLarge)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.alpha(if (loading) 0f else 1f),
        )
    }
}

@Composable
private fun TeamPersonRow(person: TeamPerson) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val identifier = BidiFormatter.getInstance(rtl).unicodeWrap(person.email ?: person.id, TextDirectionHeuristics.LTR)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { isSensitiveData = true }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (person.email == null) {
                Text(stringResource(R.string.team_people_member_id), style = MaterialTheme.typography.labelMedium)
            }
            Text(identifier, style = MaterialTheme.typography.bodyLarge)
            if (person.me) Text(stringResource(R.string.team_people_you), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(person.role.label()), style = MaterialTheme.typography.bodyMedium)
            if (person.roleSigned) {
                Text(stringResource(R.string.team_people_signed_role), style = MaterialTheme.typography.labelMedium)
            }
            if (person.pending) {
                Text(stringResource(R.string.team_people_pending), style = MaterialTheme.typography.labelMedium)
            }
        }
        HorizontalDivider()
    }
}

@StringRes
private fun TeamPeopleRole?.label(): Int = when (this) {
    TeamPeopleRole.Owner -> R.string.team_people_role_owner
    TeamPeopleRole.Admin -> R.string.team_people_role_admin
    TeamPeopleRole.NetworkAdmin -> R.string.team_people_role_network_admin
    TeamPeopleRole.ItAdmin -> R.string.team_people_role_it_admin
    TeamPeopleRole.BillingAdmin -> R.string.team_people_role_billing_admin
    TeamPeopleRole.Auditor -> R.string.team_people_role_auditor
    TeamPeopleRole.Member -> R.string.team_people_role_member
    null -> R.string.team_people_role_unavailable
}

@Composable
private fun TeamPeoplePaging(ui: TeamPeopleUi, previous: () -> Unit, next: () -> Unit, retry: () -> Unit) {
    val label = stringResource(R.string.team_people)
    val hasNext = ui.page?.next != null
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.teamPeopleMeasure()) {
            TeamPeoplePageControls(ui.canGoBackPage, hasNext, {}, {}, enabled = false)
            TeamPeopleRetry({}, enabled = false)
        }
        when (ui.status) {
            TeamPeopleStatus.Ready -> TeamPeoplePageControls(ui.canGoBackPage, hasNext, previous, next)
            TeamPeopleStatus.Loading -> Box(Modifier.fillMaxWidth().teamPeopleProgress(label).padding(16.dp)) {
                SkeletonText(label, MaterialTheme.typography.bodyLarge)
            }
            TeamPeopleStatus.Unavailable -> TeamPeopleRetry(retry)
            else -> Unit
        }
    }
}

@Composable
private fun TeamPeoplePageControls(
    hasPrevious: Boolean,
    hasNext: Boolean,
    previous: () -> Unit,
    next: () -> Unit,
    enabled: Boolean = true,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (hasPrevious) TeamPeopleButton(R.string.team_people_previous, previous, enabled)
        if (hasNext) TeamPeopleButton(R.string.next, next, enabled, primary = true)
    }
}

@Composable
private fun TeamPeopleRetry(retry: () -> Unit, enabled: Boolean = true) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TeamPeopleStatusText(R.string.sidecar_state_unavailable)
        TeamPeopleButton(R.string.retry, retry, enabled, primary = true)
    }
}

@Composable
private fun TeamPeopleButton(@StringRes label: Int, click: () -> Unit, enabled: Boolean, primary: Boolean = false) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing(shape = CircleShape)
    val text = stringResource(label)
    if (primary) Button(onClick = click, enabled = enabled, modifier = modifier) { Text(text) }
    else OutlinedButton(onClick = click, enabled = enabled, modifier = modifier) { Text(text) }
}

@Composable
private fun TeamPeopleStatusText(@StringRes label: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(label),
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
    )
}

private fun Modifier.teamPeopleMeasure(): Modifier =
    fillMaxWidth().alpha(0f).clearAndSetSemantics { hideFromAccessibility() }

private fun Modifier.teamPeopleProgress(label: String): Modifier = clearAndSetSemantics {
    contentDescription = label
    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    liveRegion = LiveRegionMode.Polite
}

@Composable
private fun Modifier.teamPeopleAccessibilityFocus(request: Long, current: () -> Boolean): Modifier =
    this then TeamPeopleFocusElement(LocalView.current, request, current)

private data class TeamPeopleFocusElement(
    val view: View,
    val request: Long,
    val current: () -> Boolean,
) : ModifierNodeElement<TeamPeopleFocusNode>() {
    override fun create() = TeamPeopleFocusNode(view, request, current)

    override fun update(node: TeamPeopleFocusNode) {
        node.view = view
        node.request = request
        node.current = current
        node.schedule()
    }
}

/** Compose input focus and Android accessibility focus are separate. */
private class TeamPeopleFocusNode(
    var view: View,
    var request: Long,
    var current: () -> Boolean,
) : Modifier.Node(), LayoutAwareModifierNode {
    private var sent: Long? = null
    private var posted = false

    override fun onPlaced(coordinates: LayoutCoordinates) = schedule()

    fun schedule() {
        if (!isAttached || posted || sent == request) return
        if (view.context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled != true) return
        posted = true
        view.post {
            posted = false
            if (!isAttached || sent == request || !current()) return@post
            sent = request
            view.accessibilityNodeProvider?.performAction(
                requireSemanticsInfo().semanticsId,
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,
                null,
            )
        }
    }
}
