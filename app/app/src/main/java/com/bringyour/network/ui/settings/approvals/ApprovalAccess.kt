package com.bringyour.network.ui.settings.approvals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.account.team.repoAccessHours
import com.bringyour.network.ui.account.team.repoAccessWord
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarApprovalAccess

/**
 * What a teammate asks for (sdk, sidecar_approvals_access.go): access to a
 * repository, for a time. The person gives what was asked or less time of it,
 * and never more. The names and the reason are the teammate's own words.
 */
@Immutable
internal data class ApprovalAccess(
    // "" where the network has none
    val personName: String = "",
    val deviceName: String = "",
    val projectName: String = "",
    // an Sdk.SidecarAccess*
    val accessId: String = "",
    // for the device that asks alone
    val oneDevice: Boolean = false,
    // 0 for until it is taken back
    val askedUntilMillis: Long = 0,
    val reason: String = "",
    // the hours that are less than was asked, and the chosen, 0 for as asked
    val hourChoices: List<Long> = emptyList(),
    val hours: Long = 0,
    // what they have there now, which an approval ends
    val replaces: Boolean = false,
    val replacesAccessId: String = "",
    val replacesUntilMillis: Long = 0,
    // they would have less than now
    val replacesMore: Boolean = false,
) {
    /** It can be said in a sentence who wants what, and in this build's words. Otherwise the request's own lines say it. */
    val isNamed: Boolean get() = projectName.isNotEmpty() && (personName.isNotEmpty() || deviceName.isNotEmpty()) && repoAccessWord(accessId) != null

    /** What was asked, without what the person chose of it. */
    val asked: ApprovalAccess get() = copy(hours = 0, replacesMore = false)
}

internal fun approvalAccess(access: SidecarApprovalAccess) = ApprovalAccess(
    personName = access.personName,
    deviceName = access.deviceName,
    projectName = access.projectName,
    accessId = access.accessId,
    oneDevice = access.oneDevice,
    askedUntilMillis = access.askedUntilMillis,
    reason = access.reason,
    hourChoices = List(access.hourChoices.len().toInt()) { access.hourChoices.get(it.toLong()) },
    hours = access.hours,
    replaces = access.replaces,
    replacesAccessId = access.replacesAccessId,
    replacesUntilMillis = access.replacesUntilMillis,
    replacesMore = access.replacesMore,
)

// the request's own lines that the access's words say, or its choice of time
private val saidByAccess: Set<String> by lazy {
    setOf(
        Sdk.SidecarApprovalFieldTarget, Sdk.SidecarApprovalFieldAccess, Sdk.SidecarApprovalFieldFor, Sdk.SidecarApprovalFieldUntil,
        Sdk.SidecarApprovalFieldReason,
    )
}

/** Who wants what, as the page's first line; null where the names for it are missing. */
@Composable
internal fun approvalAccessWants(access: ApprovalAccess): String? = when {
    !access.isNamed -> null
    access.personName.isEmpty() -> stringResource(R.string.repo_access_wants, pageName(access.deviceName), pageName(access.projectName))
    else -> stringResource(R.string.repo_access_wants, pageAddress(access.personName), pageName(access.projectName))
}

/** The page's lines, with those of a teammate's request in words. No other line of it is left out. */
@Composable
internal fun approvalAccessFields(access: ApprovalAccess, fields: List<ApprovalField>): List<ApprovalField> {
    // how long is the choice under them
    if (!access.isNamed) return fields.filter { it.labelId != Sdk.SidecarApprovalFieldUntil }
    val reasons = fields.filter { it.labelId == Sdk.SidecarApprovalFieldReason }.map { it.text }
    return buildList {
        add(ApprovalField("", access.projectName, name = stringResource(R.string.approval_field_repository)))
        if (access.deviceName.isNotEmpty()) add(ApprovalField("", access.deviceName, name = stringResource(R.string.approval_field_device)))
        add(
            ApprovalField(
                "",
                kitFacts(
                    repoAccessWord(access.accessId)?.let { stringResource(it) },
                    if (access.oneDevice && access.deviceName.isNotEmpty()) stringResource(R.string.repo_access_one_device, pageName(access.deviceName)) else null,
                ).orEmpty(),
                name = stringResource(R.string.approval_field_access),
            ),
        )
        for (reason in if (1 < reasons.size) reasons else listOf(access.reason)) {
            if (reason.isNotEmpty()) add(ApprovalField(Sdk.SidecarApprovalFieldReason, reason, outside = true))
        }
        addAll(fields.filter { it.labelId !in saidByAccess })
    }
}

/** For how long: as asked, or one of the times that are less, where this device approves it. */
internal fun KitColumnScope.accessTimes(access: ApprovalAccess, title: String, asked: String, offers: Boolean, enabled: Boolean, onHours: (Long) -> Unit) {
    val times = access.hourChoices.mapNotNull { hours -> repoAccessHours(hours)?.let { hours to it } }
    title(title, key = "access-times-title")
    group("access-times") {
        if (!offers || times.isEmpty()) {
            KitRow(asked, titleLines = KIT_WHOLE)
        } else {
            KitRow(asked, titleLines = KIT_WHOLE, end = KitEnd.Choice(access.hours == 0L), enabled = enabled, onClick = { onHours(0) })
            for ((hours, words) in times) {
                KitRow(stringResource(words), end = KitEnd.Choice(access.hours == hours), enabled = enabled, onClick = { onHours(hours) })
            }
        }
    }
}

@Composable
internal fun approvalAccessAsked(access: ApprovalAccess): String =
    if (access.askedUntilMillis == 0L) stringResource(R.string.approvals_lasting_no_end)
    else stringResource(R.string.repo_access_as_asked, approvalTime(access.askedUntilMillis))

/** What an approval ends, and that they would have less then. It stands over Approve, whole. */
@Composable
internal fun ApprovalAccessReplaces(access: ApprovalAccess) {
    if (!access.replaces) return
    // one that this build has no words for is named all the same: what ends is never left out
    val now = repoAccessWord(access.replacesAccessId)?.let { stringResource(it) } ?: pageName(access.replacesAccessId)
    Column(Modifier.fillMaxWidth().padding(bottom = KitSpace.s), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        KitText(
            if (access.replacesUntilMillis == 0L) stringResource(R.string.repo_access_replaces_theirs_open, now)
            else stringResource(R.string.repo_access_replaces_theirs, now, approvalTime(access.replacesUntilMillis)),
            style = KitType.detail,
            color = TextPrimary,
        )
        if (access.replacesMore) KitText(stringResource(R.string.repo_access_replaces_less), style = KitType.detail, color = KitTone.Caution.text)
    }
}
