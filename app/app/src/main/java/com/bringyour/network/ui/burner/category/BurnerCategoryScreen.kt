package com.bringyour.network.ui.burner.category

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.burner.BurnerCategory
import com.bringyour.network.ui.burner.BurnerCategoryState
import com.bringyour.network.ui.burner.BurnerCentered
import com.bringyour.network.ui.burner.BurnerCountPill
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerHostLines
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.BurnerSdkMessage
import com.bringyour.network.ui.burner.BurnerSite
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.burnerSiteName
import com.bringyour.network.ui.burner.rememberBurnerCopier
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import java.text.DateFormat
import java.util.Date
import java.util.WeakHashMap

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerCategoryScreen(
    place: CategoryPlace,
    viewModel: BurnerCategoryViewModel,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit,
) {
    val model = viewModel.model
    val ui = model.ui
    val copiedMillis = viewModel.settings.home.copiedShownMillis
    val leave = {
        model.hide()
        onBack()
    }
    LifecycleResumeEffect(viewModel, place) {
        model.show(place)
        onPauseOrDispose { model.hide() }
    }
    CategorySecureWindow()
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (place) {
                            CategoryPlace.New -> stringResource(id = R.string.burner_new_category)
                            is CategoryPlace.Detail -> ui.category?.let(::categoryTitle)
                                ?: stringResource(id = R.string.burner_category)
                            is CategoryPlace.Login -> stringResource(
                                id = if (place.entryId.isEmpty()) R.string.burner_category_add_site
                                else R.string.burner_category_edit_login,
                            )
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding()) {
            val failure = ui.failure
            val finished = ui.created != null || (place is CategoryPlace.Login && ui.answer is SidecarAnswer.Done)
            when {
                !sidecarSurfaceShows(ui.host) -> BurnerHostLines(sidecarStateWords(ui.host))
                ui.loading && !finished -> BurnerCentered { CircularProgressIndicator() }
                failure != null && !finished -> BurnerCentered {
                    CategoryFailure(failure)
                    TextButton(onClick = model::retry) { Text(stringResource(id = R.string.retry)) }
                }
                !ui.ready && !finished && ui.category == null -> BurnerHostLines(sidecarStateWords(ui.host))
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (ui.host is SidecarHostState.Offline) {
                        item {
                            val words = sidecarStateWords(ui.host)
                            Text(stringResource(id = words.lineId), color = TextMuted)
                        }
                    }
                    when (place) {
                        CategoryPlace.New -> categoryNew(ui, model, copiedMillis, open)
                        is CategoryPlace.Detail -> categoryDetail(ui, model, copiedMillis, open)
                        is CategoryPlace.Login -> item {
                            CategoryLoginForm(place, ui, model, leave)
                        }
                    }
                }
            }
        }
    }
    if (ui.confirmingBurn) {
        FoldSafeAlertDialog(
            onDismissRequest = model::dismissBurn,
            title = { Text(stringResource(id = R.string.burner_category_burn)) },
            text = { Text(stringResource(id = R.string.burner_category_burn_line)) },
            confirmButton = {
                TextButton(onClick = model::burn) {
                    Text(stringResource(id = R.string.burner_category_burn), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = model::dismissBurn) { Text(stringResource(id = R.string.cancel)) }
            },
        )
    }
}

private fun LazyListScope.categoryDetail(
    ui: CategoryUi,
    model: BurnerCategoryScreenModel<*>,
    copiedMillis: Long,
    open: (BurnerRoute) -> Unit,
) {
    val category = ui.category
    if (category == null) {
        item { Text(stringResource(id = R.string.burner_category_unavailable)) }
        return
    }
    val active = category.state == BurnerCategoryState.LIVE || category.state == BurnerCategoryState.PAUSED
    item {
        CategoryCard {
            val addresses = category.addresses.filter(String::isNotBlank).distinct()
            if (addresses.isEmpty() && category.domain.isNotBlank()) {
                Text(burnerLine(category.domain), color = TextMuted)
            }
            for (address in addresses) {
                CategoryCopyRow(address, R.string.burner_address_label, copiedMillis)
            }
            if (category.createdMillis > 0) {
                Text(DateFormat.getDateInstance().format(Date(category.createdMillis)), color = TextMuted)
            }
            when (category.state) {
                BurnerCategoryState.PAUSED -> Text(stringResource(id = R.string.burner_paused), color = TextMuted)
                BurnerCategoryState.BURNED -> Text(stringResource(id = R.string.burner_category_burned), color = TextMuted)
                else -> Unit
            }
            CategoryComing(R.string.burner_category_rotate_address)
        }
    }
    item { CategoryComing(R.string.burner_category_notes) }
    item {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(id = R.plurals.burner_sites, count = category.sites.size, category.sites.size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (active && category.addresses.any(String::isNotBlank) && ui.vaultFailure == null) {
                TextButton(onClick = { open(BurnerRoute.CategoryLogin(category.label)) }, enabled = ui.ready && !ui.busy) {
                    Text(stringResource(id = R.string.burner_category_add_site))
                }
            }
        }
        ui.vaultFailure?.let { CategoryFailure(it) }
    }
    itemsIndexed(category.sites, key = { index, site -> "site:${site.entryId}:$index" }) { _, site ->
        CategorySiteCard(category, site, ui, model, copiedMillis, open)
    }
    item {
        Surface(
            onClick = { open(BurnerRoute.CategoryInbox(category.label)) },
            shape = MaterialTheme.shapes.medium,
            color = MainTintedBackgroundBase,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.burner_folder_inbox),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                ui.preview?.unread?.let { BurnerCountPill(it) }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextFaint)
            }
        }
    }
    items(ui.preview?.latest.orEmpty(), key = { it.id }) { row ->
        val unread = stringResource(id = R.string.burner_unread_mark)
        Surface(
            onClick = { open(BurnerRoute.Message(row.id)) },
            modifier = if (row.unread) Modifier.semantics { stateDescription = unread } else Modifier,
            shape = MaterialTheme.shapes.medium,
            color = MainTintedBackgroundBase,
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    row.sender.ifEmpty { stringResource(id = R.string.burner_no_sender) },
                    fontWeight = if (row.unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    row.subject.ifEmpty { stringResource(id = R.string.burner_no_subject) },
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (active) {
        item {
            CategoryCard {
                val paused = category.state == BurnerCategoryState.PAUSED
                TextButton(onClick = { model.togglePause(category.state) }, enabled = ui.ready && !ui.busy) {
                    Text(stringResource(id = if (paused) R.string.burner_category_resume else R.string.burner_category_pause))
                }
                if (!paused) {
                    Text(stringResource(id = R.string.burner_category_pause_line), color = TextMuted)
                }
                TextButton(onClick = model::askBurn, enabled = ui.ready && !ui.busy) {
                    Text(stringResource(id = R.string.burner_category_burn), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    item { CategoryAnswer(ui.answer, ui.busy) }
}

@Composable
private fun CategorySiteCard(
    category: BurnerCategory,
    site: BurnerSite,
    ui: CategoryUi,
    model: BurnerCategoryScreenModel<*>,
    copiedMillis: Long,
    open: (BurnerRoute) -> Unit,
) {
    val siteName = burnerLine(burnerSiteName(site).ifEmpty { site.address })
    CategoryCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    siteName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (site.username.isNotEmpty()) Text(burnerLine(site.username), color = TextMuted)
                if (site.burned || category.state == BurnerCategoryState.BURNED) {
                    Text(stringResource(id = R.string.burner_category_burned), color = TextMuted)
                }
            }
            if (site.entryId.isNotEmpty() && ui.vaultFailure == null) {
                TextButton(
                    onClick = { open(BurnerRoute.CategoryLogin(category.label, site.entryId)) },
                    enabled = ui.ready && !ui.busy,
                ) {
                    CategoryActionText(stringResource(id = R.string.burner_category_edit_login), site = siteName)
                }
            }
        }
        if (site.entryId.isNotEmpty()) {
            if (site.hasPassword) {
                CategoryReveal(site, CategoryField.PASSWORD, R.string.password_label, ui, model, copiedMillis)
                CategoryComing(R.string.burner_category_rotate_password)
            }
            if (site.hasCode && !site.burned && category.state != BurnerCategoryState.BURNED) {
                CategoryReveal(site, CategoryField.CODE, R.string.burner_code, ui, model, copiedMillis)
            }
            if (site.hasNotes) {
                CategoryReveal(site, CategoryField.NOTES, R.string.burner_notes, ui, model, copiedMillis)
            }
            CategoryComing(R.string.burner_category_passkey)
        }
    }
}

@Composable
private fun CategoryReveal(
    site: BurnerSite,
    field: CategoryField,
    labelId: Int,
    ui: CategoryUi,
    model: BurnerCategoryScreenModel<*>,
    copiedMillis: Long,
) {
    val selected = ui.selected == CategorySelection(site.entryId, field)
    val value = ui.secret?.takeIf { selected }
    val siteName = burnerLine(burnerSiteName(site).ifEmpty { site.address })
    val label = stringResource(id = labelId)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            val action = when {
                selected && ui.secretFailure != null -> R.string.retry
                selected -> R.string.bittensor_key_hide
                else -> R.string.burner_category_show
            }
            TextButton(
                onClick = { model.reveal(site.entryId, field) },
                enabled = ui.ready && !ui.busy && ui.vaultFailure == null,
            ) {
                CategoryActionText(stringResource(id = action), field = label, site = siteName)
            }
        }
        when {
            !selected -> Unit
            ui.secretLoading -> CircularProgressIndicator()
            ui.secretFailure != null -> CategoryFailure(ui.secretFailure)
            value != null && value.text.isNotEmpty() -> CategoryCopyRow(
                value.text,
                labelId,
                copiedMillis,
                canCopy = { model.mayCopy(value) },
                monospace = field != CategoryField.NOTES,
                site = siteName,
            )
            else -> Text(stringResource(id = R.string.burner_category_secret_unavailable), color = TextMuted)
        }
    }
}

private fun LazyListScope.categoryNew(
    ui: CategoryUi,
    model: BurnerCategoryScreenModel<*>,
    copiedMillis: Long,
    open: (BurnerRoute) -> Unit,
) {
    val created = ui.created
    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (created == null) {
                Text(stringResource(id = R.string.burner_coming_new_category_line), color = TextMuted)
                CategoryInput(
                    stringResource(id = R.string.burner_category_site), ui.creationSite, model::editCreationSite,
                    enabled = ui.ready && !ui.busy,
                )
                if (ui.coverageCopy.isNotBlank()) BurnerSdkMessage(ui.coverageCopy)
                ui.vaultFailure?.let { CategoryFailure(it) }
                Button(onClick = model::create, enabled = ui.canCreate) {
                    Text(stringResource(id = if (ui.answer is SidecarAnswer.ApprovalPending) R.string.retry else R.string.create))
                }
            } else {
                Text(stringResource(id = R.string.burner_category_created), style = MaterialTheme.typography.titleMedium)
                CategoryCopyRow(created.address, R.string.burner_address_label, copiedMillis)
                if (created.coverageCopy.isNotBlank()) BurnerSdkMessage(created.coverageCopy)
                if (created.noVaultEntry) {
                    Text(stringResource(id = R.string.burner_category_partial), color = TextMuted)
                    Button(onClick = model::create, enabled = ui.canCreate) { Text(stringResource(id = R.string.retry)) }
                }
                TextButton(onClick = { open(BurnerRoute.Category(created.label)) }) {
                    Text(stringResource(id = R.string.burner_category_open))
                }
            }
            CategoryAnswer(ui.answer, ui.busy)
        }
    }
    val reusable = ui.categories.filter {
        (it.state == BurnerCategoryState.LIVE || it.state == BurnerCategoryState.PAUSED) &&
            it.addresses.any(String::isNotBlank)
    }
    if (created == null && reusable.isNotEmpty() && ui.vaultFailure == null) {
        item {
            Text(
                stringResource(id = R.string.burner_category_use_existing),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
        }
        items(reusable, key = { it.label }) { category ->
            Surface(
                onClick = { open(BurnerRoute.CategoryLogin(category.label)) },
                enabled = ui.ready && !ui.busy,
                shape = MaterialTheme.shapes.medium,
                color = MainTintedBackgroundBase,
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(categoryTitle(category), style = MaterialTheme.typography.titleMedium)
                    category.addresses.firstOrNull()?.let { Text(burnerLine(it), color = TextMuted) }
                }
            }
        }
    }
}

@Composable
private fun CategoryLoginForm(
    place: CategoryPlace.Login,
    ui: CategoryUi,
    model: BurnerCategoryScreenModel<*>,
    leave: () -> Unit,
) {
    val category = ui.category
    val draft = ui.draft
    if (ui.answer is SidecarAnswer.Done) {
        Button(onClick = leave) { Text(stringResource(id = R.string.done)) }
        return
    }
    val vaultFailure = ui.vaultFailure
    if (vaultFailure != null) {
        CategoryFailure(vaultFailure)
        TextButton(onClick = model::retry) { Text(stringResource(id = R.string.retry)) }
        return
    }
    if (draft == null || category == null) {
        Text(stringResource(id = R.string.burner_category_login_unavailable), color = TextMuted)
        return
    }
    val adding = place.entryId.isEmpty()
    val editing = ui.ready && !ui.busy
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (adding) {
            Text(categoryTitle(category), style = MaterialTheme.typography.titleMedium)
            val addresses = category.addresses.filter(String::isNotBlank).distinct()
            if (addresses.size == 1) {
                Text(burnerLine(addresses.single()), color = TextMuted)
            } else {
                Text(stringResource(id = R.string.burner_choose_from))
                for (address in addresses) {
                    FilterChip(
                        selected = draft.address == address,
                        onClick = { model.editDraft { it.copy(address = address) } },
                        label = { Text(burnerLine(address)) },
                        enabled = editing,
                    )
                }
            }
            CategoryInput(
                stringResource(id = R.string.burner_category_site), draft.site,
                { value -> model.editDraft { it.copy(site = value) } },
                enabled = editing,
            )
        } else if (draft.site.isNotBlank()) {
            Text(burnerLine(draft.site), style = MaterialTheme.typography.titleMedium)
        }
        CategoryInput(
            stringResource(id = R.string.hotspot_proxy_username),
            draft.username,
            { value -> model.editDraft { it.copy(username = value) } },
            enabled = editing,
        )
        CategoryInput(
            stringResource(id = R.string.password_label),
            draft.password,
            { value -> model.editDraft { it.copy(password = value) } },
            password = true,
            enabled = editing,
        )
        if (!adding) Text(stringResource(id = R.string.burner_category_password_keep), color = TextMuted)
        if (draft.notes != null) {
            CategoryInput(
                stringResource(id = R.string.burner_notes),
                draft.notes,
                { value -> model.editDraft { it.copy(notes = value) } },
                multiline = true,
                enabled = editing,
            )
        } else {
            TextButton(onClick = model::openDraftNotes, enabled = !ui.busy && !ui.secretLoading) {
                Text(stringResource(id = R.string.burner_category_edit_notes))
            }
            ui.secretFailure?.let { CategoryFailure(it) }
        }
        CategoryAnswer(ui.answer, ui.busy)
        Button(onClick = model::save, enabled = ui.canSave) { Text(stringResource(id = R.string.save)) }
    }
}

@Composable
private fun CategoryCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MainTintedBackgroundBase,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun CategoryComing(label: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(id = label), Modifier.weight(1f), color = TextMuted)
        Text(stringResource(id = R.string.coming_soon), color = TextMuted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CategoryCopyRow(
    value: String,
    labelId: Int,
    copiedMillis: Long,
    canCopy: () -> Boolean = { true },
    monospace: Boolean = true,
    site: String = "",
) {
    val copier = rememberBurnerCopier(value, copiedMillis, labelId)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            value,
            modifier = Modifier.weight(1f),
            fontFamily = if (monospace) FontFamily.Monospace else null,
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = { if (canCopy()) copier.copy() }) {
            CategoryActionText(
                stringResource(id = if (copier.copied) R.string.copied else R.string.copy),
                field = stringResource(id = labelId),
                site = site,
            )
        }
    }
}

@Composable
private fun CategoryActionText(action: String, field: String = "", site: String = "") {
    val spoken = listOf(action, field, site).filter(String::isNotEmpty).joinToString(", ")
    Text(action, Modifier.clearAndSetSemantics { contentDescription = spoken })
}

@Composable
private fun CategoryAnswer(answer: SidecarAnswer?, busy: Boolean) {
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when {
            busy -> CircularProgressIndicator()
            answer is SidecarAnswer.ApprovalPending || answer is SidecarAnswer.CosignsPending ->
                Text(stringResource(id = R.string.burner_waiting), color = TextMuted)
            answer is SidecarAnswer.Refused -> if (answer.code == SidecarAnswers.CODE_MALFORMED_ANSWER) {
                Text(stringResource(id = R.string.burner_category_write_unknown), color = TextMuted)
            } else {
                CategoryFailure(BurnerFailure(answer.code, answer.message))
            }
        }
    }
}

@Composable
private fun CategoryFailure(failure: BurnerFailure) {
    when (failure.code) {
        BurnerFailure.CODE_NOT_CONSENTED -> Text(stringResource(id = R.string.burner_logins_not_consented), color = TextMuted)
        else -> if (failure.message.isNotEmpty()) {
            BurnerSdkMessage(failure.message)
        } else {
            Text(stringResource(id = R.string.burner_unavailable), color = TextMuted)
        }
    }
}

private fun categoryTitle(category: BurnerCategory): String =
    burnerLine(category.sites.firstOrNull()?.let(::burnerSiteName)?.ifEmpty { category.label } ?: category.label)

/** These drafts do not participate in keyboard learning, autofill or Android's saved view state. */
@Composable
private fun CategoryInput(
    label: String,
    value: String,
    edit: (String) -> Unit,
    enabled: Boolean,
    password: Boolean = false,
    multiline: Boolean = false,
) {
    val onEdit by rememberUpdatedState(edit)
    val density = LocalDensity.current
    val padding = with(density) { 12.dp.roundToPx() }
    val radius = with(density) { 8.dp.toPx() }
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { context ->
            EditText(context).apply {
                val variation = when {
                    password -> InputType.TYPE_TEXT_VARIATION_PASSWORD
                    multiline -> InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    else -> InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                }
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or variation
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                isSaveEnabled = false
                if (!multiline) maxLines = 1
                setPadding(padding, padding, padding, padding)
                background = GradientDrawable().apply {
                    cornerRadius = radius
                }
                doAfterTextChanged { onEdit(it?.toString().orEmpty()) }
            }
        },
        update = { field ->
            field.isEnabled = enabled
            field.hint = label
            field.contentDescription = label
            // the theme's colors, set here so a change of theme reaches them
            field.setTextColor(TextOnBackground.toArgb())
            field.setHintTextColor(TextMuted.toArgb())
            (field.background as? GradientDrawable)?.apply {
                setColor(MainTintedBackgroundBase.toArgb())
                setStroke(1, TextFaint.toArgb())
            }
            if (field.text.toString() != value) {
                field.setText(value)
                field.setSelection(value.length)
            }
        },
    )
}

@Composable
private fun CategorySecureWindow() {
    val window = LocalContext.current.categoryActivity()?.window ?: return
    DisposableEffect(window) {
        val active = categoryWindows.getOrPut(window) {
            CategoryWindow(window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        active.screens += 1
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            active.screens -= 1
            if (active.screens == 0) {
                categoryWindows.remove(window)
                if (!active.wasSecure) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

// Navigation transitions can have two category screens composed in the same window.
private val categoryWindows = WeakHashMap<Window, CategoryWindow>()

private class CategoryWindow(val wasSecure: Boolean, var screens: Int = 0)

private tailrec fun Context.categoryActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.categoryActivity()
    else -> null
}
