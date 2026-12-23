package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.sdk.Sdk

/** T67: the machine, its seller and the month set aside, then the terms the device answered. */
@Composable
internal fun EnclaveLaunchBody(ui: PlansUi, launch: EnclaveLaunch, actions: PlanSheetActions) {
    when {
        launch.state == Sdk.SidecarComputeLaunchStarted -> Unit
        launch.terms != null -> EnclaveReview(launch, launch.terms, actions)
        launch.read.body == KitBody.Skeleton -> KitSkeleton(3)
        launch.read.body != KitBody.Content && launch.sellers.isEmpty() -> {
            KitMessage(
                stringResource(R.string.compute_launch_unread),
                action = KitAction(stringResource(R.string.retry), onClick = actions::refresh).takeIf { launch.read.retry },
                inCard = true,
            )
            OwnCloud(launch, actions)
        }
        else -> EnclaveChoice(ui, launch, actions)
    }
}

@Composable
private fun EnclaveChoice(ui: PlansUi, launch: EnclaveLaunch, actions: PlanSheetActions) {
    val locale = planLocale()
    if (launch.enclaves.isNotEmpty()) {
        KitGroup {
            launch.enclaves.forEach { enclave ->
                KitRow(
                    title = enclave.name,
                    supporting = if (enclave.reservedUntilMillis == 0L) null else {
                        stringResource(
                            R.string.compute_tier_reserved,
                            planDate(enclave.reservedUntilMillis, locale),
                            kitMoney(enclave.reserveLeftNanoUsd, KitMoney.Exact, locale),
                        )
                    },
                    end = if (enclave.running) KitEnd.Value(stringResource(R.string.programs_section_running)) else KitEnd.Choice(enclave.chosen),
                    selected = enclave.chosen,
                    onClick = if (enclave.running) null else ({ actions.chooseEnclave(if (enclave.chosen) "" else enclave.id) }),
                )
            }
        }
    }
    if (launch.restartId.isEmpty()) {
        // what is typed stays the field's own until the controller has it
        var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(launch.name)) }
        URTextInput(
            value = name,
            onValueChange = {
                name = it
                actions.setName(it.text)
            },
            label = stringResource(R.string.compute_launch_name),
        )
        if (1 < launch.shapes.size) {
            KitSectionTitle(stringResource(R.string.compute_launch_machine))
            KitChoice(launch.shapes.map { KitOption(it, it) }, launch.shape, actions::setShape)
        }
        if (0 < launch.shapeMoreNanoUsd) {
            KitNote(stringResource(R.string.compute_tier_more, kitMoney(launch.shapeMoreNanoUsd, KitMoney.Exact, locale)))
        }
    }
    KitSectionTitle(kitFacts(stringResource(R.string.compute_launch_sellers), launch.shape.ifEmpty { null }).orEmpty())
    if (launch.layout == Sdk.SidecarComputeLayoutLarge || launch.search.isNotEmpty()) {
        var search by remember { mutableStateOf(TextFieldValue(launch.search)) }
        KitSearch(
            search,
            onChange = {
                search = it
                actions.searchSellers(it.text)
            },
            label = stringResource(R.string.compute_sellers_search),
        )
    }
    if (launch.sellers.isEmpty()) {
        KitMessage(stringResource(R.string.compute_launch_no_sellers), inCard = true)
    } else {
        KitGroup { launch.sellers.forEach { SellerLine(it, launch.indexer, actions) } }
    }
    if (launch.sellers.size < launch.sellerCount) {
        KitButton(KitAction(stringResource(R.string.compute_sellers_more), onClick = actions::moreSellers), KitWeight.Text)
    }
    if (launch.sellers.none { it.cloud.isNotEmpty() }) OwnCloud(launch, actions)
    if (0 < launch.reserveNanoUsd || launch.provider.isNotEmpty()) {
        KitGroup {
            KitRow(
                title = stringResource(R.string.compute_launch_reserve),
                supporting = if (launch.reserveNanoUsd == 0L) null else {
                    stringResource(R.string.compute_tier_reserve, kitMoney(launch.reserveNanoUsd, KitMoney.Exact, locale))
                },
                end = KitEnd.Switch(launch.reserve, actions::setReserve),
            )
        }
        KitNote(stringResource(R.string.compute_tier_return))
    }
}

/** A cloud account of the person's own, which has its own setup. */
@Composable
private fun OwnCloud(launch: EnclaveLaunch, actions: PlanSheetActions) {
    KitGroup {
        KitRow(stringResource(R.string.cloud_setup_entry), end = KitEnd.Go(), onClick = { actions.openCloud(launch.indexer) })
    }
}

@Composable
private fun SellerLine(seller: SellerRow, indexer: Boolean, actions: PlanSheetActions) {
    val locale = planLocale()
    val hour = stringResource(R.string.compute_tier_per_hour, kitMoney(seller.hourNanoUsd, KitMoney.Exact, locale))
    val more = if (seller.moreNanoUsd == 0L) null else {
        stringResource(R.string.compute_tier_more, kitMoney(seller.moreNanoUsd, KitMoney.Exact, locale))
    }
    val claim = if (seller.regionClaim.isEmpty()) null else stringResource(R.string.compute_holder_claim, seller.regionClaim)
    if (seller.cloud.isNotEmpty()) {
        KitRow(
            title = kitFacts(seller.label, seller.cloudHolder.ifEmpty { null }).orEmpty(),
            supporting = kitFacts(hour, more, claim, stringResource(cloudWords(seller.cloudLine))),
            end = KitEnd.Go(),
            onClick = { actions.openCloud(indexer) },
        )
        return
    }
    KitRow(
        title = seller.provider,
        supporting = kitFacts(hour, more, claim, stringResource(holderWords(seller.provider))),
        end = KitEnd.Choice(seller.chosen),
        selected = seller.chosen,
        onClick = { actions.chooseSeller(seller.provider) },
    )
}

private fun cloudWords(line: String): Int = when (line) {
    Sdk.SidecarComputeCloudChecked -> R.string.compute_cloud_checked
    Sdk.SidecarComputeCloudPartlyChecked -> R.string.compute_cloud_partly_checked
    else -> R.string.cloud_region_holder
}

/** What whoever holds the machine could do: the exact words of its disclosure's kind. */
private fun holderWords(provider: String): Int =
    if (provider == CATHEDRAL) R.string.compute_holder_cathedral else R.string.compute_holder_notice

/** The terms the device answered. The button starts these and nothing else. */
@Composable
private fun EnclaveReview(launch: EnclaveLaunch, terms: EnclaveTerms, actions: PlanSheetActions) {
    val locale = planLocale()
    KitGroup {
        KitFacts(
            listOfNotNull(
                KitFact(stringResource(R.string.compute_launch_name), terms.name),
                KitFact(stringResource(R.string.compute_launch_machine), terms.shape),
                KitFact(
                    stringResource(R.string.compute_launch_sellers),
                    kitFacts(terms.provider, terms.label.ifEmpty { null }, if (terms.provider == CATHEDRAL) null else stringResource(R.string.models_holder)).orEmpty(),
                ),
                KitFact(
                    stringResource(R.string.compute_launch_price),
                    stringResource(R.string.compute_tier_per_hour, kitMoney(terms.hourNanoUsd, KitMoney.Exact, locale)),
                ),
                if (terms.reserve) KitFact(stringResource(R.string.compute_launch_reserve), kitMoney(terms.reserveNanoUsd, KitMoney.Exact, locale)) else null,
            ),
        )
    }
    if (terms.regionClaim.isNotEmpty()) KitNote(stringResource(R.string.compute_holder_claim, terms.regionClaim))
    KitNote(stringResource(holderWords(terms.provider)))
    if (terms.indexer && terms.provider != CATHEDRAL) KitNote(stringResource(R.string.compute_holder_indexer))
    val disclosure = launch.disclosure ?: return
    LaunchedEffect(disclosure.id, disclosure.version) { actions.disclosureShown(disclosure) }
    KitSectionTitle(stringResource(R.string.support_notice_version, disclosure.id, kitCount(disclosure.version)))
    if (disclosure.label.isNotBlank()) KitNote(disclosure.label)
    KitNote(disclosure.asks)
    KitNote(disclosure.summary)
    if (disclosure.exposed.isNotEmpty()) {
        KitSectionTitle(stringResource(R.string.bot_run_exposed))
        disclosure.exposed.forEach { KitNote(it) }
    }
    if (disclosure.private.isNotEmpty()) {
        KitSectionTitle(stringResource(R.string.bot_run_private))
        disclosure.private.forEach { KitNote(it) }
    }
}

private const val CATHEDRAL = "cathedral"
