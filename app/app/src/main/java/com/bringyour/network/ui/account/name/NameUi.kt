package com.bringyour.network.ui.account.name

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarNameAddress
import com.bringyour.sdk.SidecarNameAddressUse
import com.bringyour.sdk.SidecarNameAddressesSnapshot
import com.bringyour.sdk.SidecarNameAddressesViewController
import com.bringyour.sdk.SidecarNameAppeal
import com.bringyour.sdk.SidecarNameCaseEntry
import com.bringyour.sdk.SidecarNameCaseRow
import com.bringyour.sdk.SidecarNameCaseSnapshot
import com.bringyour.sdk.SidecarNameCaseViewController
import com.bringyour.sdk.SidecarNameClaim
import com.bringyour.sdk.SidecarNameDecision
import com.bringyour.sdk.SidecarNameHandOver
import com.bringyour.sdk.SidecarNameNotice
import com.bringyour.sdk.SidecarNameObjection
import com.bringyour.sdk.SidecarNameOffer
import com.bringyour.sdk.SidecarNamePageSnapshot
import com.bringyour.sdk.SidecarNamePageViewController
import com.bringyour.sdk.SidecarNameReportSnapshot
import com.bringyour.sdk.SidecarNameReportViewController
import com.bringyour.sdk.SidecarNameRightsSnapshot
import com.bringyour.sdk.SidecarNameRightsViewController
import com.bringyour.sdk.StringList

/*
 * The network's name (DESIGN-NAMES.md, DESIGN-UI.md N1 to N6): the page Name
 * with a claim of one's own and somebody's claim on it, a case, the two forms
 * and the logins under an address that ends. Everything is the sdk's: what a
 * state is, what can be done, when and why not. The ids are Sdk.SidecarName*
 * values, and the names, marks, texts and links were written by people.
 */

@Immutable
internal data class NamePageUi(
    val read: PageRead,
    val name: String = "",
    val labelHost: String = "",
    val bindingId: String = "",
    val handle: String = "",
    val showsHandle: Boolean = false,
    val canAct: Boolean = false,
    val canClaim: Boolean = false,
    val canShowHandle: Boolean = false,
    // the sheet over the page
    val stepId: String = "",
    val errorId: String = "",
    val retryAtMillis: Long = 0,
    // opened in the browser each time its version rises
    val browserUrl: String = "",
    val browserUrlVersion: Long = 0,
    val offer: NameOfferUi? = null,
    val claim: NameClaimUi? = null,
    val notice: NameNoticeUi? = null,
    val handOver: NameHandOverUi? = null,
    val objection: NameObjectionUi? = null,
    val moved: NameMovedUi? = null,
    val address: NameAddressUi? = null,
    val retiring: List<NameAddressUi> = emptyList(),
    val cases: List<NameCaseRowUi> = emptyList(),
    val working: Boolean = false,
)

@Immutable
internal data class NameOfferUi(
    val handle: String,
    val name: String,
    val outcomeId: String,
    val reasonId: String = "",
    val moveAtMillis: Long = 0,
    val retryAtMillis: Long = 0,
    val currentName: String = "",
    val canClaim: Boolean = false,
    val canClaimByRights: Boolean = false,
    // what the person presses on
    val digest: String = "",
)

@Immutable
internal data class NameClaimUi(
    val id: String,
    val name: String,
    val stateId: String,
    val reasonId: String = "",
    val moveAtMillis: Long = 0,
    val caseId: String = "",
    val canCancel: Boolean = false,
)

// Account's list, which is public, shows it too
@Immutable
data class NameNoticeUi(
    val name: String,
    val stateId: String,
    val moveAtMillis: Long = 0,
    val daysLeft: Int = 0,
    val nextName: String = "",
    val labelHost: String = "",
    val addressHost: String = "",
    val objected: Boolean = false,
    val caseId: String = "",
    val canHandOver: Boolean = false,
    val canObject: Boolean = false,
)

@Immutable
internal data class NameHandOverUi(
    val name: String,
    // what the field starts with
    val newName: String = "",
    val nameErrorId: String = "",
    val checking: Boolean = false,
    val mailUntilMillis: Long = 0,
    val canSend: Boolean = false,
    val digest: String = "",
)

@Immutable
internal data class NameObjectionUi(val name: String, val canSend: Boolean = false, val leftOver: Long = 0, val errorId: String = "")

@Immutable
internal data class NameMovedUi(val name: String, val movedAtMillis: Long, val freeRename: Boolean = false)

@Immutable
internal data class NameAddressUi(
    val host: String,
    val stateId: String = "",
    val untilMillis: Long = 0,
    val noMail: Boolean = false,
    val canPublish: Boolean = false,
    val canEnd: Boolean = false,
)

@Immutable
internal data class NameCaseRowUi(
    val id: String,
    val kindId: String,
    val name: String,
    val stateId: String,
    val roleId: String = "",
    val answerByMillis: Long = 0,
    val waitsForAnswer: Boolean = false,
)

private fun strings(list: StringList): List<String> = sdkValues(list.len(), list::get) { it }

internal fun namePageController(controller: SidecarNamePageViewController) = object : KitController<SidecarNamePageSnapshot, NamePageUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarNamePageSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarNamePageSnapshot) = snapshot.version
    override fun close() = controller.close()
    override fun read(snapshot: SidecarNamePageSnapshot, previous: NamePageUi?) = NamePageUi(
        read = snapshot.read.toPage(),
        name = snapshot.name,
        labelHost = snapshot.labelHost,
        bindingId = snapshot.bindingId,
        handle = snapshot.handle,
        showsHandle = snapshot.showsHandle,
        canAct = snapshot.canAct,
        canClaim = snapshot.canClaim,
        canShowHandle = snapshot.canShowHandle,
        stepId = snapshot.stepId,
        errorId = snapshot.errorId,
        retryAtMillis = snapshot.retryAtMillis,
        browserUrl = snapshot.browserUrl,
        browserUrlVersion = snapshot.browserUrlVersion,
        offer = snapshot.offer?.let(::offerUi),
        claim = snapshot.claim?.let(::claimUi),
        notice = snapshot.notice?.let(::noticeUi),
        handOver = snapshot.handOver?.let(::handOverUi),
        objection = snapshot.objection?.let(::objectionUi),
        moved = snapshot.moved?.let { NameMovedUi(it.name, it.movedAtMillis, it.freeRename) },
        address = snapshot.address?.let(::addressUi),
        retiring = sdkValues(snapshot.retiring.len(), snapshot.retiring::get, ::addressUi),
        cases = sdkValues(snapshot.cases.len(), snapshot.cases::get, ::caseRowUi),
        working = snapshot.working,
    )
}

private fun offerUi(offer: SidecarNameOffer) = NameOfferUi(
    offer.handle, offer.name, offer.outcomeId, offer.reasonId, offer.moveAtMillis, offer.retryAtMillis, offer.currentName, offer.canClaim, offer.canClaimByRights, offer.digest,
)

private fun claimUi(claim: SidecarNameClaim) =
    NameClaimUi(claim.id, claim.name, claim.stateId, claim.reasonId, claim.moveAtMillis, claim.caseId, claim.canCancel)

private fun noticeUi(notice: SidecarNameNotice) = NameNoticeUi(
    notice.name, notice.stateId, notice.moveAtMillis, notice.daysLeft.toInt(), notice.nextName, notice.labelHost, notice.addressHost, notice.objected, notice.caseId,
    notice.canHandOver, notice.canObject,
)

private fun handOverUi(sheet: SidecarNameHandOver) =
    NameHandOverUi(sheet.name, sheet.newName, sheet.nameErrorId, sheet.checking, sheet.mailUntilMillis, sheet.canSend, sheet.digest)

private fun objectionUi(sheet: SidecarNameObjection) = NameObjectionUi(sheet.name, sheet.canSend, sheet.leftOver, sheet.errorId)

private fun addressUi(address: SidecarNameAddress) =
    NameAddressUi(address.host, address.stateId, address.untilMillis, address.noMail, address.canPublish, address.canEnd)

private fun caseRowUi(row: SidecarNameCaseRow) = NameCaseRowUi(row.id, row.kindId, row.name, row.stateId, row.roleId, row.answerByMillis, row.waitsForAnswer)

// --------------------------------------------------------------- a case

@Immutable
internal data class NameCaseUi(
    val read: PageRead,
    val name: String = "",
    val roleId: String = "",
    val stateId: String = "",
    val groundId: String = "",
    val mark: String = "",
    val markOffice: String = "",
    val markNumber: String = "",
    val links: List<String> = emptyList(),
    // what the claimant puts on their own page, "" for none
    val profileToken: String = "",
    val answerByMillis: Long = 0,
    val decideByMillis: Long = 0,
    val appealByMillis: Long = 0,
    // the oldest first, and only those that the search leaves
    val entries: List<NameCaseEntryUi> = emptyList(),
    val sizeId: String = "",
    val query: String = "",
    val decision: NameDecisionUi? = null,
    val appeal: NameAppealUi? = null,
    // what this person can write now
    val writesId: String = "",
    val leftOver: Long = 0,
    val textErrorId: String = "",
    val canSend: Boolean = false,
    // the fields are empty again each time it rises
    val sentVersion: Long = 0,
    val canExtend: Boolean = false,
    val canWithdraw: Boolean = false,
    // a name that was given to somebody who had no network waits for one until then, 0 for none
    val takeByMillis: Long = 0,
    val canTake: Boolean = false,
    val working: Boolean = false,
    val errorId: String = "",
)

@Immutable
internal data class NameCaseEntryUi(
    val id: String,
    val timeMillis: Long,
    val byId: String,
    val kindId: String,
    val text: String = "",
    val links: List<String> = emptyList(),
    val stageId: String = "",
    val startsStage: Boolean = false,
)

@Immutable
internal data class NameDecisionUi(val outcomeId: String, val reason: String = "", val timeMillis: Long = 0, val moveAtMillis: Long = 0)

@Immutable
internal data class NameAppealUi(val byId: String, val text: String = "", val timeMillis: Long = 0, val decision: NameDecisionUi? = null)

internal fun nameCaseController(controller: SidecarNameCaseViewController) = object : KitController<SidecarNameCaseSnapshot, NameCaseUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarNameCaseSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarNameCaseSnapshot) = snapshot.version
    override fun close() = controller.close()
    override fun read(snapshot: SidecarNameCaseSnapshot, previous: NameCaseUi?) = NameCaseUi(
        read = snapshot.read.toPage(),
        name = snapshot.name,
        roleId = snapshot.roleId,
        stateId = snapshot.stateId,
        groundId = snapshot.groundId,
        mark = snapshot.mark,
        markOffice = snapshot.markOffice,
        markNumber = snapshot.markNumber,
        links = strings(snapshot.links),
        profileToken = snapshot.profileToken,
        answerByMillis = snapshot.answerByMillis,
        decideByMillis = snapshot.decideByMillis,
        appealByMillis = snapshot.appealByMillis,
        entries = sdkValues(snapshot.entries.len(), snapshot.entries::get, ::entryUi),
        sizeId = snapshot.sizeId,
        query = snapshot.query,
        decision = snapshot.decision?.let(::decisionUi),
        appeal = snapshot.appeal?.let(::appealUi),
        writesId = snapshot.writesId,
        leftOver = snapshot.leftOver,
        textErrorId = snapshot.textErrorId,
        canSend = snapshot.canSend,
        sentVersion = snapshot.sentVersion,
        canExtend = snapshot.canExtend,
        canWithdraw = snapshot.canWithdraw,
        takeByMillis = snapshot.takeByMillis,
        canTake = snapshot.canTake,
        working = snapshot.working,
        errorId = snapshot.errorId,
    )
}

private fun entryUi(entry: SidecarNameCaseEntry) =
    NameCaseEntryUi(entry.id, entry.timeMillis, entry.byId, entry.kindId, entry.text, strings(entry.links), entry.stageId, entry.startsStage)

private fun decisionUi(decision: SidecarNameDecision) = NameDecisionUi(decision.outcomeId, decision.reason, decision.timeMillis, decision.moveAtMillis)

private fun appealUi(appeal: SidecarNameAppeal) = NameAppealUi(appeal.byId, appeal.text, appeal.timeMillis, appeal.decision?.let(::decisionUi))

// --------------------------------------------------------------- the forms

/** Claiming a name by a mark, or as one's own. */
@Immutable
internal data class NameRightsUi(
    val stateId: String,
    // which field is wrong, and how
    val fieldId: String = "",
    val fieldErrorId: String = "",
    val canSend: Boolean = false,
    val showsMark: Boolean = false,
    val showsNumber: Boolean = false,
    val errorId: String = "",
    val retryAtMillis: Long = 0,
    val caseId: String = "",
)

internal fun nameRightsController(controller: SidecarNameRightsViewController) = object : KitController<SidecarNameRightsSnapshot, NameRightsUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarNameRightsSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarNameRightsSnapshot) = snapshot.version
    override fun close() = controller.close()
    override fun read(snapshot: SidecarNameRightsSnapshot, previous: NameRightsUi?) = NameRightsUi(
        snapshot.stateId, snapshot.fieldId, snapshot.fieldErrorId, snapshot.canSend, snapshot.showsMark, snapshot.showsNumber, snapshot.errorId, snapshot.retryAtMillis,
        snapshot.caseId,
    )
}

/** Report this name. */
@Immutable
internal data class NameReportUi(
    val stateId: String,
    val name: String = "",
    val nameFixed: Boolean = false,
    val categoryIds: List<String> = emptyList(),
    val categoryId: String = "",
    val leftOver: Long = 0,
    val fieldId: String = "",
    val fieldErrorId: String = "",
    val canSend: Boolean = false,
    val errorId: String = "",
)

internal fun nameReportController(controller: SidecarNameReportViewController) = object : KitController<SidecarNameReportSnapshot, NameReportUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarNameReportSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarNameReportSnapshot) = snapshot.version
    override fun close() = controller.close()
    override fun read(snapshot: SidecarNameReportSnapshot, previous: NameReportUi?) = NameReportUi(
        snapshot.stateId, snapshot.name, snapshot.nameFixed, strings(snapshot.categoryIds), snapshot.categoryId, snapshot.leftOver, snapshot.fieldId, snapshot.fieldErrorId,
        snapshot.canSend, snapshot.errorId,
    )
}

// --------------------------------------------------------------- the logins under an address

@Immutable
internal data class NameAddressesUi(
    val read: PageRead,
    val total: Int = 0,
    val query: String = "",
    val sizeId: String = "",
    val rows: List<NameAddressUseUi> = emptyList(),
    val hasMore: Boolean = false,
)

@Immutable
internal data class NameAddressUseUi(val key: String, val address: String, val site: String, val openUrl: String = "", val startsGroup: Boolean = false)

internal fun nameAddressesController(controller: SidecarNameAddressesViewController) =
    object : KitController<SidecarNameAddressesSnapshot, NameAddressesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarNameAddressesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarNameAddressesSnapshot) = snapshot.version
        override fun close() = controller.close()
        override fun read(snapshot: SidecarNameAddressesSnapshot, previous: NameAddressesUi?) = NameAddressesUi(
            read = snapshot.read.toPage(),
            total = snapshot.total.toInt(),
            query = snapshot.query,
            sizeId = snapshot.sizeId,
            rows = sdkValues(snapshot.rows.len(), snapshot.rows::get, ::useUi),
            hasMore = snapshot.hasMore,
        )
    }

private fun useUi(use: SidecarNameAddressUse) = NameAddressUseUi(use.key, use.address, use.site, use.openUrl, use.startsGroup)
