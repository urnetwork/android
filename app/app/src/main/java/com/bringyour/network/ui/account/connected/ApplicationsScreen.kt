package com.bringyour.network.ui.account.connected

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

@Composable
internal fun ApplicationsScreen(viewModel: ApplicationsViewModel, onBack: () -> Unit) {
    val ui = viewModel.page.shown()
    val application = ui?.application
    // one that was disconnected, here or elsewhere, takes its page with it
    val gone = ui != null && ui.applicationKey.isNotEmpty() && application == null && ui.read.shown.body != KitBody.Skeleton
    LaunchedEffect(gone) { if (gone) viewModel.closeApplication() }
    KitPanes(
        detail = if (application == null) null else ({ ApplicationFrame(application, busy = ui.end != null, viewModel) }),
        onCloseDetail = viewModel::closeApplication,
        list = { ApplicationsFrame(ui, viewModel, onBack) },
    )
    ui?.end?.let { ApplicationEndQuestion(it, viewModel) }
}

private val noApplications = KitWindow<ApplicationUi>(emptyList(), KitNewest.First)

/** The applications, the last allowed first. */
@Composable
internal fun ApplicationsFrame(ui: ApplicationsUi?, actions: ApplicationsActions, onBack: () -> Unit) {
    // it needs no Sidecar, so no state of one is said
    val host = SidecarHostState.Online
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(if (ui?.query.isNullOrBlank()) R.string.applications_empty else R.string.applications_no_matches),
        failed = stringResource(R.string.applications_failed),
    )
    val searchLabel = stringResource(R.string.applications_search)
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.query.orEmpty())) }
    KitSearchAgain(ui?.query?.takeIf { ui.showSearch }, { query.text }, actions::search)
    KitScreen(title = stringResource(R.string.applications_title), onBack = onBack) {
        KitWindowList(
            window = ui?.applications ?: noApplications,
            failed = words.failed,
            onOlder = actions::more,
            onNewer = actions::earlier,
            onFollowing = actions::atStart,
            groupTitle = { "" },
            head = {
                if (ui?.showSearch == true) {
                    block("search") {
                        KitSearch(
                            value = query,
                            onChange = {
                                query = it
                                actions.search(it.text)
                            },
                            label = searchLabel,
                        )
                    }
                }
                read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {}
            },
        ) { application ->
            KitRow(
                title = applicationName(application.name),
                modifier = Modifier.semantics { isSensitiveData = true },
                supporting = kitFacts(
                    // a name that the application gave itself never stands alone
                    if (application.verified) null else applicationAddress(application.address, application.addressTypeId),
                    if (application.own) null else application.email.ifEmpty { null },
                    pageDate(application.allowedAtMillis),
                ),
                end = KitEnd.Go(),
                selected = application.key == ui?.applicationKey,
                onClick = { actions.open(application.key) },
            )
        }
    }
}

@Composable
private fun applicationName(name: String): String = if (name.isEmpty()) stringResource(R.string.applications_unnamed) else pageName(name)

/** Where allowing it sent the person, null for a place that isn't known. */
@Composable
private fun applicationAddress(address: String, typeId: String): String? = when (typeId) {
    Sdk.SidecarApplicationAddressWeb -> stringResource(R.string.applications_from, pageAddress(address))
    Sdk.SidecarApplicationAddressApp -> stringResource(R.string.applications_from_app, pageAddress(address))
    Sdk.SidecarApplicationAddressLoopback -> stringResource(R.string.applications_from_computer)
    else -> null
}

/** One application: whose word its name is, what it may do, since when, and the end of its access. */
@Composable
internal fun ApplicationFrame(application: ApplicationUi, busy: Boolean, actions: ApplicationsActions) {
    val name = applicationName(application.name)
    val address = applicationAddress(application.address, application.addressTypeId)
    val ownName = stringResource(R.string.applications_own_name)
    val may = stringResource(R.string.applications_may)
    val facts = listOfNotNull(
        if (application.own || application.email.isEmpty()) null else KitFact(stringResource(R.string.applications_allowed_by), application.email),
        KitFact(stringResource(R.string.applications_allowed_when), pageDate(application.allowedAtMillis, time = true)),
        if (application.renewedAtMillis == 0L) null else {
            KitFact(stringResource(R.string.applications_renewed_when), pageDate(application.renewedAtMillis, time = true))
        },
    )
    KitScreen(title = name, onBack = actions::closeApplication) {
        KitColumn {
            if (!application.verified && application.name.isNotEmpty()) note(ownName, key = "own-name")
            group("application") {
                if (address != null) KitRow(title = address, titleLines = KIT_WHOLE, modifier = Modifier.semantics { isSensitiveData = true })
                KitFacts(facts, Modifier.semantics { isSensitiveData = true })
            }
            if (application.scopeIds.isNotEmpty()) {
                title(may, key = "may-title")
                group("may") {
                    // one without words here is named as the server names it, never left out
                    application.scopeIds.forEach { scope ->
                        KitRow(title = applicationScopeWords(scope)?.let { stringResource(it) } ?: pageAddress(scope), titleLines = KIT_WHOLE)
                    }
                }
            }
            group("end") { KitRow(title = stringResource(R.string.disconnect), danger = true, enabled = !busy, onClick = actions::askEnd) }
        }
    }
}

/** The question before the end, and after it what the application still reaches. An end that reached all closes by itself. */
@Composable
internal fun ApplicationEndQuestion(end: ApplicationEndUi, actions: ApplicationsActions) {
    val left = applicationLeft(end)
    val done = end.stateId == Sdk.SidecarApplicationEndDone
    if (done && left.isEmpty()) {
        LaunchedEffect(end.id) { actions.closeEnd(end.id) }
        return
    }
    val close = { actions.closeEnd(end.id) }
    val person = end.email.ifEmpty { stringResource(R.string.repo_folders_somebody) }
    val address = if (end.verified) null else applicationAddress(end.address, end.addressTypeId)
    val lines = when {
        done -> left
        end.stateId == Sdk.SidecarApplicationEndNotAllowed -> listOf(stringResource(R.string.applications_end_not_allowed))
        else -> listOfNotNull(
            address,
            stringResource(R.string.applications_end_unconfirmed).takeIf { end.stateId == Sdk.SidecarApplicationEndUnconfirmed },
            if (end.own) stringResource(R.string.applications_end_body) else stringResource(R.string.applications_end_body_other, person),
        )
    }
    KitConfirm(
        title = applicationName(end.name),
        body = lines.joinToString("\n\n"),
        confirm = if (done || end.stateId == Sdk.SidecarApplicationEndNotAllowed) {
            KitAction(stringResource(R.string.done), onClick = close)
        } else {
            KitAction(stringResource(R.string.disconnect), danger = true, onClick = { actions.confirmEnd(end.id) })
        },
        onDismiss = close,
        busy = end.stateId == Sdk.SidecarApplicationEndWorking,
    )
}

/** What the end didn't reach, each in its own sentence. */
@Composable
private fun applicationLeft(end: ApplicationEndUi): List<String> = listOfNotNull(
    if (end.enclaveRemains) stringResource(R.string.applications_end_enclave) else null,
) + end.remaining.map { (address, untilMillis) ->
    stringResource(R.string.applications_end_until, pageAddress(address), pageDate(untilMillis, time = true))
}
