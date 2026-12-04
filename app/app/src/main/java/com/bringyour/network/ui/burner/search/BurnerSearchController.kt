package com.bringyour.network.ui.burner.search

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerIndexerState
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSource

/**
 * What Burner's search (B5) asks of one open Sidecar: its Search (the sdk's
 * sidecar_search.go and sidecar_search_remote_host.go) and its Mail's Book()
 * and Inbox() for what the hits are. Every call returns at once and answers
 * on any thread.
 *
 * Nothing here names a `com.bringyour.sdk` type, so a JVM test drives the
 * screen over a fake.
 */
internal interface BurnerSearchController : BurnerSource {
    // the addresses, groups and categories, and the repo each group's mail is in
    fun book(answer: (BurnerRead<BurnerSearchBook>) -> Unit)

    // one page of every message but the trash, newest first (Inbox().List):
    // which repos hold the person's mail, and where each message landed
    fun landings(cursor: String, limit: Int, answer: (BurnerRead<BurnerLandingPage>) -> Unit)

    // the indexers that may answer this device, its own first, and where
    // older mail is searched (GetIndexers, GetStatus)
    fun indexers(answer: (BurnerRead<BurnerSearchIndexers>) -> Unit)

    // starts a search, whose pages come to [listener] on any thread, each in
    // place of the last of its page, until one says it is done
    fun search(query: BurnerSearchQuery, listener: (BurnerSearchPage) -> Unit): BurnerSearchRun

    // a notice's answer for one member's devices (AcknowledgeIndexer)
    fun acknowledge(memberId: String, allow: Boolean, answer: (SidecarAnswer) -> Unit)

}

/** One search running in the sdk. */
internal interface BurnerSearchRun {
    // the next page
    fun more()

    // ends it: no page comes after
    fun cancel()
}

/** Book().State, with the repo each group's mail is in, by the group's address in lower case. */
internal data class BurnerSearchBook(val book: BurnerBook, val groupRepos: Map<String, String>)

/** Where a message landed. */
internal data class BurnerLanded(
    val address: String,
    // the category's label for a message at one of a burner's names, else ""
    val burnerLabel: String,
)

/** One message of the list, as far as search needs it. */
internal data class BurnerLanding(
    // <yyyymm>/<message id>
    val id: String,
    // the repo it is in: the person's mailbox, or a group's
    val repoId: String,
    val landed: BurnerLanded,
    // it landed at a group's address
    val group: Boolean,
    val timeMillis: Long,
) {
    override fun toString(): String = "BurnerLanding"
}

/** One page of the list. */
internal data class BurnerLandingPage(
    val messages: List<BurnerLanding>,
    // "" after the last
    val nextCursor: String,
    val unreadable: Boolean = false,
)

/** Where older mail is searched (§18.4's setting row). */
internal enum class BurnerSearchMode(val word: String) {
    // on the person's indexers, then other people's once they allow it
    ON("on"),

    // on the person's own indexers alone
    OWN("own"),

    // on this phone alone
    OFF("off"),
}

/** GetIndexers and the remote mode in force. */
internal data class BurnerSearchIndexers(
    val indexers: List<BurnerSearchIndexer>,
    // null where the sdk did not say
    val mode: BurnerSearchMode?,
)

/** An indexer that may answer this device, or the one a page names. */
internal data class BurnerSearchIndexer(
    // its device name, "" for none
    val name: String,
    // its member, or a tagged device's sponsor: their id and name, "" for none
    val memberId: String,
    val member: String,
    // a device of the person's own
    val own: Boolean,
    val state: BurnerIndexerState,
    // another person's, whose notice the person allowed
    val acknowledged: Boolean,
)

/**
 * One search as the sdk is asked it. Its text is the person's own: it is
 * never logged, kept or put in a crash report (I-19).
 */
internal data class BurnerSearchQuery(
    val text: String,
    // the repos to search; never empty
    val repoIds: List<String>,
    // older mail too (scope all, which may ask an indexer); else what this
    // phone holds, and the search stays on it
    val older: Boolean,
    // unix milliseconds, 0 for any time
    val sinceMillis: Long,
    val fuzzy: Boolean,
    // older mail may download past §18.4's 25 MiB on a metered network
    val allowMetered: Boolean,
    val pageCount: Int,
) {
    override fun toString(): String = "BurnerSearchQuery"
}

/** What the core says a hit is (§11.14's confirm row, §18.5's states). */
internal enum class BurnerHitState {
    // an indexer read the message and found it
    VERIFIED,

    // this phone found it in what it holds of the message
    CONFIRMED,

    // it may match: opening it tells
    POSSIBLE,

    // a close match, for a word typed a little differently
    NEAR,

    // this phone's possible match, which an indexer read and found no match in
    UNMATCHED,

    // a word the app does not know
    UNKNOWN,
}

/** One hit, as the core ranked it. Never logged. */
internal data class BurnerHit(
    val repoId: String,
    val path: String,
    val timeMillis: Long,
    // the subject
    val title: String,
    val from: String,
    val snippet: String,
    val state: BurnerHitState,
    // a near hit's corrected word
    val correction: String,
    // the indexer that verified it, by its device name, "" for this phone
    val by: String,
) {
    override fun toString(): String = "BurnerHit"
}

/** What a search waits for. */
internal enum class BurnerSearchWaiting {
    NONE,

    // the person's word to download on a metered network
    METERED,

    // a network
    OFFLINE,

    // a newer app: the index is of a newer format
    UPDATE,
}

/** Where a search stands with indexers (§18.5's remote states). */
internal enum class BurnerRemoteState {
    // no repo of it had an indexer
    NONE,

    // another person's device would be asked: the person's word first
    NOTICE,
    ASKING,
    ANSWERED,

    // some repos were answered by an indexer, the rest searched on this phone
    PARTIAL,

    // the indexers did not answer, and this phone searched instead
    FALLBACK,

    // older mail is searched on this phone alone
    OFF,
}

/** Why this phone searched in an indexer's place (§18.5's fallback reasons). */
internal enum class BurnerFallback {
    // nothing fell back
    NONE,

    // no indexer may answer
    NO_INDEXER,
    OFFLINE,
    BUSY,
    REFUSED,
    UNREACHABLE,

    // the person keeps older mail's search on this phone
    OFF,

    // another person's device waits for the person's word
    NOTICE,
}

/** Why a search stopped short (SidecarSearchProgress.Code). */
internal enum class BurnerSearchCode {
    NONE,

    // the sdk has no search on this Sidecar yet: the app's own
    NO_SEARCH,
    UNAVAILABLE,
    INVALID,
    BUSY,
    EXPIRED,
    REFUSED,
    FAILED,
}

/** Where a search stands, beside each page. */
internal data class BurnerSearchProgress(
    // partitions searched, of all it reads: 0 of 0 searched nothing
    val searched: Int = 0,
    val total: Int = 0,
    // older mail: bytes still to download, and downloaded so far
    val fetchByteCount: Long = 0,
    val fetchedByteCount: Long = 0,
    // recent changes not searchable yet
    val uncovered: Int = 0,
    val waiting: BurnerSearchWaiting = BurnerSearchWaiting.NONE,
    // the oldest time it covered, 0 for none yet
    val coveredFromMillis: Long = 0,
    val remote: BurnerRemoteState = BurnerRemoteState.NONE,
    // the indexer asked, or the one a notice names
    val remoteBy: BurnerSearchIndexer? = null,
    val fallback: BurnerFallback = BurnerFallback.NONE,
    val code: BurnerSearchCode = BurnerSearchCode.NONE,
)

/** One state of a search's current page. */
internal data class BurnerSearchPage(
    val hits: List<BurnerHit>,
    val progress: BurnerSearchProgress,
    // no page follows
    val done: Boolean,
) {
    override fun toString(): String = "BurnerSearchPage"
}
