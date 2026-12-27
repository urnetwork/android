package com.bringyour.network.ui.account.name

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk
import java.text.NumberFormat

/*
 * The words for what the sdk says of a network's name (DESIGN-NAMES.md). An id
 * that this build doesn't know says nothing, but for an error and a reason,
 * which a person must hear of.
 */

/** What went wrong, null for nothing. [atMillis] is when it can be tried again. */
@Composable
internal fun nameErrorWords(id: String, atMillis: Long = 0): String? = when {
    id.isEmpty() -> null
    id == Sdk.SidecarNameErrorLimit && 0 < atMillis -> stringResource(R.string.name_error_limit, pageDate(atMillis, time = true))
    else -> stringResource(nameError(id))
}

internal fun nameError(id: String): Int = when (id) {
    Sdk.SidecarNameErrorOffline -> R.string.name_error_offline
    Sdk.SidecarNameErrorUnknown -> R.string.name_error_unknown
    Sdk.SidecarNameErrorChanged -> R.string.name_error_changed
    Sdk.SidecarNameErrorNotAllowed -> R.string.name_error_not_allowed
    Sdk.SidecarNameErrorXOff -> R.string.name_error_x_off
    Sdk.SidecarNameErrorXCancelled -> R.string.name_error_x_cancelled
    Sdk.SidecarNameErrorXFailed -> R.string.name_error_x_failed
    Sdk.SidecarNameErrorNotStartedHere -> R.string.name_error_not_started_here
    Sdk.SidecarNameErrorExpired -> R.string.name_error_expired
    Sdk.SidecarNameErrorNameInvalid -> R.string.name_error_name_invalid
    Sdk.SidecarNameErrorNameTaken -> R.string.name_error_name_taken
    Sdk.SidecarNameErrorNameSame -> R.string.name_error_name_same
    Sdk.SidecarNameErrorSettled -> R.string.name_error_settled
    Sdk.SidecarNameErrorNoCase -> R.string.name_error_no_case
    Sdk.SidecarNameErrorLink -> R.string.name_error_link
    Sdk.SidecarNameErrorEmail -> R.string.name_error_email
    Sdk.SidecarNameErrorMissing -> R.string.name_error_missing
    Sdk.SidecarNameErrorLong -> R.string.name_error_long
    Sdk.SidecarNameErrorTooSoon -> R.string.name_error_too_soon
    Sdk.SidecarNameErrorClaimOpen -> R.string.name_error_claim_open
    Sdk.SidecarNameErrorUnavailable -> R.string.name_error_unavailable
    else -> R.string.name_error_failed
}

/** Why a name can't be had, why it takes a person, or why a claim ended. */
@Composable
internal fun nameReasonWords(id: String, retryAtMillis: Long = 0): String? = when (id) {
    "" -> null
    Sdk.SidecarNameReasonLimit -> stringResource(R.string.name_reason_limit, pageDate(retryAtMillis))
    Sdk.SidecarNameReasonReleased -> stringResource(R.string.name_reason_released, pageDate(retryAtMillis))
    else -> stringResource(nameReason(id))
}

internal fun nameReason(id: String): Int = when (id) {
    Sdk.SidecarNameReasonXNew -> R.string.name_reason_x_new
    Sdk.SidecarNameReasonXParody -> R.string.name_reason_x_parody
    Sdk.SidecarNameReasonOtherX -> R.string.name_reason_other_x
    Sdk.SidecarNameReasonSameX -> R.string.name_reason_same_x
    Sdk.SidecarNameReasonDecided -> R.string.name_reason_decided
    Sdk.SidecarNameReasonOpenCase -> R.string.name_reason_open_case
    Sdk.SidecarNameReasonBrand -> R.string.name_reason_brand
    Sdk.SidecarNameReasonObjected -> R.string.name_reason_objected
    Sdk.SidecarNameReasonPaused -> R.string.name_reason_paused
    Sdk.SidecarNameReasonShort -> R.string.name_reason_short
    Sdk.SidecarNameReasonShape -> R.string.name_reason_shape
    Sdk.SidecarNameReasonReserved -> R.string.name_reason_reserved
    Sdk.SidecarNameReasonClaimOpen -> R.string.name_reason_claim_open
    Sdk.SidecarNameReasonOtherClaim -> R.string.name_reason_other_claim
    Sdk.SidecarNameReasonStanding -> R.string.name_reason_standing
    Sdk.SidecarNameReasonXRenamed -> R.string.name_reason_x_renamed
    Sdk.SidecarNameReasonXGone -> R.string.name_reason_x_gone
    Sdk.SidecarNameReasonXUnread -> R.string.name_reason_x_unread
    Sdk.SidecarNameReasonRefused -> R.string.name_reason_refused
    Sdk.SidecarNameReasonHandedOver -> R.string.name_reason_handed_over
    Sdk.SidecarNameReasonTime -> R.string.name_reason_time
    else -> R.string.name_reason_other
}

/** Where one's own claim stands. */
@Composable
internal fun nameClaimWords(claim: NameClaimUi): String? {
    val name = pageName(claim.name)
    return when (claim.stateId) {
        Sdk.SidecarNameClaimWaiting -> stringResource(R.string.name_claim_waiting, name, pageDate(claim.moveAtMillis))
        Sdk.SidecarNameClaimPerson -> stringResource(R.string.name_claim_person, name)
        Sdk.SidecarNameClaimMoved -> stringResource(R.string.name_claim_moved, name)
        Sdk.SidecarNameClaimLapsed -> stringResource(R.string.name_claim_lapsed, name)
        Sdk.SidecarNameClaimCancelled -> stringResource(R.string.name_claim_cancelled, name)
        Sdk.SidecarNameClaimRefused -> stringResource(R.string.name_claim_refused, name)
        else -> null
    }
}

/** What a claim with X would do. */
@Composable
internal fun nameOfferWords(offer: NameOfferUi): String? {
    val name = pageName(offer.name)
    return when (offer.outcomeId) {
        Sdk.SidecarNameOfferFree -> stringResource(R.string.name_offer_free, name)
        Sdk.SidecarNameOfferHeld -> stringResource(R.string.name_offer_held, name, pageDate(offer.moveAtMillis))
        Sdk.SidecarNameOfferPerson -> stringResource(R.string.name_offer_person, name)
        Sdk.SidecarNameOfferMine -> stringResource(R.string.name_offer_mine, name)
        // a handle that can't be a network's name has none to say
        Sdk.SidecarNameOfferNo -> if (offer.name.isEmpty()) stringResource(R.string.name_offer_no_name, pageName(offer.handle)) else stringResource(R.string.name_offer_no, name)
        else -> null
    }
}

/** What the notice of somebody's claim says first: when the name goes, or that a person decides. */
@Composable
internal fun nameNoticeState(notice: NameNoticeUi): List<String> = when (notice.stateId) {
    Sdk.SidecarNameClaimWaiting -> listOfNotNull(
        stringResource(R.string.name_notice_waiting, pageDate(notice.moveAtMillis)),
        when {
            notice.daysLeft == 1 -> stringResource(R.string.name_notice_day)
            1 < notice.daysLeft -> stringResource(R.string.name_notice_days, NumberFormat.getIntegerInstance().format(notice.daysLeft))
            else -> null
        },
    )
    Sdk.SidecarNameClaimPerson -> listOf(stringResource(if (notice.objected) R.string.name_notice_objected else R.string.name_notice_person))
    else -> emptyList()
}

/** Where the public address stands. */
@Composable
internal fun nameAddressState(address: NameAddressUi): String? = when (address.stateId) {
    Sdk.SidecarNameAddressOff -> stringResource(R.string.name_address_off)
    Sdk.SidecarNameAddressOpening -> stringResource(R.string.name_address_opening)
    Sdk.SidecarNameAddressOn -> stringResource(R.string.name_address_on)
    Sdk.SidecarNameAddressRetiring -> stringResource(R.string.name_address_retiring, pageDate(address.untilMillis))
    Sdk.SidecarNameAddressWaiting -> stringResource(R.string.name_address_waiting, pageDate(address.untilMillis))
    Sdk.SidecarNameAddressNever -> stringResource(R.string.name_address_never)
    else -> null
}

internal fun nameCaseKind(id: String): Int? = when (id) {
    Sdk.SidecarNameCaseX -> R.string.name_case_kind_x_claim
    Sdk.SidecarNameCaseRights -> R.string.name_case_kind_rights
    Sdk.SidecarNameCaseReport -> R.string.name_case_kind_report
    else -> null
}

/** Where a case stands, with the date that its state waits for. A row of a list has no date of the decision. */
@Composable
internal fun nameCaseState(stateId: String, roleId: String, answerByMillis: Long, decideByMillis: Long = 0): String? = when (stateId) {
    Sdk.SidecarNameCaseChecking -> stringResource(R.string.name_case_state_checking)
    Sdk.SidecarNameCaseIncomplete -> stringResource(R.string.name_case_state_incomplete, pageDate(answerByMillis))
    Sdk.SidecarNameCaseAnswering -> stringResource(
        if (roleId == Sdk.SidecarNameCaseRoleHolder) R.string.name_case_state_answering_you else R.string.name_case_state_answering,
        pageDate(answerByMillis),
    )
    Sdk.SidecarNameCaseDeciding -> if (0 < decideByMillis) stringResource(R.string.name_case_state_deciding, pageDate(decideByMillis)) else null
    Sdk.SidecarNameCaseDecided -> stringResource(R.string.name_case_state_decided)
    Sdk.SidecarNameCaseAppealed -> stringResource(R.string.name_case_state_appealed)
    Sdk.SidecarNameCaseClosed -> stringResource(R.string.name_case_state_closed)
    else -> null
}

/** The right that a case is about. */
@Composable
internal fun nameCaseGround(case: NameCaseUi): String? = when (case.groundId) {
    Sdk.SidecarNameGroundRegistered ->
        stringResource(R.string.name_case_ground_registered, pageName(case.mark), pageName(case.markOffice), pageName(case.markNumber))
    Sdk.SidecarNameGroundUnregistered -> stringResource(R.string.name_case_ground_unregistered, pageName(case.mark))
    Sdk.SidecarNameGroundLikeness -> stringResource(R.string.name_case_ground_likeness)
    else -> null
}

internal fun nameCaseBy(id: String): Int = when (id) {
    Sdk.SidecarNameCaseByYou -> R.string.name_case_by_you
    Sdk.SidecarNameCaseByTeam -> R.string.name_case_by_team
    else -> R.string.name_case_by_other_side
}

/** What an entry is, null for a message, which says it itself. */
internal fun nameCaseEntry(id: String): Int? = when (id) {
    Sdk.SidecarNameCaseEntryOpened -> R.string.name_case_entry_opened
    Sdk.SidecarNameCaseEntryAsk -> R.string.name_case_entry_ask
    Sdk.SidecarNameCaseEntryNotice -> R.string.name_case_entry_notice
    Sdk.SidecarNameCaseEntryAnswer -> R.string.name_case_entry_answer
    Sdk.SidecarNameCaseEntryObjection -> R.string.name_case_entry_objection
    Sdk.SidecarNameCaseEntryExtended -> R.string.name_case_entry_extended
    Sdk.SidecarNameCaseEntryWithdrawn -> R.string.name_case_entry_withdrawn
    Sdk.SidecarNameCaseEntryFrozen -> R.string.name_case_entry_frozen
    Sdk.SidecarNameCaseEntryHidden -> R.string.name_case_entry_hidden
    Sdk.SidecarNameCaseEntryShown -> R.string.name_case_entry_shown
    Sdk.SidecarNameCaseEntryMoved -> R.string.name_case_entry_moved
    else -> null
}

internal fun nameCaseStage(id: String): Int? = when (id) {
    Sdk.SidecarNameStageClaim -> R.string.name_case_stage_claim
    Sdk.SidecarNameStageAnswer -> R.string.name_case_stage_answer
    Sdk.SidecarNameStageDecision -> R.string.name_case_stage_decision
    Sdk.SidecarNameStageAppeal -> R.string.name_case_stage_appeal
    else -> null
}

internal fun nameDecision(id: String): Int? = when (id) {
    Sdk.SidecarNameDecisionUpheld -> R.string.name_case_decision_upheld
    Sdk.SidecarNameDecisionRefused -> R.string.name_case_decision_refused
    Sdk.SidecarNameDecisionDismissed -> R.string.name_case_decision_dismissed
    Sdk.SidecarNameDecisionRename -> R.string.name_case_decision_rename
    Sdk.SidecarNameDecisionReversed -> R.string.name_case_decision_reversed
    else -> null
}

internal fun nameReportCategory(id: String): Int = when (id) {
    Sdk.SidecarNameReportImpersonation -> R.string.name_report_impersonation
    Sdk.SidecarNameReportPhishing -> R.string.name_report_phishing
    Sdk.SidecarNameReportHate -> R.string.name_report_hate
    else -> R.string.name_report_other
}
