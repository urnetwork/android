package com.bringyour.network.ui.burner.senders

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarMailBlocked
import com.bringyour.sdk.SidecarMailBlockedSnapshot
import com.bringyour.sdk.SidecarMailBlockedViewController
import com.bringyour.sdk.SidecarMailCleanupCard
import com.bringyour.sdk.SidecarMailCleanupSnapshot
import com.bringyour.sdk.SidecarMailCleanupViewController
import com.bringyour.sdk.StringList

/** The Block Wizard, and Block sender (B23, B24, B26; sdk, sidecar_mail_cleanup_view_controller.go). */
@Immutable
internal data class CleanupUi(
    val read: PageRead,
    // an Sdk.SidecarMailCleanupPage*
    val page: String = "",
    val index: Int = 0,
    val cards: List<SenderCard> = emptyList(),
    val resumed: Boolean = false,
    val oneChange: Boolean = false,
    val canBack: Boolean = false,
    val saving: Boolean = false,
    val failedKey: String = "",
    val changed: Boolean = false,
    val blockedCount: Int = 0,
    val keptCount: Int = 0,
    val laterCount: Int = 0,
    val unsubscribingCount: Int = 0,
    val leftCount: Int = 0,
    val review: String = "",
    val canFinish: Boolean = false,
    val task: MailTask = MailTask(),
)

/** One sender to decide on. It is about someone's mail, so it is never printed. */
@Immutable
internal data class SenderCard(
    val key: String,
    // the sender's own claim
    val name: String,
    val kind: String = "",
    val verified: Boolean = false,
    val messageCount: Int = 0,
    val openedCount: Int = 0,
    val subjects: List<String> = emptyList(),
    val reasonIds: List<String> = emptyList(),
    val whyId: String = "",
    // an Sdk.SidecarMailCleanup*
    val choice: String = "",
    val primary: String = "",
) {
    override fun toString() = "SenderCard"
}

/** Blocked senders (B25; sdk, sidecar_mail_blocked_view_controller.go). */
@Immutable
internal data class BlockedUi(
    val read: PageRead,
    val canChange: Boolean = false,
    val blockedCount: Int = 0,
    val keptCount: Int = 0,
    val unblockedCount: Int = 0,
    val full: Boolean = false,
    val oldest: List<BlockedRow> = emptyList(),
    val rows: List<BlockedRow> = emptyList(),
    val more: KitMore = KitMore.End,
    val canSearch: Boolean = false,
    val query: String = "",
    // an Sdk.SidecarMailBlockedFilter*
    val filter: String = "",
    // what the person's rules decided
    val ruleCount: Int = 0,
)

@Immutable
internal data class BlockedRow(
    override val key: String,
    val name: String,
    val kind: String = "",
    // an Sdk.SidecarMailBlocked*
    val state: String = "",
    val failureId: String = "",
    val timeMillis: Long = 0,
    val unsubscribeUrl: String = "",
    val subscribeUrl: String = "",
    val canUnblock: Boolean = false,
    val changeTo: String = "",
    // the rule that left the list, "" for the person's own decision
    val ruleId: String = "",
    // the list's own page joins it again
    val canSubscribe: Boolean = false,
    // the rules can be told to keep it from now on, and were
    val canKeep: Boolean = false,
    val kept: Boolean = false,
    val task: MailTask = MailTask(),
) : KitRowValue {
    override fun toString() = "BlockedRow"
}

internal fun cleanupController(controller: SidecarMailCleanupViewController) =
    object : KitController<SidecarMailCleanupSnapshot, CleanupUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }

        // a cleanup is a few cards, so its snapshot is always whole
        override fun snapshotSince(version: Long): SidecarMailCleanupSnapshot? = controller.snapshot.takeIf { it.version != version }
        override fun version(snapshot: SidecarMailCleanupSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailCleanupSnapshot, previous: CleanupUi?) = CleanupUi(
            read = snapshot.read.toPage(),
            page = snapshot.page,
            index = snapshot.index.toInt(),
            cards = sdkValues(snapshot.cards.len(), snapshot.cards::get, ::senderCard),
            resumed = snapshot.resumed,
            oneChange = snapshot.oneChange,
            canBack = snapshot.canBack,
            saving = snapshot.saving,
            failedKey = snapshot.failedKey,
            changed = snapshot.changed,
            blockedCount = snapshot.blockedCount.toInt(),
            keptCount = snapshot.keptCount.toInt(),
            laterCount = snapshot.laterCount.toInt(),
            unsubscribingCount = snapshot.unsubscribingCount.toInt(),
            leftCount = snapshot.leftCount.toInt(),
            review = snapshot.review,
            canFinish = snapshot.canFinish,
            task = snapshot.task.toUi(),
        )
    }

private fun StringList.toUi(): List<String> = sdkValues(len(), this::get) { it }

private fun senderCard(card: SidecarMailCleanupCard) = SenderCard(
    key = card.key,
    name = card.name,
    kind = card.kind,
    verified = card.verified,
    messageCount = card.messageCount.toInt(),
    openedCount = card.openedCount.toInt(),
    subjects = card.subjects.toUi(),
    reasonIds = card.reasonIds.toUi(),
    whyId = card.whyId,
    choice = card.choice,
    primary = card.primary,
)

internal fun blockedController(controller: SidecarMailBlockedViewController) =
    object : KitController<SidecarMailBlockedSnapshot, BlockedUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailBlockedSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailBlockedSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailBlockedSnapshot, previous: BlockedUi?) = BlockedUi(
            read = snapshot.read.toPage(),
            canChange = snapshot.canChange,
            blockedCount = snapshot.blockedCount.toInt(),
            keptCount = snapshot.keptCount.toInt(),
            unblockedCount = snapshot.unblockedCount.toInt(),
            full = snapshot.full,
            oldest = sdkValues(snapshot.oldest.len(), snapshot.oldest::get, ::blockedRow),
            rows = snapshot.list.rows(previous?.rows, snapshot.rows::get, ::blockedRow),
            more = kitMore(snapshot.list.hasOlder, snapshot.list.older),
            canSearch = snapshot.canSearch,
            query = snapshot.query,
            filter = snapshot.filter,
            ruleCount = snapshot.ruleCount.toInt(),
        )
    }

private fun blockedRow(row: SidecarMailBlocked) = BlockedRow(
    key = row.key,
    name = row.name,
    kind = row.kind,
    state = row.state,
    failureId = row.failureId,
    timeMillis = row.timeMillis,
    unsubscribeUrl = row.unsubscribeUrl,
    subscribeUrl = row.subscribeUrl,
    canUnblock = row.canUnblock,
    changeTo = row.changeTo,
    ruleId = row.ruleId,
    canSubscribe = row.canSubscribe,
    canKeep = row.canKeep,
    kept = row.kept,
    task = row.task?.toUi() ?: MailTask(),
)
