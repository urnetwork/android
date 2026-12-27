package com.bringyour.network.ui.settings.toconfirm

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.intent.minutesWords
import com.bringyour.network.ui.bot.models.modelExitWords
import com.bringyour.network.ui.bot.models.modelPlaceName
import com.bringyour.network.ui.bot.models.modelResidencyRuleWords
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageShortName
import com.bringyour.network.ui.kit.pageWritten
import com.bringyour.sdk.Sdk
import java.util.Locale
import org.json.JSONArray

/*
 * A setting that waits for the person (PORTING-LOST-DEVICE.md, A3) in the
 * words of its own page. A name or a value that this app doesn't know, which a
 * later version may have, is shown as it is.
 */

private val settingLabels = mapOf(
    Sdk.SidecarSettingApprovals to R.string.settings_auto_approval_title,
    Sdk.SidecarSettingModelsAllow to R.string.models_allow,
    Sdk.SidecarSettingModelsTiers to R.string.model_tiers_title,
    Sdk.SidecarSettingModelsTeeOnly to R.string.models_tee_only,
    Sdk.SidecarSettingModelsResidency to R.string.models_residency,
    Sdk.SidecarSettingModelsEgress to R.string.settings_confirm_name_egress,
    Sdk.SidecarSettingModelsAnySeller to R.string.models_any_seller,
    Sdk.SidecarSettingModelsMcpMail to R.string.settings_confirm_name_mcp_mail,
    Sdk.SidecarSettingModelsSignInMail to R.string.settings_confirm_name_sign_in_mail,
    Sdk.SidecarSettingCacheLonger to R.string.models_cache_longer,
    Sdk.SidecarSettingModelsSearchEngine to R.string.models_search_engine,
    Sdk.SidecarSettingDeadlines to R.string.settings_confirm_name_deadlines,
    Sdk.SidecarSettingDisclosures to R.string.settings_confirm_name_disclosures,
    Sdk.SidecarSettingIndexerGrant to R.string.settings_confirm_name_indexer,
    Sdk.SidecarSettingPrograms to R.string.settings_confirm_name_programs,
    Sdk.SidecarSettingInstructions to R.string.agent_prefs_instructions,
)

@Composable
internal fun settingLabel(key: String): String = settingLabels[key]?.let { stringResource(it) } ?: pageAddress(key)

/** Why it waits, null for a reason that this app doesn't know. */
@Composable
internal fun settingReasonWords(setting: SettingToConfirm): String? = when (setting.reason) {
    Sdk.SidecarSettingWritten -> stringResource(R.string.settings_confirm_reason_written, removedDevice(setting))
    Sdk.SidecarSettingReset -> stringResource(R.string.settings_confirm_reason_reset, removedDevice(setting))
    Sdk.SidecarSettingUnread -> stringResource(R.string.settings_confirm_reason_unread)
    Sdk.SidecarSettingUnclear -> stringResource(R.string.settings_confirm_reason_unclear, removedDevice(setting))
    Sdk.SidecarSettingOther -> stringResource(R.string.settings_confirm_reason_other, removedDevice(setting))
    else -> null
}

/** The removed device inside a sentence. Its name is the word of whoever had it. */
@Composable
internal fun removedDevice(setting: SettingToConfirm): String =
    if (setting.deviceName.isBlank()) stringResource(R.string.settings_confirm_no_device) else pageShortName(setting.deviceName)

/** What the setting named [key] is set to; the fields of one that has several each on a line. */
@Composable
internal fun settingValueWords(key: String, value: SettingValue): String = when (value.kind) {
    Sdk.SidecarSettingValueDefault -> stringResource(unsetWords(key))
    Sdk.SidecarSettingValueOn -> stringResource(R.string.on)
    Sdk.SidecarSettingValueOff -> stringResource(R.string.off)
    Sdk.SidecarSettingValueWord -> wordWords(key, value.text)?.let { stringResource(it) } ?: pageName(value.text)
    Sdk.SidecarSettingValueList ->
        if (value.items.isEmpty()) stringResource(R.string.settings_confirm_list_none)
        else value.items.map { item -> tierPill(item)?.text?.takeIf { key == Sdk.SidecarSettingModelsTiers } ?: pageAddress(item) }.joinToString(", ")
    Sdk.SidecarSettingValueFields ->
        if (value.fields.isEmpty()) stringResource(R.string.settings_confirm_list_none)
        else value.fields.map { (name, set) -> fieldWords(key, name, set) }.joinToString("\n")
    else -> pageWritten(value.text)
}

/** What holds where nothing is set: the core's defaults (models_member_unconfirmed.go). */
@StringRes
private fun unsetWords(key: String): Int = when (key) {
    Sdk.SidecarSettingApprovals -> R.string.settings_auto_approval_ask
    Sdk.SidecarSettingModelsAllow, Sdk.SidecarSettingModelsTiers -> R.string.models_allow_every
    Sdk.SidecarSettingModelsTeeOnly, Sdk.SidecarSettingModelsSignInMail -> R.string.off
    Sdk.SidecarSettingModelsMcpMail, Sdk.SidecarSettingCacheLonger -> R.string.on
    Sdk.SidecarSettingModelsResidency -> R.string.models_residency_anywhere
    Sdk.SidecarSettingModelsAnySeller, Sdk.SidecarSettingDisclosures, Sdk.SidecarSettingIndexerGrant,
    Sdk.SidecarSettingPrograms, Sdk.SidecarSettingInstructions,
    -> R.string.settings_confirm_list_none
    else -> R.string.models_default
}

/** A setting's own word of the core's, null for one that has no words here. */
@StringRes
private fun wordWords(key: String, word: String): Int? = when (key to word) {
    Sdk.SidecarSettingApprovals to "ask" -> R.string.settings_auto_approval_ask
    Sdk.SidecarSettingApprovals to "auto" -> R.string.auto
    Sdk.SidecarSettingModelsResidency to Sdk.SidecarModelResidencyCustodian -> R.string.models_residency_custodian
    Sdk.SidecarSettingModelsSignInMail to "withhold", Sdk.SidecarSettingCacheLonger to "off" -> R.string.off
    Sdk.SidecarSettingModelsSignInMail to "allow", Sdk.SidecarSettingCacheLonger to "auto" -> R.string.on
    else -> null
}

@Composable
private fun fieldWords(key: String, name: String, set: String): String {
    val locale = LocalConfiguration.current.locales[0]
    val words = when (key) {
        Sdk.SidecarSettingModelsEgress -> kitFacts(
            if (name == "default") stringResource(R.string.models_exits_all) else pageName(name),
            modelExitWords(set.substringBefore(':'), set.substringAfter(':', ""), locale),
        )
        Sdk.SidecarSettingModelsResidency -> placeNames(set, locale)?.let { kitFacts(stringResource(modelResidencyRuleWords(name)), it) }
        Sdk.SidecarSettingDeadlines -> deadlineWords(name, set)
        else -> null
    }
    return words ?: kitFacts(pageAddress(name), pageAddress(set)).orEmpty()
}

@Composable
private fun deadlineWords(name: String, set: String): String? {
    val minutes = set.toLongOrNull()?.takeIf { 0 < it }?.let { minutesWords(it) }
    return when {
        name == "default_minutes" && minutes != null -> kitFacts(stringResource(R.string.bot_deadline_default), minutes)
        name == "proposal_cap_minutes" && minutes != null -> kitFacts(stringResource(R.string.bot_deadline_maximum), minutes)
        name == "notify_first_pass" && (set == "true" || set == "false") ->
            kitFacts(stringResource(R.string.bot_deadline_notify), stringResource(if (set == "true") R.string.on else R.string.off))
        else -> null
    }
}

/** The names of the places in a list that crossed as its JSON, null where it is none. */
internal fun placeNames(set: String, locale: Locale): String? = runCatching {
    val places = JSONArray(set)
    List(places.length()) { modelPlaceName(places.getString(it), locale) }.joinToString(", ")
}.getOrNull()?.ifEmpty { null }
