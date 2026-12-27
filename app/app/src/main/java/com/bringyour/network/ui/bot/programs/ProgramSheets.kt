package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.bot.tiers.TiersOverAct
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.sdk.Sdk
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** The sheet that is open over a program's page: what a run of it is given, or a change to review whole. */
@Composable
internal fun ProgramSheets(ui: ProgramUi, actions: ProgramActions, links: ProgramLinks) {
    when (ui.sheetId) {
        Sdk.SidecarProgramSheetRun -> ui.form?.let { RunSheet(ui, it, actions, links) }
        Sdk.SidecarProgramSheetTrust -> TrustSheet(ui, actions)
        Sdk.SidecarProgramSheetRefine -> RefineSheet(ui, actions)
    }
}

@Composable
private fun RunSheet(ui: ProgramUi, form: ProgramRunForm, actions: ProgramActions, links: ProgramLinks) {
    // the page of who can read the work stands over the form, which stays as it was typed. Once it is accepted, here or on
    // another device, the refusal goes by itself, and the run waits for the person's own press
    var showsTiers by rememberSaveable { mutableStateOf(false) }
    val needsTiers = ui.refusal?.needsTiers == true
    LaunchedEffect(needsTiers) { if (!needsTiers) showsTiers = false }
    KitSheet(
        title = stringResource(R.string.programs_run),
        onDismiss = actions::closeSheet,
        foot = { RunFoot(ui, form, actions, links) { showsTiers = true } },
    ) { RunFields(ui, form, actions) }
    if (showsTiers && needsTiers) TiersOverAct(onNotNow = { showsTiers = false })
}

/** Run, and over it why the last try started nothing, with the way to what helps. The form keeps what was typed meanwhile. */
@Composable
internal fun RunFoot(ui: ProgramUi, form: ProgramRunForm, actions: ProgramActions, links: ProgramLinks, onTiers: () -> Unit = {}) {
    val refusal = ui.refusal
    if (refusal != null) {
        KitNote(
            runRefused(refusal),
            Modifier.padding(bottom = KitSpace.s).semantics { liveRegion = LiveRegionMode.Polite },
            KitTone.Danger,
        )
        runWay(refusal, ui.page?.importName.orEmpty(), links, onTiers)?.let { KitButton(it, KitWeight.Secondary, Modifier.padding(bottom = KitSpace.s), fill = true) }
    } else if (ui.failedId == Sdk.SidecarProgramActRun) {
        KitNote(stringResource(R.string.connected_apps_unconfirmed), Modifier.padding(bottom = KitSpace.s))
    }
    KitButton(
        KitAction(stringResource(R.string.programs_run), enabled = form.canStart, onClick = actions::startRun),
        KitWeight.Primary,
        fill = true,
        busy = ui.makingId == Sdk.SidecarProgramActRun,
    )
}

/** What the program asks for, where it starts and the time it is due. */
@Composable
internal fun RunFields(ui: ProgramUi, form: ProgramRunForm, actions: ProgramActions) {
    val starting = ui.makingId == Sdk.SidecarProgramActRun
    val refusal = ui.refusal
    // instructions nobody read yet: said where the run is started
    if (form.untrusted) KitNote(stringResource(R.string.programs_run_untrusted))
    form.inputs.forEach { input ->
        val named = refusal?.wayId == Sdk.SidecarProgramRunWayInputs && refusal.input == input.name
        ToMend(refusal, named) {
            FormField(
                label = untrusted(input.prompt).ifEmpty { untrusted(input.name) },
                value = input.value,
                onChange = { actions.input(input.name, it) },
                note = when {
                    input.fits || input.value.isEmpty() && !named -> null
                    input.kindId == Sdk.SidecarProgramInputDate -> stringResource(R.string.programs_input_date)
                    else -> stringResource(R.string.programs_input_unfit)
                },
                maxLines = if (input.kindId == Sdk.SidecarProgramInputText) 6 else 1,
            )
        }
    }
    if (form.places.isNotEmpty()) {
        ToMend(refusal, refusal?.wayId == Sdk.SidecarProgramRunWayPlace) {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                KitSectionTitle(stringResource(R.string.programs_run_where))
                KitGroup {
                    form.places.forEach { place ->
                        KitRow(
                            title = if (place.here) stringResource(R.string.programs_place_this_device) else untrusted(place.name),
                            end = KitEnd.Choice(place.key == form.placeKey),
                            enabled = !starting,
                            onClick = { actions.place(place.key) },
                        )
                    }
                }
            }
        }
    }
    if (form.canRunBy) ToMend(refusal, refusal?.wayId == Sdk.SidecarProgramRunWayDue) { DueRow(form, starting, actions) }
}

/** A part of the form, brought into view when a [refusal] is [about] it. */
@Composable
private fun ToMend(refusal: ProgramRunRefusal?, about: Boolean, field: @Composable () -> Unit) {
    val brings = remember { BringIntoViewRequester() }
    if (about) LaunchedEffect(refusal) { brings.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(brings)) { field() }
}

/** Why a run started nothing, in the words of its reason. A reason that this app doesn't know says that it didn't work. */
@Composable
internal fun runRefused(refusal: ProgramRunRefusal): String {
    val agent = untrusted(refusal.agent)
    val model = untrusted(refusal.model)
    val place = untrusted(refusal.place)
    return when (refusal.reasonId) {
        Sdk.SidecarProgramRunRefusedInput -> stringResource(R.string.programs_run_refused_input, untrusted(refusal.input))
        Sdk.SidecarProgramRunRefusedNothing -> stringResource(R.string.programs_run_refused_nothing)
        Sdk.SidecarProgramRunRefusedProfile -> stringResource(R.string.programs_run_refused_profile, agent)
        Sdk.SidecarProgramRunRefusedProfileHere -> stringResource(R.string.programs_run_refused_profile_here, agent)
        Sdk.SidecarProgramRunRefusedModel -> stringResource(R.string.programs_run_refused_model, agent, model)
        Sdk.SidecarProgramRunRefusedDisclosure -> stringResource(R.string.programs_run_refused_disclosure)
        Sdk.SidecarProgramRunRefusedTools -> stringResource(R.string.programs_run_refused_tools, agent, model)
        Sdk.SidecarProgramRunRefusedImport -> stringResource(R.string.programs_run_refused_import)
        Sdk.SidecarProgramRunRefusedDue -> stringResource(R.string.programs_run_refused_due)
        Sdk.SidecarProgramRunRefusedPlace -> stringResource(R.string.programs_run_refused_place, place)
        Sdk.SidecarProgramRunRefusedPlaceOfSkill -> stringResource(R.string.programs_run_refused_place_of_skill, place)
        Sdk.SidecarProgramRunRefusedTier -> stringResource(R.string.programs_run_refused_tier, place)
        Sdk.SidecarProgramRunRefusedChanged -> stringResource(R.string.programs_run_refused_changed)
        Sdk.SidecarProgramRunRefusedUnsure -> stringResource(R.string.programs_run_refused_unsure)
        else -> stringResource(R.string.programs_run_refused_failed)
    }
}

/** The way out that lies on another page; null for one in the form itself, and for none. */
@Composable
private fun runWay(refusal: ProgramRunRefusal, importName: String, links: ProgramLinks, onTiers: () -> Unit): KitAction? = when (refusal.wayId) {
    Sdk.SidecarProgramRunWayModel -> KitAction(stringResource(R.string.programs_run_way_model), onClick = links::model)
    Sdk.SidecarProgramRunWayModels -> KitAction(stringResource(R.string.programs_run_way_models), onClick = links::modelRules)
    Sdk.SidecarProgramRunWayDisclosure -> KitAction(stringResource(R.string.programs_run_way_disclosure)) {
        if (refusal.needsTiers) onTiers() else links.disclosure(refusal.disclosureId)
    }
    Sdk.SidecarProgramRunWayEnclave -> KitAction(stringResource(R.string.programs_run_way_enclave), onClick = links::enclave)
    Sdk.SidecarProgramRunWayImport -> KitAction(stringResource(R.string.programs_run_way_import)) { links.import(importName) }
    else -> null
}

/** When it must end: the program's own deadline until a day and a time are picked here, in the device's zone. */
@Composable
private fun DueRow(form: ProgramRunForm, starting: Boolean, actions: ProgramActions) {
    val locale = LocalConfiguration.current.locales[0]
    val title = stringResource(R.string.programs_deadline)
    // the day that was picked while its time is not
    var day by rememberSaveable { mutableStateOf("") }
    var picking by rememberSaveable { mutableStateOf(false) }
    val due = if (form.dueAtMillis == 0L) null else Instant.ofEpochMilli(form.dueAtMillis).atZone(ZoneId.systemDefault())
    KitGroup {
        KitRow(
            title = title,
            supporting = if (form.dueFits) null else stringResource(R.string.programs_due_passed),
            end = KitEnd.Go(if (due == null) stringResource(R.string.programs_due_own) else programTime(form.dueAtMillis, locale)),
            enabled = !starting,
            onClick = { picking = true },
        )
    }
    if (due != null) {
        KitButton(KitAction(stringResource(R.string.programs_due_own), enabled = !starting) { actions.due(0) }, KitWeight.Text)
    }
    if (picking) DateDialog(due?.toLocalDate() ?: LocalDate.now(), onDone = { picking = false }) { day = it.toString() }
    if (day.isNotEmpty()) {
        val picked = LocalDate.parse(day)
        TimeSheet(title, due?.hour ?: 17, due?.minute ?: 0, onDone = { day = "" }) { hour, minute ->
            // a time a clock change skips is moved past it, as the device's calendar does
            actions.due(LocalDateTime.of(picked, LocalTime.of(hour, minute)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        }
    }
}

/** Everything each agent is told, whole, before its runs may act with the person's permissions. */
@Composable
private fun TrustSheet(ui: ProgramUi, actions: ProgramActions) {
    val trust = stringResource(R.string.programs_trust)
    val asked = rememberKitAsked(remember(ui.trust) { ui.trust?.toString().orEmpty() })
    KitSheet(
        title = trust,
        onDismiss = actions::closeSheet,
        foot = { ReviewFoot(ui.review, trust, actions::reviewTrust, actions::confirm, read = asked.read) },
        asked = asked,
    ) {
        KitNote(stringResource(R.string.programs_trust_warning))
        val agents = ui.trust
        if (agents == null) {
            if (ui.review.reviewing) KitSkeleton(4, lines = 1)
            return@KitSheet
        }
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            agents.forEach { agent ->
                KitGroup {
                    val count = agent.hiddenCount.toInt()
                    val hidden = if (count == 0) null else pluralStringResource(R.plurals.programs_hidden_characters, count, count)
                    KitRow(title = untrusted(agent.name), supporting = kitFacts(untrusted(agent.role), untrusted(agent.model), hidden))
                    InstructionsText(agent.instructions)
                }
            }
        }
    }
}

/** What refining each run costs and shows its provider, or that it stops; then the change. */
@Composable
internal fun RefineSheet(ui: ProgramUi, actions: ProgramActions) {
    val terms = ui.refine
    val off = terms?.on == false
    val act = stringResource(if (off) R.string.turn_off else R.string.turn_on)
    val asked = if (off) null else rememberKitAsked(remember(terms) { terms?.toString().orEmpty() })
    KitSheet(
        title = stringResource(if (off) R.string.programs_refine_off else R.string.programs_refine_runs),
        onDismiss = actions::closeSheet,
        foot = {
            // another look at the same change
            ReviewFoot(ui.review, act, { terms?.let { actions.reviewRefine(it.on, it.model) } }, actions::confirm, read = asked == null || asked.read)
        },
        asked = asked,
    ) {
        when {
            terms == null -> if (ui.review.reviewing) KitSkeleton(3)
            off -> KitNote(stringResource(R.string.programs_refine_plain))
            else -> Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                KitGroup { SentenceRow(untrusted(terms.model), terms.label) }
                // the core's own words, unless they are ones the app has in the person's language
                val known = terms.termsId == Sdk.SidecarRefineTermsEstimate
                listOf(
                    if (known) stringResource(R.string.programs_refine_estimate) else terms.cost,
                    stringResource(R.string.programs_refine_copies),
                    if (known) stringResource(R.string.programs_refine_approval) else terms.approval,
                    stringResource(R.string.programs_refine_scheduled),
                ).filter { it.isNotEmpty() }.forEach { ReviewText(it) }
                if (terms.disclosure.isNotEmpty()) ReviewText(terms.disclosure)
            }
        }
    }
}
