package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import java.util.Locale

/** T47, How tags are made: what a number means, the types of task, and the results it comes from. */
@Composable
internal fun PickerMethod(ui: PickerUi) {
    val links = LocalUriHandler.current
    val explanation = stringResource(R.string.picker_explanation)
    val sources = stringResource(R.string.picker_sources)
    val locale = LocalConfiguration.current.locales[0]
    KitColumn {
        note(explanation, "explanation")
        rows(modelTasks, { "task:$it" }) { KitRow(stringResource(modelTaskWords(it)), supporting = stringResource(modelTaskExample(it))) }
        if (ui.sources.isEmpty()) return@KitColumn
        title(sources, "sources")
        rows(ui.sources, { "source:" + it.source + it.priceDate }) { source ->
            KitRow(
                title = modelDay(source.priceDate, locale) ?: source.source,
                supporting = if (source.priceDate.isEmpty()) null else source.source,
                end = if (source.opens) KitEnd.Go() else KitEnd.None,
                onClick = if (source.opens) ({ runCatching { links.openUri(source.source) } }) else null,
            )
        }
    }
}

/** T48, a combination: what it is, how it does for each type of task, and what it costs against the reference. */
@Composable
internal fun PickerCombination(ui: PickerUi, combination: CombinationUi, actions: PickerActions, named: Boolean, openMethod: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val row = combination.row
    val task = stringResource(modelTaskWords(ui.task))
    val alternates = stringResource(R.string.picker_alternates)
    val harness = stringResource(R.string.picker_harness_note)
    var removing by rememberSaveable(row.key) { mutableStateOf(false) }
    KitColumn {
        if (named) title(row.name, "name")
        group("what") {
            KitRow(
                title = modelPriceWords(row, locale),
                pill = tierPill(row.tierId),
                supporting = kitFacts(listOf(if (row.tierId.isEmpty()) row.privacy else null, row.holder, row.reason) + row.efforts),
            )
            combination.members.forEach { MemberRow(it) }
        }
        note(harness, "harness")
        if (row.canPick && !row.picked) {
            block("use") {
                KitButton(KitAction(stringResource(R.string.picker_use_for, task)) { actions.pick(row) }, KitWeight.Primary, fill = true)
            }
        }
        row.onDevice?.let { file ->
            group("file") {
                if (file.state == Sdk.SidecarModelFileWhole) {
                    KitRow(
                        stringResource(R.string.models_downloaded),
                        supporting = modelFileWords(file, locale),
                        end = KitEnd.Act(KitAction(stringResource(R.string.remove), danger = true) { removing = true }),
                    )
                } else {
                    FileRow(row, file, actions, locale)
                }
            }
        }
        rows(combination.cells, { "cell:" + it.task }) { CellRow(it) }
        figures(ui, combination, row, locale)
        if (row.sellerEligible) {
            group("seller") {
                KitRow(
                    stringResource(R.string.models_any_seller),
                    supporting = row.sellers?.let { modelSellersWords(it, locale) },
                    end = KitEnd.Switch(row.anySeller) { actions.setAnySeller(row.key, it) },
                )
            }
        }
        if (combination.alternates.isNotEmpty()) {
            title(alternates, "alternates")
            rows(combination.alternates, { "alternate:" + it.key }) { other ->
                KitRow(
                    other.providerName.ifEmpty { other.name },
                    pill = tierPill(other.tierId),
                    supporting = modelLines(other.fullNames, kitFacts(other.price, other.disclosure)),
                    end = KitEnd.Switch(other.on) { actions.setAlternate(other.key, it) },
                )
            }
        }
        group("method") { KitRow(stringResource(R.string.picker_method), end = KitEnd.Go(), onClick = openMethod) }
    }
    if (removing) {
        KitConfirm(
            title = stringResource(R.string.models_remove_title, row.name),
            body = stringResource(R.string.models_remove_line),
            confirm = KitAction(stringResource(R.string.remove), danger = true) {
                removing = false
                actions.remove(row.key)
            },
            onDismiss = { removing = false },
        )
    }
}

/** One model of the combination, with the name that `ur` and a harness's settings take, to copy. */
@Composable
private fun MemberRow(member: ModelMemberUi) {
    val copy = rememberKitCopy()
    val label = stringResource(R.string.copy)
    KitRow(
        member.name,
        pill = tierPill(member.tierId),
        supporting = modelLines(listOf(member.fullName).filter { it.isNotEmpty() }, modelMemberWords(member, named = false)),
        end = if (member.fullName.isEmpty()) KitEnd.None else KitEnd.Act(KitAction(label) { copy(member.name, member.fullName, false) }),
    )
}

/** The type's figures beside the reference's: cost for a finished task, success and time. */
private fun KitColumnScope.figures(ui: PickerUi, combination: CombinationUi, row: ModelRowUi, locale: Locale) {
    val figures = combination.figures ?: return
    group("figures") {
        KitRow(row.name, supporting = modelFiguresWords(figures, locale))
        combination.reference?.let { KitRow(ui.baseline, supporting = modelFiguresWords(it, locale)) }
        if (row.tag.measured.isNotEmpty()) KitRow(stringResource(R.string.picker_rounds, row.tag.measured))
    }
    note(kitFacts(modelDay(combination.priceDate, locale), combination.source).orEmpty(), "source")
}

@Composable
private fun CellRow(cell: ModelCellUi) {
    KitRow(
        title = stringResource(modelTaskWords(cell.task)),
        supporting = if (cell.ownTag == null) null else {
            kitFacts(cell.ownName, stringResource(R.string.picker_free), modelTagWords(cell.ownTag))
        },
        end = when {
            cell.absent -> KitEnd.Value(stringResource(R.string.picker_cant))
            cell.tag != null -> KitEnd.Value(modelTagWords(cell.tag))
            cell.state == Sdk.SidecarReadFailed -> KitEnd.Value("—")
            else -> KitEnd.Busy(stringResource(R.string.loading))
        },
    )
}

/** "$0.04 per finished task · 83% success · 12 min". */
@Composable
private fun modelFiguresWords(figures: ModelFiguresUi, locale: Locale): String = stringResource(
    R.string.picker_parts,
    kitMoney(figures.nanoUsdPerTask, KitMoney.Price, locale),
    NumberFormat.getPercentInstance(locale).format(figures.success),
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(figures.minutesPerTask),
)

/** A member's company, label, harness and disclosure line, whole. */
@Composable
internal fun modelMemberWords(member: ModelMemberUi, named: Boolean = true): String {
    val strength = when (member.harness) {
        "strong" -> stringResource(R.string.picker_strong)
        "weak" -> stringResource(R.string.picker_weak)
        else -> null
    }
    return kitFacts(
        if (named) member.name else null,
        member.providerName,
        member.label,
        if (member.labelSigned) null else stringResource(R.string.models_unsigned),
        strength,
        if (strength == null) null else if (member.harnessMeasured) member.harnessMeasuredOn else stringResource(R.string.bot_harness_unmeasured),
        member.disclosure,
    ).orEmpty()
}
