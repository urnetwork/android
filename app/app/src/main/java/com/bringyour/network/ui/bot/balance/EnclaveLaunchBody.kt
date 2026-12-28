package com.bringyour.network.ui.bot.balance

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.burner.indexer.MailReadersWarning
import com.bringyour.network.ui.burner.indexer.mailReadersWords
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
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** T67: the machine, its seller and the month set aside, then the terms the device answered. */
@Composable
internal fun EnclaveLaunchBody(ui: PlansUi, launch: EnclaveLaunch, actions: PlanSheetActions) {
    when {
        launch.state == Sdk.SidecarComputeLaunchStarted -> Unit
        launch.terms != null -> EnclaveReview(launch.terms)
        launch.read.body == KitBody.Skeleton -> KitSkeleton(3)
        launch.read.body != KitBody.Content && launch.sellers.isEmpty() -> {
            KitMessage(
                stringResource(R.string.compute_launch_unread),
                action = KitAction(stringResource(R.string.retry), onClick = actions::refresh).takeIf { launch.read.retry },
                inCard = true,
            )
            if (!launch.indexer) OwnCloud(launch, actions)
        }
        else -> EnclaveChoice(ui, launch, actions)
    }
}

@Composable
private fun EnclaveChoice(ui: PlansUi, launch: EnclaveLaunch, actions: PlanSheetActions) {
    val locale = planLocale()
    // what runs is not what is being started, so each has its heading
    val (running, stopped) = launch.enclaves.partition { it.running }
    listOf(R.string.compute_launch_already_running to running, R.string.compute_launch_start_again to stopped).forEach { (heading, rows) ->
        if (rows.isEmpty()) return@forEach
        KitSectionTitle(stringResource(heading))
        KitGroup {
            rows.forEach { enclave ->
                KitRow(
                    title = enclave.name,
                    pill = tierPill(enclave.tierId),
                    supporting = listOfNotNull(
                        if (enclave.reservedUntilMillis == 0L) null else {
                            stringResource(
                                R.string.compute_tier_reserved,
                                planDate(enclave.reservedUntilMillis, locale),
                                kitMoney(enclave.reserveLeftNanoUsd, KitMoney.Exact, locale),
                            )
                        },
                        if (enclave.tierOff) stringResource(R.string.model_tiers_enclave_off) else null,
                    ).joinToString("\n"),
                    end = if (enclave.running) KitEnd.None else KitEnd.Choice(enclave.chosen),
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
        // a network whose storage is on its own devices is rented none by us, whoever sells
        val noRoom = launch.sellersReason == Sdk.SidecarComputeReasonNoRoom
        KitMessage(stringResource(if (noRoom) R.string.compute_launch_no_room else R.string.compute_launch_no_sellers), inCard = true)
    } else {
        KitGroup { launch.sellers.forEach { SellerLine(it, launch.indexer, actions) } }
    }
    if (launch.sellers.size < launch.sellerCount) {
        KitButton(KitAction(stringResource(R.string.compute_sellers_more), onClick = actions::moreSellers), KitWeight.Text)
    }
    // the network's mail doesn't reach a computer in its own cloud while its storage is on its own devices
    val noMail = launch.indexer && launch.sellersReason == Sdk.SidecarComputeReasonNoRoom
    if (launch.sellers.none { it.cloud.isNotEmpty() } && !noMail) OwnCloud(launch, actions)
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
    val off = if (seller.tierOff) stringResource(R.string.model_tiers_model_off) else null
    if (seller.cloud.isNotEmpty()) {
        KitRow(
            title = kitFacts(seller.label, seller.cloudHolder.ifEmpty { null }).orEmpty(),
            pill = tierPill(seller.tierId),
            supporting = kitFacts(hour, more, claim, stringResource(cloudWords(seller.cloudLine)), off),
            end = KitEnd.Go(),
            enabled = !seller.tierOff,
            onClick = { actions.openCloud(indexer) },
        )
        return
    }
    KitRow(
        title = seller.name,
        pill = tierPill(seller.tierId),
        supporting = kitFacts(hour, more, claim, stringResource(holderWords(seller.provider)), off),
        end = KitEnd.Choice(seller.chosen),
        enabled = !seller.tierOff,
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
private fun EnclaveReview(terms: EnclaveTerms) {
    val locale = planLocale()
    KitGroup {
        KitFacts(
            listOfNotNull(
                KitFact(stringResource(R.string.compute_launch_name), terms.name),
                KitFact(stringResource(R.string.compute_launch_machine), terms.shape),
                KitFact(
                    stringResource(R.string.compute_launch_sellers),
                    kitFacts(
                        terms.providerName,
                        terms.label.takeIf { it.isNotEmpty() && terms.tierId.isEmpty() },
                        if (terms.provider == CATHEDRAL) null else stringResource(R.string.models_holder),
                    ).orEmpty(),
                    pill = tierPill(terms.tierId),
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
    // who could read what runs there is what the person decides by, so it is no quiet note
    DecisionLine(stringResource(holderWords(terms.provider)))
    if (terms.indexer && terms.provider != CATHEDRAL) DecisionLine(stringResource(R.string.compute_holder_indexer))
    // the last thing over the button: whose mail comes there, and who can read it
    if (mailReadersWords(terms.mailReaders) != 0) {
        MailReadersWarning(terms.mailReaders)
        KitNote(stringResource(R.string.burner_indexer_receives_now))
    }
}

@Composable
private fun DecisionLine(text: String) {
    Text(text, style = KitType.body, color = TextPrimary)
}

private const val CATHEDRAL = "cathedral"
