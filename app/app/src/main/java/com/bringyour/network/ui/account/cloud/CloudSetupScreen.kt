package com.bringyour.network.ui.account.cloud

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.scheduleDate
import com.bringyour.network.ui.bot.tiers.TiersOverAct
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarCloudSetupViewController

/** What the setup asks for. */
internal interface CloudSetupActions {
    fun refresh() = Unit
    fun back() = Unit
    fun chooseCloud(cloudId: String) = Unit
    fun signIn() = Unit
    fun cancelSignIn() = Unit
    fun setConsoleLink(link: String) = Unit
    fun openConsoleAgain() = Unit
    fun searchProjects(text: String) = Unit
    fun chooseProject(projectId: String) = Unit
    fun chooseKind(kindId: String) = Unit
    fun setStoreOn(on: Boolean) = Unit
    fun next() = Unit
    fun chooseRegion(regionId: String) = Unit
    fun compareRegions() = Unit
    fun chooseSize(sizeId: String) = Unit
    fun setDisk(diskGib: Long) = Unit
    fun refreshPrice() = Unit
    fun create(price: CloudPrice) = Unit
    fun cancelCreate() = Unit
    fun tryAgain() = Unit
    fun deleteMade() = Unit
    fun dismissNotice() = Unit
}

/** Where the setup leads, null where the page it is on has no way there. */
internal class CloudLinks(
    val approvals: (() -> Unit)? = null,
    // CL10 of a machine, or of all with ""
    val machines: ((key: String) -> Unit)? = null,
    // ST7: the machine holds the storage now, and what this network keeps moves there
    val moveStorage: (() -> Unit)? = null,
)

/** CL1 to CL9: a machine in the person's own cloud, a step at a time. */
@Composable
internal fun CloudSetupScreen(
    viewModel: CloudSetupViewModel,
    entry: CloudEntry,
    onBack: () -> Unit,
    resumeKey: String = "",
    links: CloudLinks = CloudLinks(),
) {
    val page = remember(viewModel, entry) { viewModel.page(entry, resumeKey) }
    val host by viewModel.hostState.collectAsState()
    val actions = remember(page) {
        object : CloudSetupActions {
            private inline fun ask(act: SidecarCloudSetupViewController.() -> Unit) {
                page.controller?.act()
            }

            override fun refresh() = ask { refresh() }
            override fun back() = ask { back() }
            override fun chooseCloud(cloudId: String) = ask { chooseCloud(cloudId) }
            override fun signIn() = ask { signIn() }
            override fun cancelSignIn() = ask { cancelSignIn() }
            override fun setConsoleLink(link: String) = ask { setConsoleLink(link) }
            override fun openConsoleAgain() = ask { openConsoleAgain() }
            override fun searchProjects(text: String) = ask { searchProjects(text) }
            override fun chooseProject(projectId: String) = ask { chooseProject(projectId) }
            override fun chooseKind(kindId: String) = ask { chooseKind(kindId) }
            override fun setStoreOn(on: Boolean) = ask { setStoreOn(on) }
            override fun next() = ask { next() }
            override fun chooseRegion(regionId: String) = ask { chooseRegion(regionId) }
            override fun compareRegions() = ask { compareRegions() }
            override fun chooseSize(sizeId: String) = ask { chooseSize(sizeId) }
            override fun setDisk(diskGib: Long) = ask { setDiskGib(diskGib) }
            override fun refreshPrice() = ask { refreshPrice() }
            override fun create(price: CloudPrice) = ask { create(price.version) }
            override fun cancelCreate() = ask { cancelCreate() }
            override fun tryAgain() = ask { tryAgain() }
            override fun deleteMade() = ask { deleteMade() }
            override fun dismissNotice() = ask { dismissNotice() }
        }
    }
    val ui = page.shown()
    val making = ui?.machine?.takeIf { ui.stepId == Sdk.SidecarCloudSetupMaking }?.key.orEmpty()
    if (ui != null) LaunchedEffect(viewModel, making) { viewModel.made(making) }
    CloudSetupFrame(ui, host, actions, links, onBack)
    if (ui?.needsTiers == true) TiersOverAct(onNotNow = actions::cancelCreate)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun CloudSetupFrame(
    ui: CloudSetupUi?,
    host: SidecarHostState,
    actions: CloudSetupActions,
    links: CloudLinks,
    onBack: () -> Unit,
) {
    val back = if (ui?.canGoBack == true) actions::back else onBack
    BackHandler(enabled = ui?.canGoBack == true, onBack = back)
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read, host,
        empty = stringResource(R.string.cloud_setup_test_version),
        failed = stringResource(R.string.cloud_setup_unavailable),
        notAllowed = stringResource(R.string.cloud_setup_not_here),
    )
    val step = ui?.stepId ?: Sdk.SidecarCloudSetupCloud
    val notice = ui?.notice?.let { setupNotice(it, ui.choice.cloudId, ui.leftCloudId) }
    val left = ui?.left?.let { cloudLeftWords(it) }
    val notes = ui?.let { setupNotes(it) }.orEmpty()
    KitScreen(
        title = stringResource(stepTitle(step)),
        onBack = back,
        overflow = links.machines.takeIf { step == Sdk.SidecarCloudSetupCloud }?.let { open ->
            listOf(KitAction(stringResource(R.string.cloud_machines_title)) { open("") })
        }.orEmpty(),
        foot = setupFoot(ui, actions, links, onBack),
    ) {
        KitColumn {
            if (notice != null) {
                block("notice") {
                    KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true)
                }
            }
            left?.invoke(this)
            // a machine that is made is shown whatever became of the list of clouds
            if (step == Sdk.SidecarCloudSetupMaking || step == Sdk.SidecarCloudSetupDone) {
                ui?.let { making(it, actions, links) }
            } else if (step == Sdk.SidecarCloudSetupCloud && ui?.missingId == Sdk.SidecarCloudMissingTestVersion) {
                block("missing") { KitMessage(stringResource(R.string.cloud_setup_test_version), inCard = true) }
            } else {
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                    when (step) {
                        Sdk.SidecarCloudSetupCloud -> clouds(ui, actions)
                        Sdk.SidecarCloudSetupAccount -> projects(ui, actions)
                        Sdk.SidecarCloudSetupKind -> kinds(ui, actions)
                        Sdk.SidecarCloudSetupPlace -> block("place") { Place(ui, actions) }
                    }
                }
            }
            notes.forEach { note(it) }
        }
    }
}

@StringRes
private fun stepTitle(stepId: String): Int = when (stepId) {
    Sdk.SidecarCloudSetupAccount -> R.string.cloud_step_account
    Sdk.SidecarCloudSetupKind -> R.string.cloud_step_kind
    Sdk.SidecarCloudSetupPlace -> R.string.cloud_step_place
    Sdk.SidecarCloudSetupMaking -> R.string.cloud_state_creating
    Sdk.SidecarCloudSetupDone -> R.string.done
    else -> R.string.cloud_setup_title
}

@Composable
private fun setupNotice(notice: CloudNotice, cloudId: String, leftCloudId: String): String = when (notice.id) {
    Sdk.SidecarCloudSetupNoticeDeleted -> stringResource(R.string.cloud_notice_deleted)
    Sdk.SidecarCloudSetupNoticeCheck -> stringResource(R.string.storage_act_check)
    else -> cloudError(notice.errorId, notice.text, cloudId, leftCloudId)
}

private val cloudEnclaves = setOf(Sdk.SidecarCloudKindAgentsEnclave, Sdk.SidecarCloudKindIndexerEnclave)

/** What stays said at a step: what the cloud is asked and may see, what is kept, and who bills. */
@Composable
private fun setupNotes(ui: CloudSetupUi): List<String> = when (ui.stepId) {
    Sdk.SidecarCloudSetupAccount -> listOf(cloudSignIn(ui.choice.cloudId), cloudBills(ui.choice.cloudId))
    Sdk.SidecarCloudSetupPlace -> listOfNotNull(
        cloudLabel(ui.choice.kindId, ui.choice.cloudId, ui.price?.confidentialId.orEmpty()),
        cloudBills(ui.choice.cloudId),
        if (ui.choice.cloudId == Sdk.SidecarCloudAmazon) cloudSignIn(ui.choice.cloudId) else null,
    )
    Sdk.SidecarCloudSetupMaking -> if (ui.actId.isEmpty() || ui.actId == Sdk.SidecarCloudSetupActSignIn) emptyList() else listOfNotNull(
        stringResource(R.string.cloud_making_goes_on),
        // only the running app can finish an enclave, and Android may end one that isn't in front (decision 1260)
        if ((ui.machine?.kindId ?: ui.choice.kindId) in cloudEnclaves) stringResource(R.string.cloud_making_keep_open) else null,
    )
    Sdk.SidecarCloudSetupDone -> listOf(stringResource(R.string.cloud_key_keeps), cloudBills(ui.machine?.cloudId.orEmpty()))
    else -> emptyList()
}

/** The one act of the step, with the price over the button that agrees to it. */
private fun setupFoot(
    ui: CloudSetupUi?,
    actions: CloudSetupActions,
    links: CloudLinks,
    onBack: () -> Unit,
): (@Composable ColumnScope.() -> Unit)? = when (ui?.stepId) {
    Sdk.SidecarCloudSetupAccount -> when {
        ui.actId == Sdk.SidecarCloudSetupActSignIn -> cloudSignInFoot(actions::cancelSignIn)
        ui.accountName.isNotEmpty() && ui.projects == null -> ({
            KitButton(KitAction(stringResource(R.string.continue_txt), onClick = actions::next), KitWeight.Primary, fill = true)
        })
        ui.projects == null -> ({
            KitButton(KitAction(stringResource(R.string.cloud_step_account), enabled = ui.canSignIn, onClick = actions::signIn), KitWeight.Primary, fill = true)
        })
        else -> null
    }
    Sdk.SidecarCloudSetupKind -> ({
        KitButton(
            KitAction(stringResource(R.string.continue_txt), enabled = ui.choice.kindId.isNotEmpty(), onClick = actions::next),
            KitWeight.Primary,
            fill = true,
        )
    })
    Sdk.SidecarCloudSetupPlace -> ({ PlaceFoot(ui, actions) })
    Sdk.SidecarCloudSetupMaking -> when {
        // of a failed making, which goes on by itself once the person signed in
        ui.actId == Sdk.SidecarCloudSetupActSignIn -> cloudSignInFoot(actions::cancelSignIn)
        ui.machine?.stateId != Sdk.SidecarCloudMachineFailed -> null
        else -> ({
            val busy = ui.actId == Sdk.SidecarCloudSetupActDelete
            val delete = KitAction(stringResource(R.string.cloud_delete_made), danger = true, onClick = actions::deleteMade)
            if (ui.canTryAgain) {
                val again = KitAction(stringResource(if (ui.signsInFirst) R.string.cloud_step_account else R.string.try_again), onClick = actions::tryAgain)
                KitButtonPair(
                    secondary = { KitButton(delete, KitWeight.Secondary, fill = true, busy = busy) },
                    primary = { KitButton(again, KitWeight.Primary, fill = true) },
                )
            } else {
                KitButton(delete, KitWeight.Secondary, fill = true, busy = busy)
            }
        })
    }
    Sdk.SidecarCloudSetupDone -> ({
        val move = links.moveStorage.takeIf { ui.machine?.holdsStore == true || ui.choice.storeOn }
        val done = KitAction(stringResource(R.string.done), onClick = onBack)
        if (move == null) {
            KitButton(done, KitWeight.Primary, fill = true)
        } else {
            KitButtonPair(
                secondary = { KitButton(done, KitWeight.Secondary, fill = true) },
                primary = { KitButton(KitAction(stringResource(R.string.storage_move_title), onClick = move), KitWeight.Primary, fill = true) },
            )
        }
    })
    else -> null
}

/** While the cloud's page is open. */
internal fun cloudSignInFoot(onCancel: () -> Unit): @Composable ColumnScope.() -> Unit = {
    KitButton(KitAction(stringResource(R.string.cancel), onClick = onCancel), KitWeight.Secondary, fill = true)
}

private fun KitColumnScope.clouds(ui: CloudSetupUi?, actions: CloudSetupActions) {
    ui?.clouds?.forEach { cloud ->
        group(cloud.id) {
            KitRow(
                title = cloudName(cloud.id),
                supporting = kitFacts(*cloud.kindIds.map { cloudKind(it) }.toTypedArray()),
                end = KitEnd.Go(),
                onClick = { actions.chooseCloud(cloud.id) },
            )
        }
        block("about-${cloud.id}") { CloudAbout(cloud) }
    }
}

/** Under each cloud, what it is to use it: who bills, where the sign-in stays, and where AWS runs enclaves. */
@Composable
private fun CloudAbout(cloud: CloudOffer) {
    val enclaves = cloud.id == Sdk.SidecarCloudAmazon && cloud.kindIds.any { it != Sdk.SidecarCloudKindIndexer }
    KitNote(
        listOfNotNull(
            if (enclaves) stringResource(R.string.cloud_aws_enclave_regions) else null,
            cloudBills(cloud.id),
            cloudSignIn(cloud.id),
        ).joinToString(" "),
    )
}

private const val SEARCHED_FROM = 12

/** CL2: what Google will ask for, then the projects of the account. */
private fun KitColumnScope.projects(ui: CloudSetupUi?, actions: CloudSetupActions) {
    if (ui == null) return
    val projects = ui.projects
    if (projects == null) {
        if (ui.accountName.isNotEmpty()) {
            group("account") {
                KitRow(
                    title = ui.accountName,
                    supporting = stringResource(R.string.cloud_project),
                    end = KitEnd.Act(KitAction(stringResource(R.string.change), onClick = actions::signIn)),
                )
            }
        } else {
            block("asks") { KitNote(stringResource(R.string.cloud_google_asks)) }
            block("keeps") { KitNote(stringResource(R.string.cloud_key_keeps)) }
        }
        if (!ui.canSignIn) block("browser") { KitMessage(stringResource(R.string.cloud_error_no_browser), inCard = true) }
        return
    }
    if (SEARCHED_FROM < ui.projectCount || ui.projectSearch.isNotEmpty()) {
        block("search") {
            var typed by remember { mutableStateOf(TextFieldValue(ui.projectSearch)) }
            KitSearch(typed, { typed = it; actions.searchProjects(it.text) }, stringResource(R.string.cloud_project_search))
        }
    }
    if (projects.isEmpty()) {
        block("none") {
            KitMessage(stringResource(if (ui.projectSearch.isEmpty()) R.string.cloud_projects_none else R.string.cloud_projects_no_match))
        }
        return
    }
    rows(projects, key = { it.id }) { project ->
        KitRow(
            title = project.name.ifEmpty { project.id },
            supporting = if (project.billingOff) stringResource(R.string.cloud_project_no_billing) else project.id.takeIf { it != project.name && project.name.isNotEmpty() },
            end = if (ui.actId.isEmpty()) KitEnd.Go() else KitEnd.None,
            enabled = !project.billingOff && ui.actId.isEmpty(),
            onClick = { actions.chooseProject(project.id) },
        )
    }
    if (projects.size < ui.projectCount) block("more") { KitNote(stringResource(R.string.cloud_projects_more)) }
}

/** CL4: the kinds, each with what its cloud can see of it, and whether it holds the network's storage. */
private fun KitColumnScope.kinds(ui: CloudSetupUi?, actions: CloudSetupActions) {
    val cloud = ui?.cloud ?: return
    group("kinds") {
        cloud.kindIds.forEach { kindId ->
            KitRow(
                title = cloudKind(kindId),
                supporting = cloudSees(kindId, cloud.id),
                end = KitEnd.Choice(kindId == ui.choice.kindId),
                onClick = { actions.chooseKind(kindId) },
            )
        }
    }
    if (ui.canHoldStore && ui.choice.kindId.isNotEmpty() && ui.choice.kindId != Sdk.SidecarCloudKindAgentsEnclave) {
        group("store") {
            KitRow(
                title = stringResource(R.string.cloud_store_switch),
                supporting = stringResource(R.string.cloud_store_line),
                end = KitEnd.Switch(ui.choice.storeOn, actions::setStoreOn),
            )
        }
    }
}

private const val REGION = "region"
private const val SIZE = "size"
private const val DISK = "disk"

/** CL5: where and how big, one row each. */
@Composable
private fun Place(ui: CloudSetupUi?, actions: CloudSetupActions) {
    val choice = ui?.choice ?: return
    var open by rememberSaveable { mutableStateOf("") }
    val creating = ui.actId.isNotEmpty()
    KitGroup {
        KitRow(
            title = stringResource(R.string.cloud_region),
            supporting = ui.regions.find { it.id == choice.regionId }?.let { cloudRegionFacts(it) },
            end = KitEnd.Go(choice.regionId.ifEmpty { stringResource(R.string.cloud_choose) }),
            enabled = !creating,
            onClick = { open = REGION },
        )
        KitRow(
            title = stringResource(R.string.storage_move_size),
            end = KitEnd.Go(cloudSize(choice.sizeId)),
            enabled = !creating,
            onClick = { open = SIZE },
        )
        KitRow(
            title = stringResource(R.string.cloud_disk),
            end = KitEnd.Go(cloudDisk(choice.diskGib)),
            enabled = !creating,
            onClick = { open = DISK },
        )
    }
    ui.price?.let { PriceParts(it, cloudName(choice.cloudId)) }
    when (open) {
        REGION -> CloudPick(
            title = stringResource(R.string.cloud_region),
            ids = ui.regions,
            chosen = ui.regions.find { it.id == choice.regionId },
            words = { it.id },
            about = { cloudRegionFacts(it) },
            onPick = { actions.chooseRegion(it.id) },
            onDismiss = { open = "" },
            foot = if (!ui.canCompare || ui.regions.any { it.hourNanoUsd != 0L }) null else ({ CompareRegions(ui, actions) }),
        )
        SIZE -> CloudPick(
            title = stringResource(R.string.storage_move_size),
            ids = ui.cloud?.sizeIds.orEmpty(),
            chosen = choice.sizeId,
            words = { cloudSize(it) },
            onPick = actions::chooseSize,
            onDismiss = { open = "" },
        )
        DISK -> CloudPick(
            title = stringResource(R.string.cloud_disk),
            ids = remember(choice.diskGib) { cloudDisks(choice.diskGib) },
            chosen = choice.diskGib,
            words = { cloudDisk(it) },
            onPick = actions::setDisk,
            onDismiss = { open = "" },
        )
    }
}

/** What the month's price consists of, and the day of the cloud's list that it is from. */
@Composable
private fun PriceParts(price: CloudPrice, cloud: String) {
    val locale = LocalConfiguration.current.locales[0]
    KitGroup(Modifier.padding(top = KitSpace.m)) {
        KitFacts(
            listOf(
                R.string.cloud_part_vm to price.machineMicros,
                R.string.cloud_disk to price.diskMicros,
                R.string.cloud_price_boot_disk to price.bootDiskMicros,
                R.string.cloud_price_address to price.addressMicros,
            ).filter { (_, micros) -> 0 < micros }.map { (name, micros) -> KitFact(stringResource(name), stringResource(R.string.cloud_cost_month, cloudMoney(micros))) },
        )
    }
    scheduleDate(price.pricesDate, locale)?.let { KitNote(stringResource(R.string.cloud_price_date, cloud, it), Modifier.padding(top = KitSpace.s)) }
}

/** The compare asks each region for its time, which the cloud sees: it says so and waits for the tap. */
@Composable
private fun CompareRegions(ui: CloudSetupUi, actions: CloudSetupActions) {
    val failed = ui.regionsRead.errorId.isNotEmpty() || ui.regionsRead.shown.retry
    KitNote(stringResource(if (failed) R.string.cloud_region_unavailable else R.string.cloud_region_connection))
    KitButton(
        KitAction(stringResource(R.string.cloud_region_compare), onClick = actions::compareRegions),
        KitWeight.Secondary,
        fill = true,
        busy = ui.comparing,
    )
}

@Composable
private fun PlaceFoot(ui: CloudSetupUi, actions: CloudSetupActions) {
    val price = ui.price
    val cloud = cloudName(ui.choice.cloudId)
    KitNote(
        when {
            price != null && ui.accountName.isNotEmpty() ->
                stringResource(R.string.cloud_price_billed_to, cloudMoney(price.monthlyMicros), cloud, pageName(ui.accountName))
            price != null -> stringResource(R.string.cloud_price_about, cloudMoney(price.monthlyMicros), cloud)
            ui.priceRead.errorId.isNotEmpty() -> cloudError(ui.priceRead.errorId, "", ui.choice.cloudId)
            ui.priceRead.shown.retry -> stringResource(R.string.cloud_price_unread)
            ui.choice.regionId.isEmpty() -> stringResource(R.string.cloud_price_needs_region)
            else -> stringResource(R.string.cloud_price_reading)
        },
        Modifier.padding(bottom = KitSpace.s),
    )
    if (price == null && ui.priceRead.shown.retry) {
        KitButton(KitAction(stringResource(R.string.retry), onClick = actions::refreshPrice), KitWeight.Secondary, fill = true)
    } else {
        KitButton(
            KitAction(stringResource(R.string.create), enabled = price != null) { price?.let(actions::create) },
            KitWeight.Primary,
            fill = true,
            busy = ui.actId.isNotEmpty(),
        )
    }
}

/** CL3, CL6, CL7 and CL9: the making, what it waits for, and what was made. */
private fun KitColumnScope.making(ui: CloudSetupUi, actions: CloudSetupActions, links: CloudLinks) {
    val machine = ui.machine
    if (machine == null) {
        block("waits") { KitMessage(stringResource(R.string.cloud_state_creating)) }
        return
    }
    if (ui.waitsForConsole) {
        block("console") {
            CloudConsoleWait(ui.canPasteLink, ui.linkErrorId, actions::setConsoleLink, actions::openConsoleAgain)
        }
    }
    if (ui.waitsForApproval) {
        block("approval") {
            KitAttention(
                title = stringResource(R.string.cloud_waits_approval),
                actions = listOfNotNull(links.approvals?.let { KitAction(stringResource(R.string.other_device_review), onClick = it) }),
            )
        }
    }
    if (machine.stateId == Sdk.SidecarCloudMachineFailed) {
        block("failed") { KitMessage(cloudError(machine.errorId, machine.errorText, machine.cloudId), inCard = true) }
    }
    if (ui.stepId == Sdk.SidecarCloudSetupMaking) {
        group("steps") { ui.steps.forEach { KitRow(title = stringResource(stepWords(it.id)), end = stepState(it.stateId)) } }
    }
    group("machine") { KitFacts(cloudFacts(machine)) }
    val manage = links.machines.takeIf { ui.stepId == Sdk.SidecarCloudSetupDone }
    if (manage != null) {
        group("manage") { KitRow(title = stringResource(R.string.site_manage), end = KitEnd.Go(), onClick = { manage(machine.key) }) }
    }
}

/** Where a machine is, how big, and about what it costs. */
@Composable
internal fun cloudFacts(machine: CloudMachine, kind: Boolean = true): List<KitFact> = buildList {
    // a page whose title says the kind leaves it out
    if (kind) add(KitFact(cloudName(machine.cloudId), cloudKind(machine.kindId)))
    if (machine.accountName.isNotEmpty()) {
        add(KitFact(stringResource(if (machine.cloudId == Sdk.SidecarCloudAmazon) R.string.account else R.string.cloud_project), machine.accountName))
    }
    if (machine.regionId.isNotEmpty()) add(KitFact(stringResource(R.string.cloud_region), machine.regionId))
    if (machine.sizeId.isNotEmpty()) {
        add(KitFact(stringResource(R.string.storage_move_size), kitFacts(cloudSize(machine.sizeId), machine.diskGib.takeIf { it != 0L }?.let { cloudDisk(it) }).orEmpty()))
    }
    if (machine.monthlyMicros != 0L) {
        add(KitFact(stringResource(R.string.cloud_cost), stringResource(R.string.cloud_cost_month, cloudMoney(machine.monthlyMicros))))
    }
}

@StringRes
private fun stepWords(stepId: String): Int = when (stepId) {
    Sdk.SidecarCloudMakeInvite -> R.string.cloud_make_invite
    Sdk.SidecarCloudMakeCreate -> R.string.cloud_make_create
    Sdk.SidecarCloudMakeBoot -> R.string.cloud_make_boot
    Sdk.SidecarCloudMakeEnroll -> R.string.cloud_make_enroll
    Sdk.SidecarCloudMakeEvidence -> R.string.cloud_make_evidence
    Sdk.SidecarCloudMakeAdmit -> R.string.cloud_make_admit
    else -> R.string.cloud_make_designate
}

@Composable
private fun stepState(stateId: String): KitEnd = when (stateId) {
    Sdk.SidecarCloudMakeDone -> KitEnd.Status(KitDot.Good, stringResource(R.string.done))
    Sdk.SidecarCloudMakeCurrent -> KitEnd.Busy(stringResource(R.string.cloud_state_creating))
    Sdk.SidecarCloudMakeFailed -> KitEnd.Status(KitDot.Failed, stringResource(R.string.bot_work_step_failed))
    else -> KitEnd.None
}

/** The way in from where a machine can live in the person's own cloud (B10's indexer, the store's, a harness). */
@Composable
internal fun CloudSetupEntry(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    KitGroup(modifier) {
        KitRow(
            title = stringResource(R.string.cloud_setup_entry),
            supporting = stringResource(R.string.cloud_setup_entry_line),
            end = KitEnd.Go(),
            onClick = onOpen,
        )
    }
}
