package com.bringyour.network.ui.burner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.tools.BurnerMailToolsOrigin
import com.bringyour.network.ui.burner.tools.burnerMailToolsTarget
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong

/** A list of mail, as the person sees it. */
internal data class BurnerMailUi(
    // a controller is open: changes can run
    val open: Boolean = false,
    val place: BurnerMailPlace = BurnerMailPlace.AllInboxes,
    val title: BurnerMailTitle = BurnerMailTitle(name = "", kind = null, unread = null, receives = true),
    val folder: BurnerFolder = BurnerFolder.INBOX,
    // the addresses All inboxes can be narrowed to, none for a list of one
    val chips: List<BurnerMailChip> = listOf(),
    // the one it is narrowed to, "" for every one
    val chip: String = "",
    val body: BurnerMailBody = BurnerMailBody.Loading,
    val banner: BurnerBanner? = null,
    val mailTools: BurnerMailToolsOrigin? = null,
)

/**
 * The state machine of a list of mail (B3, B4, B20) over the sdk's Inbox().
 * Main-thread confined; [BurnerMailListViewModel] binds it to the host, the
 * open Sidecar, the screen and the person's changes.
 *
 * [BurnerSession] holds the sdk's mail for it. At each appearance, and as the
 * sdk says the inbox changed, it reads the list again from its newest mail,
 * as far as the list goes up to a bound. What the person scrolled to past
 * that stays, so the list never jumps. Older mail comes a page at a time as
 * the list nears its end.
 * A group Inbox needs a fresh Book match each time it opens.
 *
 * A change the person makes shows at once. An answer that was on its way when
 * the change ended may be from before it, so it is dropped and asked for
 * again.
 */
internal class BurnerMailListScreenModel<S : Any>(
    openController: (sidecar: S, listener: BurnerMailListener) -> BurnerMailController,
    post: (() -> Unit) -> Unit,
    schedule: BurnerSchedule,
    private val nowMillis: () -> Long,
    private val zone: () -> ZoneId,
    private val settings: BurnerMailSettings,
    private val changes: BurnerChangesModel<*>,
) {
    private class BookRead(val revision: Long)

    var ui by mutableStateOf(BurnerMailUi())
        private set

    // counts the times the list starts over, each shown from its top
    var starts by mutableIntStateOf(0)
        private set

    private var bookRevision = AtomicLong()

    private val session: BurnerSession<S, BurnerMailController> = BurnerSession(
        openController = { sidecar, turn ->
            // A callback may outlive its controller. Invalidate only the Book proof it owns.
            val revision = AtomicLong().also { bookRevision = it }
            openController(
                sidecar,
                object : BurnerMailListener {
                    override fun onBookChanged() {
                        revision.incrementAndGet()
                        turn {
                            bookReads.read()
                            render()
                        }
                    }

                    override fun onInboxChanged() = turn {
                        readUnread()
                        readNewest()
                    }
                },
            )
        },
        post = post,
        schedule = schedule,
        settings = settings.home.session,
        screen = object : BurnerSessionScreen {
            override fun refresh() = this@BurnerMailListScreenModel.refresh()

            override fun pause() = this@BurnerMailListScreenModel.pause()

            override fun forget() = this@BurnerMailListScreenModel.forget()

            override fun render() = this@BurnerMailListScreenModel.render()
        },
    )

    private val watcher = object : BurnerChangesWatcher {
        override fun onUnderway() = render()

        override fun onEnded(change: BurnerChange, happened: Boolean) = onChangeEnded(change, happened)
    }

    private var place: BurnerMailPlace = BurnerMailPlace.AllInboxes
    private var placed = false
    private var folder = BurnerFolder.INBOX
    private var chip = ""

    private var book: BurnerBook? = null
    private var bookReadRevision = 0L
    private var toolsBookRead: BookRead? = null
    private var unread: BurnerLoad<BurnerUnread> = BurnerLoad.Loading

    // null before the first page
    private var held: List<BurnerMail>? = null
    private var nextCursor = ""
    private var unreadable = false
    private var failure: BurnerFailure? = null
    private var more: BurnerMore = BurnerMore.End
    private var emptyPages = 0
    private var groupTraversal: GroupTraversal? = null

    // counts each list, and each time it was read again: an answer for an
    // earlier one is dropped
    private var list = 0L
    private var readingNewest = false

    // the inbox changed meanwhile: it is read once more after
    private var newestAgain = false

    // a change ended meanwhile: the answer may be from before it
    private var newestStale = false

    private val bookReads = session.reads<BurnerBook>({ opened, answer ->
        bookReadRevision = bookRevision.get()
        opened.book(answer)
    }, ::onBook)
    private val unreadReads = session.reads<BurnerUnread>({ opened, answer -> opened.unread(answer) }) { answer ->
        unread = when (answer) {
            is BurnerRead.Ok -> BurnerLoad.Read(answer.value)
            is BurnerRead.Failed -> if (unread is BurnerLoad.Read) unread else BurnerLoad.Failed(answer.failure)
        }
    }

    init {
        changes.watch(watcher)
    }

    fun setHost(next: SidecarHostState) = session.setHost(next)

    fun setSidecar(next: S?) = session.setSidecar(next)

    /** Whether the list shows. Hidden it reads nothing; each appearance reads again. */
    fun setVisible(next: Boolean) = session.setVisible(next)

    /** Which list it is. */
    fun setPlace(next: BurnerMailPlace) {
        if (placed && place == next) {
            return
        }
        placed = true
        place = next
        val needsGroupBook = groupPlace() != null
        if (needsGroupBook) clearGroupBook()
        startOver()
        if (needsGroupBook) bookReads.read()
    }

    /** One of the inbox's folders. The one that shows goes back to its top. */
    fun setFolder(next: BurnerFolder) {
        if (folder == next) {
            starts += 1
            return
        }
        folder = next
        startOver()
    }

    /** Narrows All inboxes to one address, or to every one with "". */
    fun setChip(address: String) {
        if (chip == address) {
            starts += 1
            return
        }
        chip = address
        startOver()
    }

    /** Try again: reads everything again, and waits for the sdk's mail again. */
    fun retry() = session.retry()

    fun mailToolsOrigin(): BurnerMailToolsOrigin? {
        val inbox = place as? BurnerMailPlace.Inbox ?: return null
        val read = toolsBookRead ?: return null
        if (!session.visible || session.controller == null || held == null || failure != null ||
            read.revision != bookRevision.get()
        ) return null
        val target = book?.let { burnerMailToolsTarget(inbox, it) } ?: return null
        return BurnerMailToolsOrigin(target, read)
    }

    /** The list nears its end. */
    fun loadMore() {
        val mail = held
        if (mail == null || !session.visible || more != BurnerMore.Ready) {
            return
        }
        readMore()
    }

    /** Try again, on older mail that could not be read, or to look further back. */
    fun retryMore() {
        if (more is BurnerMore.Failed || more == BurnerMore.Paused) {
            emptyPages = 0
            readMore()
        }
    }

    /** Not spam, on a row of the Spam folder. */
    fun notSpam(id: String) = change(BurnerChangeKind.NOT_SPAM, id)

    /** The messages beside one in the list. */
    fun neighbors(id: String): BurnerNeighbors = burnerNeighbors(shown(), id)

    /** A message the list holds, null for one it does not. */
    fun mail(id: String): BurnerMail? = held?.firstOrNull { it.id == id }

    /** The screen is gone: closes the controller, after which nothing updates. */
    fun close() {
        changes.unwatch(watcher)
        session.close()
        // nothing of the person stays in what the screen last drew
        ui = BurnerMailUi()
    }

    private fun change(kind: BurnerChangeKind, id: String) {
        mail(id)?.let { changes.make(kind, it) }
    }

    private fun refresh() {
        bookReads.read()
        readUnread()
        readNewest()
    }

    private fun groupPlace(): BurnerMailPlace.Inbox? = (place as? BurnerMailPlace.Inbox)?.takeIf { it.groupScoped }

    private fun canReadPlace(): Boolean = groupPlace()?.let { group -> book?.let(group::matchesGroup) == true } ?: true

    private fun readUnread() {
        if (groupPlace() == null) unreadReads.read()
    }

    private fun scoped(page: BurnerMailPage): BurnerMailPage =
        groupPlace()?.let { page.forGroup(it.address, it.groupRepoId) } ?: page

    private fun pause() {
        bookRevision.incrementAndGet()
        toolsBookRead = null
        if (groupPlace() == null) {
            dropReads()
        } else {
            clearGroupBook()
            dropList()
            starts += 1
        }
    }

    private fun clearGroupBook() {
        book = null
        toolsBookRead = null
        bookReads.drop()
    }

    // another list: nothing of the one before shows in it
    private fun startOver() {
        dropList()
        starts += 1
        readNewest()
        render()
    }

    private fun dropList() {
        dropReads()
        held = null
        nextCursor = ""
        unreadable = false
        failure = null
        more = BurnerMore.End
        emptyPages = 0
        groupTraversal = null
    }

    // what is on its way answers nobody: it is another list now, the screen
    // hid, or its controller closed
    private fun dropReads() {
        list += 1
        readingNewest = false
        newestAgain = false
        newestStale = false
        if (more == BurnerMore.Loading) {
            more = BurnerMore.Ready
        }
    }

    private fun forget() {
        dropList()
        book = null
        bookRevision.incrementAndGet()
        toolsBookRead = null
        unread = BurnerLoad.Loading
        folder = BurnerFolder.INBOX
        chip = ""
    }

    // the newest mail of the list, as far as the list goes up to a bound
    private fun readNewest() {
        if (!placed || session.controller == null || !session.visible || !canReadPlace()) {
            return
        }
        if (readingNewest) {
            newestAgain = true
            return
        }
        readingNewest = true
        val asked = list
        val limit = (held?.size ?: 0).coerceIn(settings.pageCount, settings.rereadMaxCount)
        session.call<BurnerRead<BurnerMailPage>>({ opened, answer -> opened.list(request(cursor = "", limit), answer) }) { answer ->
            if (asked == list) {
                val again = newestAgain || newestStale
                val stale = newestStale
                readingNewest = false
                newestAgain = false
                newestStale = false
                if (!stale) {
                    onNewest(answer)
                }
                if (again) {
                    readNewest()
                }
                render()
            }
        }
    }

    private fun onNewest(answer: BurnerRead<BurnerMailPage>) {
        when (answer) {
            is BurnerRead.Ok -> {
                session.mailFound()
                failure = null
                val page = scoped(answer.value)
                val before = held.orEmpty()
                val last = page.mail.lastOrNull()?.id
                // The newest page can end before it reaches any of the held group rows.
                val hasGap = page.nextCursor.isNotEmpty() && before.none { it.id == last }
                if (groupPlace() != null && before.isNotEmpty() && (hasGap || page.unreadable || groupTraversal != null)) {
                    val traversal = GroupTraversal()
                    groupTraversal = traversal
                    emptyPages = if (mergeGroupPage(page, traversal)) 0 else 1
                } else {
                    groupTraversal = null
                    val read = burnerReread(before, nextCursor, page)
                    val whole = read.nextCursor == page.nextCursor
                    unreadable = page.unreadable || (unreadable && !whole)
                    held = read.mail
                    nextCursor = read.nextCursor
                    if (whole) {
                        emptyPages = if (page.mail.isEmpty()) 1 else 0
                    }
                }
                // an older page on its way follows the list as it was
                list += 1
                more = moreOf(nextCursor)
            }
            is BurnerRead.Failed -> {
                // the list read last stays, with the line that it is stale
                failure = answer.failure
                session.waitForMail(answer.failure)
            }
        }
    }

    private fun readMore() {
        val before = more
        val cursor = nextCursor
        if (!canReadPlace() || cursor.isEmpty()) return
        val asked = list
        more = BurnerMore.Loading
        val started = session.call<BurnerRead<BurnerMailPage>>(
            { opened, answer -> opened.list(request(cursor, settings.pageCount), answer) },
        ) { answer ->
            if (asked == list) {
                onMore(answer)
                render()
            }
        }
        if (!started) {
            more = before
        }
        render()
    }

    private fun onMore(answer: BurnerRead<BurnerMailPage>) {
        when (answer) {
            is BurnerRead.Ok -> {
                val page = scoped(answer.value)
                val traversal = groupTraversal
                val advanced = if (traversal != null) {
                    mergeGroupPage(page, traversal)
                } else {
                    val before = held.orEmpty()
                    val merged = (before + page.mail).distinctBy { it.id }
                    held = merged
                    unreadable = unreadable || page.unreadable
                    nextCursor = page.nextCursor
                    merged.size != before.size
                }
                emptyPages = if (advanced) 0 else emptyPages + 1
                more = moreOf(nextCursor)
            }
            is BurnerRead.Failed -> more = BurnerMore.Failed(answer.failure.message)
        }
    }

    private class GroupTraversal {
        val ids = mutableSetOf<String>()
        var unreadable = false
    }

    private fun mergeGroupPage(page: BurnerMailPage, traversal: GroupTraversal): Boolean {
        val advanced = traversal.ids.addAll(page.mail.map { it.id })
        traversal.unreadable = traversal.unreadable || page.unreadable
        val atEnd = page.nextCursor.isEmpty()
        val verified = atEnd && !traversal.unreadable
        // Fresh rows replace cached ones. Until the traversal is verified, rows outside it can still be shown.
        held = (page.mail + held.orEmpty())
            .distinctBy { it.id }
            .filter { !verified || it.id in traversal.ids }
            .sortedWith(compareByDescending<BurnerMail> { it.timeMillis }.thenByDescending { it.id })
        unreadable = !verified && (unreadable || traversal.unreadable)
        nextCursor = page.nextCursor
        if (atEnd) groupTraversal = null
        return advanced
    }

    private fun moreOf(cursor: String): BurnerMore = when {
        cursor.isEmpty() -> BurnerMore.End
        settings.emptyPageMaxCount <= emptyPages -> BurnerMore.Paused
        else -> BurnerMore.Ready
    }

    private fun onBook(answer: BurnerRead<BurnerBook>) {
        toolsBookRead = if (answer is BurnerRead.Ok && bookReadRevision == bookRevision.get()) {
            BookRead(bookReadRevision)
        } else {
            null
        }
        if (groupPlace() != null) {
            val previouslyAllowed = canReadPlace()
            book = (answer as? BurnerRead.Ok)?.value
            when {
                !canReadPlace() -> {
                    dropList()
                    if (answer is BurnerRead.Failed) {
                        failure = answer.failure
                        session.waitForMail(answer.failure)
                    }
                }
                !previouslyAllowed -> {
                    failure = null
                    readNewest()
                }
            }
            return
        }
        if (answer !is BurnerRead.Ok) {
            return
        }
        book = answer.value
        // an address that is gone narrows nothing
        if (chip.isNotEmpty() && burnerMailChips(facts(), settings).none { it.address == chip }) {
            chip = ""
            startOver()
        }
    }

    private fun onChangeEnded(change: BurnerChange, happened: Boolean) {
        if (happened) {
            held = held?.let { burnerChanged(it, listOf(change), folder) }
        }
        if (readingNewest) {
            newestStale = true
        } else {
            readNewest()
        }
        readUnread()
        render()
    }

    private fun request(cursor: String, limit: Int) = BurnerListRequest(
        folder = folder,
        address = burnerMailAddress(place, chip),
        cursor = cursor,
        limit = limit,
        burnerLabel = (place as? BurnerMailPlace.Category)?.label,
    )

    // what the list shows: the changes on their way as if they were done
    private fun shown(): List<BurnerMail> = burnerChanged(held.orEmpty(), changes.ui.underway, folder)

    private fun facts() = BurnerMailFacts(
        host = session.host,
        open = session.controller != null,
        waitsForMail = session.waitsForMail(failure),
        place = place,
        folder = folder,
        chip = chip,
        book = book,
        unread = unread,
        mail = if (held == null) null else shown(),
        unreadable = unreadable,
        failure = failure,
        more = more,
        nowMillis = nowMillis(),
        zone = zone(),
    )

    private fun render() {
        if (session.closed) {
            return
        }
        val facts = facts()
        val body = burnerMailBody(facts, settings)
        ui = BurnerMailUi(
            open = facts.open,
            place = place,
            title = burnerMailTitle(facts, settings),
            folder = folder,
            chips = burnerMailChips(facts, settings),
            chip = chip,
            body = body,
            banner = burnerMailBanner(facts, body),
            mailTools = if (body is BurnerMailBody.Mail) mailToolsOrigin() else null,
        )
    }
}
