package com.bringyour.network.ui.bot.tiers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitPill
import com.bringyour.network.ui.kit.KitPillTone
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.toUi
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarModelTierCompanyRow
import com.bringyour.sdk.SidecarModelTierRow
import com.bringyour.sdk.SidecarModelTiersSnapshot

/*
 * Who can read what a model is given, in three tiers (DESIGN-THIRD-PASS
 * entry 6, T73): the pill that every model and provider has, and the page
 * that explains the three and switches each. The tiers and the page's
 * paragraphs are the core's and the signed policy's.
 */

/** The pill of a Sdk.SidecarModelTier* value; null where the core doesn't say one, which nothing here works out. */
@Composable
internal fun tierPill(tierId: String): KitPill? = when (tierId) {
    Sdk.SidecarModelTierEnterprise -> KitPill(stringResource(R.string.model_tier_enterprise), KitPillTone.Good)
    Sdk.SidecarModelTierLight -> KitPill(stringResource(R.string.model_tier_light), KitPillTone.Plain)
    Sdk.SidecarModelTierNotPrivate -> KitPill(stringResource(R.string.model_tier_not_private), KitPillTone.Quiet)
    else -> null
}

@Immutable
internal data class TiersUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    // signed, as all that is accepted here
    val title: String = "",
    val tiers: List<TierUi> = emptyList(),
    // the signed sentence on mail, calendar and files
    val note: String = "",
    // what Continue names
    val textVersion: Long = 0,
    val accepted: Boolean = false,
    val canAccept: Boolean = false,
    val accepting: Boolean = false,
    // since the person accepted it, or while they read
    val changed: Boolean = false,
    val company: TierCompanyPageUi? = null,
    val errorId: String = "",
)

@Immutable
internal data class TierUi(
    val key: String,
    // a Sdk.SidecarModelTier* value
    val tierId: String,
    val text: String,
    val on: Boolean,
    val canChange: Boolean = true,
    val changing: Boolean = false,
    // a Sdk.SidecarModelTierLock* value, and who set it
    val lockId: String = "",
    val lockByName: String = "",
    val companies: List<TierCompanyUi> = emptyList(),
)

@Immutable
internal data class TierCompanyUi(
    val key: String,
    val name: String,
    // a Sdk.SidecarModelTierCompany* value, for the words round the name
    val kindId: String,
    val isNew: Boolean = false,
    // a Sdk.SidecarModelTierCompanyOff* value
    val offId: String = "",
    val canOpen: Boolean = true,
)

@Immutable
internal data class TierCompanyPageUi(
    val key: String,
    val name: String,
    val kindId: String,
    val tierId: String,
    val read: PageRead,
    val text: DisclosureUi?,
)

internal fun tiersUi(snapshot: SidecarModelTiersSnapshot) = TiersUi(
    read = snapshot.read.toPage(),
    title = snapshot.title,
    tiers = sdkValues(snapshot.tiers.len(), snapshot.tiers::get, ::tierUi),
    note = snapshot.note,
    textVersion = snapshot.textVersion,
    accepted = snapshot.accepted,
    canAccept = snapshot.canAccept,
    accepting = snapshot.accepting,
    changed = snapshot.changed,
    company = snapshot.company?.let { TierCompanyPageUi(it.key, it.name, it.kindId, it.tierId, it.read.toPage(), it.text?.toUi()) },
    errorId = snapshot.errorId,
)

private fun tierUi(row: SidecarModelTierRow) = TierUi(
    row.key, row.tierId, row.text, row.on, row.canChange, row.changing, row.lockId, row.lockByName,
    sdkValues(row.companies.len(), row.companies::get, ::companyUi),
)

private fun companyUi(row: SidecarModelTierCompanyRow) = TierCompanyUi(row.key, row.name, row.kindId, row.isNew, row.offId, row.canOpen)

/** A company as its tier names it: alone, or by what it has of the person's. */
@Composable
internal fun tierCompanyWords(name: String, kindId: String): String = when (kindId) {
    Sdk.SidecarModelTierCompanyPlan -> stringResource(R.string.model_tiers_company_plan, pageName(name))
    Sdk.SidecarModelTierCompanyHarness -> stringResource(R.string.model_tiers_company_harness, pageName(name))
    Sdk.SidecarModelTierCompanySearch -> stringResource(R.string.model_tiers_company_search, pageName(name))
    Sdk.SidecarModelTierCompanyOwnDevice -> stringResource(R.string.model_tiers_company_own_device)
    Sdk.SidecarModelTierCompanyOwnCloud -> stringResource(R.string.model_tiers_company_own_cloud, pageName(name))
    Sdk.SidecarModelTierCompanyKey -> stringResource(R.string.model_tiers_company_key)
    else -> pageName(name)
}

/** Why a tier's switch can't be moved, null while it can. */
@Composable
internal fun tierLockWords(tier: TierUi): String? = when (tier.lockId) {
    "" -> null
    Sdk.SidecarModelTierLockLast -> stringResource(R.string.model_tiers_last)
    else -> if (tier.lockByName.isEmpty()) {
        stringResource(R.string.model_tiers_admin_off_unnamed)
    } else {
        stringResource(R.string.model_tiers_admin_off, pageName(tier.lockByName))
    }
}
