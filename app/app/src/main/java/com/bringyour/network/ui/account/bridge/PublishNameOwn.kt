package com.bringyour.network.ui.account.bridge

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.signInAgain
import com.bringyour.network.ui.theme.StatusGreen
import com.bringyour.sdk.Sdk

/** Whose name the page gets: one of ours, or one on a domain that the network has proved. With none, why, where that helps. */
@Composable
internal fun PublishNameDomain(form: PublishNameFormUi, enabled: Boolean, actions: PublishNamesActions, openDomains: () -> Unit) {
    if (form.domains.isNotEmpty()) {
        // the computer says ours with the port's first answer
        if (form.networkHost.isEmpty()) return
        KitSectionTitle(stringResource(R.string.publish_name_domain))
        KitChoice(
            (listOf("") + form.domains).map { KitOption(it, pageAddress(it.ifEmpty { form.networkHost })) },
            form.domain,
            onSelect = actions::setDomain,
            busy = !enabled,
        )
        return
    }
    when (form.domainsReasonId) {
        Sdk.SidecarPublishNameDomainsNone -> KitGroup {
            KitRow(title = stringResource(R.string.publish_name_domain_add), enabled = enabled, end = KitEnd.Go(), onClick = openDomains)
        }
        Sdk.SidecarPublishNameDomainsRole -> KitNote(stringResource(R.string.publish_name_domain_role))
        // another read can't help without the account
        Sdk.SidecarPublishNameDomainsSignIn ->
            KitMessage(stringResource(R.string.publish_name_domain_sign_in), action = signInAgain(), inCard = true)
        Sdk.SidecarPublishNameDomainsUnread ->
            KitMessage(stringResource(R.string.publish_name_domain_unread), action = KitAction(stringResource(R.string.retry), onClick = actions::refresh), inCard = true)
    }
}

/** How the domain's records lead here, and who can get certificates for the address with that. */
@Composable
internal fun PublishNameWay(form: PublishNameFormUi, enabled: Boolean, actions: PublishNamesActions) {
    val options = form.recordWayIds.mapNotNull { id -> publishNameWay(id)?.let { KitOption(id, stringResource(it)) } }
    if (options.isEmpty()) return
    KitSectionTitle(stringResource(R.string.publish_name_way))
    if (options.size == 1) {
        KitGroup { KitRow(title = options.single().label) }
    } else {
        KitChoice(options, form.recordWayId, onSelect = actions::setRecordWay, busy = !enabled)
    }
    PublishNameWayNote(form.recordWayId, form.host.ifEmpty { form.domain })
}

/** What a way lets others do. That URnetwork can get certificates too is never behind a tap. */
@Composable
private fun PublishNameWayNote(recordWayId: String, host: String, modifier: Modifier = Modifier) {
    when (recordWayId) {
        Sdk.SidecarPublishNameWayAddress -> KitNote(stringResource(R.string.publish_name_way_address_note, pageAddress(host)), modifier)
        Sdk.SidecarPublishNameWayAlias -> KitNote(stringResource(R.string.publish_name_way_alias_note, pageAddress(host)), modifier, KitTone.Caution)
    }
}

@StringRes
private fun publishNameWay(id: String): Int? = when (id) {
    Sdk.SidecarPublishNameWayAddress -> R.string.publish_name_way_address
    Sdk.SidecarPublishNameWayAlias -> R.string.publish_name_way_alias
    else -> null
}

/** What follows from publishing on an own domain: the public lists, the certificate authority's terms, and what is left to do. */
@Composable
internal fun PublishNameOwnEnd(form: PublishNameFormUi) {
    val links = LocalUriHandler.current
    if (form.host.isNotEmpty()) KitNote(stringResource(R.string.publish_name_own_shown, pageAddress(form.host)))
    if (form.termsUrl.startsWith("https://")) {
        KitNote(stringResource(R.string.publish_name_own_terms))
        KitGroup {
            KitRow(
                title = pageAddress(form.termsUrl),
                titleLines = KIT_WHOLE,
                supporting = form.termsVersion.ifEmpty { null }?.let { pageAddress(it) },
                end = KitEnd.Go(),
                onClick = { runCatching { links.openUri(form.termsUrl) } },
            )
        }
    }
    KitNote(stringResource(R.string.publish_name_own_next))
}

/** What a name that is being opened waits for. */
@StringRes
internal fun publishNameOpening(name: PublishedNameUi): Int = if (!name.own) R.string.publish_name_opening else when (name.ownStateId) {
    // before the CAA record is there the address can't be added, so that nobody else gets certificates for it
    Sdk.SidecarPublishNameOwnRecords ->
        if (name.recordWayId == Sdk.SidecarPublishNameWayAddress && name.records.none { it.found && it.isCaa }) {
            R.string.publish_name_own_records_first
        } else {
            R.string.publish_name_own_records
        }
    Sdk.SidecarPublishNameOwnUnallowed -> R.string.publish_name_own_unallowed
    Sdk.SidecarPublishNameOwnChecking -> R.string.publish_name_own_checking
    Sdk.SidecarPublishNameOwnRefused -> R.string.publish_name_own_refused
    else -> R.string.publish_name_opening
}

private val PublishNameRecordUi.isCaa: Boolean
    get() = useId == Sdk.SidecarPublishNameRecordCaa || useId == Sdk.SidecarPublishNameRecordCaaDomain

/** Why an own address waits longer, null for nothing. */
@StringRes
internal fun publishNameOwnProblem(id: String): Int? = when (id) {
    Sdk.SidecarPublishNameOwnProblemTerms -> R.string.publish_name_own_problem_terms
    Sdk.SidecarPublishNameOwnProblemAccount -> R.string.publish_name_own_problem_account
    Sdk.SidecarPublishNameOwnProblemAdmin -> R.string.publish_name_own_problem_admin
    Sdk.SidecarPublishNameOwnProblemCaa -> R.string.publish_name_own_problem_caa
    else -> null
}

// the records are what the person has to do now. Of any other name they are kept folded, to look something up
private val PublishedNameUi.asksForRecords: Boolean
    get() = ownProblemId == Sdk.SidecarPublishNameOwnProblemCaa || stateId == Sdk.SidecarPublishNameStateOpening &&
        (ownStateId == Sdk.SidecarPublishNameOwnRecords || ownStateId == Sdk.SidecarPublishNameOwnChecking || ownStateId == Sdk.SidecarPublishNameOwnRefused)

/** One name on a domain of the network's own: how far its address is, its records to set, and the press that adds it to the network. */
@Composable
internal fun OwnNameFrame(name: PublishedNameUi, actions: PublishNamesActions, overflow: List<KitAction>, onBack: () -> Unit) {
    var looksUp by rememberSaveable { mutableStateOf(false) }
    // an open one may have no end to name
    val state = publishNameState(name) ?: stringResource(R.string.sidecar_state_online)
    val problem = publishNameOwnProblem(name.ownProblemId)?.let { stringResource(it) }
    val role = if (name.stateId == Sdk.SidecarPublishNameStateOpening && name.ownStateId == Sdk.SidecarPublishNameOwnUnallowed && !name.canAllow && !name.working) {
        stringResource(R.string.publish_name_error_role)
    } else {
        null
    }
    val failed = publishNameFailed(name)
    val also = if (name.alsoHost.isEmpty()) null else stringResource(R.string.publish_name_also, pageAddress(name.alsoHost))
    val records = stringResource(R.string.publish_name_way)
    val facts = listOfNotNull(publishNameFacts(name), also, publishNameLink(name)).joinToString("\n")
    KitScreen(
        title = pageAddress(name.host),
        onBack = onBack,
        overflow = if (name.working) emptyList() else overflow,
        foot = if (!name.canAllow) null else {
            {
                if (name.recordWayId == Sdk.SidecarPublishNameWayAlias) PublishNameWayNote(name.recordWayId, name.host, Modifier.padding(bottom = KitSpace.s))
                KitButton(
                    KitAction(stringResource(R.string.publish_name_own_allow), enabled = !name.working) { actions.allowHost(name.key) },
                    KitWeight.Primary,
                    fill = true,
                )
            }
        },
    ) {
        KitColumn {
            group("state") {
                KitRow(
                    title = state,
                    titleLines = KIT_WHOLE,
                    supporting = if (name.checkedMillis <= 0) null else stringResource(R.string.burner_records_checked, pageTime(name.checkedMillis)),
                    end = when {
                        name.working -> KitEnd.Busy(state)
                        name.canCheck -> KitEnd.Act(KitAction(stringResource(R.string.burner_records_check)) { actions.checkRecords(name.key) })
                        else -> KitEnd.None
                    },
                )
            }
            if (problem != null) note(problem, key = "problem", tone = KitTone.Caution)
            if (role != null && failed != role) note(role, key = "role", tone = KitTone.Caution)
            if (failed != null) {
                if (name.errorId == Sdk.SidecarPublishNameErrorSignIn) {
                    block("failed") { KitMessage(failed, action = signInAgain(), inCard = true) }
                } else {
                    note(failed, key = "failed", tone = KitTone.Danger)
                }
            }
            if (name.records.isNotEmpty()) {
                if (name.asksForRecords) title(records, key = "records") else fold(records, looksUp, key = "records") { looksUp = !looksUp }
                if (name.asksForRecords || looksUp) {
                    name.records.forEachIndexed { index, record -> block("record:$index") { NameRecord(record) } }
                }
            }
            note(facts, key = "facts")
        }
    }
}

/** One record whole: what it is, its name and its value, each to copy exactly as it is set. */
@Composable
private fun NameRecord(record: PublishNameRecordUi) {
    val copy = rememberKitCopy()
    val use = when (record.useId) {
        Sdk.SidecarPublishNameRecordCaa -> stringResource(R.string.publish_name_own_record_caa)
        Sdk.SidecarPublishNameRecordCaaDomain -> stringResource(R.string.publish_name_own_record_caa_domain)
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitGroup {
            KitRow(
                title = pageAddress(record.type),
                supporting = use,
                leading = if (!record.found) null else {
                    { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.private_found_at), tint = StatusGreen, modifier = Modifier.size(KitSpace.icon)) }
                },
            )
        }
        for ((label, value) in listOf(R.string.approval_field_record_name to record.name, R.string.approval_field_record_value to record.value)) {
            val said = stringResource(label)
            KitSectionTitle(said, action = KitAction(stringResource(R.string.copy)) { copy(said, value, false) })
            KitCode(value)
        }
    }
}
