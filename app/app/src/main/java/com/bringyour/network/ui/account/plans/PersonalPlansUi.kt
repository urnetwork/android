package com.bringyour.network.ui.account.plans

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarPersonalPlanRow
import com.bringyour.sdk.SidecarPersonalPlanStep
import com.bringyour.sdk.SidecarPersonalPlansSnapshot
import com.bringyour.sdk.StringList

/*
 * The person's own plans (DESIGN-UI A6) as the sdk's controller has them, in
 * plain values read once off the main thread. A sign-in belongs to the device
 * it was made on: nothing here is of another one.
 */

@Immutable
internal data class PersonalPlansUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    val plans: List<PersonalPlanUi> = emptyList(),
    val step: PlanStepUi? = null,
    // the last act that was not done: a Sdk.SidecarPersonalPlanError* value, and whose
    val errorPlan: String = "",
    val errorId: String = "",
)

/** [key] is a Sdk.SidecarPersonalPlan* plan and [state] where it stands. */
@Immutable
internal data class PersonalPlanUi(
    val key: String,
    val name: String,
    val company: String,
    val state: String,
    val account: String = "",
    // the account that was connected here last, while none is
    val knownAccount: String = "",
    // 0 where the company gave no time
    val resetMillis: Long = 0,
    // when Sidecar asks the company again by itself, 0 for no limit
    val retryMillis: Long = 0,
    val waitAtLimit: Boolean = false,
    // work that starts without the person may use the plan
    val background: Boolean = false,
    // the company's page of what the plan has left, "" where it has none
    val usageUrl: String = "",
    val canConnect: Boolean = false,
    val canSignInAgain: Boolean = false,
    val canUseAnother: Boolean = false,
    val canDisconnect: Boolean = false,
    val canTryAgain: Boolean = false,
    val canSetLimitWait: Boolean = false,
    val canSetBackground: Boolean = false,
    // why it can't be connected here, a Sdk.SidecarPersonalPlanError* value
    val connectError: String = "",
    val apps: List<PlanAppUi> = emptyList(),
    val appsWarn: Boolean = false,
    // a Sdk.SidecarModelTier* value
    val tierId: String = "",
)

/** Another app of this device that may use the plan. */
@Immutable
internal data class PlanAppUi(val key: String, val harness: String, val name: String, val allowed: Boolean)

/** What is asked or shown on the way of an act: [kind] is a Sdk.SidecarPersonalPlanStep* value. */
@Immutable
internal data class PlanStepUi(
    val revision: String = "",
    val kind: String = "",
    val act: String = "",
    val plan: String = "",
    val planName: String = "",
    val company: String = "",
    val changed: Boolean = false,
    val text: String = "",
    val exposed: List<String> = emptyList(),
    val private: List<String> = emptyList(),
    val code: String = "",
    val address: String = "",
    val expireMillis: Long = 0,
    val account: String = "",
    val newAccount: String = "",
)

internal fun personalPlansUi(snapshot: SidecarPersonalPlansSnapshot): PersonalPlansUi = PersonalPlansUi(
    read = snapshot.read.toPage(),
    plans = sdkValues(snapshot.plans.len(), snapshot.plans::get, ::planUi),
    step = snapshot.step?.let(::stepUi),
    errorPlan = snapshot.errorPlan,
    errorId = snapshot.errorId,
)

private fun strings(list: StringList): List<String> = sdkValues(list.len(), list::get) { it }

private fun planUi(row: SidecarPersonalPlanRow) = PersonalPlanUi(
    key = row.key, name = row.name, company = row.company, state = row.state, account = row.account, knownAccount = row.knownAccount,
    resetMillis = row.resetMillis, retryMillis = row.retryMillis, waitAtLimit = row.waitAtLimit, background = row.background, usageUrl = row.usageUrl,
    canConnect = row.canConnect, canSignInAgain = row.canSignInAgain, canUseAnother = row.canUseAnother, canDisconnect = row.canDisconnect,
    canTryAgain = row.canTryAgain, canSetLimitWait = row.canSetLimitWait, canSetBackground = row.canSetBackground, connectError = row.connectError,
    apps = sdkValues(row.apps.len(), row.apps::get) { PlanAppUi(it.key, it.harness, it.name, it.allowed) },
    appsWarn = row.appsWarn,
    tierId = row.tierId,
)

private fun stepUi(step: SidecarPersonalPlanStep) = PlanStepUi(
    revision = step.revision, kind = step.kind, act = step.act, plan = step.plan, planName = step.planName, company = step.company,
    changed = step.changed, text = step.text, exposed = strings(step.exposedLines), private = strings(step.privateLines), code = step.code,
    address = step.address, expireMillis = step.expireMillis, account = step.account, newAccount = step.newAccount,
)
