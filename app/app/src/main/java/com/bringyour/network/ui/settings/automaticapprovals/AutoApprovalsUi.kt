package com.bringyour.network.ui.settings.automaticapprovals

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.network.ui.settings.approvals.ApprovalNote
import com.bringyour.network.ui.settings.approvals.notes
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.toUi
import com.bringyour.sdk.SidecarAutoApprovalRow
import com.bringyour.sdk.SidecarAutoApprovalsSnapshot
import com.bringyour.sdk.SidecarAutoApprovalsViewController
import com.bringyour.sdk.SidecarSafetyCheckState

/** Settings > Automatic approvals (sdk, sidecar_auto_approvals_view_controller.go). */
@Immutable
internal data class AutoApprovalsUi(
    val read: PageRead,
    // an Sdk.SidecarAutoApproval*, "" until it is known
    val modeId: String = "",
    val autoOffered: Boolean = false,
    val networkRefuses: Boolean = false,
    // what the check approved today, and what it left to the person; -1 when not known
    val todayCount: Long = -1,
    val todayAskedCount: Long = -1,
    val check: SafetyCheckUi = SafetyCheckUi(),
    val canChange: Boolean = false,
    val review: AutoApprovalReview? = null,
    val changingToId: String = "",
    val saving: Boolean = false,
    val noticeId: String = "",
    val historyRead: PageRead,
    val history: KitWindow<AutoApproved>,
    val historyComplete: Boolean = true,
)

/** The change to Automatic that waits for the person. [version] is what Save names. */
@Immutable
internal data class AutoApprovalReview(val version: Long, val disclosure: DisclosureUi, val canSave: Boolean)

/** The check on this device, said before a mode is chosen. [stateId] and [reasonId] are Sdk.SidecarSafetyCheck* values. */
@Immutable
internal data class SafetyCheckUi(
    // "" while the page is loading
    val stateId: String = "",
    val reasonId: String = "",
    // the whole download, and how much of it is here
    val byteCount: Long = 0,
    val doneByteCount: Long = 0,
    val modelName: String = "",
    val publisherName: String = "",
    val licenseName: String = "",
    val canGet: Boolean = false,
    val canCancel: Boolean = false,
)

/** One request the check decided: what it approved, or left to the person. */
@Immutable
internal data class AutoApproved(
    override val key: String,
    // an Sdk.SidecarAutoApprovalApproved or Asked
    val outcomeId: String,
    // an Sdk.SidecarAutoApprovalKind*, and where the request went; "" where the record doesn't say
    val kindId: String,
    val place: String,
    val actionId: String,
    val atMillis: Long,
    val deviceName: String = "",
    val modelText: String = "",
    val reviewText: String = "",
    // why it asked
    val reasons: List<ApprovalNote> = emptyList(),
    // the person can say that this one should have been asked
    val canMark: Boolean = false,
    // when they did, 0 for not
    val markedAtMillis: Long = 0,
) : KitRowValue

internal fun autoApprovalsController(controller: SidecarAutoApprovalsViewController) =
    object : KitController<SidecarAutoApprovalsSnapshot, AutoApprovalsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarAutoApprovalsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarAutoApprovalsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarAutoApprovalsSnapshot, previous: AutoApprovalsUi?): AutoApprovalsUi {
            val rows = snapshot.history.rows(previous?.history?.rows, snapshot.rows::get, ::autoApproved)
            return AutoApprovalsUi(
                read = snapshot.read.toPage(),
                modeId = snapshot.modeId,
                autoOffered = snapshot.autoOffered,
                networkRefuses = snapshot.networkRefuses,
                todayCount = snapshot.todayCount,
                todayAskedCount = snapshot.todayAskedCount,
                check = safetyCheck(snapshot.check),
                canChange = snapshot.canChange,
                review = snapshot.review?.let { review ->
                    previous?.review?.takeIf { it.version == review.version && it.canSave == review.canSave }
                        ?: AutoApprovalReview(review.version, review.disclosure.toUi(), review.canSave)
                },
                changingToId = snapshot.changingToId,
                saving = snapshot.saving,
                noticeId = snapshot.noticeId,
                historyRead = snapshot.historyRead.toPage(),
                history = snapshot.history.toWindow(rows, KitNewest.First, snapshot.version),
                historyComplete = snapshot.historyComplete,
            )
        }
    }

private fun safetyCheck(check: SidecarSafetyCheckState) = SafetyCheckUi(
    stateId = check.stateId,
    reasonId = check.reasonId,
    byteCount = check.byteCount,
    doneByteCount = check.doneByteCount,
    modelName = check.modelName,
    publisherName = check.publisherName,
    licenseName = check.licenseName,
    canGet = check.canGet,
    canCancel = check.canCancel,
)

private fun autoApproved(row: SidecarAutoApprovalRow) = AutoApproved(
    key = row.key,
    outcomeId = row.outcomeId,
    kindId = row.kindId,
    place = row.placeText,
    actionId = row.actionId,
    atMillis = row.atMillis,
    reasons = row.reasons?.notes().orEmpty(),
    canMark = row.canMark,
    markedAtMillis = row.markedAtMillis,
    deviceName = row.deviceName,
    modelText = row.modelText,
    reviewText = row.reviewText,
)
