package com.bringyour.network.ui.account.plans

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** A limit's reset or a code's end, in the person's zone. */
internal fun planTime(atMillis: Long, locale: Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(atMillis))

/** Where a plan stands, a line each; none for one in use. */
@Composable
internal fun planStateLines(plan: PersonalPlanUi, locale: Locale): List<String> = when (plan.state) {
    // what xAI says of its plan stands there before anybody connects it
    Sdk.SidecarPersonalPlanNotConnected -> if (plan.key == Sdk.SidecarPersonalPlanGrok) listOf(stringResource(R.string.plans_grok_notice)) else emptyList()
    Sdk.SidecarPersonalPlanLimited -> if (0 < plan.resetMillis) {
        listOf(stringResource(R.string.plans_limit_resets, planTime(plan.resetMillis, locale)))
    } else {
        listOfNotNull(
            stringResource(R.string.plans_limit_unknown, plan.company),
            if (0 < plan.retryMillis) stringResource(R.string.plans_retry_at, plan.company, planTime(plan.retryMillis, locale)) else null,
        )
    }
    Sdk.SidecarPersonalPlanRejected -> listOf(stringResource(R.string.plans_rejected))
    Sdk.SidecarPersonalPlanNotEligible -> listOf(stringResource(R.string.plans_not_eligible, plan.company))
    Sdk.SidecarPersonalPlanRefused -> listOf(stringResource(R.string.plans_company_refused, plan.company))
    Sdk.SidecarPersonalPlanOff -> listOf(stringResource(R.string.plans_off))
    else -> emptyList()
}

/** Why an act wasn't done, or why a plan can't be connected here. */
@Composable
internal fun planErrorText(errorId: String, name: String, company: String): String = when (errorId) {
    Sdk.SidecarPersonalPlanErrorOtherDevice -> stringResource(R.string.plans_connect_computer)
    Sdk.SidecarPersonalPlanErrorNoReturn -> stringResource(R.string.plans_error_no_return)
    Sdk.SidecarPersonalPlanErrorOffline -> stringResource(R.string.compute_pay_offline)
    Sdk.SidecarPersonalPlanErrorChanged -> stringResource(R.string.agent_prefs_moved)
    Sdk.SidecarPersonalPlanErrorExpired -> stringResource(R.string.plans_error_expired)
    Sdk.SidecarPersonalPlanErrorDenied -> stringResource(R.string.plans_error_denied, company)
    Sdk.SidecarPersonalPlanErrorClosed -> stringResource(R.string.plans_error_closed, company)
    Sdk.SidecarPersonalPlanErrorOff -> stringResource(R.string.plans_off)
    Sdk.SidecarPersonalPlanErrorNotEnded -> stringResource(R.string.plans_error_not_ended, company)
    Sdk.SidecarPersonalPlanErrorCompanyRefused -> stringResource(R.string.plans_company_refused, company)
    Sdk.SidecarPersonalPlanErrorNotEligible -> stringResource(R.string.plans_not_eligible, company)
    Sdk.SidecarPersonalPlanErrorNoPermission -> stringResource(R.string.plans_error_no_permission)
    Sdk.SidecarPersonalPlanErrorLimited -> stringResource(R.string.plans_error_limited)
    else -> stringResource(R.string.plans_refused, name)
}

/** A question's title, body and button. */
internal class PlanQuestion(val title: String, val body: String, val button: String)

/** What a step of the kind confirm or notice asks; null for an act that this app has no words for, which is then never asked. */
@Composable
internal fun planQuestion(step: PlanStepUi): PlanQuestion? = when {
    step.kind == Sdk.SidecarPersonalPlanStepNotice && step.act == Sdk.SidecarPersonalPlanAllow ->
        PlanQuestion(step.planName, step.text.ifEmpty { stringResource(R.string.plans_gateway_warning, step.company) }, stringResource(R.string.plans_background_allow))
    step.kind == Sdk.SidecarPersonalPlanStepNotice ->
        PlanQuestion(step.planName, step.text.ifEmpty { stringResource(R.string.plans_grok_notice) }, stringResource(R.string.plans_continue_to, step.company))
    step.act == Sdk.SidecarPersonalPlanDisconnect -> PlanQuestion(
        stringResource(R.string.plans_disconnect_title, step.planName),
        stringResource(R.string.plans_disconnect_body, step.company),
        stringResource(R.string.plans_disconnect),
    )
    step.act == Sdk.SidecarPersonalPlanBackground -> PlanQuestion(
        stringResource(R.string.plans_background_title, step.planName),
        stringResource(R.string.plans_background_body, step.planName),
        stringResource(R.string.plans_background_allow),
    )
    else -> null
}
