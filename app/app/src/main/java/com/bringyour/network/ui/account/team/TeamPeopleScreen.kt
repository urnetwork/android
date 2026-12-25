package com.bringyour.network.ui.account.team

import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import android.util.TypedValue
import android.view.Gravity
import android.view.PointerIcon
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button as AndroidButton
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.widget.TextViewCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.bringyour.network.R
import com.bringyour.network.ui.burner.actions.CustomDomainEntry
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.text.NumberFormat
import java.util.Currency
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextFaint

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeamScreen(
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
    TeamScreenContent(
        viewModel,
        current = { viewModel.shellOpen.value && destination.current() },
        pop = { navController.popBackStack() },
        openDevices = { navController.navigate(Route.ManageDevices) },
    )
}

/** The route owns the gate and lifecycle. Its content can also render fixed, native-free test accounts. */
internal interface TeamScreenController {
    val ui: TeamPeopleUi
    val home: TeamOverviewUi
    val waiting: TeamAdmissionsUi
    val hasAdminStanding: Boolean
    val teamDeletion: TeamDeletion? get() = null
    val memberRemoval: TeamMemberRemoval? get() = null
    val roles: TeamRolesUi get() = TeamRolesUi()
    val rolesActions: TeamRolesActions? get() = null
    fun openAdmin(section: TeamSection)
    fun openPeople()
    fun openWaiting()
    fun reloadWaiting()
    fun compareAdmission(row: TeamAdmission, checked: Boolean)
    fun decideAdmission(row: TeamAdmission?, decision: AdmissionDecision)
    fun openServices(open: () -> Unit)
    fun openPlan()
    fun back(): Boolean
    fun next()
    fun previous()
    fun retry()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeamScreenContent(
    viewModel: TeamScreenController,
    current: () -> Boolean,
    pop: () -> Unit,
    openDevices: () -> Unit,
    // the identity providers' own binding to the sdk, null in a fixture, which has none
    providers: (@Composable (current: () -> Boolean) -> Unit)? = { TeamProvidersEntry(it) },
) {
    val ui = viewModel.ui
    val home = viewModel.home
    val uriHandler = LocalUriHandler.current
    val back: () -> Unit = {
        if (current() && !viewModel.back()) {
            pop()
        }
    }
    BackHandler(enabled = home.section != TeamSection.Overview, onBack = back)

    val deletion = viewModel.teamDeletion?.takeIf {
        home.section == TeamSection.Overview && viewModel.hasAdminStanding && home.account is TeamOverviewAccount.Member
    }
    if (deletion != null) TeamDeletionDialog(deletion)
    val removal = viewModel.memberRemoval?.takeIf { home.section == TeamSection.People && viewModel.hasAdminStanding }
    if (removal != null) TeamMemberRemovalDialog(removal)

    val people = stringResource(R.string.team_people)
    val page = ui.page
    val overviewList = remember(viewModel) { LazyListState() }
    val pageList = remember(viewModel, ui.pageVersion) { LazyListState() }
    // each page of the roles opens at its top
    val rolesPage = viewModel.roles.page::class.takeIf { home.section == TeamSection.Roles }
    val sectionList = remember(viewModel, home.section, rolesPage) { LazyListState() }
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TeamPeopleTextTarget(
                        label = when (home.section) {
                            TeamSection.Overview -> stringResource(R.string.account_team)
                            TeamSection.People -> people
                            TeamSection.Waiting -> stringResource(R.string.waiting_for_approval)
                            TeamSection.Plan -> stringResource(R.string.team_plan_info)
                            TeamSection.Add -> stringResource(R.string.team_add)
                            TeamSection.AuthKeys -> stringResource(R.string.team_auth_keys)
                            TeamSection.IdentityProvider -> stringResource(R.string.team_identity_provider)
                            TeamSection.Domain -> stringResource(R.string.team_custom_domain)
                            TeamSection.Roles -> stringResource(R.string.team_own_roles)
                        },
                        style = TopBarTitleTextStyle,
                        font = R.font.pp_neue_bit_bold,
                        heading = true,
                        focusRequest = ui.pageVersion.takeIf { ui.peopleOpen && page != null },
                        current = {
                            current() && viewModel.ui.peopleOpen &&
                                viewModel.ui.pageVersion == ui.pageVersion
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = back, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        // Lazy item identity is the member ID. This subtree never participates in saved state.
        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
            LazyColumn(
                state = when (home.section) {
                    TeamSection.Overview -> overviewList
                    TeamSection.People -> pageList
                    else -> sectionList
                },
                modifier = Modifier.padding(padding).tabletReadableColumn().fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (home.section == TeamSection.Add) {
                    item { TeamComingRow(R.string.team_invite_email) }
                    item { TeamPeopleButton(R.string.team_identity_provider, { viewModel.openAdmin(TeamSection.IdentityProvider) }, true) }
                    item { TeamPeopleButton(R.string.waiting_for_approval, { viewModel.openAdmin(TeamSection.Waiting) }, true) }
                    item { TeamComingRow(R.string.team_qr_code) }
                    item { TeamComingRow(R.string.team_mdm_profile) }
                    item { TeamPeopleButton(R.string.team_auth_keys, { viewModel.openAdmin(TeamSection.AuthKeys) }, true) }
                    item { TeamComingRow(R.string.team_oauth_clients) }
                    item { TeamComingRow(R.string.compute_service_enclaves) }
                } else if (home.section == TeamSection.AuthKeys) {
                    item { TeamComingRow(R.string.team_auth_key_options) }
                    item { TeamPeopleStatusText(R.string.team_preapproved_keys) }
                } else if (home.section == TeamSection.IdentityProvider) {
                    if (providers != null) item { providers { current() && viewModel.hasAdminStanding } }
                    item { TeamComingRow(R.string.team_idp_options) }
                } else if (home.section == TeamSection.Domain) {
                    item { CustomDomainEntry { current() && viewModel.hasAdminStanding } }
                    item { TeamComingRow(R.string.team_domain_options) }
                } else if (home.section == TeamSection.Roles) {
                    viewModel.rolesActions?.let { teamRolesItems(viewModel.roles, it) }
                } else if (home.section == TeamSection.Waiting) {
                    teamWaitingItems(viewModel.waiting, viewModel::compareAdmission, viewModel::decideAdmission, viewModel::reloadWaiting)
                } else if (home.section == TeamSection.Plan) {
                    item { TeamPlanInformation() }
                } else if (home.section == TeamSection.Overview) {
                    when (val account = home.account) {
                        is TeamOverviewAccount.Team -> {
                            if (account.networkName.isNotBlank()) {
                                item {
                                    Text(
                                        account.networkName,
                                        modifier = Modifier.semantics { isSensitiveData = true },
                                        style = MaterialTheme.typography.headlineSmall,
                                    )
                                }
                            }
                            item {
                                TeamPeopleStatusText(
                                    if (deletion?.available == true) R.string.team_people_role_owner
                                    else R.string.team_people_role_unavailable
                                )
                                TeamComingRow(R.string.plan)
                            }
                            item {
                                TeamPeopleButton(R.string.devices, {
                                    if (current() && viewModel.home.account is TeamOverviewAccount.Team) {
                                        openDevices()
                                    }
                                }, enabled = true)
                            }
                            if (account is TeamOverviewAccount.Member) {
                                item {
                                    TeamPeopleButton(R.string.waiting_for_approval, viewModel::openWaiting, enabled = true)
                                }
                                item {
                                    TeamPeopleEntrySlot(
                                        focusRequest = home.peopleFocus,
                                        current = {
                                            current() &&
                                                viewModel.home.section == TeamSection.Overview &&
                                                viewModel.home.account is TeamOverviewAccount.Member
                                        },
                                        open = viewModel::openPeople,
                                    )
                                }
                            }
                            if (viewModel.hasAdminStanding && account is TeamOverviewAccount.Member) {
                                item { TeamPeopleButton(R.string.team_add, { viewModel.openAdmin(TeamSection.Add) }, true, primary = true) }
                                item { TeamPeopleButton(R.string.team_auth_keys, { viewModel.openAdmin(TeamSection.AuthKeys) }, true) }
                                item { TeamPeopleButton(R.string.team_identity_provider, { viewModel.openAdmin(TeamSection.IdentityProvider) }, true) }
                                item { TeamPeopleButton(R.string.team_custom_domain, { viewModel.openAdmin(TeamSection.Domain) }, true) }
                                item { TeamPeopleButton(R.string.team_own_roles, { viewModel.openAdmin(TeamSection.Roles) }, true) }
                                item { TeamComingRow(R.string.team_access_rules) }
                            } else {
                                item { TeamComingRow(R.string.team_auth_keys) }
                            }
                            item { TeamComingRow(R.string.team_oauth_clients) }
                            if (!viewModel.hasAdminStanding || account !is TeamOverviewAccount.Member) {
                                item { TeamComingRow(R.string.team_roles_rules) }
                            }
                            item { TeamComingRow(R.string.team_audit_log) }
                            deletion?.failure?.let { failure ->
                                item {
                                    Text(
                                        listOfNotNull(stringResource(R.string.team_delete_failed), failure.message).joinToString("\n"),
                                        modifier = Modifier.semantics {
                                            liveRegion = LiveRegionMode.Polite
                                            isSensitiveData = true
                                        },
                                    )
                                }
                            }
                            if (deletion?.available == true) {
                                item { TeamPeopleButton(R.string.team_delete_action, deletion::open, !deletion.checking) }
                            }
                            if (viewModel.hasAdminStanding) {
                                item {
                                    TeamPeopleButton(R.string.team_plan_services, {
                                        viewModel.openServices { uriHandler.openUri("https://ur.io/services") }
                                    }, enabled = true)
                                }
                            }
                        }
                        TeamOverviewAccount.Memberless -> item {
                            TeamPeopleButton(R.string.team_plan_info, viewModel::openPlan, enabled = true)
                        }
                        null -> item { TeamEntryStatus(ui.status, viewModel::retry) }
                    }
                } else if (page == null) {
                    item { TeamEntryStatus(ui.status, viewModel::retry) }
                } else {
                    if (page.people.isEmpty()) {
                        item {
                            TeamPeopleStatusText(
                                if (ui.canGoBackPage) R.string.team_people_no_more else R.string.team_people_empty,
                            )
                        }
                    }
                    if (removal?.outcome != null) item { TeamMemberRemovalOutcome(removal) }
                    items(page.people, key = { it.id }) { person ->
                        TeamPersonRow(person) {
                            if (removal?.offers(person) == true) TeamPersonRemove(person, enabled = !removal.busy) { removal.open(person) }
                        }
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
internal fun TeamComingRow(@StringRes title: Int) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.coming_soon), style = MaterialTheme.typography.labelMedium)
    }
}

private data class TeamPlanPrices(val monthlyUsd: Int, val yearlyUsd: Int) {
    companion object {
        fun default() = TeamPlanPrices(monthlyUsd = 10, yearlyUsd = 80)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TeamPlanInformation() {
    var yearly by remember { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val periods = remember(locale) {
        val units = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        listOf(units.format(Measure(1, MeasureUnit.MONTH)), units.format(Measure(1, MeasureUnit.YEAR)))
    }
    val price = remember(yearly, locale) {
        val prices = TeamPlanPrices.default()
        NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance("USD")
            minimumFractionDigits = 0
            maximumFractionDigits = 0
        }.format(if (yearly) prices.yearlyUsd else prices.monthlyUsd)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.team_create_continuity))
        Text(stringResource(R.string.team_create_storage))
        Text(stringResource(R.string.team_create_credit))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            periods.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = yearly == (index == 1),
                    onClick = { yearly = index == 1 },
                    shape = SegmentedButtonDefaults.itemShape(index, periods.size),
                ) { Text(label) }
            }
        }
        Text(
            stringResource(if (yearly) R.string.plan_price_per_year else R.string.plan_price_per_month, price),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(stringResource(R.string.team_create_seats))
        Text(stringResource(R.string.team_create_features))
        TeamPeopleButton(R.string.team_create_upgrade, {}, enabled = false, primary = true)
        TeamPeopleStatusText(R.string.coming_soon)
    }
}

@Composable
private fun TeamEntryStatus(status: TeamPeopleStatus, retry: () -> Unit) {
    when (status) {
        TeamPeopleStatus.Loading -> {
            val label = stringResource(R.string.loading)
            SkeletonText(label, MaterialTheme.typography.bodyLarge, Modifier.teamPeopleProgress(label))
        }
        TeamPeopleStatus.RoleRefused -> TeamPeopleRoleRefusal()
        is TeamPeopleStatus.Host -> TeamPeopleStatusText(sidecarStateWords(status.value).lineId)
        TeamPeopleStatus.Ready, TeamPeopleStatus.Unavailable -> TeamPeopleRetry(retry)
    }
}

@Composable
private fun TeamPeopleEntrySlot(
    focusRequest: Long,
    current: () -> Boolean,
    open: () -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        TeamPeopleEntryRow(
            label = stringResource(R.string.team_people),
            open = open,
            focusRequest = focusRequest.takeIf { it != 0L },
            current = current,
        )
    }
}

@Composable
private fun TeamPeopleEntryRow(
    label: String,
    open: () -> Unit,
    focusRequest: Long?,
    current: () -> Boolean,
) {
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        TeamPeopleTextTarget(
            label = label,
            style = MaterialTheme.typography.bodyLarge,
            font = R.font.pp_neue_montreal_regular,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            open = open,
            focusRequest = focusRequest,
            current = current,
        )
        Icon(Icons.Outlined.Group, contentDescription = null, modifier = Modifier.padding(start = 16.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
            tint = TextFaint,
        )
    }
}

/** The person's address, or their id, which reads left to right in every language. */
@Composable
internal fun TeamPerson.identifier(): String {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return BidiFormatter.getInstance(rtl).unicodeWrap(email ?: id, TextDirectionHeuristics.LTR)
}

@Composable
private fun TeamPersonRemove(person: TeamPerson, enabled: Boolean, remove: () -> Unit) {
    // the visible word is the same in every row, so a screen reader hears whom it is for
    val label = stringResource(R.string.team_remove_person, person.identifier())
    TextButton(
        onClick = remove,
        enabled = enabled,
        modifier = Modifier.heightIn(min = 48.dp).focusRing(shape = CircleShape).semantics {
            contentDescription = label
            isSensitiveData = true
        },
    ) { Text(stringResource(R.string.remove)) }
}

@Composable
private fun TeamPersonRow(person: TeamPerson, remove: @Composable () -> Unit = {}) {
    val identifier = person.identifier()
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
            remove()
        }
        HorizontalDivider()
    }
}

@StringRes
internal fun TeamPeopleRole?.label(): Int = when (this) {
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
internal fun TeamPeopleButton(@StringRes label: Int, click: () -> Unit, enabled: Boolean, primary: Boolean = false) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRing(shape = CircleShape)
    val text = stringResource(label)
    if (primary) Button(onClick = click, enabled = enabled, modifier = modifier) { Text(text) }
    else OutlinedButton(onClick = click, enabled = enabled, modifier = modifier) { Text(text) }
}

@Composable
private fun TeamPeopleRoleRefusal() {
    TeamPeopleStatusText(R.string.team_people_role_refused, Modifier.padding(16.dp))
}

@Composable
internal fun TeamPeopleStatusText(@StringRes label: Int, modifier: Modifier = Modifier) {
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

/** The visible label itself owns the platform accessibility focus and, for People, its click. */
@Composable
private fun TeamPeopleTextTarget(
    label: String,
    style: TextStyle,
    @FontRes font: Int,
    modifier: Modifier = Modifier,
    heading: Boolean = false,
    open: (() -> Unit)? = null,
    focusRequest: Long? = null,
    current: () -> Boolean,
) {
    val context = LocalContext.current
    val typeface = remember(context, font) { context.resources.getFont(font) }
    val density = LocalDensity.current
    val horizontal = with(density) { if (heading) 0 else 52.dp.roundToPx() }
    val vertical = with(density) { if (heading) 0 else 12.dp.roundToPx() }
    val lineHeight = with(density) { style.lineHeight.roundToPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AndroidView(
        modifier = modifier,
        factory = ::TeamPeopleTextView,
        update = { view ->
            if (view.text.toString() != label) view.text = label
            view.typeface = typeface
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.fontSize.value)
            view.setTextColor(style.color.toArgb())
            TextViewCompat.setLineHeight(view, lineHeight)
            view.layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            view.gravity = if (heading) Gravity.CENTER else Gravity.START or Gravity.CENTER_VERTICAL
            view.setPaddingRelative(horizontal, vertical, horizontal, vertical)
            view.importantForAccessibility = if (heading || open != null) {
                View.IMPORTANT_FOR_ACCESSIBILITY_YES
            } else {
                View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            ViewCompat.setAccessibilityHeading(view, heading)
            view.setOnClickListener(open?.let { click -> View.OnClickListener { click() } })
            view.isClickable = open != null
            view.isFocusable = open != null
            view.pointerIcon = open?.let { PointerIcon.getSystemIcon(context, PointerIcon.TYPE_HAND) }
            view.updateFocus(focusRequest, current)
        },
    )
}

private data class TeamFocusSettings(val maxAttempts: Int) {
    companion object {
        fun default() = TeamFocusSettings(maxAttempts = 16)
    }
}

private class TeamPeopleTextView(context: Context) : TextView(context) {
    private val settings = TeamFocusSettings.default()
    private var request: Long? = null
    private var current: () -> Boolean = { false }
    private var keyboardDelivered = false
    private var accessibilityDelivered = false
    private var attempts = 0
    private var scheduled = false
    private val delivery = Runnable {
        scheduled = false
        deliver()
    }

    init {
        includeFontPadding = false
        isSaveEnabled = false
        defaultFocusHighlightEnabled = true
    }

    override fun getAccessibilityClassName(): CharSequence =
        if (isClickable) AndroidButton::class.java.name else super.getAccessibilityClassName()

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        schedule()
    }

    override fun onDetachedFromWindow() {
        cancelDelivery()
        attempts = 0
        super.onDetachedFromWindow()
    }

    fun updateFocus(request: Long?, current: () -> Boolean) {
        if (this.request != request) {
            cancelDelivery()
            attempts = 0
            keyboardDelivered = false
            accessibilityDelivered = false
        }
        this.request = request
        this.current = current
        schedule()
    }

    private fun canDeliver(): Boolean = request != null && isAttachedToWindow && isShown && width > 0 && height > 0 && current()

    private fun needsKeyboardFocus(): Boolean = isClickable && !isInTouchMode && !keyboardDelivered

    private fun needsAccessibilityFocus(): Boolean = !accessibilityDelivered &&
        context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

    private fun schedule() {
        if (scheduled || attempts >= settings.maxAttempts || !canDeliver()) return
        if (!needsKeyboardFocus() && !needsAccessibilityFocus()) return
        scheduled = true
        postOnAnimation(delivery)
    }

    private fun deliver() {
        if (!canDeliver()) return
        if (needsKeyboardFocus()) keyboardDelivered = hasFocus() || requestFocus()
        if (needsAccessibilityFocus()) {
            accessibilityDelivered = isAccessibilityFocused ||
                performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
        attempts++
        schedule()
    }

    private fun cancelDelivery() {
        removeCallbacks(delivery)
        scheduled = false
    }
}
