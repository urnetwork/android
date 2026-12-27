package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.balance.balanceDay
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.sdk.Sdk
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** The types of task, in the order they show. */
internal val modelTasks = listOf(
    Sdk.SidecarModelTaskChat, Sdk.SidecarModelTaskQuickFix, Sdk.SidecarModelTaskHardBug, Sdk.SidecarModelTaskBuild,
    Sdk.SidecarModelTaskFiles, Sdk.SidecarModelTaskOps, Sdk.SidecarModelTaskResearch,
)

internal fun modelTaskWords(task: String): Int = when (task) {
    Sdk.SidecarModelTaskQuickFix -> R.string.picker_quick_fix
    Sdk.SidecarModelTaskHardBug -> R.string.picker_hard_bug
    Sdk.SidecarModelTaskBuild -> R.string.picker_build
    Sdk.SidecarModelTaskFiles -> R.string.picker_files
    Sdk.SidecarModelTaskOps -> R.string.picker_ops
    Sdk.SidecarModelTaskResearch -> R.string.picker_research
    else -> R.string.picker_chat
}

/** What a type of task covers. */
internal fun modelTaskExample(task: String): Int = when (task) {
    Sdk.SidecarModelTaskQuickFix -> R.string.picker_quick_fix_example
    Sdk.SidecarModelTaskHardBug -> R.string.picker_hard_bug_example
    Sdk.SidecarModelTaskBuild -> R.string.picker_build_example
    Sdk.SidecarModelTaskFiles -> R.string.picker_files_example
    Sdk.SidecarModelTaskOps -> R.string.picker_ops_example
    Sdk.SidecarModelTaskResearch -> R.string.picker_research_example
    else -> R.string.picker_chat_example
}

internal fun modelGroupWords(group: String): Int = when (group) {
    Sdk.SidecarModelGroupEnterprise -> R.string.model_tier_enterprise
    Sdk.SidecarModelGroupLight -> R.string.model_tier_light
    Sdk.SidecarModelGroupNotPrivate -> R.string.model_tier_not_private
    // the groups of a device whose core is older than the tiers
    Sdk.SidecarModelGroupDevice -> R.string.picker_group_device
    Sdk.SidecarModelGroupTee -> R.string.picker_group_tee
    Sdk.SidecarModelGroupPlans -> R.string.picker_group_plans
    Sdk.SidecarModelGroupKeys -> R.string.provider_keys_title
    Sdk.SidecarModelGroupProviders -> R.string.picker_group_providers
    Sdk.SidecarModelGroupSessions -> R.string.models_harnesses
    else -> R.string.picker_group_gone
}

/** Why a row is recommended, 0 for one that is not. */
internal fun modelWhyWords(whyId: String): Int = when (whyId) {
    Sdk.SidecarModelWhyBest -> R.string.picker_why_best
    Sdk.SidecarModelWhyPrivateDevice -> R.string.picker_why_device
    Sdk.SidecarModelWhyPrivateTee -> R.string.picker_group_tee
    Sdk.SidecarModelWhyPlans -> R.string.picker_why_plans
    else -> 0
}

/** Why a change wasn't made. */
internal fun modelErrorWords(errorAct: String, errorId: String): Int = when {
    errorId == Sdk.SidecarModelErrorChanged -> R.string.models_changed
    errorId == Sdk.SidecarModelErrorRefused -> R.string.models_not_allowed
    errorAct == Sdk.SidecarModelActDownload -> R.string.models_pull_failed
    errorAct == Sdk.SidecarModelActRemove -> R.string.models_remove_failed
    else -> R.string.models_change_failed
}

/** What one search costs, exactly; null where it isn't known. */
internal fun searchPrice(usdPerSearch: String, locale: Locale): String? {
    val nanoUsd = usdPerSearch.toBigDecimalOrNull()?.movePointRight(9)?.toLong() ?: return null
    return kitMoney(nanoUsd, KitMoney.Exact, locale)
}

/** Why a download ended (CO-49). */
internal fun modelFileErrorWords(errorId: String): Int = when (errorId) {
    "download_corrupt" -> R.string.models_pull_corrupt
    "download_unavailable" -> R.string.models_pull_unavailable
    "download_absent" -> R.string.models_pull_absent
    "download_no_space" -> R.string.models_pull_no_space
    "model_refused" -> R.string.models_pull_refused
    else -> R.string.models_pull_failed
}

/** Why the phone runs no model itself. That it couldn't be found out is no claim about the phone. */
internal fun modelLocalNoneWords(localNoneId: String): Int =
    if (localNoneId == Sdk.SidecarModelLocalNoneUnread) R.string.models_local_none_unread else R.string.models_local_none

internal fun modelSessionWords(state: String): Int = when (state) {
    Sdk.SidecarModelSessionIdle -> R.string.bot_agent_status_idle
    Sdk.SidecarModelSessionBusy -> R.string.attached_busy
    Sdk.SidecarModelSessionClosed -> R.string.bot_agent_status_offline
    Sdk.SidecarModelSessionTeamTierOff -> R.string.model_tiers_model_off_team
    Sdk.SidecarModelSessionTierOff -> R.string.model_tiers_model_off
    Sdk.SidecarModelSessionTeamTeeOnly -> R.string.models_team_tee_floor
    Sdk.SidecarModelSessionTeamNotAllowed -> R.string.models_team_unsupported_harness
    Sdk.SidecarModelSessionNotAllowed -> R.string.models_not_allowed
    else -> R.string.sidecar_state_unavailable
}

/** "20×", with "projected" while no test measured it, or the words of a tag that has no number. */
@Composable
internal fun modelTagWords(tag: ModelTagUi): String = when (tag.state) {
    Sdk.SidecarModelTagProjected -> kitFacts(tag.text, stringResource(R.string.picker_projected)).orEmpty()
    Sdk.SidecarModelTagNone, "" -> stringResource(R.string.picker_no_tag)
    else -> tag.text
}

/** Under a model's title: each model's full name on a line of its own, whole, then a line for each of [facts]. */
internal fun modelLines(fullNames: List<String>, vararg facts: String?): String? =
    (fullNames + facts.filterNotNull()).joinToString("\n").ifEmpty { null }

/** What a model costs: "Local · free", its prices for a million tokens, or the catalog's own words for a plan or a pair. */
@Composable
internal fun modelPriceWords(row: ModelRowUi, locale: Locale): String = when {
    row.local && row.free -> stringResource(R.string.picker_free)
    0 <= row.inputNanoUsd && 0 <= row.outputNanoUsd -> stringResource(
        R.string.models_price, kitMoney(row.inputNanoUsd, KitMoney.Price, locale), kitMoney(row.outputNanoUsd, KitMoney.Price, locale),
    )
    else -> row.price
}

/** The day a price or a test is of, as the locale writes a date, null for none. */
internal fun modelDay(day: String, locale: Locale): String? = if (day.isEmpty()) null else balanceDay(day, locale)

/** The lowest offer among the sellers that a run may start at with Any verified seller. */
@Composable
internal fun modelSellersWords(sellers: ModelSellersUi, locale: Locale): String = pluralStringResource(
    R.plurals.models_seller_prices, sellers.count, kitMoney(sellers.inputNanoUsd, KitMoney.Price, locale),
    kitMoney(sellers.outputNanoUsd, KitMoney.Price, locale), sellers.count,
)

/** A file's size, the memory it needs and its speed on the device the release measured. */
@Composable
internal fun modelFileWords(file: ModelFileUi, locale: Locale): String? = kitFacts(
    if (file.byteCount == 0L) null else modelsSize(file.byteCount, locale),
    if (file.memoryByteCount == 0L) null else stringResource(R.string.picker_memory, modelsSize(file.memoryByteCount, locale)),
    if (file.tokensPerSecond == 0L) null else pluralStringResource(
        R.plurals.models_speed, file.tokensPerSecond.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), file.tokensPerSecond, file.rateDevice,
    ),
)

/** A local model's size, in the locale's numbers: "1.2 GB", "850 MB". */
internal fun modelsSize(byteCount: Long, locale: Locale): String {
    val units = listOf("B" to 1L, "KB" to 1_000L, "MB" to 1_000_000L, "GB" to 1_000_000_000L, "TB" to 1_000_000_000_000L)
    val (unit, scale) = units.last { (_, scale) -> byteCount >= scale || scale == 1L }
    val format = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = if (scale >= 1_000_000_000L) 1 else 0
        minimumFractionDigits = 0
    }
    return format.format(BigDecimal.valueOf(byteCount).divide(BigDecimal.valueOf(scale), 1, RoundingMode.HALF_UP)) + " " + unit
}
