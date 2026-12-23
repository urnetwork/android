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
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.toUi
import com.bringyour.sdk.SidecarAutoApprovalRow
import com.bringyour.sdk.SidecarAutoApprovalsSnapshot
import com.bringyour.sdk.SidecarAutoApprovalsViewController

/** Settings > Automatic approvals (sdk, sidecar_auto_approvals_view_controller.go). */
@Immutable
internal data class AutoApprovalsUi(
    val read: PageRead,
    // an Sdk.SidecarAutoApproval*, "" until it is known
    val modeId: String = "",
    val autoOffered: Boolean = false,
    val networkRefuses: Boolean = false,
    // -1 when not known
    val todayCount: Long = -1,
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

/** One act the check approved. */
@Immutable
internal data class AutoApproved(
    override val key: String,
    val actionId: String,
    val atMillis: Long,
    val deviceName: String = "",
    val modelText: String = "",
    val reviewText: String = "",
    // in hundredths of a percent
    val score: Long = 0,
    val threshold: Long = 0,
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

private fun autoApproved(row: SidecarAutoApprovalRow) = AutoApproved(
    key = row.key,
    actionId = row.actionId,
    atMillis = row.atMillis,
    deviceName = row.deviceName,
    modelText = row.modelText,
    reviewText = row.reviewText,
    score = row.scoreBasisPoints,
    threshold = row.thresholdBasisPoints,
)
