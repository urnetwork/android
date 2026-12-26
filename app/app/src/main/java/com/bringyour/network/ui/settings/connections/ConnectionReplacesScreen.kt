package com.bringyour.network.ui.settings.connections

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.settings.calendars.calendarReach
import com.bringyour.sdk.Sdk

/**
 * What removed devices could still sign in to, over the connections. With none of it nothing stands here; where it
 * could not be read the page says so, since that is not nothing.
 */
internal fun KitColumnScope.replaces(
    ui: ReplacesUi,
    title: String,
    line: String,
    words: KitReadWords,
    // the one that is being replaced or taken off the list
    busyKey: String,
    openKey: String,
    onRetry: () -> Unit,
    onOpen: (ConnectionReplace) -> Unit,
) {
    // that it is being read is no news: there is seldom any
    if (ui.read.shown.body == KitBody.Skeleton || ui.read.shown.body == KitBody.Empty) return
    title(title, key = "replaces-title")
    if (ui.rows.isNotEmpty()) note(line, key = "replaces-line", tone = KitTone.Caution)
    read(ui.read.shown, words, onRetry = onRetry, key = "replaces", inCard = true) {
        rows(ui.rows, key = { "replace:" + it.key }) { replace ->
            KitRow(
                title = pageName(replace.label),
                supporting = kitFacts(replaceWhat(replace), replace.accountName.ifEmpty { null }?.let { pageAddress(it) }, replaceDevices(replace)),
                end = if (replace.key == busyKey) KitEnd.Busy(stringResource(R.string.loading)) else KitEnd.Go(),
                selected = replace.key == openKey,
                onClick = { onOpen(replace) },
            )
        }
    }
}

/** A service by its name, or by its id where the network's policy lists it no more; a calendar by its server. */
private fun replaceWhat(replace: ConnectionReplace): String? =
    if (replace.kindId == Sdk.SidecarReplaceCalendar) replace.host.ifEmpty { null }?.let { pageAddress(it) }
    else replace.serviceName.ifEmpty { replace.serviceId }.ifEmpty { null }?.let { pageName(it) }

/** The removed devices that had a name, null for none. */
private fun replaceDevices(replace: ConnectionReplace): String? = replace.deviceNames.joinToString { pageName(it) }.ifEmpty { null }

/**
 * One thing that a removed device could still sign in to: what is known of it, what the person does about it, and
 * their word that they saw to it, which is offered always. A kind that this app doesn't know has that alone.
 */
@Composable
internal fun ReplacePane(ui: ConnectionsUi, replace: ConnectionReplace, actions: ConnectionsActions, onClose: () -> Unit) {
    val service = pageName(replace.serviceName.ifEmpty { replace.serviceId })
    val account = replace.kindId == Sdk.SidecarReplaceConnection
    val replacing = ui.actId == Sdk.SidecarConnectionActReplace && ui.actKey == replace.key
    val dismissing = ui.actId == Sdk.SidecarConnectionActDismissReplace && ui.actKey == replace.key
    val idle = ui.actId.isEmpty()
    var asks by rememberSaveable(replace.key) { mutableStateOf("") }
    val notice = connectionNotice(ui)
    val held = stringResource(if (replace.held) R.string.removed_access_held else R.string.removed_access_maybe)
    val facts = replaceFacts(replace)
    val lost = if (replace.lostOrStolen) stringResource(R.string.other_device_gone) else null
    val renewed = if (replace.renewed) stringResource(R.string.removed_access_renewed) else null
    // what Replace does, which its question says again
    val ends = if (replace.pageUrl.isEmpty()) stringResource(R.string.plans_replace_body, service) else stringResource(R.string.removed_access_page_first, service)
    val canReplace = account && replace.canReplace && ui.canConnect
    val how = when {
        account -> listOfNotNull(ends, if (canReplace) null else stringResource(R.string.removed_access_elsewhere))
        replace.kindId == Sdk.SidecarReplaceCalendar -> calendarHow(replace).map { stringResource(it) }
        else -> emptyList()
    }
    val provider = stringResource(R.string.connections_provider_page)
    val dismiss = KitAction(stringResource(R.string.removed_access_dismiss), enabled = idle) { asks = DISMISS }
    val act = when {
        canReplace -> KitAction(stringResource(R.string.plans_replace), enabled = idle) { asks = REPLACE }
        canSetAgain(replace) -> KitAction(stringResource(R.string.calendar_row_set_again), enabled = idle) { actions.setCalendarAgain(replace) }
        else -> null
    }
    KitScreen(
        title = pageName(replace.label),
        onBack = if (replacing) actions::cancelSignIn else onClose,
        foot = {
            if (act != null) {
                KitButtonPair(
                    secondary = { KitButton(dismiss, KitWeight.Secondary, fill = true, busy = dismissing) },
                    primary = { KitButton(act, KitWeight.Primary, fill = true, busy = replacing) },
                )
            } else {
                KitButton(dismiss, KitWeight.Secondary, fill = true, busy = dismissing)
            }
        },
    ) {
        KitColumn {
            notice?.let { note(it, key = "notice") }
            note(held, key = "held")
            group("facts") { KitFacts(facts) }
            lost?.let { note(it, key = "lost", tone = KitTone.Caution) }
            renewed?.let { note(it, key = "renewed") }
            how.forEachIndexed { at, line -> note(line, key = "how:$at") }
            // the old sign-in is ended there and nowhere else
            if (account && replace.pageUrl.isNotEmpty()) {
                group("provider") { KitRow(title = provider, titleLines = KIT_WHOLE, end = KitEnd.Go(), onClick = { actions.openPage(replace.pageUrl) }) }
            }
        }
    }
    when (asks) {
        REPLACE -> KitConfirm(
            title = stringResource(R.string.plans_replace_title, service),
            body = ends,
            confirm = KitAction(stringResource(R.string.plans_replace)) {
                asks = ""
                actions.replace(replace)
            },
            onDismiss = { asks = "" },
        )
        DISMISS -> KitConfirm(
            title = stringResource(R.string.removed_access_dismiss_title, pageName(replace.label)),
            body = stringResource(R.string.removed_access_dismiss_body),
            confirm = KitAction(stringResource(R.string.removed_access_dismiss)) {
                asks = ""
                actions.dismissReplace(replace)
            },
            onDismiss = { asks = "" },
        )
    }
    SignInQuestion(ui, actions)
}

private const val REPLACE = "replace"
private const val DISMISS = "dismiss"

@Composable
private fun replaceFacts(replace: ConnectionReplace): List<KitFact> = buildList {
    val calendar = replace.kindId == Sdk.SidecarReplaceCalendar
    replaceWhat(replace)?.let { add(KitFact(stringResource(if (calendar) R.string.calendar_add_server else R.string.connections_service), it)) }
    if (replace.accountName.isNotEmpty()) add(KitFact(stringResource(R.string.account), pageAddress(replace.accountName)))
    add(KitFact(stringResource(R.string.removed_access_devices), replaceDevices(replace) ?: stringResource(R.string.remote_harnesses_unnamed)))
}

/** A calendar that is still linked, in a form that this app can set up. */
private fun canSetAgain(replace: ConnectionReplace): Boolean =
    replace.kindId == Sdk.SidecarReplaceCalendar && !replace.gone &&
        (replace.formId == Sdk.SidecarCalendarFormCaldav || replace.formId == Sdk.SidecarCalendarFormIcs)

/** Only the person ends a calendar's password or address, at its provider. One that is still linked is set up again after. */
private fun calendarHow(replace: ConnectionReplace): List<Int> = listOfNotNull(
    if (replace.gone) R.string.removed_access_gone else null,
    when (replace.formId) {
        Sdk.SidecarCalendarFormCaldav -> calendarReach(replace.reachId) ?: R.string.calendar_add_reach_other
        Sdk.SidecarCalendarFormIcs -> R.string.removed_access_calendar_address
        else -> null
    },
    if (canSetAgain(replace)) R.string.removed_access_calendar_again else null,
)
