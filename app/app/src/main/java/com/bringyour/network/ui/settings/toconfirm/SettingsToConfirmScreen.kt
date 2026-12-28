package com.bringyour.network.ui.settings.toconfirm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.storageWords
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** What the page asks for. Confirm names what was shown and chosen. */
internal interface SettingsToConfirmActions {
    fun retry() = Unit
    fun choose(key: String, choice: String) = Unit
    fun confirm(revision: String) = Unit
}

/** Settings to confirm: each setting that a removed device may have loosened, at what holds until the person says it is theirs. */
@Composable
internal fun SettingsToConfirmScreen(onBack: () -> Unit, viewModel: SettingsToConfirmViewModel = hiltViewModel()) {
    val page = viewModel.settings
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : SettingsToConfirmActions {
            override fun retry() {
                page.controller?.retry()
            }

            override fun choose(key: String, choice: String) {
                page.controller?.choose(key, choice)
            }

            override fun confirm(revision: String) {
                page.controller?.confirm(revision)
            }
        }
    }
    SettingsToConfirmFrame(page.shown(), host, actions, onBack)
}

/** The page drawn from state alone. */
@Composable
internal fun SettingsToConfirmFrame(ui: SettingsToConfirmUi?, host: SidecarHostState, actions: SettingsToConfirmActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = stringResource(R.string.compute_breakdown_empty), failed = stringResource(R.string.something_went_wrong))
    val line = stringResource(R.string.settings_confirm_line)
    val waits = ui?.let { modelsWaitWords(it) }
    val notUsedTitle = stringResource(R.string.settings_confirm_not_used)
    val notUsedLine = stringResource(R.string.settings_confirm_not_used_line)
    KitScreen(
        title = stringResource(R.string.settings_confirm_title),
        onBack = onBack,
        foot = if (ui == null || ui.settings.isEmpty()) null else ({ ConfirmFoot(ui, actions) }),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::retry) {
                if (ui != null) {
                    if (ui.settings.isNotEmpty()) note(line, "line")
                    if (waits != null) note(waits, "waits", KitTone.Caution)
                    ui.settings.forEach { row ->
                        block("setting:" + row.setting.key) { SettingRows(row, enabled = !ui.saving) { actions.choose(row.setting.key, it) } }
                    }
                    if (ui.notUsed.isNotEmpty()) {
                        title(notUsedTitle, "not-used")
                        rows(ui.notUsed, { "not-used:" + it.key }) {
                            KitRow(settingLabel(it.key), titleLines = KIT_WHOLE, supporting = settingValueWords(it.key, it.value))
                        }
                        note(notUsedLine, "not-used-line")
                    }
                }
            }
        }
    }
}

/** What the person's agents can't do until they answered, null where nothing of theirs waits. */
@Composable
private fun modelsWaitWords(ui: SettingsToConfirmUi): String? = when {
    ui.modelsWait -> stringResource(R.string.settings_confirm_models_wait)
    ui.remoteModelsWait -> stringResource(R.string.settings_confirm_remote_wait)
    else -> null
}

@Composable
private fun ConfirmFoot(ui: SettingsToConfirmUi, actions: SettingsToConfirmActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (ui.failedReason.isNotEmpty()) {
            val failed = when (ui.failedReason) {
                Sdk.SidecarSettingsToConfirmChanged -> stringResource(R.string.settings_confirm_changed)
                Sdk.SidecarSettingsToConfirmOffline -> stringResource(R.string.bot_thr_offline)
                else -> storageWords(ui.failedReason) ?: stringResource(R.string.models_change_failed)
            }
            KitNote(failed, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, KitTone.Danger)
        }
        val confirm = stringResource(R.string.settings_confirm_do)
        KitButton(
            KitAction(if (0 < ui.chosenCount) confirm + " " + kitCount(ui.chosenCount) else confirm, enabled = ui.canConfirm) { actions.confirm(ui.revision) },
            KitWeight.Primary, fill = true, busy = ui.saving,
        )
    }
}

/**
 * One setting. A tap on it leaves it open, or takes it back in. Of one that
 * is unclear both values stand to choose from, and neither is chosen for the
 * person. A text is shown whole under it, and the removed device's beside it.
 */
@Composable
private fun SettingRows(row: SettingToConfirmRow, enabled: Boolean, onChoose: (String) -> Unit) {
    val setting = row.setting
    val label = settingLabel(setting.key)
    val why = settingReasonWords(setting)
    val kept = row.choice == Sdk.SidecarSettingChoiceKeep
    if (row.canChooseTheirs) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitGroup { KitRow(label, titleLines = KIT_WHOLE, supporting = why) }
            KitChoice(
                listOfNotNull(
                    KitOption(Sdk.SidecarSettingChoiceKeep, stringResource(R.string.settings_confirm_yours), settingValueWords(setting.key, setting.value), enabled),
                    setting.theirs?.let {
                        KitOption(
                            Sdk.SidecarSettingChoiceTheirs, stringResource(R.string.settings_confirm_theirs, removedDevice(setting)),
                            settingValueWords(setting.key, it), enabled,
                        )
                    },
                ),
                selected = row.choice,
                onSelect = onChoose,
            )
        }
        return
    }
    val isText = isText(setting)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitGroup {
            KitRow(
                label,
                titleLines = KIT_WHOLE,
                supporting = listOfNotNull(if (isText) null else settingValueWords(setting.key, setting.value), why).joinToString("\n").ifEmpty { null },
                end = KitEnd.Choice(kept),
                selected = kept,
                enabled = enabled,
                onClick = { onChoose(if (kept) Sdk.SidecarSettingChoiceNone else Sdk.SidecarSettingChoiceKeep) },
            )
        }
        if (isText) SettingTexts(setting)
    }
}

private fun isText(setting: SettingToConfirm) =
    setting.value.kind == Sdk.SidecarSettingValueText || setting.theirs?.kind == Sdk.SidecarSettingValueText

/** The person's text that is in use, and the removed device's, which is only shown. */
@Composable
private fun SettingTexts(setting: SettingToConfirm) {
    KitNote(stringResource(R.string.settings_confirm_yours))
    KitCode(settingValueWords(setting.key, setting.value), words = true)
    setting.theirs?.let {
        KitNote(stringResource(R.string.settings_confirm_theirs, removedDevice(setting)))
        KitCode(settingValueWords(setting.key, it), words = true)
    }
}

/** The settings that a run waits for, inside its card (T22): what each holds, which Confirm keeps, and why it waits. */
@Composable
internal fun SettingsToConfirmLines(settings: List<SettingToConfirm>) {
    settings.forEach { setting ->
        Column {
            KitText(settingLabel(setting.key), KitType.body, TextPrimary)
            if (isText(setting)) {
                SettingTexts(setting)
            } else {
                val value = settingValueWords(setting.key, setting.value)
                KitText(if (setting.theirs == null) value else inUse(stringResource(R.string.settings_confirm_yours), value), KitType.detail, TextPrimary)
                setting.theirs?.let {
                    KitText(inUse(stringResource(R.string.settings_confirm_theirs, removedDevice(setting)), settingValueWords(setting.key, it)), KitType.detail, TextPrimary)
                }
            }
            settingReasonWords(setting)?.let { KitText(it, KitType.detail, TextMuted) }
        }
    }
}

// the fields of one that has several stand under whose they are
private fun inUse(whose: String, value: String): String = if ('\n' in value) whose + "\n" + value else kitFacts(whose, value).orEmpty()

/** Where a row leads to the page, and what it is there for. */
internal enum class SettingsToConfirmPlace(val shows: (SettingsToConfirmUi) -> Boolean) {
    // while a setting waits for the person
    NeedsYou({ it.settings.isNotEmpty() }),

    // while the person's agents can't use a model for it
    Bot({ it.settings.isNotEmpty() && (it.modelsWait || it.remoteModelsWait) }),

    // while the page has anything to say
    Settings({ it.settings.isNotEmpty() || it.notUsed.isNotEmpty() }),
}

/** The way to the page from [place], null while it has nothing to say there. */
@Composable
internal fun settingsToConfirmRow(
    place: SettingsToConfirmPlace,
    onOpen: () -> Unit,
    viewModel: SettingsToConfirmViewModel = hiltViewModel(),
): (@Composable () -> Unit)? {
    val ui = viewModel.settings.shown() ?: return null
    return if (place.shows(ui)) ({ SettingsToConfirmRow(ui, onOpen) }) else null
}

@Composable
internal fun SettingsToConfirmRow(ui: SettingsToConfirmUi, onOpen: () -> Unit) {
    KitGroup {
        KitRow(
            stringResource(R.string.settings_confirm_title),
            titleLines = KIT_WHOLE,
            supporting = modelsWaitWords(ui),
            end = KitEnd.Go(if (ui.settings.isEmpty()) null else kitCount(ui.settings.size)),
            onClick = onOpen,
        )
    }
}
