package com.bringyour.network.ui.stats

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.tabletReadableColumn
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.bringyour.network.ui.kit.KitChoiceMark
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.indexedLazyListKey
import com.bringyour.network.ui.components.SwipeToRevealRow
import com.bringyour.network.ui.components.URDialog
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URSearchInput
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

private data class AppRuleEditorTarget(
    val packageName: String,
    val label: String,
    // the app's mode, the sdk's SplitMode; "" for no rule
    val mode: String,
    // the modes the sdk offers for the row, besides no rule
    val modes: List<String>,
)

/**
 * App split rules, drawn from the sdk's app rules controller
 * (AppSplitViewController): the apps with a rule on top, with their mode, a
 * "Default" tag on a built-in default and muted while their rule has no
 * effect, then the other installed apps. Tapping an app opens a dialog with
 * the modes the sdk offers for it. Inclusions take precedence over
 * exclusions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSplitRulesScreen(
    navController: NavController,
    blockActionsViewModel: BlockActionsViewModel = hiltViewModel(),
    installedAppsViewModel: InstalledAppsViewModel = hiltViewModel(),
) {

    var editorTarget by remember { mutableStateOf<AppRuleEditorTarget?>(null) }
    var searchQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val context = LocalContext.current

    val appSplit = blockActionsViewModel.appSplit
    val appsByPackage = remember(installedAppsViewModel.installedApps) {
        installedAppsViewModel.installedApps.associateBy { it.packageName }
    }
    // the controller lists the installed apps the screen lists
    LaunchedEffect(installedAppsViewModel.installedApps) {
        if (!installedAppsViewModel.isLoading) {
            blockActionsViewModel.setInstalledApps(
                installedAppsViewModel.installedApps.map { it.packageName to it.label }
            )
        }
    }

    val queryText = searchQuery.text
    // the controller's rows as they are: it lists no built-in default for an
    // app that is not installed
    val filteredRows = remember(appSplit.rows, queryText) {
        AppSplitFilter.filterApps(
            apps = appSplit.rows,
            query = queryText,
            labelSelector = { it.name },
            packageSelector = { it.appId },
        )
    }
    val filteredAppRules = remember(filteredRows) { filteredRows.filter { it.ruled } }
    val filteredUnruledApps = remember(filteredRows) { filteredRows.filter { !it.ruled } }

    // inclusions take precedence: when any app is included the tunnel runs in
    // allowlist mode and the bypass rules have no effect
    val includeMode = appSplit.includeNotice
    val excludeMode = !includeMode && blockActionsViewModel.tunnelExcludedAppIds.isNotEmpty()
    // Android's "Block connections without VPN" blocks every app outside the
    // tunnel, the ones the rules put there included (MainService.systemLockdownNow)
    val systemLockdown by produceState(false) {
        value = withContext(Dispatchers.IO) {
            (context.applicationContext as? MainApplication)?.service?.get()?.systemLockdownNow() == true
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.app_split_rules),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
            )
        },
        containerColor = PageBackground
    ) { innerPadding ->

        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {

            if (installedAppsViewModel.isLoading) {

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    KitSpinner(null, size = KitSpace.icon)
                }

            } else {

                PullToRefreshBox(
                    isRefreshing = installedAppsViewModel.isRefreshing,
                    onRefresh = { installedAppsViewModel.refresh() }
                ) {

                    LazyColumn(
                        modifier = Modifier.tabletReadableColumn().fillMaxSize()
                    ) {

                        /**
                         * Summary of the active behavior
                         */
                        item(key = "summary") {
                            AppSplitSummary(
                                includeMode = includeMode,
                                excludeMode = excludeMode,
                                systemLockdown = systemLockdown && (includeMode || excludeMode),
                            )
                        }

                        /**
                         * Search input
                         */
                        item(key = "search-apps") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // the search field keeps 6 dp of its own above and below
                                    .padding(horizontal = KitSpace.l, vertical = KitSpace.xs)
                            ) {
                                URSearchInput(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = stringResource(id = R.string.search_apps_placeholder),
                                    keyboardController = keyboardController,
                                    onClear = { searchQuery = TextFieldValue("") }
                                )
                            }
                        }

                        /**
                         * Pinned app rules
                         */
                        if (filteredAppRules.isNotEmpty()) {
                            item(key = "rules-header") {
                                Text(
                                    stringResource(id = R.string.rules),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                    modifier = Modifier.padding(horizontal = KitSpace.l, vertical = KitSpace.m)
                                )
                            }

                            itemsIndexed(
                                filteredAppRules,
                                key = { index, rule ->
                                    indexedLazyListKey(
                                        "app-rule",
                                        index,
                                        rule.appId
                                    )
                                }
                            ) { _, rule ->
                                val app = appsByPackage[rule.appId]
                                SwipeToRevealRow(
                                    onAction = { blockActionsViewModel.setAppMode(rule.appId, Sdk.SplitModeDefault) }
                                ) {
                                    AppRow(
                                        label = app?.label ?: rule.name,
                                        packageName = rule.appId,
                                        icon = app?.icon,
                                        trailing = {
                                            if (rule.builtInDefault) {
                                                // a built-in default, which the user can change
                                                StateChip(
                                                    text = stringResource(id = R.string.default_option),
                                                    color = TextMuted,
                                                    highlighted = false
                                                )
                                                Spacer(modifier = Modifier.width(KitSpace.s))
                                            }
                                            // a bypassing app routes locally: the same Local
                                            // language as the split rules screen. A pinned app
                                            // is in the tunnel like any other, held to one exit.
                                            // Muted while its rule has no effect (the sdk's
                                            // SplitAppRow.Active)
                                            StateChip(
                                                text = stringResource(id = appModeChipText(rule.mode)),
                                                color = if (rule.active) appModeChipColor(rule.mode) else TextMuted,
                                                highlighted = rule.active
                                            )
                                        },
                                        onClick = {
                                            editorTarget = AppRuleEditorTarget(
                                                packageName = rule.appId,
                                                label = app?.label ?: rule.name,
                                                mode = rule.mode,
                                                modes = rule.modes,
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        /**
                         * All installed apps
                         */
                        if (filteredUnruledApps.isNotEmpty()) {
                            item(key = "apps-header") {
                                Text(
                                    stringResource(id = R.string.apps),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                    modifier = Modifier.padding(horizontal = KitSpace.l, vertical = KitSpace.m)
                                )
                            }

                            itemsIndexed(
                                filteredUnruledApps,
                                key = { index, row ->
                                    indexedLazyListKey("app", index, row.appId)
                                }
                            ) { _, row ->
                                val app = appsByPackage[row.appId]
                                AppRow(
                                    label = app?.label ?: row.name,
                                    packageName = row.appId,
                                    icon = app?.icon,
                                    trailing = {},
                                    onClick = {
                                        if (appSplit.canAddRule) {
                                            editorTarget = AppRuleEditorTarget(
                                                packageName = row.appId,
                                                label = app?.label ?: row.name,
                                                mode = Sdk.SplitModeDefault,
                                                modes = row.modes,
                                            )
                                        }
                                    }
                                )
                            }
                        }

                        if (queryText.isNotBlank() && filteredAppRules.isEmpty() && filteredUnruledApps.isEmpty()) {
                            item(key = "no-apps-found") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(KitSpace.xxl),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(id = R.string.no_apps_found),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextMuted
                                    )
                                }
                            }
                        }

                    }

                }

            }

        }
    }

    /**
     * exclude / include dialog
     */
    editorTarget?.let { target ->
        AppRuleDialog(
            target = target,
            onSave = { mode ->
                blockActionsViewModel.setAppMode(target.packageName, mode)
                if (target.mode == Sdk.SplitModeDefault) {
                    appModeToastText(mode)?.let { text ->
                        Toast.makeText(
                            context,
                            context.getString(text, target.label),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                editorTarget = null
            },
            onRemove = {
                blockActionsViewModel.setAppMode(target.packageName, Sdk.SplitModeDefault)
                editorTarget = null
            },
            onDismiss = {
                editorTarget = null
            }
        )
    }
}

/** The state chip's words for an app's mode (the sdk's SplitMode). */
private fun appModeChipText(mode: String): Int = when (mode) {
    Sdk.SplitModeInclude -> R.string.included
    Sdk.SplitModePin -> R.string.pinned
    else -> R.string.local
}

/** The state chip's color for an app's mode while its rule has effect. */
private fun appModeChipColor(mode: String): Color = when (mode) {
    Sdk.SplitModeBypass -> Green
    else -> BlueMedium
}

/** The toast for a new rule of [mode], or null. */
private fun appModeToastText(mode: String): Int? = when (mode) {
    Sdk.SplitModeInclude -> R.string.app_included_toast
    Sdk.SplitModeBypass -> R.string.app_excluded_toast
    Sdk.SplitModePin -> R.string.app_pinned_toast
    else -> null
}

/**
 * The active app-split behavior, and the include-precedence note.
 */
@Composable
private fun AppSplitSummary(
    includeMode: Boolean,
    excludeMode: Boolean,
    systemLockdown: Boolean,
) {
    val statusColor = when {
        includeMode -> BlueMedium
        excludeMode -> Green
        else -> TextMuted
    }
    val statusText = stringResource(
        id = when {
            includeMode -> R.string.app_split_active_include
            excludeMode -> R.string.app_split_active_exclude
            else -> R.string.app_split_active_none
        }
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.m)
            .background(
                MainTintedBackgroundBase,
                shape = KitShape.group
            )
            .padding(KitSpace.l)
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color = statusColor, shape = CircleShape)
            )
            Spacer(modifier = Modifier.width(KitSpace.s))
            Text(
                statusText,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
        }

        Spacer(modifier = Modifier.height(KitSpace.s))

        Text(
            stringResource(id = R.string.app_split_precedence_note),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )

        if (systemLockdown) {
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                stringResource(id = R.string.app_split_lockdown_note),
                style = MaterialTheme.typography.bodySmall,
                color = Red
            )
        }
    }
}

@Composable
private fun AppRow(
    label: String,
    packageName: String,
    icon: androidx.compose.ui.graphics.ImageBitmap?,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s),
        verticalAlignment = Alignment.CenterVertically
    ) {

        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier.size(32.dp)
            )
        } else {
            Box(modifier = Modifier.size(32.dp))
        }

        Spacer(modifier = Modifier.width(KitSpace.m))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
            Text(
                packageName,
                style = KitType.caption,
                color = TextFaint
            )
        }

        Spacer(modifier = Modifier.width(KitSpace.s))

        trailing()

    }
}

/**
 * Choose the app's mode among the ones the sdk offers for it: bypass the
 * VPN, pin to one provider (API 29+), or route through the VPN (include)
 */
@Composable
private fun AppRuleDialog(
    target: AppRuleEditorTarget,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {

    val isEditing = target.mode != Sdk.SplitModeDefault
    var mode by remember {
        mutableStateOf(if (isEditing) target.mode else target.modes.firstOrNull() ?: Sdk.SplitModeDefault)
    }

    URDialog(
        visible = true,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {

            Text(
                target.label,
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.padding(KitSpace.xs))

            Text(
                target.packageName,
                style = KitType.caption,
                color = TextFaint
            )

            Spacer(modifier = Modifier.padding(KitSpace.s))

            // the modes in the order Android always showed them
            for (option in listOf(Sdk.SplitModeBypass, Sdk.SplitModePin, Sdk.SplitModeInclude)) {
                if (option !in target.modes) {
                    continue
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KitSpace.target)
                        .selectable(selected = mode == option, role = Role.RadioButton) { mode = option },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(
                                id = when (option) {
                                    Sdk.SplitModeBypass -> R.string.exclude_app
                                    Sdk.SplitModePin -> R.string.pin_app
                                    else -> R.string.include_app
                                }
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )
                        Text(
                            stringResource(
                                id = when (option) {
                                    Sdk.SplitModeBypass -> R.string.exclude_app_description
                                    Sdk.SplitModePin -> R.string.pin_app_description
                                    else -> R.string.include_app_description
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    KitChoiceMark(mode == option, Modifier.padding(start = KitSpace.m))
                }
                Spacer(modifier = Modifier.padding(KitSpace.xs))
            }

            Spacer(modifier = Modifier.padding(KitSpace.s))

            URButton(
                onClick = { onSave(mode) },
                enabled = mode in target.modes
            ) { buttonTextStyle ->
                Text(
                    stringResource(id = if (isEditing) R.string.update else R.string.create),
                    style = buttonTextStyle
                )
            }

            if (isEditing) {
                Spacer(modifier = Modifier.padding(KitSpace.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    URTextButton(onClick = onRemove) {
                        Text(
                            stringResource(id = R.string.remove_rule),
                            color = TextDanger
                        )
                    }
                }
            }

        }
    }
}
