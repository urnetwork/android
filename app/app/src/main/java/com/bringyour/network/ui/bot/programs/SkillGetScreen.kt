package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.sdk.Sdk

/** What the page of a skill to import asks its controller for. */
internal interface SkillGetActions {
    fun refresh() = Unit
    fun link(text: String) = Unit
    fun field(key: String, text: String) = Unit
    fun item(key: String, enabled: Boolean) = Unit
    fun review() = Unit
    fun accept(reviewVersion: Long, key: String, accepted: Boolean) = Unit
    fun get(reviewVersion: Long) = Unit
    fun back() = Unit
    fun openImport(name: String) = Unit
}

/** T55 and T56 in their frame, drawn from state alone: the source, then all that importing it means, then Import. */
@Composable
internal fun SkillGetFrame(ui: SkillGetUi?, host: SidecarHostState, actions: SkillGetActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read = read, host = host, empty = failed, failed = failed)
    val preview = ui?.preview
    val review = ui?.review ?: ReviewUi()
    val get = stringResource(if (ui?.skill == null) R.string.skills_import else R.string.skills_get)
    val done = ui != null && ui.receiptPhaseId.isNotEmpty()
    var editing by rememberSaveable { mutableStateOf(false) }
    val text = skillText(ui?.skill?.commands.isNullOrEmpty())
    val folds = rememberKitFolds(preview?.itemCount ?: 0)
    val kinds = preview?.groups.orEmpty().associate { (kind, _) -> kind to itemKindWord(kind) }
    val asked = if (preview == null || done || ui?.notYet == true) null else rememberKitAskedPage(preview.values.asked)
    KitScreen(
        title = ui?.skill?.name ?: stringResource(if (ui?.copyOf.isNullOrEmpty()) R.string.skills_link else R.string.copy),
        onBack = if (!done && review.stageId == Sdk.SidecarReviewStageReview) actions::back else onBack,
        foot = when {
            ui == null -> null
            done -> ({
                KitButton(KitAction(stringResource(R.string.skills_open)) { actions.openImport(ui.receiptName) }, KitWeight.Primary, fill = true)
            })
            ui.notYet -> ({ NotYetNote() })
            else -> ({ ReviewFoot(review, get, actions::review, actions::get, read = asked == null || asked.read) })
        },
    ) {
        ReviewColumn(asked, review) {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null) return@read
                if (done) {
                    group("receipt") {
                        KitRow(
                            title = phaseWord(ui.receiptPhaseId),
                            supporting = if (ui.receiptPhaseId == Sdk.SidecarSkillPhaseApproval) stringResource(R.string.bot_run_approval_elsewhere) else null,
                        )
                    }
                    return@read
                }
                if (ui.notYet) {
                    ui.skill?.let { skill(it, text, priced = false) }
                    return@read
                }
                if (ui.canLink) {
                    block("link") { FormField(stringResource(R.string.skills_paste), ui.link, actions::link, keyboard = KeyboardType.Uri) }
                }
                if (ui.copyOf.isNotEmpty()) note(text.copy, key = "copy")
                ui.skill?.let { skill(it, text, priced = true) }
                reviewAsks(review, actions::refresh, actions::accept)
                if (preview != null) {
                    values(preview, text, editing || ui.changed, ui.fields, onEdit = { editing = !editing }, actions::field)
                    sections(
                        preview.groups.map { (kind, items) -> KitSection("kind:$kind", kinds[kind].orEmpty(), items, urgent = items.any { it.blocked }) },
                        folds,
                        key = { "item:" + it.key },
                    ) { item -> ItemRow(item) { actions.item(item.key, it) } }
                    facts(text.setupSites, preview.setupSites, "setup")
                    preview.notices.distinct().forEach { note(untrusted(it), key = "notice:$it") }
                    preview.reach?.let { reach -> group("reach") { DisclosureCardText(text.reach, reach) } }
                }
            }
        }
    }
}

private class SkillText(
    val commands: String,
    val setupSites: String,
    val licences: String,
    val reach: String,
    val copy: String,
    val runs: String,
    val costs: String,
)

@Composable
private fun skillText(plain: Boolean) = SkillText(
    commands = stringResource(R.string.skills_commands),
    setupSites = stringResource(R.string.skills_setup),
    licences = stringResource(R.string.skills_licence),
    reach = stringResource(R.string.skills_reach),
    copy = stringResource(R.string.skills_copy),
    runs = stringResource(if (plain) R.string.skills_what else R.string.programs_how),
    costs = stringResource(R.string.programs_budget),
)

// the release's own card: what it does, at which commit, and what it costs, drawn before anything is read of the source
private fun KitColumnScope.skill(skill: Skill, text: SkillText, priced: Boolean) {
    group("skill") {
        SentenceRow(skill.summary, skill.detail)
        SentenceRow(skill.repository, kitFacts(skill.commit, isoDate(skill.date)))
        // 0 is no price to tell, not one of nothing: a review tells it, or says what is wrong
        if (priced && skill.pricePerHourNanoUsd != 0L) KitRow(title = perHour(skill.pricePerHourNanoUsd), supporting = stringResource(R.string.skills_hour))
        if (skill.sites.isNotEmpty()) KitRow(title = stringResource(R.string.skills_runtime), supporting = skill.sites.joinToString())
    }
    facts(text.commands, skill.commands, "command")
    licences(skill.licences, text.licences)
}

// each licence with what it asks to be shown, whole
internal fun KitColumnScope.licences(licences: List<SkillLicence>, title: String) {
    if (licences.isEmpty()) return
    title(title)
    rows(licences, key = { "licence:" + it.folder }) { licence ->
        KitRow(
            title = untrusted(licence.licence),
            supporting = kitFacts(
                // "." is the whole source
                untrusted(licence.folder.takeIf { it != "." }.orEmpty()),
                if (licence.before.isEmpty()) null else stringResource(R.string.skills_before, untrusted(licence.before)),
                untrusted(licence.attribution),
                untrusted(licence.notice),
            ),
        )
    }
}

// where it comes from, what it runs on, and what each part costs
private fun KitColumnScope.values(
    preview: SkillPreview,
    text: SkillText,
    editing: Boolean,
    fields: List<SkillField>,
    onEdit: () -> Unit,
    onField: (String, String) -> Unit,
) {
    val values = preview.values
    group("source") {
        SentenceRow(
            untrusted(values.source),
            kitFacts(untrusted(values.ref), values.commit, if (values.featured) stringResource(R.string.skills_featured) else null),
        )
    }
    title(text.runs)
    group("values") { ValueRows(preview, if (fields.isEmpty()) null else onEdit) }
    if (editing && fields.isNotEmpty()) {
        block("fields") {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                fields.forEach { field ->
                    FormField(
                        fieldWord(field.key),
                        field.text,
                        { onField(field.key, it) },
                        note = if (field.fits) null else stringResource(R.string.skills_field_unfit),
                        maxLines = if (field.key in manyLines) 6 else 1,
                    )
                }
            }
        }
    }
    title(text.costs)
    group("offer") { OfferRows(preview) }
}

private val manyLines = setOf(Sdk.SidecarSkillFieldSetupHosts, Sdk.SidecarSkillFieldRuntimeHosts, Sdk.SidecarSkillFieldEnv)

/** A day as the person's calendar writes it; what is no day keeps its own words. */
@Composable
internal fun isoDate(date: String): String = scheduleDate(date, LocalConfiguration.current.locales[0]) ?: untrusted(date)

@Composable
internal fun ValueRows(preview: SkillPreview, onEdit: (() -> Unit)?) {
    val values = preview.values
    val locale = LocalConfiguration.current.locales[0]
    KitRow(
        title = stringResource(R.string.bot_run_models_title),
        supporting = kitFacts(untrusted(values.harness), if (values.harness == "claude") stringResource(R.string.skills_claude) else null),
        end = KitEnd.Value(untrusted(values.model)),
    )
    KitRow(title = stringResource(R.string.skills_size), end = KitEnd.Value(untrusted(values.size)))
    KitRow(
        title = stringResource(R.string.skills_runtime),
        supporting = values.runtimeHosts.joinToString { untrusted(it) }.ifEmpty { null },
        end = egressWord(values.egress)?.let { KitEnd.Value(it) } ?: KitEnd.None,
    )
    if (values.env.isNotEmpty()) {
        KitRow(title = stringResource(R.string.skills_variables), supporting = values.env.joinToString { untrusted(it.name) + "=" + untrusted(it.text) })
    }
    if (values.repository.isNotEmpty()) KitRow(title = stringResource(R.string.programs_repository), end = KitEnd.Value(untrusted(values.repository)))
    KitRow(title = stringResource(R.string.skills_idle), end = KitEnd.Value(workDuration(values.idleStopMinutes * 60L, locale)))
    KitRow(title = stringResource(R.string.skills_setup_minutes), end = KitEnd.Value(locale.count(values.setupMinutes.toLong())))
    if (onEdit != null) KitRow(title = stringResource(R.string.change), end = KitEnd.Go(), onClick = onEdit)
}

/** Which sites it may use while it runs, in a word; null where they are listed beside it. */
@Composable
internal fun egressWord(egress: String): String? = when (egress) {
    "hosts" -> null
    "none" -> stringResource(R.string.none)
    "default" -> stringResource(R.string.models_default)
    else -> untrusted(egress)
}

/** The machine by the hour, the model by the token, and the most a month: each its own price. */
@Composable
internal fun OfferRows(preview: SkillPreview) {
    val locale = LocalConfiguration.current.locales[0]
    val offer = preview.offer
    KitRow(
        title = perHour(offer.pricePerHourNanoUsd),
        supporting = stringResource(R.string.skills_hour) + "\n" + kitFacts(untrusted(offer.provider), offer.label).orEmpty(),
    )
    KitRow(
        title = untrusted(offer.model),
        supporting = kitFacts(
            stringResource(
                R.string.skills_model_price,
                kitMoney(offer.inputNanoUsd, KitMoney.Price, locale),
                kitMoney(offer.outputNanoUsd, KitMoney.Price, locale),
            ),
            if (offer.cachedNanoUsd == 0L) null else {
                stringResource(R.string.skills_cached) + " " + kitMoney(offer.cachedNanoUsd, KitMoney.Price, locale)
            },
        ),
    )
    KitRow(title = stringResource(R.string.skills_limit), end = KitEnd.Value(kitMoney(preview.values.budgetMonthNanoUsd, KitMoney.Exact, locale)))
}

@Composable
private fun ItemRow(item: SkillItem, onEnabled: (Boolean) -> Unit) {
    KitRow(
        title = untrusted(item.name),
        supporting = kitFacts(
            untrusted(item.folder),
            untrusted(item.reason),
            if (item.swaps) stringResource(R.string.skills_swaps) else null,
        ),
        end = if (item.blocked) KitEnd.Value(stringResource(R.string.templates_unavailable)) else KitEnd.Switch(item.enabled, onEnabled),
    )
}

/** What a source calls its parts; a kind this version has no word for keeps the source's own. */
@Composable
internal fun itemKindWord(kind: String): String = when (kind) {
    "skill" -> stringResource(R.string.skills_kind_skills)
    "plugin" -> stringResource(R.string.skills_kind_plugins)
    "setup" -> stringResource(R.string.skills_kind_setup)
    "hooks" -> stringResource(R.string.skills_kind_hooks)
    "server" -> stringResource(R.string.skills_kind_servers)
    "commands" -> stringResource(R.string.skills_commands)
    else -> untrusted(kind)
}

/** The name of a value that can be typed. */
@Composable
internal fun fieldWord(key: String): String = when (key) {
    Sdk.SidecarSkillFieldName -> stringResource(R.string.name_label)
    Sdk.SidecarSkillFieldHarness -> stringResource(R.string.skills_harness)
    Sdk.SidecarSkillFieldModel -> stringResource(R.string.bot_run_models_title)
    Sdk.SidecarSkillFieldSize -> stringResource(R.string.skills_size)
    Sdk.SidecarSkillFieldSetupHosts -> stringResource(R.string.skills_setup)
    Sdk.SidecarSkillFieldEgress -> stringResource(R.string.skills_egress)
    Sdk.SidecarSkillFieldRuntimeHosts -> stringResource(R.string.skills_runtime)
    Sdk.SidecarSkillFieldEnv -> stringResource(R.string.skills_variables)
    Sdk.SidecarSkillFieldRepository -> stringResource(R.string.programs_repository)
    Sdk.SidecarSkillFieldIdleStop -> stringResource(R.string.skills_idle)
    Sdk.SidecarSkillFieldSetupMinutes -> stringResource(R.string.skills_setup_minutes)
    Sdk.SidecarSkillFieldBudget -> stringResource(R.string.skills_limit)
    Sdk.SidecarSkillChangePrice -> stringResource(R.string.skills_hour)
    Sdk.SidecarSkillChangeCommit -> stringResource(R.string.skills_commit)
    else -> key
}
