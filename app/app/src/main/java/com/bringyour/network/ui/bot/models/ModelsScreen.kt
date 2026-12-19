package com.bringyour.network.ui.bot.models

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.bot.attached.AttachedTask
import com.bringyour.network.ui.bot.exits.ModelExitChoice
import com.bringyour.network.ui.bot.exits.ModelExitsActions
import com.bringyour.network.ui.bot.exits.ModelExitsRow
import com.bringyour.network.ui.bot.exits.ModelExitsSheet
import com.bringyour.network.ui.bot.exits.ModelExitsUi
import com.bringyour.network.ui.bot.exits.modelExitProviders
import com.bringyour.network.ui.bot.exits.modelExitsActions
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.bot.review.DeliveryReviewModel
import com.bringyour.network.ui.bot.review.DeliveryReviewRow
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URSwitch
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.skeletonShimmer
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.util.Locale

/** What T4 lets the person do. */
internal interface ModelsActions {
    val picker: ModelPickerModel? get() = null
    val plans: (() -> Unit)? get() = null
    val googlePlans: (() -> Unit)? get() = null
    val attachedTask: ((String) -> Unit)? get() = null
    fun retry()
    fun setMode(mode: ModelsMode)
    fun choose(name: String)
    fun setEffort(effort: String)
    fun setTeeOnly(on: Boolean)
    fun setResidency(rule: ModelResidency)
    fun setSeller(name: String, on: Boolean)
    fun setCacheLonger(mode: String)
    fun editAllow()
    fun toggleAllow(name: String)
    fun saveAllow()
    fun cancelAllow()
    fun allowEvery()
    fun pull(name: String)
    fun askRemove(name: String)
    fun confirmRemove()
    fun cancelRemove()
    fun dismissFailure()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelsScreen(
    onBack: () -> Unit,
    viewModel: ModelsViewModel = hiltViewModel(),
    openPlans: (() -> Unit)? = null,
    settingsRequested: Boolean = false,
    initialTask: String = "",
    taskChanged: (String) -> Unit = {},
    program: ModelPickerProgram? = null,
    onProgramSaved: () -> Unit = onBack,
    onModelChosen: ((String) -> Unit)? = null,
    openGoogle: (() -> Unit)? = null,
) {
    val selectionOnly = onModelChosen != null
    // An offer stays in this composition, scoped to the exact visible owner. Never save it as a route or a pick.
    val review = remember(viewModel, program, selectionOnly) { mutableStateOf<Pair<Long, String>?>(null) }
    val chosen = rememberUpdatedState(onModelChosen)
    val saved = rememberUpdatedState(onProgramSaved)
    LifecycleResumeEffect(viewModel, program, selectionOnly) {
        val choose: ((String) -> Unit)? = if (selectionOnly) ({ name -> chosen.value?.invoke(name) }) else null
        viewModel.model.picker.target(program, choose) { saved.value() }
        viewModel.setVisible(true)
        onPauseOrDispose {
            review.value = null
            viewModel.setVisible(false)
            viewModel.model.picker.detach()
        }
    }
    val model = viewModel.model
    if (model.picker.ui.program != program || model.picker.ui.selectionOnly != selectionOnly) return
    val exits = viewModel.exits
    val settingsPending = rememberSaveable { mutableStateOf(settingsRequested) }
    val taskPending = rememberSaveable { mutableStateOf(true) }
    val listing = model.picker.ui.listing
    LaunchedEffect(listing, taskPending.value) {
        if (listing != null) {
            if (taskPending.value) {
                taskPending.value = false
                ModelTask.entries.firstOrNull { it.id == initialTask }?.let { model.picker.task(it) }
            }
            if (model.picker.ui.personal) taskChanged(model.picker.ui.task.id)
        }
    }
    LaunchedEffect(listing, settingsPending.value) {
        if (settingsPending.value && listing != null) {
            model.picker.settings(true)
            settingsPending.value = false
        }
    }
    val generation = model.picker.generation
    val onAttachedTask: ((String) -> Unit)? =
        if (model.picker.ui.personal && !settingsRequested) ({ id -> review.value = generation to id }) else null
    val actions = modelsActions(model, openPlans, onAttachedTask, openGoogle.takeIf { model.ui.host == null })
    ModelsFrame(model.ui, actions, model::choosable, onBack, exits.ui, modelExitsActions(exits), exits::choosable, delivery = viewModel.delivery)
    val current = review.value
    if (current != null) {
        if (generation == current.first && onAttachedTask != null && model.ui.host == null) {
            AttachedTask(current.second) { review.value = null }
        } else {
            LaunchedEffect(current) { review.value = null }
        }
    }
}

/** T4 in its frame, the top bar with Back over the body, drawn from state alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelsFrame(
    ui: ModelsUi,
    actions: ModelsActions,
    choosable: (ModelEntry) -> Boolean,
    onBack: () -> Unit,
    // T24's sheet, opened from the Leaves from row; none where the frame is drawn without it
    exits: ModelExitsUi = ModelExitsUi(),
    exitsActions: ModelExitsActions? = null,
    exitChoosable: (ModelExitChoice) -> Boolean = { false },
    delivery: DeliveryReviewModel? = null,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(id = R.string.models_title), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        ModelsContent(ui, actions, choosable, Modifier.padding(padding), exitsActions, delivery)
    }
    val settings = (ui.settings as? ModelsPart.Ready)?.value
    val catalog = (ui.catalog as? ModelsPart.Ready)?.value
    if (actions.picker?.ui?.personal != false && exitsActions != null && settings != null && catalog != null) {
        ModelsExitsSheetOf(exits, settings, catalog, exitsActions, exitChoosable)
    }
}

/** T24's sheet over the models key's ways and the catalog's remote providers. */
@Composable
private fun ModelsExitsSheetOf(
    exits: ModelExitsUi,
    settings: ModelsSettings,
    catalog: ModelsCatalog,
    actions: ModelExitsActions,
    choosable: (ModelExitChoice) -> Boolean,
) {
    ModelExitsSheet(exits, settings.egress, modelExitProviders(catalog.entries), actions, choosable)
}

/** The screen's actions, the state machine's. */
internal fun modelsActions(
    model: ModelsScreenModel,
    openPlans: (() -> Unit)? = null,
    onAttachedTask: ((String) -> Unit)? = null,
    openGoogle: (() -> Unit)? = null,
): ModelsActions = object : ModelsActions {
    override val plans = openPlans
    override val googlePlans = openGoogle
    override val attachedTask = onAttachedTask
    override val picker = model.picker
    override fun retry() = model.retry()
    override fun setMode(mode: ModelsMode) = model.setMode(mode)
    override fun choose(name: String) = model.choose(name)
    override fun setEffort(effort: String) = model.setEffort(effort)
    override fun setTeeOnly(on: Boolean) = model.setTeeOnly(on)
    override fun setResidency(rule: ModelResidency) = model.setResidency(rule)
    override fun setSeller(name: String, on: Boolean) = model.setSeller(name, on)
    override fun setCacheLonger(mode: String) = model.setCacheLonger(mode)
    override fun editAllow() = model.editAllow()
    override fun toggleAllow(name: String) = model.toggleAllow(name)
    override fun saveAllow() = model.saveAllow()
    override fun cancelAllow() = model.cancelAllow()
    override fun allowEvery() = model.allowEvery()
    override fun pull(name: String) = model.pull(name)
    override fun askRemove(name: String) = model.askRemove(name)
    override fun confirmRemove() = model.confirmRemove()
    override fun cancelRemove() = model.cancelRemove()
    override fun dismissFailure() = model.dismissFailure()
}

/** T4's body over ui, drawn from state alone. */
@Composable
internal fun ModelsContent(
    ui: ModelsUi,
    actions: ModelsActions,
    choosable: (ModelEntry) -> Boolean,
    modifier: Modifier = Modifier,
    exitsActions: ModelExitsActions? = null,
    delivery: DeliveryReviewModel? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        modifier = modifier
            .tabletReadableColumn()
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val host = ui.host
        if (host != null) {
            val words = sidecarStateWords(host)
            Text(stringResource(id = words.lineId))
            if (words.message.isNotBlank()) Text(words.message)
            if (!sidecarSurfaceShows(host)) return@Column
        }
        val catalog = (ui.catalog as? ModelsPart.Ready)?.value
        com.bringyour.network.ui.bot.balance.ComputeModelCache(catalog?.cacheShares.orEmpty())
        val settings = (ui.settings as? ModelsPart.Ready)?.value
        if (ui.catalog is ModelsPart.Failed || ui.settings is ModelsPart.Failed) {
            Text(stringResource(id = R.string.sidecar_state_unavailable), style = MaterialTheme.typography.bodyMedium)
            URButton(onClick = actions::retry) { style -> Text(stringResource(id = R.string.try_again), style = style) }
        }
        if (catalog == null || settings == null) {
            if (ui.catalog == ModelsPart.Loading || ui.settings == ModelsPart.Loading) {
                repeat(3) {
                    Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(10.dp)).background(MainBorderBase).skeletonShimmer())
                }
            }
            return@Column
        }
        ui.failed?.let { act -> ModelsFailure(act, ui.pulls, actions) }
        if (settings.unreadable) {
            Text(stringResource(id = R.string.models_unreadable), style = MaterialTheme.typography.bodySmall, color = Amber)
        }
        if (host == null && !settings.unreadable) {
            actions.picker?.let {
                ModelPickerContent(
                    it, catalog, actions.plans, settings, actions.attachedTask.takeUnless { ui.changing },
                    actions.googlePlans.takeUnless { ui.changing },
                )
            }
        }
        if (actions.picker?.ui?.personal == false) return@Column
        ModelsTeeOnly(settings, ui.changing, actions)
        ModelsPlacement(catalog, settings, ui.changing, actions, locale)
        if (host == null && delivery != null && !settings.unreadable) {
            val allowed = catalog.entries.filter { entry ->
                entry.signed && entry.unavailable.isEmpty() && choosable(entry)
            }.flatMap { it.names }
            DeliveryReviewRow(delivery, allowed)
        }
        ModelsAllow(catalog, settings, ui, actions)
        // T24: where remote calls leave, for every remote model or one provider
        if (exitsActions != null && ui.mode != ModelsMode.LOCAL) {
            ModelExitsRow(settings.egress, enabled = !ui.changing, onOpen = exitsActions::open)
        }
        ModelsModes(ui.mode, actions)
        modelsEntryOf(catalog.entries, settings.defaultModel)?.takeIf { it.efforts.size > 1 }?.let { entry ->
            ModelsEffort(entry, settings.defaultModel, ui.changing, actions)
        }
        val sections = modelsSections(catalog.entries, ui.mode)
        sections.forEach { (kind, entries) ->
            if (kind == ModelKind.PLAN) {
                // a plan's models, under "Your ChatGPT plan" or "Your Grok plan", with no price (§30.7)
                ModelsSectionHeading(stringResource(id = R.string.models_section_plan, modelsPlanName(entries.first().provider)))
            } else {
                ModelsSectionHeading(
                    stringResource(
                        id = when (kind) {
                            ModelKind.LOCAL -> R.string.models_section_local
                            ModelKind.TEE -> R.string.models_section_tee
                            else -> R.string.models_section_direct
                        },
                    ),
                )
            }
            entries.forEach { entry ->
                ModelRow(entry, catalog, settings, ui, choosable(entry), actions, locale)
            }
        }
        if (ui.mode == ModelsMode.ALL || ui.mode == ModelsMode.LOCAL) {
            catalog.localUnavailable.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
        if (ui.mode != ModelsMode.LOCAL) {
            catalog.remoteUnavailable.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
        if (sections.isEmpty()) {
            Text(stringResource(id = R.string.bot_run_models_empty), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        // The search row awaits its separate listing (AN-15).
        if (ui.mode == ModelsMode.ALL || ui.mode == ModelsMode.DIRECT) {
            ModelsComing(R.string.compute_service_web_search, R.string.models_web_search_coming)
        }
    }
    ui.confirmRemove?.let { name -> ModelsRemoveDialog(name, catalog = (ui.catalog as? ModelsPart.Ready)?.value, actions) }
}

@Composable
private fun ModelsFailure(act: ModelsAct, pulls: Map<String, ModelPull>, actions: ModelsActions) {
    val line = when (act) {
        ModelsAct.PULL -> R.string.models_pull_failed
        ModelsAct.REMOVE -> R.string.models_remove_failed
        else -> R.string.models_change_failed
    }
    Row(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(id = line), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Amber)
        TextButton(onClick = actions::dismissFailure) { Text(stringResource(id = R.string.close)) }
    }
}

@Composable
private fun ModelsTeeOnly(settings: ModelsSettings, changing: Boolean, actions: ModelsActions) {
    Surface(shape = RoundedCornerShape(12.dp), color = MainTintedBackgroundBase, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(id = R.string.models_tee_only), style = MaterialTheme.typography.titleSmall, color = TextOnBackground)
                if (settings.readRule == ModelsReadRule.TEAM) {
                    Text(stringResource(id = R.string.models_team_tee_floor), style = MaterialTheme.typography.bodySmall, color = TextOnBackground)
                }
                val scopeResId = if (settings.readRule != null) R.string.models_tee_only_scope else R.string.models_tee_only_line
                Text(stringResource(id = scopeResId), style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            URSwitch(checked = settings.teeOnly, enabled = !changing) { actions.setTeeOnly(!settings.teeOnly) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelsAllow(catalog: ModelsCatalog, settings: ModelsSettings, ui: ModelsUi, actions: ModelsActions) {
    val editing = ui.allowEdit
    Surface(shape = RoundedCornerShape(12.dp), color = MainTintedBackgroundBase, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(id = R.string.models_allow), style = MaterialTheme.typography.titleSmall, color = TextOnBackground)
                    val allowed = catalog.entries.count { modelsAllowed(it, settings.allow) }
                    Text(
                        when {
                            modelsAllowEvery(settings.allow) -> stringResource(id = R.string.models_allow_every)
                            allowed == 0 -> stringResource(id = R.string.models_allow_none)
                            else -> pluralStringResource(R.plurals.models_allow_some, allowed, allowed)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                if (editing == null) {
                    TextButton(onClick = actions::editAllow, enabled = !ui.changing) { Text(stringResource(id = R.string.change)) }
                }
            }
            if (editing != null) {
                Text(stringResource(id = R.string.models_allow_line), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                // the key holds so many names: past them the network refuses the list whole and keeps the old one
                ui.allowOver?.let { over ->
                    Text(
                        pluralStringResource(R.plurals.models_allow_too_many, over.count, over.count, over.maxCount),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodySmall,
                        color = Amber,
                    )
                }
                // Save fills its line (URButton's primary style): beside it the others had no width left, so they wrap below
                URButton(onClick = actions::saveAllow, enabled = !ui.changing && ui.allowOver == null, isProcessing = ui.changing) { style ->
                    Text(stringResource(id = R.string.save), style = style)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = actions::allowEvery, enabled = !ui.changing) {
                        Text(stringResource(id = R.string.models_allow_every_action))
                    }
                    TextButton(onClick = actions::cancelAllow, enabled = !ui.changing) { Text(stringResource(id = R.string.cancel)) }
                }
            }
        }
    }
}

@Composable
private fun ModelsModes(mode: ModelsMode, actions: ModelsActions) {
    val modes = listOf(
        ModelsMode.ALL to R.string.models_mode_all,
        ModelsMode.LOCAL to R.string.models_mode_local,
        ModelsMode.TEE to R.string.models_mode_tee,
        ModelsMode.DIRECT to R.string.models_mode_direct,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, (shown, label) ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                onClick = { actions.setMode(shown) },
                selected = mode == shown,
                label = { Text(stringResource(id = label), maxLines = 1) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelsEffort(entry: ModelEntry, defaultModel: String, changing: Boolean, actions: ModelsActions) {
    val current = modelsEffortOf(entry, defaultModel)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(id = R.string.models_effort), style = MaterialTheme.typography.titleSmall, color = TextOnBackground)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            entry.efforts.forEach { effort ->
                FilterChip(
                    selected = effort == current,
                    onClick = { actions.setEffort(effort) },
                    enabled = !changing,
                    label = { Text(effort) },
                )
            }
        }
    }
}

@Composable
private fun ModelsSectionHeading(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = TextMuted,
    )
}

@Composable
private fun ModelRow(
    entry: ModelEntry,
    catalog: ModelsCatalog,
    settings: ModelsSettings,
    ui: ModelsUi,
    choosable: Boolean,
    actions: ModelsActions,
    locale: Locale,
) {
    val isDefault = modelsEntryOf(listOf(entry), settings.defaultModel) != null
    val editing = ui.allowEdit
    val allowed = modelsAllowed(entry, settings.allow)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isDefault) MainTintedBackgroundBase else Color.Transparent)
            .border(1.dp, if (isDefault) BlueMedium else MainBorderBase, RoundedCornerShape(10.dp))
            .then(
                when {
                    editing != null -> Modifier.clickable(role = Role.Checkbox, enabled = !ui.changing) { actions.toggleAllow(entry.name) }
                    choosable && !isDefault -> Modifier.clickable(role = Role.Button, enabled = !ui.changing) { actions.choose(entry.name) }
                    else -> Modifier
                },
            )
            .semantics { if (isDefault) selected = true }
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (editing != null) {
                Checkbox(checked = entry.name in editing, onCheckedChange = null)
            }
            Text(
                modelsShownName(entry),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = TextOnBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (isDefault) {
                Text(stringResource(id = R.string.models_default), style = MaterialTheme.typography.labelSmall, color = BlueMedium)
            } else if (entry.name == catalog.recommended) {
                Text(stringResource(id = R.string.models_recommended), style = MaterialTheme.typography.labelSmall, color = Pink)
            }
        }
        val badge = when {
            entry.kind == ModelKind.LOCAL -> R.string.bot_run_badge_local
            entry.label == "AP" -> R.string.bot_run_badge_provider
            entry.label == "A1" || entry.label == "A2" -> R.string.bot_run_badge_tee
            else -> R.string.bot_run_badge_none
        }
        Text(
            listOf(entry.provider, stringResource(id = badge)).filter { it.isNotEmpty() }.joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
        )
        if (entry.kind == ModelKind.TEE) {
            Text(
                entry.holderLine.ifEmpty { stringResource(id = R.string.models_holder) },
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
        entry.remote?.takeIf { entry.kind != ModelKind.PLAN }?.let { prices ->
            Text(
                stringResource(
                    id = R.string.models_price,
                    modelsPrice(prices.inputNanoUsdPerMillion, locale),
                    modelsPrice(prices.outputNanoUsdPerMillion, locale),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            if (prices.servingCodeUnmeasured) {
                Text(stringResource(id = R.string.models_serving_unmeasured), style = MaterialTheme.typography.labelSmall, color = Amber)
            }
        }
        entry.local?.let { local -> ModelLocalLines(entry, local, ui, actions, locale) }
        if (entry.unavailable.isNotEmpty()) {
            Text(entry.unavailable, style = MaterialTheme.typography.labelSmall, color = Amber)
        } else if (!allowed || settings.teeOnly && !modelsTeeOnlyAllows(entry)) {
            Text(stringResource(id = R.string.models_not_allowed), style = MaterialTheme.typography.labelSmall, color = Amber)
        }
        if (!entry.signed) {
            Text(stringResource(id = R.string.models_unsigned), style = MaterialTheme.typography.labelSmall, color = Amber)
        }
        if (entry.disclosureLine.isNotEmpty()) {
            Text(entry.disclosureLine, style = MaterialTheme.typography.labelSmall, color = TextFaint)
        }
    }
}

@Composable
private fun ModelLocalLines(entry: ModelEntry, local: ModelLocal, ui: ModelsUi, actions: ModelsActions, locale: Locale) {
    val facts = listOfNotNull(
        local.byteCount.takeIf { it > 0 }?.let { modelsSize(it, locale) },
        modelsFastestRate(local)?.let { rate ->
            val perSecond = modelsTokensPerSecond(rate)
            pluralStringResource(R.plurals.models_speed, perSecond.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), perSecond, rate.device)
        },
    )
    if (facts.isNotEmpty()) {
        Text(facts.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
    val pull = ui.pulls[entry.name]
    val running = pull?.state == ModelPullState.RUNNING
    if (running) {
        val percent = modelsPullPercent(pull)
        Text(
            if (percent == null) stringResource(id = R.string.models_downloading) else stringResource(id = R.string.models_downloading_percent, percent),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.labelSmall,
            color = TextOnBackground,
        )
        if (percent == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(4.dp), color = BlueMedium, trackColor = MainBorderBase)
        } else {
            LinearProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = BlueMedium,
                trackColor = MainBorderBase,
            )
        }
        return
    }
    if (pull?.state == ModelPullState.FAILED) {
        Text(stringResource(id = modelsPullError(pull.errorCode)), style = MaterialTheme.typography.labelSmall, color = Red)
    }
    val removing = entry.name in ui.removing
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        when (local.state) {
            ModelFileState.WHOLE -> Text(stringResource(id = R.string.models_downloaded), style = MaterialTheme.typography.labelSmall, color = TextMuted)
            ModelFileState.PART -> Text(stringResource(id = R.string.models_part), style = MaterialTheme.typography.labelSmall, color = TextMuted)
            ModelFileState.ABSENT -> Unit
        }
        if (local.state != ModelFileState.WHOLE && entry.unavailable.isEmpty()) {
            OutlinedButton(onClick = { actions.pull(entry.name) }, enabled = !removing, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(id = if (local.state == ModelFileState.PART) R.string.models_pull_resume else R.string.models_pull))
            }
        }
        if (local.state != ModelFileState.ABSENT) {
            TextButton(onClick = { actions.askRemove(entry.name) }, enabled = !removing) { Text(stringResource(id = R.string.remove)) }
        }
    }
}

/** The words for a pull's failure (CO-49). */
internal fun modelsPullError(code: String): Int = when (code) {
    "download_corrupt" -> R.string.models_pull_corrupt
    "download_unavailable" -> R.string.models_pull_unavailable
    "download_no_space" -> R.string.models_pull_no_space
    "model_refused" -> R.string.models_pull_refused
    else -> R.string.models_pull_failed
}

@Composable
private fun ModelsComing(title: Int, line: Int) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MainBorderBase, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(id = title), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
        Text(stringResource(id = R.string.coming_soon), style = MaterialTheme.typography.labelSmall, color = Pink)
        Text(stringResource(id = line), style = MaterialTheme.typography.labelSmall, color = TextFaint)
    }
}

@Composable
private fun ModelsRemoveDialog(name: String, catalog: ModelsCatalog?, actions: ModelsActions) {
    val entry = catalog?.let { modelsEntryOf(it.entries, name) }
    FoldSafeAlertDialog(
        onDismissRequest = actions::cancelRemove,
        title = { Text(stringResource(id = R.string.models_remove_title, entry?.let(::modelsShownName) ?: name)) },
        text = { Text(stringResource(id = R.string.models_remove_line)) },
        confirmButton = { TextButton(onClick = actions::confirmRemove) { Text(stringResource(id = R.string.remove), color = Red) } },
        dismissButton = { TextButton(onClick = actions::cancelRemove) { Text(stringResource(id = R.string.cancel)) } },
    )
}
