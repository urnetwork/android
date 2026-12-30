package com.bringyour.network.ui.account.bridge

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.goapps.goAppAudience
import com.bringyour.network.ui.bot.programs.workDuration
import com.bringyour.network.ui.bot.sessions.remoteLinkWords
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.signInAgain
import com.bringyour.network.ui.limits.limitText
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarPublishNameViewController

/** The public names of a computer's ports, and the sheet that gives one. [port] is the one the person came to publish, null for none. */
@Composable
internal fun PublishNamesScreen(
    page: SidecarPage<*, SidecarPublishNameViewController, PublishNamesUi>,
    port: Long?,
    host: SidecarHostState,
    openApprovals: () -> Unit,
    // the network's own domains (TM9)
    openDomains: () -> Unit,
    onBack: () -> Unit,
) {
    val actions = remember(page) { publishNamesActions(page) }
    // the sheet opens once for a visit, and not again over a rotation or a background
    var begun by rememberSaveable { mutableStateOf(port == null) }
    val holder = page.holder
    LaunchedEffect(holder) {
        if (!begun && port != null && holder != null) {
            begun = true
            actions.openForm(port)
        }
    }
    // the open sheet offers a domain that was added there
    var toDomains by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(holder) {
        if (toDomains && holder != null) {
            toDomains = false
            actions.refresh()
        }
        onPauseOrDispose {}
    }
    PublishNamesFrame(
        page.shown(),
        host,
        actions,
        openApprovals,
        openDomains = {
            toDomains = true
            openDomains()
        },
        onBack = onBack,
    )
}

private fun publishNamesActions(page: SidecarPage<*, SidecarPublishNameViewController, PublishNamesUi>) = object : PublishNamesActions {
    override fun refresh() = act { refresh() }
    override fun openForm(port: Long) = act { openForm(port) }
    override fun openAgain(key: String) = act { openAgain(key) }
    override fun setPort(text: String) = act { setPort(text) }
    override fun setName(text: String) = act { setName(text) }
    override fun setChoice(audienceId: String, durationMillis: Long) = act { setChoice(audienceId, durationMillis) }
    override fun setDomain(domain: String) = act { setDomain(domain) }
    override fun setRecordWay(recordWayId: String) = act { setRecordWay(recordWayId) }
    override fun publish(digest: String) = act { publish(digest) }
    override fun allowHost(key: String) = act { allowHost(key) }
    override fun checkRecords(key: String) = act { checkRecords(key) }
    override fun closeForm() = act { closeForm() }
    override fun newLink(key: String) = act { newLink(key) }
    override fun stop(key: String) = act { stopName(key) }
    override fun forget(key: String) = act { forgetName(key) }

    private inline fun act(action: SidecarPublishNameViewController.() -> Unit) {
        page.controller?.action()
    }
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun PublishNamesFrame(
    ui: PublishNamesUi?,
    host: SidecarHostState,
    actions: PublishNamesActions,
    openApprovals: () -> Unit,
    openDomains: () -> Unit,
    onBack: () -> Unit,
) {
    var opened by rememberSaveable { mutableStateOf("") }
    var stopping by rememberSaveable { mutableStateOf("") }
    var renewing by rememberSaveable { mutableStateOf("") }
    val read = ui?.read ?: pageReadOf(host)
    val holder = ui?.deviceName?.ifEmpty { null }?.let { pageName(it) } ?: stringResource(R.string.sessions_device_unknown)
    val failed = if (read.errorId.isEmpty()) stringResource(R.string.load_failed) else remoteLinkWords(read.errorId, holder)
    val words = pageWords(read, host, empty = stringResource(R.string.publish_name_empty), failed = failed, unavailable = if (read.errorId.isEmpty()) null else failed)
    val unavailable = ui?.unavailableId?.let(::publishNameUnavailable)?.let { stringResource(it) }
    // one with an address of the network's own, in the list's place
    val open = ui?.names?.firstOrNull { it.key == opened && it.hasPage }?.takeIf { unavailable == null }
    LaunchedEffect(ui, open) { if (ui != null && open == null) opened = "" }
    if (open != null) {
        BackHandler { opened = "" }
        OwnNameFrame(
            open,
            actions,
            overflow = nameActions(open, actions, onNewLink = { renewing = open.key }) { stopping = open.key },
            onBack = { opened = "" },
        )
    } else KitScreen(
        title = stringResource(R.string.publish_name_title),
        onBack = onBack,
        primary = if (ui == null || unavailable != null || read.isLoading) null else {
            KitAction(stringResource(R.string.publish_name_new), enabled = ui.form == null) { actions.openForm(0) }
        },
    ) {
        KitColumn {
            if (unavailable != null) {
                note(unavailable, key = "unavailable")
                return@KitColumn
            }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2) {
                if (ui == null) return@read
                if (ui.cloudComputer) block("cloud") { KitNote(stringResource(R.string.publish_name_cloud_note)) }
                ui.names.filter { it.asks }.forEach { name ->
                    block("asking:" + name.key) { AskingName(name, openApprovals) { stopping = name.key } }
                }
                rows(ui.names.filterNot { it.asks }, { "name:" + it.key }) { name ->
                    NameRow(name, actions, onOpen = { opened = name.key }, onNewLink = { renewing = name.key }) { stopping = name.key }
                }
            }
        }
    }
    if (unavailable != null) return
    ui?.names?.firstOrNull { it.key == stopping && it.canStop }?.let { name ->
        KitConfirm(
            title = stringResource(R.string.publish_name_stop_title, pageAddress(name.host)),
            body = stringResource(R.string.publish_name_stop_line),
            confirm = KitAction(stringResource(R.string.publish_name_stop), danger = true, enabled = !name.working) {
                stopping = ""
                actions.stop(name.key)
            },
            onDismiss = { stopping = "" },
        )
    }
    ui?.names?.firstOrNull { it.key == renewing && it.canNewLink }?.let { name ->
        NewLinkQuestion(name, onDismiss = { renewing = "" }) {
            renewing = ""
            actions.newLink(name.key)
        }
    }
    ui?.form?.let { PublishNameSheet(it, ui.cloudComputer, actions, openDomains) }
}

/** Before the link that others have stops working. */
@Composable
private fun NewLinkQuestion(name: PublishedNameUi, onDismiss: () -> Unit, onYes: () -> Unit) = KitConfirm(
    title = stringResource(R.string.publish_name_new_link_title, pageAddress(name.host)),
    body = stringResource(R.string.publish_name_new_link_line),
    confirm = KitAction(stringResource(R.string.publish_name_new_link), enabled = !name.working, onClick = onYes),
    onDismiss = onDismiss,
)

// its approval waits for the person
private val PublishedNameUi.asks: Boolean get() = stateId == Sdk.SidecarPublishNameStateAsking && approvalId.isNotEmpty()

// its records and what is left to do for its address need a page of their own
private val PublishedNameUi.hasPage: Boolean
    get() = own && (stateId == Sdk.SidecarPublishNameStateOpening || stateId == Sdk.SidecarPublishNameStateOpen)

/** One whose approval waits. The person reads that where every approval is answered, and never here. */
@Composable
private fun AskingName(name: PublishedNameUi, openApprovals: () -> Unit, onStop: () -> Unit) = KitAttention(
    title = pageAddress(name.host),
    actions = listOfNotNull(
        KitAction(stringResource(R.string.bot_thr_review), onClick = openApprovals),
        if (name.canStop) KitAction(stringResource(R.string.publish_name_stop), danger = true, enabled = !name.working, onClick = onStop) else null,
    ),
    body = publishNameLines(name),
)

/** What can be done with a name that is no request any more. */
@Composable
private fun nameActions(name: PublishedNameUi, actions: PublishNamesActions, onNewLink: () -> Unit, onStop: () -> Unit): List<KitAction> {
    val copy = rememberKitCopy()
    val links = LocalUriHandler.current
    val label = stringResource(R.string.publish_name_title)
    // the address comes from that computer: a page of the web, and nothing else that a link can start
    val isOpen = name.stateId == Sdk.SidecarPublishNameStateOpen && name.url.startsWith("https://")
    return listOfNotNull(
        if (isOpen) KitAction(stringResource(R.string.widget_open)) { runCatching { links.openUri(name.url) } } else null,
        if (isOpen) KitAction(stringResource(if (name.urlSecret) R.string.vless_copy_link else R.string.copy)) { copy(label, name.url, true) } else null,
        if (name.canNewLink) KitAction(stringResource(R.string.publish_name_new_link), onClick = onNewLink) else null,
        if (name.canAgain) KitAction(stringResource(R.string.publish_name_again)) { actions.openAgain(name.key) } else null,
        if (name.canStop) KitAction(stringResource(R.string.publish_name_stop), danger = true, onClick = onStop) else null,
        if (name.canForget) KitAction(stringResource(R.string.publish_name_forget)) { actions.forget(name.key) } else null,
    )
}

@Composable
private fun NameRow(name: PublishedNameUi, actions: PublishNamesActions, onOpen: () -> Unit, onNewLink: () -> Unit, onStop: () -> Unit) {
    val host = pageAddress(name.host)
    val menu = if (name.hasPage) emptyList() else nameActions(name, actions, onNewLink, onStop)
    KitRow(
        title = host,
        titleLines = KIT_WHOLE,
        supporting = publishNameLines(name),
        end = when {
            name.working -> KitEnd.Busy(host)
            name.hasPage -> KitEnd.Go()
            menu.isEmpty() -> KitEnd.None
            else -> KitEnd.Menu(menu, host)
        },
        onClick = if (name.hasPage) onOpen else null,
    )
}

/** Where a name stands. That it is up is said of an open one alone. */
@Composable
internal fun publishNameState(name: PublishedNameUi): String? = when (name.stateId) {
    Sdk.SidecarPublishNameStateAsking -> stringResource(R.string.publish_name_asking)
    Sdk.SidecarPublishNameStateOpening -> stringResource(publishNameOpening(name))
    Sdk.SidecarPublishNameStateOpen -> when {
        name.untilEnded -> stringResource(R.string.publish_name_open_until_ended)
        name.untilMillis <= 0 -> null
        else -> stringResource(R.string.bot_thr_until, pageDate(name.untilMillis, time = true))
    }
    // nobody can reach it now, and it opens by itself
    Sdk.SidecarPublishNameStateWaiting -> name.limit?.let { limitText(it) } ?: stringResource(publishNameWaits(name.waitsId))
    Sdk.SidecarPublishNameStateEnded -> name.limit?.let { limitText(it) } ?: stringResource(publishNameEnded(name.endedId))
    else -> null
}

/** Where it stands, that what was last asked of it didn't come through, what it is, and what its link does. */
@Composable
private fun publishNameLines(name: PublishedNameUi): String =
    listOfNotNull(
        publishNameState(name),
        publishNameOwnProblem(name.ownProblemId)?.let { stringResource(it) },
        publishNameFailed(name),
        publishNameFacts(name),
        publishNameLink(name),
    ).joinToString("\n")

/** That what was last asked of it didn't come through, null for nothing. */
@Composable
internal fun publishNameFailed(name: PublishedNameUi): String? = when {
    name.errorId == Sdk.SidecarPublishNameErrorFirstDays && 0 < name.untilErrorMillis ->
        stringResource(R.string.publish_name_error_first_days, pageDate(name.untilErrorMillis, time = true))
    else -> publishNameError(name.errorId)?.let { stringResource(it) }
}

/** What the link of one for whoever has it does, or that there is none. */
@Composable
internal fun publishNameLink(name: PublishedNameUi): String? = when {
    name.urlSecret -> stringResource(R.string.publish_name_link_secret)
    name.canNewLink && name.url.isEmpty() -> stringResource(R.string.publish_name_no_link)
    else -> null
}

/** What it leads to, and who may open it. */
@Composable
internal fun publishNameFacts(name: PublishedNameUi): String? = kitFacts(
    kitFacts(stringResource(R.string.publish_name_port), pageAddress(name.port.toString())),
    publishNameService(name.service),
    goAppAudience(name.audienceId),
)

@Composable
private fun publishNameService(service: String): String = if (service.isEmpty()) stringResource(R.string.publish_name_unknown_service) else pageName(service)

internal fun publishNameUnavailable(id: String): Int? = when (id) {
    "" -> null
    Sdk.SidecarPublishNameUnavailableOldDevice -> R.string.publish_name_old_device
    Sdk.SidecarPublishNameUnavailableEnclave -> R.string.publish_name_enclave_stopped
    else -> R.string.publish_name_none
}

/** What a name waits for that was open before its computer started again. One this build doesn't know failed. */
internal fun publishNameWaits(id: String): Int = when (id) {
    Sdk.SidecarPublishNameWaitsNetwork -> R.string.publish_name_waiting_network
    Sdk.SidecarPublishNameWaitsPortClosed -> R.string.publish_name_waiting_port_closed
    Sdk.SidecarPublishNameWaitsChanged -> R.string.publish_name_waiting_changed
    Sdk.SidecarPublishNameWaitsPlan -> R.string.publish_name_waiting_plan
    Sdk.SidecarPublishNameWaitsRules -> R.string.publish_name_waiting_rules
    Sdk.SidecarPublishNameWaitsTaken -> R.string.publish_name_waiting_taken
    else -> R.string.publish_name_waiting_failed
}

/** Why a name ended. One this build doesn't know failed. */
internal fun publishNameEnded(id: String): Int = when (id) {
    Sdk.SidecarPublishNameEndedRestarted -> R.string.publish_name_ended_restarted
    Sdk.SidecarPublishNameEndedTime -> R.string.publish_name_ended_time
    Sdk.SidecarPublishNameEndedStopped -> R.string.publish_name_ended_stopped
    Sdk.SidecarPublishNameEndedRefused -> R.string.publish_name_ended_refused
    Sdk.SidecarPublishNameEndedUnanswered -> R.string.publish_name_ended_unanswered
    Sdk.SidecarPublishNameEndedChanged -> R.string.publish_name_ended_changed
    Sdk.SidecarPublishNameEndedPortClosed -> R.string.publish_name_ended_port_closed
    Sdk.SidecarPublishNameEndedRules -> R.string.publish_name_ended_rules
    Sdk.SidecarPublishNameEndedTaken -> R.string.publish_name_ended_taken
    Sdk.SidecarPublishNameEndedCertificate -> R.string.publish_name_ended_certificate
    Sdk.SidecarPublishNameEndedNoInternet -> R.string.publish_name_ended_no_internet
    else -> R.string.publish_name_ended_failed
}

/** What is wrong with the port. A number that is none has words of its own. */
internal fun publishNamePortError(id: String): Int? = if (id == Sdk.SidecarPublishNameErrorInvalid) R.string.publish_name_error_port_number else publishNameError(id)

/** What is wrong with the name or the request, null for nothing. */
internal fun publishNameError(id: String): Int? = when (id) {
    "" -> null
    Sdk.SidecarPublishNameErrorInvalid -> R.string.publish_name_error_invalid
    Sdk.SidecarPublishNameErrorPortClosed -> R.string.publish_name_error_port_closed
    Sdk.SidecarPublishNameErrorPortOwn -> R.string.publish_name_error_port_own
    Sdk.SidecarPublishNameErrorTaken -> R.string.publish_name_error_taken
    Sdk.SidecarPublishNameErrorRules -> R.string.publish_name_error_rules
    Sdk.SidecarPublishNameErrorLimit -> R.string.publish_name_error_limit
    Sdk.SidecarPublishNameErrorNotReached -> R.string.publish_name_error_not_reached
    Sdk.SidecarPublishNameErrorOwnTaken -> R.string.publish_name_error_own_taken
    Sdk.SidecarPublishNameErrorOwnNone -> R.string.publish_name_error_own_none
    Sdk.SidecarPublishNameErrorRole -> R.string.publish_name_error_role
    Sdk.SidecarPublishNameErrorSignIn -> R.string.publish_name_error_sign_in
    Sdk.SidecarPublishNameErrorEntries -> R.string.publish_name_error_entries
    Sdk.SidecarPublishNameErrorRestricted -> R.string.publish_name_error_restricted
    Sdk.SidecarPublishNameErrorMapped -> R.string.publish_name_error_mapped
    Sdk.SidecarPublishNameErrorRefused -> R.string.publish_name_error_address_refused
    Sdk.SidecarPublishNameErrorNoInternet -> R.string.publish_name_error_no_internet
    else -> R.string.publish_name_error_failed
}

@Composable
private fun PublishNameSheet(form: PublishNameFormUi, cloudComputer: Boolean, actions: PublishNamesActions, openDomains: () -> Unit) {
    // everything that the yes is for: where it moved, its end has to be seen again
    val asked = rememberKitAsked(
        remember(form) {
            listOf(
                form.portText, form.service, form.host, form.audienceId, form.durationMillis, form.strangers, form.networkHost, form.showsNetwork,
                form.domain, form.recordWayId, form.alsoHost, form.termsUrl, form.termsVersion,
            ).joinToString("\n")
        },
    )
    KitSheet(
        title = stringResource(R.string.publish_name_give),
        onDismiss = actions::closeForm,
        asked = asked,
        foot = { PublishNameFoot(form, asked.read, actions) },
    ) { PublishNameContent(form, actions, openDomains, cloudComputer) }
}

/** The port, the name, who may open it and for how long, and then what follows from all of it. */
@Composable
internal fun PublishNameContent(form: PublishNameFormUi, actions: PublishNamesActions, openDomains: () -> Unit, cloudComputer: Boolean = false) {
    val locale = LocalConfiguration.current.locales[0]
    val untilEnded = stringResource(R.string.publish_name_until_ended)
    val enabled = form.stepId != Sdk.SidecarPublishNameStepWorking
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (form.portFixed) {
            KitGroup {
                KitFacts(
                    listOf(
                        KitFact(stringResource(R.string.publish_name_port), pageAddress(form.portText)),
                        KitFact(stringResource(R.string.approval_field_port_program), publishNameService(form.service)),
                    ),
                )
            }
            publishNamePortError(form.portErrorId)?.let { KitNote(stringResource(it), tone = KitTone.Danger) }
        } else {
            val known = form.portText.isNotEmpty() && !form.reading && form.portErrorId.isEmpty()
            Typed(
                shown = form.portText,
                label = stringResource(R.string.publish_name_port),
                error = publishNamePortError(form.portErrorId),
                note = if (known) publishNameService(form.service) else null,
                keyboard = KeyboardType.Number,
                enabled = enabled,
                onType = actions::setPort,
            )
        }
        PublishNameDomain(form, enabled, actions, openDomains)
        // each domain starts the name anew
        key(form.domain) {
            Typed(
                shown = form.name,
                label = stringResource(R.string.publish_name_field),
                error = publishNameError(form.nameErrorId),
                note = null,
                keyboard = KeyboardType.Ascii,
                enabled = enabled,
                onType = actions::setName,
            )
        }
        // whole, on as many lines as it needs
        if (form.host.isNotEmpty()) KitNote(pageAddress(form.host))
        if (form.alsoHost.isNotEmpty()) KitNote(stringResource(R.string.publish_name_also, pageAddress(form.alsoHost)))
        if (form.domain.isNotEmpty()) PublishNameWay(form, enabled, actions)
        if (cloudComputer) KitNote(stringResource(R.string.publish_name_cloud_note))
        KitSectionTitle(stringResource(R.string.go_app_publish_who))
        KitChoice(
            form.audienceIds.map { KitOption(it, goAppAudience(it)) },
            form.audienceId,
            onSelect = { actions.setChoice(it, form.durationMillis) },
            busy = !enabled,
        )
        KitSectionTitle(stringResource(R.string.go_app_publish_long))
        KitChoice(
            form.durationsMillis.map {
                KitOption(it, if (it == Sdk.SidecarPublishNameUntilEndedMillis) untilEnded else workDuration(it / 1000, locale))
            },
            form.durationMillis,
            onSelect = { actions.setChoice(form.audienceId, it) },
            busy = !enabled,
        )
        if (form.strangers) KitNote(stringResource(R.string.publish_name_strangers), tone = KitTone.Caution)
        if (form.showsNetwork) KitNote(stringResource(R.string.publish_name_network_shown, pageAddress(form.networkHost)))
        if (form.domain.isEmpty()) KitNote(stringResource(R.string.publish_name_next)) else PublishNameOwnEnd(form)
    }
}

/** A field whose text is checked in the sdk. It follows what that has until the person types. */
@Composable
private fun Typed(shown: String, label: String, error: Int?, note: String?, keyboard: KeyboardType, enabled: Boolean, onType: (String) -> Unit) {
    var isTyped by rememberSaveable { mutableStateOf(false) }
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(shown, TextRange(shown.length))) }
    LaunchedEffect(shown) { if (!isTyped && value.text != shown) value = TextFieldValue(shown, TextRange(shown.length)) }
    URTextInput(
        value = value,
        onValueChange = {
            val changed = it.text != value.text
            value = it
            if (changed) {
                isTyped = true
                onType(it.text)
            }
        },
        label = label,
        supportingText = if (error != null) stringResource(error) else note,
        isValid = error == null,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard),
    )
}

/** Cancel, and the yes for what stands above it. [read] once the end of that was on the screen. */
@Composable
internal fun PublishNameFoot(form: PublishNameFormUi, read: Boolean, actions: PublishNamesActions) {
    val working = form.stepId == Sdk.SidecarPublishNameStepWorking
    val said = when (form.stepId) {
        Sdk.SidecarPublishNameStepFailed -> publishNameError(form.errorId.ifEmpty { Sdk.SidecarPublishNameErrorFailed })
        Sdk.SidecarPublishNameStepChanged -> R.string.team_error_changed
        else -> null
    }
    if (form.stepId == Sdk.SidecarPublishNameStepFailed && form.errorId == Sdk.SidecarPublishNameErrorSignIn) {
        KitMessage(stringResource(R.string.publish_name_error_sign_in), Modifier.padding(bottom = KitSpace.s), signInAgain(), inCard = true)
    } else if (said != null) {
        KitNote(stringResource(said), Modifier.padding(bottom = KitSpace.s), KitTone.Danger)
    }
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::closeForm), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.go_app_publish), enabled = form.canPublish && read && !working) { actions.publish(form.digest) },
                KitWeight.Primary,
                fill = true,
                busy = working,
            )
        },
    )
}
