package com.bringyour.network.ui.burner.search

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
import com.bringyour.sdk.SidecarMailMatch
import com.bringyour.sdk.SidecarMailSearchScope
import com.bringyour.sdk.SidecarMailSearchSnapshot
import com.bringyour.sdk.SidecarMailSearchViewController

/** The search of mail and categories (B5; sdk, sidecar_mail_search_view_controller.go). */
@Immutable
internal data class SearchUi(
    val read: PageRead,
    val text: String = "",
    // where, "" for everywhere
    val scopeName: String = "",
    // an Sdk.SidecarMailSearch* time
    val time: String = "",
    val scopes: List<SearchScope> = emptyList(),
    val categories: List<SearchScope> = emptyList(),
    val matches: List<Match> = emptyList(),
    val more: KitMore = KitMore.End,
    // the matches are in the order of their inboxes
    val grouped: Boolean = false,
    val searching: Boolean = false,
    val done: Boolean = false,
    val older: Boolean = false,
    val canSearchOlder: Boolean = false,
    // none here is not "no matches"
    val limited: Boolean = false,
    val groupUnavailable: Boolean = false,
    // "", offline or update
    val waiting: String = "",
    val download: SearchDownload? = null,
    // an Sdk.SidecarSearchRemoteState*, "" for none
    val remote: String = "",
    val indexerOffline: Boolean = false,
    val indexerOfflineName: String = "",
    val unmatchedBy: List<String> = emptyList(),
    val notice: SearchNotice? = null,
    val errorId: String = "",
)

@Immutable
internal data class SearchScope(
    override val key: String,
    val address: String,
    val groupRepoId: String,
    val category: String,
    val name: String,
) : KitRowValue

@Immutable
internal data class Match(
    override val key: String,
    val messageId: String,
    val senderName: String,
    val senderAddress: String,
    val senderInitial: String,
    val senderColor: Int,
    val subject: String,
    val snippet: String,
    val timeMillis: Long,
    val inboxName: String = "",
    // an Sdk.SidecarSearchHit*
    val state: String = "",
    // near: the word it has in place of the one typed
    val correction: String = "",
    val by: String = "",
) : KitRowValue {
    // no word of a message in a crash report
    override fun toString() = "Match"
}

/** Older mail that waits on a metered network: the person allows this very download. */
@Immutable
internal data class SearchDownload(val number: Long, val byteCount: Long)

/** Another person's device would search older mail, once the person allowed it. */
@Immutable
internal data class SearchNotice(
    val number: Long,
    val device: String,
    val member: String,
    val inbox: String,
    val canAllow: Boolean,
    val task: MailTask = MailTask(),
)

internal fun searchController(controller: SidecarMailSearchViewController) =
    object : KitController<SidecarMailSearchSnapshot, SearchUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailSearchSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailSearchSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailSearchSnapshot, previous: SearchUi?) = SearchUi(
            read = snapshot.read.toPage(),
            text = snapshot.text,
            scopeName = snapshot.scopeName,
            time = snapshot.time,
            scopes = snapshot.scopeList.rows(previous?.scopes, snapshot.scopes::get, ::scope),
            categories = sdkValues(snapshot.categories.len(), snapshot.categories::get, ::scope),
            matches = snapshot.list.rows(previous?.matches, snapshot.matches::get, ::match),
            more = kitMore(snapshot.canLoadMore, snapshot.list.older),
            grouped = snapshot.grouped,
            searching = snapshot.searching,
            done = snapshot.done,
            older = snapshot.older,
            canSearchOlder = snapshot.canSearchOlder,
            limited = snapshot.limited,
            groupUnavailable = snapshot.groupUnavailable,
            waiting = snapshot.waiting,
            download = snapshot.download?.let { SearchDownload(it.number, it.byteCount) },
            remote = snapshot.remote,
            indexerOffline = snapshot.indexerOffline,
            indexerOfflineName = snapshot.indexerOfflineName,
            unmatchedBy = sdkValues(snapshot.unmatchedBy.len(), snapshot.unmatchedBy::get) { it },
            notice = snapshot.notice?.let { SearchNotice(it.number, it.device, it.member, it.inbox, it.canAllow, it.task.toUi()) },
            errorId = snapshot.errorId,
        )
    }

private fun scope(scope: SidecarMailSearchScope) = SearchScope(scope.key, scope.address, scope.groupRepoId, scope.category, scope.name)

private fun match(match: SidecarMailMatch) = Match(
    key = match.key,
    messageId = match.messageId,
    senderName = match.senderName,
    senderAddress = match.senderAddress,
    senderInitial = match.senderInitial,
    senderColor = match.senderColor.toInt(),
    subject = match.subject,
    snippet = match.snippet,
    timeMillis = match.timeMillis,
    inboxName = match.inboxName,
    state = match.state,
    correction = match.correction,
    by = match.by,
)
