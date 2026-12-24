package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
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
internal fun ProgramSheets(ui: ProgramUi, actions: ProgramActions) {
    when (ui.sheetId) {
        Sdk.SidecarProgramSheetRun -> ui.form?.let { RunSheet(it, ui.makingId == Sdk.SidecarProgramActRun, ui.failedId, actions) }
        Sdk.SidecarProgramSheetTrust -> TrustSheet(ui, actions)
        Sdk.SidecarProgramSheetRefine -> RefineSheet(ui, actions)
    }
}

/** What the program asks for, the time it is due, and Run. */
@Composable
private fun RunSheet(form: ProgramRunForm, starting: Boolean, failedId: String, actions: ProgramActions) {
    val run = stringResource(R.string.programs_run)
    KitSheet(
        title = run,
        onDismiss = actions::closeSheet,
        foot = {
            if (failedId == Sdk.SidecarProgramActRun) {
                KitNote(stringResource(R.string.connected_apps_unconfirmed), Modifier.padding(bottom = KitSpace.s))
            }
            KitButton(KitAction(run, enabled = form.canStart, onClick = actions::startRun), KitWeight.Primary, fill = true, busy = starting)
        },
    ) {
        // instructions nobody read yet: said where the run is started
        if (form.untrusted) KitNote(stringResource(R.string.programs_run_untrusted))
        form.inputs.forEach { input ->
            FormField(
                label = untrusted(input.prompt).ifEmpty { untrusted(input.name) },
                value = input.value,
                onChange = { actions.input(input.name, it) },
                note = when {
                    input.value.isEmpty() || input.fits -> null
                    input.kindId == Sdk.SidecarProgramInputDate -> stringResource(R.string.programs_input_date)
                    else -> stringResource(R.string.programs_input_unfit)
                },
                maxLines = if (input.kindId == Sdk.SidecarProgramInputText) 6 else 1,
            )
        }
        DueRow(form, starting, actions)
    }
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
