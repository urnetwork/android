package com.bringyour.network.ui.account.plans

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarPersonalPlanRow
import com.bringyour.sdk.SidecarPersonalPlanStep
import com.bringyour.sdk.SidecarPersonalPlansSnapshot
import com.bringyour.sdk.SidecarPlanMachineRow
import com.bringyour.sdk.SidecarPlanMachineRowList
import com.bringyour.sdk.StringList

/*
 * The person's own plans (DESIGN-UI A6 and T61) as the sdk's controller has
 * them, in plain values read once off the main thread.
 */

@Immutable
internal data class PersonalPlansUi(
    val read: PageRead = PageRead(kitShown("loading", "", false)),
    val plans: List<PersonalPlanUi> = emptyList(),
    val machinesOpen: Boolean = false,
    val machinesRead: PageRead = read,
    val machines: List<PlanMachineUi> = emptyList(),
    val machineCount: Int = 0,
    val moreMachines: Boolean = false,
    val step: PlanStepUi? = null,
    // the last act that was not done: a Sdk.SidecarPersonalPlanError* value, and whose
    val errorPlan: String = "",
    val errorMachine: String = "",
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
    val resetMillis: Long = 0,
    val waitAtLimit: Boolean = false,
    val canConnect: Boolean = false,
    val canReplace: Boolean = false,
    val canDisconnect: Boolean = false,
    val connectError: String = "",
    val apps: List<PlanAppUi> = emptyList(),
    val appsWarn: Boolean = false,
    val machines: List<PlanMachineUi> = emptyList(),
    // a Sdk.SidecarModelTier* value
    val tierId: String = "",
)

/** Another app on one of the person's computers. Only the switch of this device is turned here. */
@Immutable
internal data class PlanAppUi(val key: String, val deviceName: String, val here: Boolean, val harness: String, val name: String, val allowed: Boolean)

@Immutable
internal data class PlanMachineUi(
    val key: String,
    val name: String,
    val enclave: Boolean = false,
    // a Sdk.SidecarPlanMachine* state
    val state: String = "",
    val version: String = "",
    val account: String = "",
    val plan: String = "",
    val canSignIn: Boolean = false,
    val canSetUp: Boolean = false,
    val canDisconnect: Boolean = false,
    val canSetSandbox: Boolean = false,
    val sandbox: Boolean = false,
    val models: List<String> = emptyList(),
    val limits: List<PlanLimitUi> = emptyList(),
    val credits: Boolean = false,
    val workspace: Boolean = false,
)

@Immutable
internal data class PlanLimitUi(val group: String, val window: String, val leftBasisPoints: Long, val resetMillis: Long)

/** What is asked or shown on the way of an act: [kind] is a Sdk.SidecarPersonalPlanStep* value. */
@Immutable
internal data class PlanStepUi(
    val revision: String = "",
    val kind: String = "",
    val act: String = "",
    val plan: String = "",
    val planName: String = "",
    val company: String = "",
    val machineName: String = "",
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
    machinesOpen = snapshot.machinesOpen,
    machinesRead = snapshot.machinesRead.toPage(),
    machines = machinesUi(snapshot.machines),
    machineCount = snapshot.machineCount.toInt(),
    moreMachines = snapshot.moreMachines,
    step = snapshot.step?.let(::stepUi),
    errorPlan = snapshot.errorPlan,
    errorMachine = snapshot.errorMachine,
    errorId = snapshot.errorId,
)

private fun strings(list: StringList): List<String> = sdkValues(list.len(), list::get) { it }

private fun planUi(row: SidecarPersonalPlanRow) = PersonalPlanUi(
    key = row.key, name = row.name, company = row.company, state = row.state, account = row.account, resetMillis = row.resetMillis,
    waitAtLimit = row.waitAtLimit, canConnect = row.canConnect, canReplace = row.canReplace, canDisconnect = row.canDisconnect,
    connectError = row.connectError,
    apps = sdkValues(row.apps.len(), row.apps::get) { PlanAppUi(it.key, it.deviceName, it.here, it.harness, it.name, it.allowed) },
    appsWarn = row.appsWarn,
    machines = machinesUi(row.machines),
    tierId = row.tierId,
)

private fun machinesUi(rows: SidecarPlanMachineRowList): List<PlanMachineUi> = sdkValues(rows.len(), rows::get, ::machineUi)

private fun machineUi(row: SidecarPlanMachineRow) = PlanMachineUi(
    key = row.key, name = row.name, enclave = row.enclave, state = row.state, version = row.version, account = row.account, plan = row.plan,
    canSignIn = row.canSignIn, canSetUp = row.canSetUp, canDisconnect = row.canDisconnect, canSetSandbox = row.canSetSandbox, sandbox = row.sandbox,
    models = strings(row.models),
    limits = sdkValues(row.limits.len(), row.limits::get) { PlanLimitUi(it.group, it.window, it.leftBasisPoints, it.resetMillis) },
    credits = row.credits, workspace = row.workspace,
)

private fun stepUi(step: SidecarPersonalPlanStep) = PlanStepUi(
    revision = step.revision, kind = step.kind, act = step.act, plan = step.plan, planName = step.planName, company = step.company,
    machineName = step.machineName, changed = step.changed, text = step.text, exposed = strings(step.exposedLines),
    private = strings(step.privateLines), code = step.code, address = step.address, expireMillis = step.expireMillis, account = step.account,
    newAccount = step.newAccount,
)
