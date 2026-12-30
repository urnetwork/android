package com.bringyour.network.ui.stats

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.components.tabletReadableColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.indexedLazyListKey
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.InfoIconWithOverlay
import com.bringyour.network.ui.components.SwipeToRevealRow
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitCheckBox
import com.bringyour.network.ui.kit.KitChoiceMark
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.utils.listToSdkStringList
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.BlueLight
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.CautionChip
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.utils.formatByteCountCompact
import com.bringyour.network.utils.relativeTime
import kotlinx.coroutines.launch

internal data class RuleEditorTarget(
    val candidates: List<String>,
    val selected: Set<String>,
    val ruleId: String?,
    // the rule's mode, the sdk's SplitMode: a new rule bypasses the tunnel
    val mode: String = Sdk.SplitModeBypass,
    // the activity row the editor opened from, for its quick actions
    val actionId: String? = null,
)

/**
 * The editor for "Route locally" on a safety-ruled action: a new bypass rule
 * (the sdk's bypass carries the allow, so the safety drop the kill switch
 * blocked leaves from this device's address) with all of the action's values
 * selected, and its "*.<base>" choices offered unselected after them. Null when
 * the action does not offer it (see [BlockActionUi.offersRouteLocal])
 */
internal fun routeLocalEditorTarget(
    action: BlockActionUi,
    choices: SplitEditorChoicesUi?,
): RuleEditorTarget? =
    if (action.offersRouteLocal) {
        val hosts = choices?.hosts ?: action.hostValues
        RuleEditorTarget(
            candidates = (hosts + (choices?.wildcardChoices ?: emptyList())).distinct(),
            selected = hosts.toSet(),
            ruleId = null,
            mode = Sdk.SplitModeBypass,
            actionId = action.id,
        )
    } else {
        null
    }

/**
 * Live routing decisions with the split rules pinned on top, drawn from the
 * sdk's split rules controller (SplitRulesViewController).
 *
 * Tapping a block action opens the rule editor with the action's quick
 * actions (block or allow, bypass or tunnel) and its values for a new rule
 * of any mode. Tapping an action whose decision came from a rule edits that
 * rule. While the list is scrolled away from the top it holds its position;
 * new items collect behind a "new" chip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitRulesScreen(
    navController: NavController,
    blockActionsViewModel: BlockActionsViewModel = hiltViewModel(),
) {

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var editorTarget by remember { mutableStateOf<RuleEditorTarget?>(null) }
    val editorSheetState = rememberFoldSafeSheetState()

    val actions = blockActionsViewModel.blockActions
    val splitRules = blockActionsViewModel.splitRules
    val rules = splitRules.rules

    // "at the top" tracks the user's intent, not the raw first-visible index: a
    // prepend bumps firstVisibleItemIndex to 1 (Compose anchors to the old first
    // item's key), so a raw index==0 check would read false exactly when we need to
    // stay pinned. Update it only from a user-driven scroll (isScrollInProgress); a
    // prepend never flips it off the top. General principle for the app's lists.
    var atTop by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress
            )
        }.collect { (index, offset, scrolling) ->
            if (scrolling) {
                atTop = index == 0 && offset == 0
            }
        }
    }

    // the newest action id seen while at the top. items ahead of it are "new"
    var topSeenActionId by remember { mutableStateOf<String?>(null) }

    // while at the top, keep the list pinned to the very top as new rows prepend and
    // advance the "seen" marker so nothing counts as pending. scrollToItem is an
    // instant jump (no isScrollInProgress), so it can't feed back into `atTop`.
    LaunchedEffect(atTop, actions.firstOrNull()?.id) {
        if (atTop) {
            topSeenActionId = actions.firstOrNull()?.id
            listState.scrollToItem(0)
        }
    }

    val pendingCount = remember(actions, topSeenActionId) {
        val seenId = topSeenActionId
        if (seenId == null) {
            0
        } else {
            val index = actions.indexOfFirst { it.id == seenId }
            if (index < 0) actions.size else index
        }
    }

    val openEditor = { action: BlockActionUi ->
        // the action's values, then "*.<base>" for each of its sites as an
        // explicit choice, and the values selected as it opens, the sdk's
        // (EditorChoicesFor): a rule holds exactly what is picked
        val choices = blockActionsViewModel.editorChoicesFor(action.id)
        val actionHosts = choices?.hosts ?: action.hostValues
        val actionCandidates = (actionHosts + (choices?.wildcardChoices ?: emptyList())).distinct()
        val rule = rules.firstOrNull { it.id == action.overrideId }
        editorTarget = if (rule != null) {
            // edit the rule that decided this action
            RuleEditorTarget(
                candidates = (rule.hosts + actionCandidates).distinct(),
                selected = rule.hosts.toSet(),
                ruleId = rule.id,
                mode = rule.mode,
                actionId = action.id,
            )
        } else {
            RuleEditorTarget(
                candidates = actionCandidates,
                selected = (choices?.selected ?: emptyList()).toSet(),
                ruleId = null,
                actionId = action.id,
            )
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.split_rules),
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

            LazyColumn(
                modifier = Modifier.tabletReadableColumn().fillMaxSize(),
                state = listState
            ) {

                /**
                 * Info: how exclusions work
                 */
                item(key = "info") {
                    SplitRulesInfoCard()
                }

                /**
                 * Presets: the published ranges of a calling service, as one
                 * bypass rule
                 */
                val presets = splitRules.presets.filter { !it.applied }
                if (presets.isNotEmpty() && splitRules.canCreateRule) {
                    item(key = "presets-header") {
                        SectionHeader(stringResource(id = R.string.split_rules_start_from_preset))
                    }
                    itemsIndexed(
                        presets,
                        key = { index, preset ->
                            indexedLazyListKey("split-preset", index, preset.presetId)
                        }
                    ) { _, preset ->
                        PresetRow(
                            preset = preset,
                            onClick = { blockActionsViewModel.applyPreset(preset.presetId) }
                        )
                    }
                }

                /**
                 * Pinned split rules
                 */
                item(key = "rules-header") {
                    SectionHeader(stringResource(id = R.string.rules))
                }

                item(key = "add-rule-action") {
                    AddRuleRow(
                        enabled = splitRules.canCreateRule,
                        onClick = {
                            editorTarget = RuleEditorTarget(
                                candidates = emptyList(),
                                selected = emptySet(),
                                ruleId = null,
                            )
                        }
                    )
                }

                if (rules.isEmpty()) {
                    item(key = "rules-empty") {
                        Text(
                            stringResource(id = R.string.split_rules_host_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextFaint,
                            modifier = Modifier.padding(horizontal = KitSpace.l, vertical = KitSpace.s)
                        )
                    }
                } else {
                    itemsIndexed(
                        rules,
                        key = { index, rule ->
                            indexedLazyListKey("split-rule", index, rule.id)
                        }
                    ) { _, rule ->
                        SwipeToRevealRow(
                            onAction = { blockActionsViewModel.removeRule(rule.id) }
                        ) {
                            SplitRuleRow(
                                rule = rule,
                                onClick = {
                                    editorTarget = RuleEditorTarget(
                                        candidates = rule.hosts,
                                        selected = rule.hosts.toSet(),
                                        ruleId = rule.id,
                                        mode = rule.mode,
                                    )
                                }
                            )
                        }
                    }
                }

                /**
                 * Live block actions
                 */
                item(key = "activity-header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = KitSpace.l),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader(stringResource(id = R.string.activity))
                        if (0 < blockActionsViewModel.allowedCount || 0 < blockActionsViewModel.blockedCount) {
                            Text(
                                stringResource(
                                    id = R.string.allowed_blocked_counts,
                                    blockActionsViewModel.allowedCount,
                                    blockActionsViewModel.blockedCount
                                ),
                                style = KitType.caption,
                                color = TextFaint
                            )
                        }
                    }
                }

                if (actions.isEmpty()) {
                    item(key = "activity-empty") {
                        Text(
                            stringResource(id = R.string.split_rules_activity_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextFaint,
                            modifier = Modifier.padding(horizontal = KitSpace.l, vertical = KitSpace.s)
                        )
                    }
                } else {
                    itemsIndexed(
                        actions,
                        key = { index, action ->
                            indexedLazyListKey("block-action", index, action.id)
                        }
                    ) { _, action ->
                        BlockActionRow(
                            action = action,
                            onClick = { openEditor(action) },
                            onRouteLocal = {
                                routeLocalEditorTarget(
                                    action,
                                    blockActionsViewModel.editorChoicesFor(action.id),
                                )?.let { editorTarget = it }
                            },
                        )
                    }
                }

            }

            /**
             * new items chip
             */
            if (!atTop && 0 < pendingCount) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = KitSpace.s)
                        .background(ButtonBlue, shape = KitShape.group)
                        .clickable {
                            scope.launch {
                                listState.animateScrollToItem(0)
                            }
                        }
                        .padding(horizontal = KitSpace.m, vertical = KitSpace.s),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        pluralStringResource(
                            id = R.plurals.new_items_count,
                            count = pendingCount,
                            pendingCount,
                        ),
                        style = KitType.caption,
                        color = OnHueFill
                    )
                }
            }

        }
    }

    /**
     * create / edit rule sheet
     */
    editorTarget?.let { target ->
        FoldSafeModalBottomSheet(
            onDismissRequest = { editorTarget = null },
            sheetState = editorSheetState,
            containerColor = SheetBackground
        ) {
            // read once as the editor opens, from the rules in force then
            val quickActions = remember(target) {
                target.actionId?.let { blockActionsViewModel.quickActionsFor(it) }
            }
            SplitRuleEditor(
                target = target,
                editorModes = splitRules.editorModes,
                quickActions = quickActions,
                onQuickAction = { kind ->
                    target.actionId?.let { blockActionsViewModel.runQuickAction(it, kind) }
                    editorTarget = null
                },
                onCreate = { hosts, mode ->
                    blockActionsViewModel.createHostRule(hosts, mode)
                    editorTarget = null
                },
                onUpdate = { ruleId, hosts, mode ->
                    blockActionsViewModel.updateHostRule(ruleId, hosts, mode)
                    editorTarget = null
                },
                onRemove = { ruleId ->
                    blockActionsViewModel.removeRule(ruleId)
                    editorTarget = null
                },
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        modifier = Modifier.padding(horizontal = KitSpace.l, vertical = KitSpace.m)
    )
}

/**
 * Informational card, styled like the app-split summary card, explaining that
 * a block applies to the whole co-associated network cluster, and every other
 * rule only to the values it names.
 */
@Composable
private fun SplitRulesInfoCard() {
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
        Text(
            stringResource(id = R.string.split_rules_info_note_block_cluster),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
    }
}

// A split rule row: its preset's name for a preset's rule, all of the rule's
// values as green chips, each exactly as it matches -- an exact host as
// itself, "*." only for a wildcard the user typed -- and its mode's state chip
// trailing.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitRuleRow(
    rule: SplitRuleUi,
    onClick: () -> Unit,
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s),
        verticalAlignment = Alignment.Top
    ) {

        Column(modifier = Modifier.weight(1f)) {
            splitPresetName(rule.presetId)?.let { name ->
                Text(
                    stringResource(id = name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(KitSpace.xs))
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                verticalArrangement = Arrangement.spacedBy(KitSpace.s),
            ) {
                for (host in rule.hosts) {
                    RuleChip(text = host, matched = true)
                }
            }
        }

        Spacer(modifier = Modifier.width(KitSpace.s))

        StateChip(
            text = stringResource(id = splitModeChipText(rule.mode)),
            color = splitModeChipColor(rule.mode),
            highlighted = true
        )

    }
}

/** A preset row: its name and its values, tapped to add its bypass rule. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetRow(
    preset: SplitPresetUi,
    onClick: () -> Unit,
) {
    val name = splitPresetName(preset.presetId) ?: return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            tint = Green,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(KitSpace.s))
        Text(
            stringResource(id = name),
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary
        )
    }
}

/** The app's own name for a preset (the sdk's SplitPreset), or null. */
private fun splitPresetName(presetId: String): Int? = when (presetId) {
    Sdk.SplitPresetMicrosoftTeams -> R.string.split_rule_preset_microsoft_teams_calls
    Sdk.SplitPresetGoogleMeet -> R.string.split_rule_preset_google_meet_calls
    else -> null
}

/**
 * A rule's state chip for its mode (the sdk's SplitMode), in the activity
 * rows' words: a bypass is Local, a tunnel rule Remote
 */
private fun splitModeChipText(mode: String): Int = when (mode) {
    Sdk.SplitModeTunnel -> R.string.remote
    Sdk.SplitModePin -> R.string.pinned
    Sdk.SplitModeBlock -> R.string.blocked
    Sdk.SplitModeAllow -> R.string.allowed
    else -> R.string.local
}

private fun splitModeChipColor(mode: String): Color = when (mode) {
    Sdk.SplitModeBypass -> Green
    Sdk.SplitModeBlock -> Red
    Sdk.SplitModeTunnel, Sdk.SplitModePin -> BlueMedium
    else -> TextMuted
}

// A block-action row. Chips, in order: the exact hosts/ips an override matched
// (green), then the remaining hosts, each as itself (white outline), then a
// single "X IPs" pill for the remaining ips. The block/route state chips trail.
// A safety-ruled action adds a "Safety rule" chip with its detail, and "Route
// locally" when a local split rule can override it.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BlockActionRow(
    action: BlockActionUi,
    onClick: () -> Unit,
    onRouteLocal: () -> Unit,
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s),
        verticalAlignment = Alignment.Top
    ) {

        Column(
            modifier = Modifier.weight(1f)
        ) {

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                verticalArrangement = Arrangement.spacedBy(KitSpace.s),
            ) {
                // green: the exact hosts and ips that matched an override
                for (name in action.matchedHosts) {
                    RuleChip(text = name, matched = true)
                }
                for (ip in action.matchedIps) {
                    RuleChip(text = ip, matched = true)
                }
                // white: the rest of the hosts, each as itself
                for (name in action.hostBaseNames) {
                    RuleChip(text = name, matched = false)
                }
                // white: a single count pill for the rest of the ips
                if (0 < action.ipCount) {
                    IpsPill(count = action.ipCount)
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.xs))

            Row {
                Text(
                    relativeTime(action.timeMillis),
                    style = KitType.caption,
                    color = TextFaint
                )
                if (0 < action.byteCount) {
                    Spacer(modifier = Modifier.width(KitSpace.s))
                    Text(
                        formatByteCountCompact(action.byteCount),
                        style = KitType.caption,
                        color = TextFaint
                    )
                }
                // which exit(s) carry this cluster right now. One id is the
                // healthy shape; two on one row is a site split across
                // egress IPs, live
                for (exitId in action.exitShortIds) {
                    Spacer(modifier = Modifier.width(KitSpace.s))
                    Text(
                        stringResource(id = R.string.via_exit, exitId),
                        style = KitType.caption,
                        color = BlueMedium
                    )
                }
            }

            if (action.safetyRule) {
                // no spacer: the line is 48 dp tall to touch, its info icon
                // and "Route locally" (Touch_Targets)
                SafetyRuleLine(
                    offersRouteLocal = action.offersRouteLocal,
                    onRouteLocal = onRouteLocal,
                )
            }

        }

        Spacer(modifier = Modifier.width(KitSpace.s))

        Column(horizontalAlignment = Alignment.End) {
            StateChip(
                text = stringResource(id = if (action.block) R.string.blocked else R.string.allowed),
                color = if (action.block) Red else TextMuted,
                highlighted = action.hasBlockOverride
            )

            Spacer(modifier = Modifier.height(KitSpace.s))

            StateChip(
                text = stringResource(id = if (action.local) R.string.local else R.string.remote),
                color = if (action.local) Green else TextMuted,
                highlighted = action.hasRouteOverride
            )
        }

    }
}

// The "Safety rule" chip with its detail behind the info icon, then "Route
// locally" when offered.
@Composable
private fun SafetyRuleLine(
    offersRouteLocal: Boolean,
    onRouteLocal: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // the caution chip: the strong yellow in the dark theme, amber in the
        // light one, 4.7:1 on its tint where the olive was 2.9:1 (light theme
        // review, 2026-12-07)
        StateChip(
            text = stringResource(id = R.string.safety_rule),
            color = CautionChip,
            highlighted = false
        )

        InfoIconWithOverlay(
            contentDescription = stringResource(id = R.string.safety_rule)
        ) {
            Column {
                Text(
                    stringResource(id = R.string.safety_rule),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(KitSpace.s))
                Text(
                    stringResource(id = R.string.safety_rule_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = BlueLight
                )
            }
        }

        if (offersRouteLocal) {
            Text(
                stringResource(id = R.string.add_local_split_rule),
                style = KitType.caption,
                color = Green,
                modifier = Modifier
                    .clickable { onRouteLocal() }
                    // 48 dp to touch, the text in the middle (Touch_Targets)
                    .heightIn(min = 48.dp)
                    .wrapContentHeight()
            )
        }
    }
}

// A host/ip chip: a rounded outline box. matched reads green (an override hit it);
// otherwise a subtle white outline box.
@Composable
private fun RuleChip(text: String, matched: Boolean) {
    Text(
        text,
        style = KitType.caption,
        color = if (matched) Green else TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .border(
                width = 1.dp,
                color = if (matched) Green else TextPrimary.copy(alpha = 0.3f),
                shape = KitShape.small
            )
            .padding(horizontal = KitSpace.s, vertical = KitSpace.xs)
    )
}

// The single "X IPs" pill for the unmatched ips: a count, never the ips.
@Composable
private fun IpsPill(count: Int) {
    Text(
        pluralStringResource(id = R.plurals.ip_count, count = count, count),
        style = KitType.caption,
        color = TextMuted,
        modifier = Modifier
            .border(
                width = 1.dp,
                color = TextPrimary.copy(alpha = 0.3f),
                shape = CircleShape
            )
            .padding(horizontal = KitSpace.s, vertical = KitSpace.xs)
    )
}

@Composable
fun StateChip(
    text: String,
    color: Color,
    highlighted: Boolean,
) {
    Text(
        text,
        style = KitType.caption,
        color = if (highlighted) OnHueFill else color,
        modifier = Modifier
            .background(
                color = if (highlighted) color else color.copy(alpha = 0.14f),
                shape = KitShape.small
            )
            .padding(horizontal = KitSpace.s, vertical = KitSpace.xs)
    )
}

/** A typed value's check, the sdk's (ValidateSplitRuleHost). */
private data class SplitHostCheckUi(
    val normalized: String?,
    // the sdk's SplitHostError value, "" for none
    val error: String,
    val coveredBy: String,
    val note: String?,
) {
    val isAccepted: Boolean
        get() = normalized != null && error.isEmpty()
}

private fun checkSplitHost(raw: String, existing: List<String>): SplitHostCheckUi {
    val validation = Sdk.validateSplitRuleHost(raw, listToSdkStringList(existing))
    return SplitHostCheckUi(
        normalized = validation?.normalized?.takeIf { validation.accepted && it.isNotEmpty() },
        error = validation?.error ?: "",
        coveredBy = validation?.coveredBy ?: "",
        note = validation?.note?.takeIf { it.isNotEmpty() },
    )
}

/**
 * Create or edit a split rule: its mode (the sdk's editor modes, and an
 * existing rule's own mode), and the host values it holds. Opened from an
 * activity row, the row's quick actions come first.
 */
@Composable
private fun SplitRuleEditor(
    target: RuleEditorTarget,
    editorModes: List<String>,
    quickActions: SplitQuickActionsUi?,
    onQuickAction: (String) -> Unit,
    onCreate: (List<String>, String) -> Unit,
    onUpdate: (String, List<String>, String) -> Unit,
    onRemove: (String) -> Unit,
) {

    var selected by remember { mutableStateOf(target.selected) }
    var addedHosts by remember { mutableStateOf<List<String>>(emptyList()) }
    var newHost by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var mode by remember { mutableStateOf(target.mode) }
    val isEditing = target.ruleId != null
    // an existing rule keeps its own mode on offer (an allow rule, made from a
    // blocked connection, is not an editor mode)
    val modes = remember(editorModes, target.mode) {
        if (isEditing && target.mode !in editorModes) editorModes + target.mode else editorModes
    }

    val editableCandidates = remember(addedHosts, target.candidates) {
        addedHosts + target.candidates
    }

    // checked against the values the rule will hold, the selected ones: an
    // unselected candidate, such as an offered "*.<base>" choice, neither
    // covers a typed host nor makes it a duplicate
    val validation = remember(newHost.text, editableCandidates, selected) {
        checkSplitHost(newHost.text, editableCandidates.filter { it in selected })
    }

    // a value already listed is selected where it is
    val addTypedHost = {
        val host = validation.normalized
        if (host != null) {
            if (host !in editableCandidates) {
                addedHosts = listOf(host) + addedHosts
            }
            selected = selected + host
            newHost = TextFieldValue("")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(KitSpace.l)
    ) {

        Text(
            stringResource(id = if (isEditing) R.string.edit_split_rule else R.string.new_split_rule),
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary
        )

        if (quickActions != null && !isEditing) {
            Spacer(modifier = Modifier.height(KitSpace.s))
            QuickActionsRow(quickActions = quickActions, onQuickAction = onQuickAction)
        }

        Spacer(modifier = Modifier.height(KitSpace.s))

        for (option in modes) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = KitSpace.target)
                    .selectable(selected = mode == option, role = Role.RadioButton) { mode = option },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(id = splitModeTitle(option)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                    Text(
                        stringResource(id = splitModeDescription(option)),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
                KitChoiceMark(mode == option, Modifier.padding(start = KitSpace.m))
            }
        }

        Spacer(modifier = Modifier.height(KitSpace.s))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                URTextInput(
                    value = newHost,
                    onValueChange = { newHost = it },
                    onDone = { addTypedHost() },
                    placeholder = stringResource(id = R.string.split_rule_host_placeholder),
                    label = null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                )
            }

            Spacer(modifier = Modifier.width(KitSpace.s))

            Icon(
                Icons.Filled.Add,
                contentDescription = stringResource(id = R.string.add),
                tint = if (validation.isAccepted) Green else FaintMark,
                modifier = Modifier
                    .size(24.dp)
                    .clickable(enabled = validation.isAccepted) {
                        addTypedHost()
                    }
            )
        }

        val errorMessage = splitRuleHostErrorMessage(validation.error, validation.coveredBy)
        if (errorMessage != null) {
            Text(
                errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = Red,
                modifier = Modifier.padding(top = KitSpace.xs, bottom = KitSpace.xs)
            )
        } else if (validation.note != null) {
            Text(
                stringResource(id = R.string.saved_as, validation.note),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(top = KitSpace.xs, bottom = KitSpace.xs)
            )
        } else {
            Spacer(modifier = Modifier.height(KitSpace.s))
        }

        LazyColumn(
            modifier = Modifier.weight(1f, fill = false)
        ) {
            itemsIndexed(
                editableCandidates,
                key = { index, host ->
                    indexedLazyListKey("rule-candidate", index, host)
                }
            ) { _, host ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = KitSpace.target)
                        .toggleable(value = selected.contains(host), role = Role.Checkbox) { checked ->
                            selected = if (checked) selected + host else selected - host
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KitCheckBox(selected.contains(host), onCheckedChange = null, modifier = Modifier.padding(end = KitSpace.m))
                    Text(
                        host,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(KitSpace.l))

        URButton(
            onClick = {
                // a valid host still in the field is part of the rule: saving
                // without tapping + must not silently drop it
                val hosts = listOfNotNull(validation.normalized) +
                    editableCandidates.filter { selected.contains(it) }
                if (isEditing) {
                    onUpdate(target.ruleId!!, hosts, mode)
                } else {
                    onCreate(hosts, mode)
                }
            },
            enabled = mode in modes && (isEditing || selected.isNotEmpty() || validation.isAccepted)
        ) { buttonTextStyle ->
            Text(
                stringResource(id = if (isEditing) R.string.update else R.string.create),
                style = buttonTextStyle
            )
        }

        if (isEditing) {
            Spacer(modifier = Modifier.height(KitSpace.s))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                URTextButton(onClick = { onRemove(target.ruleId!!) }) {
                    Text(
                        stringResource(id = R.string.remove_rule),
                        color = TextDanger
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(KitSpace.l))

    }
}

/**
 * An activity row's quick actions (the sdk's QuickActionsFor): block or
 * allow, and bypass or tunnel. Each label names what a press leaves behind;
 * a filled button removes the rule in force.
 */
@Composable
private fun QuickActionsRow(
    quickActions: SplitQuickActionsUi,
    onQuickAction: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.s)
    ) {
        for ((kind, quickAction) in listOf(
            Sdk.SplitQuickKindBlock to quickActions.block,
            Sdk.SplitQuickKindRoute to quickActions.route,
        )) {
            URButton(
                onClick = { onQuickAction(kind) },
                style = if (quickAction.active) ButtonStyle.PRIMARY else ButtonStyle.SECONDARY,
                enabled = quickAction.enabled,
                modifier = Modifier.weight(1f),
            ) { buttonTextStyle ->
                Text(
                    stringResource(id = splitQuickLabel(quickAction.label)),
                    style = buttonTextStyle,
                    maxLines = 2,
                )
            }
        }
    }
}

/**
 * A quick action's words for its label (the sdk's SplitQuickLabel): what a
 * press leaves behind, so removing a block reads as allowing the host
 */
private fun splitQuickLabel(label: String): Int = when (label) {
    Sdk.SplitQuickLabelBlock, Sdk.SplitQuickLabelRemoveAllow -> R.string.adv_block_host
    Sdk.SplitQuickLabelAllow, Sdk.SplitQuickLabelRemoveBlock -> R.string.adv_allow_host
    Sdk.SplitQuickLabelTunnel, Sdk.SplitQuickLabelRemoveBypass -> R.string.adv_always_tunnel
    else -> R.string.adv_bypass_tunnel
}

/** The rule editor's title for a mode (the sdk's SplitMode). */
private fun splitModeTitle(mode: String): Int = when (mode) {
    Sdk.SplitModeTunnel -> R.string.include_app
    Sdk.SplitModePin -> R.string.split_rule_mode_pinned_title
    Sdk.SplitModeBlock -> R.string.split_rule_mode_block_title
    Sdk.SplitModeAllow -> R.string.allowed
    else -> R.string.add_local_split_rule
}

/** The rule editor's description of a mode. */
private fun splitModeDescription(mode: String): Int = when (mode) {
    Sdk.SplitModeTunnel -> R.string.split_rule_mode_included_description
    Sdk.SplitModePin -> R.string.split_rule_mode_pinned_description
    Sdk.SplitModeBlock -> R.string.split_rule_mode_block_description
    Sdk.SplitModeAllow -> R.string.split_rule_mode_allow_description
    else -> R.string.split_rule_mode_excluded_description
}

@Composable
private fun AddRuleRow(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = KitSpace.l, vertical = KitSpace.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            tint = if (enabled) Green else FaintMark,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(KitSpace.s))
        Text(
            text = stringResource(id = R.string.add_a_rule),
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) Green else FaintMark
        )
    }
}

/** The words for a typed value's refusal (the sdk's SplitHostError), or null. */
@Composable
private fun splitRuleHostErrorMessage(error: String, coveredBy: String): String? {
    return when (error) {
        Sdk.SplitHostErrorNotAscii -> stringResource(R.string.split_rule_error_not_ascii)
        Sdk.SplitHostErrorBadName -> stringResource(R.string.split_rule_error_bad_name)
        Sdk.SplitHostErrorBadWildcard -> stringResource(R.string.split_rule_error_bad_wildcard)
        Sdk.SplitHostErrorBadRange -> stringResource(R.string.split_rule_error_bad_range)
        Sdk.SplitHostErrorDuplicate -> stringResource(R.string.split_rule_error_duplicate)
        Sdk.SplitHostErrorCovered -> stringResource(R.string.split_rule_error_covered, coveredBy)
        else -> null
    }
}
