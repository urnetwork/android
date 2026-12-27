package com.bringyour.network.ui.limits

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.burner.compose.MailSize
import com.bringyour.network.ui.burner.compose.sizeText
import com.bringyour.network.ui.burner.compose.toUi
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarLimitText
import java.text.NumberFormat

/**
 * A limit of the network that refused something, in the sdk's words for it
 * (SidecarLimitText): which one with how much of it is used, then what helps.
 */
@Immutable
internal data class LimitUi(
    // keys of the texts below
    val factKey: String,
    val helpKey: String = "",
    // in place of helpKey, only where this app sells what it names
    val offerKey: String = "",
    // Sdk.SidecarLimitOffer*
    val offerId: String = "",
    val used: Long = 0,
    val limit: Long = 0,
    // the two as sizes, null for a limit that counts
    val usedSize: MailSize? = null,
    val limitSize: MailSize? = null,
    // when it ends by itself, 0 for never
    val untilMillis: Long = 0,
    val untilIsDay: Boolean = false,
)

internal fun SidecarLimitText.toUi() = LimitUi(
    factKey = factKey,
    helpKey = helpKey,
    offerKey = offerKey,
    offerId = offerId,
    used = used,
    limit = limit,
    usedSize = usedSize?.toUi(),
    limitSize = limitSize?.toUi(),
    untilMillis = untilMillis,
    untilIsDay = untilIsDay,
)

/** This app can sell the network a bigger plan than it has now: UR Pro, to a free network that its store can bill. */
internal val LocalSellsBiggerPlan = compositionLocalOf { false }

/** Both sentences. What only a purchase lifts says so where it is sold here, and nowhere else. */
@Composable
internal fun limitText(limit: LimitUi): String =
    limitKeys(limit, LocalSellsBiggerPlan.current).map { limitSentence(limitString(it), limit) }.joinToString(" ")

internal fun limitKeys(limit: LimitUi, sellsBiggerPlan: Boolean): List<String> = listOf(
    limit.factKey,
    if (sellsBiggerPlan && limit.offerId == Sdk.SidecarLimitOfferPlan) limit.offerKey else limit.helpKey,
).filter { it.isNotEmpty() }

@Composable
private fun limitSentence(@StringRes id: Int, limit: LimitUi): String = when (id) {
    in limitDays -> stringResource(id, pageDate(limit.untilMillis, time = !limit.untilIsDay))
    in limitPlain -> stringResource(id)
    else -> stringResource(id, limitAmount(limit.used, limit.usedSize), limitAmount(limit.limit, limit.limitSize))
}

@Composable
private fun limitAmount(count: Long, size: MailSize?): String = if (size != null) sizeText(size) else NumberFormat.getIntegerInstance().format(count)

/** The text of an sdk key. One this build doesn't have is one of the network's limits, never its key. */
@StringRes
internal fun limitString(key: String): Int = limitStrings[key] ?: R.string.limit_fact_other

internal val limitStrings: Map<String, Int> = mapOf(
    "limit_fact_devices" to R.string.limit_fact_devices,
    "limit_fact_access" to R.string.limit_fact_access,
    "limit_fact_storage" to R.string.limit_fact_storage,
    "limit_fact_credit" to R.string.limit_fact_credit,
    "limit_fact_data" to R.string.limit_fact_data,
    "limit_fact_plan" to R.string.limit_fact_plan,
    "limit_fact_addresses" to R.string.limit_fact_addresses,
    "limit_fact_dns" to R.string.limit_fact_dns,
    "limit_fact_verify" to R.string.limit_fact_verify,
    "limit_fact_review" to R.string.limit_fact_review,
    "limit_fact_rules" to R.string.limit_fact_rules,
    "limit_fact_changes" to R.string.limit_fact_changes,
    "limit_fact_uploads" to R.string.limit_fact_uploads,
    "limit_fact_mail_day" to R.string.limit_fact_mail_day,
    "limit_fact_mail_people_day" to R.string.limit_fact_mail_people_day,
    "limit_fact_mail_size_day" to R.string.limit_fact_mail_size_day,
    "limit_fact_mail_people" to R.string.limit_fact_mail_people,
    "limit_fact_mail_size" to R.string.limit_fact_mail_size,
    "limit_fact_mail_burst" to R.string.limit_fact_mail_burst,
    "limit_fact_mail_addresses" to R.string.limit_fact_mail_addresses,
    "limit_fact_mail_addresses_day" to R.string.limit_fact_mail_addresses_day,
    "limit_fact_requests" to R.string.limit_fact_requests,
    "limit_fact_store_cap" to R.string.limit_fact_store_cap,
    "limit_fact_store_disk" to R.string.limit_fact_store_disk,
    "limit_fact_mail_outside" to R.string.limit_fact_mail_outside,
    "limit_fact_other" to R.string.limit_fact_other,
    "limit_help_disconnect" to R.string.limit_help_disconnect,
    "limit_help_disconnect_plan" to R.string.limit_help_disconnect_plan,
    "limit_help_remove" to R.string.limit_help_remove,
    "limit_help_remove_plan" to R.string.limit_help_remove_plan,
    "limit_help_stop" to R.string.limit_help_stop,
    "limit_help_stop_plan" to R.string.limit_help_stop_plan,
    "limit_help_space" to R.string.limit_help_space,
    "limit_help_space_plan" to R.string.limit_help_space_plan,
    "limit_help_wait" to R.string.limit_help_wait,
    "limit_help_wait_plan" to R.string.limit_help_wait_plan,
    "limit_help_later" to R.string.limit_help_later,
    "limit_help_smaller" to R.string.limit_help_smaller,
    "limit_help_smaller_plan" to R.string.limit_help_smaller_plan,
    "limit_help_plan" to R.string.limit_help_plan,
    "limit_help_credit" to R.string.limit_help_credit,
    "limit_help_verify" to R.string.limit_help_verify,
    "limit_help_review" to R.string.limit_help_review,
    "limit_help_new" to R.string.limit_help_new,
    "limit_help_new_mail" to R.string.limit_help_new_mail,
)

// the texts that say when
internal val limitDays = setOf(R.string.limit_help_wait, R.string.limit_help_wait_plan, R.string.limit_help_new, R.string.limit_help_new_mail)

// the texts that say no number
internal val limitPlain = limitStrings.filterKeys { key ->
    key.startsWith("limit_help_") || key in setOf(
        "limit_fact_credit", "limit_fact_data", "limit_fact_plan", "limit_fact_verify", "limit_fact_review",
        "limit_fact_store_disk", "limit_fact_mail_outside", "limit_fact_other",
    )
}.values.toSet() - limitDays
