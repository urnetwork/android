package com.bringyour.network.ui.account.plans

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.sdk.Sdk
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** A limit's reset or a code's end, in the person's zone. */
internal fun planTime(atMillis: Long, locale: Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(atMillis))

/** Where a plan stands, null for one with no login and one in use. */
@Composable
internal fun planStateWords(plan: PersonalPlanUi, locale: Locale): String? = when (plan.state) {
    Sdk.SidecarPersonalPlanLimited ->
        if (plan.resetMillis == 0L) stringResource(R.string.plans_limit_reached) else {
            stringResource(R.string.plans_limit_resets, planTime(plan.resetMillis, locale))
        }
    Sdk.SidecarPersonalPlanRejected -> stringResource(R.string.plans_rejected)
    Sdk.SidecarPersonalPlanOff -> stringResource(R.string.plans_off)
    Sdk.SidecarPersonalPlanWaiting -> stringResource(R.string.plans_waiting_for_copy)
    else -> null
}

internal fun planMachineWords(state: String): Int = when (state) {
    Sdk.SidecarPlanMachineNotFound -> R.string.google_plan_missing
    Sdk.SidecarPlanMachineTooOld -> R.string.google_plan_old
    Sdk.SidecarPlanMachineSignedOut -> R.string.google_plan_signed_out
    Sdk.SidecarPlanMachineRestarted -> R.string.google_plan_restart
    Sdk.SidecarPlanMachineStopped -> R.string.plans_error_stopped
    Sdk.SidecarPlanMachineSignedIn -> 0
    else -> R.string.sidecar_state_unavailable
}

/** Why an act wasn't done. */
@Composable
internal fun planErrorText(errorId: String, name: String, company: String): String = when (errorId) {
    Sdk.SidecarPersonalPlanErrorNotReleased -> stringResource(R.string.sidecar_state_unavailable)
    Sdk.SidecarPersonalPlanErrorNoReturn -> stringResource(R.string.plans_connect_computer)
    Sdk.SidecarPersonalPlanErrorOffline -> stringResource(R.string.compute_pay_offline)
    Sdk.SidecarPersonalPlanErrorChanged -> stringResource(R.string.agent_prefs_moved)
    Sdk.SidecarPersonalPlanErrorExpired -> stringResource(R.string.plans_error_expired)
    Sdk.SidecarPersonalPlanErrorDenied -> stringResource(R.string.plans_error_denied, company)
    Sdk.SidecarPersonalPlanErrorClosed -> stringResource(R.string.plans_error_closed, company)
    Sdk.SidecarPersonalPlanErrorOff -> stringResource(R.string.plans_off)
    Sdk.SidecarPersonalPlanErrorNotEnded -> stringResource(R.string.plans_error_not_ended, company)
    Sdk.SidecarPersonalPlanErrorNoCopy -> stringResource(R.string.plans_error_no_copy)
    Sdk.SidecarPersonalPlanErrorCode -> stringResource(R.string.plans_error_code)
    Sdk.SidecarPersonalPlanErrorTooOld -> stringResource(R.string.google_plan_old)
    Sdk.SidecarPersonalPlanErrorRestarted -> stringResource(R.string.google_plan_restart)
    Sdk.SidecarPersonalPlanErrorStopped -> stringResource(R.string.plans_error_stopped)
    else -> stringResource(R.string.plans_refused, name)
}

/** The button of a machine's act. */
@Composable
internal fun planMachineActWords(act: String): String = when (act) {
    Sdk.SidecarPlanMachineSetup -> stringResource(R.string.google_plan_setup)
    Sdk.SidecarPlanMachineSignIn -> stringResource(R.string.sign_in)
    Sdk.SidecarPlanMachineSandboxOn -> stringResource(R.string.google_plan_sandbox, stringResource(R.string.on))
    Sdk.SidecarPlanMachineSandboxOff -> stringResource(R.string.google_plan_sandbox, stringResource(R.string.off))
    else -> stringResource(R.string.plans_disconnect)
}

/** A question's title, body and button. */
internal class PlanQuestion(val title: String, val body: String, val button: String)

@Composable
internal fun planQuestion(step: PlanStepUi): PlanQuestion = when (step.act) {
    Sdk.SidecarPersonalPlanReplace -> PlanQuestion(
        stringResource(R.string.plans_replace_title, step.planName),
        stringResource(R.string.plans_replace_body, step.company),
        stringResource(R.string.plans_replace),
    )
    Sdk.SidecarPersonalPlanDisconnect -> PlanQuestion(
        stringResource(R.string.plans_disconnect_title, step.planName),
        stringResource(R.string.plans_disconnect_body, step.company),
        stringResource(R.string.plans_disconnect),
    )
    Sdk.SidecarPersonalPlanAllow -> PlanQuestion(
        step.planName,
        step.text.ifEmpty { stringResource(R.string.plans_gateway_warning, step.company) },
        stringResource(R.string.continue_txt),
    )
    else -> PlanQuestion(
        step.machineName,
        step.text.ifEmpty {
            stringResource(if (step.act == Sdk.SidecarPlanMachineSetup) R.string.google_plan_setup_warning else R.string.google_plan_footer)
        },
        planMachineActWords(step.act),
    )
}

/** A machine's facts under its name: what runs there, who is signed in, and what keeps it from working. */
@Composable
internal fun planMachineFacts(machine: PlanMachineUi): String? {
    val state = planMachineWords(machine.state)
    return kitFacts(
        if (machine.version.isEmpty()) null else stringResource(R.string.google_plan_version, machine.version),
        if (machine.account.isEmpty()) null else stringResource(R.string.google_plan_identity, machine.account),
        machine.plan.ifEmpty { null },
        if (state == 0) null else stringResource(state),
        if (machine.workspace) stringResource(R.string.google_plan_workspace) else null,
        if (machine.credits) stringResource(R.string.google_plan_credits) else null,
    )
}
