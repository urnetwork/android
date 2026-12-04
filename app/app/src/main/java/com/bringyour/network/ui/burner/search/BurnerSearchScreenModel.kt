package com.bringyour.network.ui.burner.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerIndexerState
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSchedule
import com.bringyour.network.ui.burner.BurnerSession
import com.bringyour.network.ui.burner.BurnerSessionScreen
import com.bringyour.network.ui.burner.BurnerTimer
import java.util.concurrent.TimeUnit

internal sealed interface BurnerSearchScope {
    data object All : BurnerSearchScope
    data class Inbox(val address: String, val groupRepoId: String = "") : BurnerSearchScope
    data class Category(val label: String) : BurnerSearchScope
}

internal enum class BurnerSearchTime { ANY, WEEK, MONTH, YEAR }

internal data class BurnerSearchRow(
    val id: String,
    val hit: BurnerHit,
    val landing: BurnerLanded?,
) {
    override fun toString(): String = "BurnerSearchRow"
}

internal data class BurnerSearchNotice(val indexer: BurnerSearchIndexer, val group: String?, val searchToken: Any)

internal data class BurnerSearchDownload(val fetchByteCount: Long, val searchToken: Any)

internal data class BurnerSearchUi(
    val host: SidecarHostState = SidecarHostState.Off,
    val text: String = "",
    val scope: BurnerSearchScope = BurnerSearchScope.All,
    val scopes: List<BurnerSearchScope> = emptyList(),
    val time: BurnerSearchTime = BurnerSearchTime.ANY,
    val categories: List<String> = emptyList(),
    val rows: List<BurnerSearchRow> = emptyList(),
    val searching: Boolean = false,
    val done: Boolean = false,
    val more: Boolean = false,
    val canSearchOlder: Boolean = false,
    val older: Boolean = false,
    val scopeLimited: Boolean = false,
    val groupUnavailable: Boolean = false,
    val sourcesUnavailable: Boolean = false,
    val offlineIndexer: String? = null,
    val progress: BurnerSearchProgress = BurnerSearchProgress(),
    val pendingDownload: BurnerSearchDownload? = null,
    val notice: BurnerSearchNotice? = null,
    val answeringNotice: Boolean = false,
    val noticeFailed: Boolean = false,
) {
    override fun toString(): String = "BurnerSearchUi"
}

/** B5, with ephemeral input and a single active page stream. Main-thread confined. */
internal class BurnerSearchScreenModel<S : Any>(
    openController: (sidecar: S, bookChanged: () -> Unit) -> BurnerSearchController,
    private val post: (() -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val nowMillis: () -> Long,
    val settings: BurnerSearchSettings,
) : BurnerSessionScreen {
    private val session = BurnerSession<S, BurnerSearchController>(
        openController = { sidecar, turn -> openController(sidecar) { turn { onBookChanged() } } },
        post = post,
        schedule = schedule,
        settings = settings.mail.home.session,
        screen = this,
    )

    var ui by mutableStateOf(BurnerSearchUi())
        private set

    private var initialScope: BurnerSearchScope = BurnerSearchScope.All
    private var scope: BurnerSearchScope = initialScope
    private var time = BurnerSearchTime.ANY
    private var text = ""
    private var readingBook: Any? = null
    private var bookAgain = false
    private var loading: ScopeRead? = null
    private var source: ScopeRead? = null
    private var sourceFailed = false
    private var indexers: BurnerSearchIndexers? = null
    private var typing: BurnerTimer? = null
    private var indexerTimer: BurnerTimer? = null
    private var active: ActiveSearch? = null
    private var older = false

    private class ScopeRead(val book: BurnerSearchBook, val oldestMillis: Long) {
        val landings = linkedMapOf<Pair<String, String>, BurnerLanding>()
        val personalRepos = mutableSetOf<String>()
        var firstPageRead = false
        var incomplete = false
        var unreadable = false
        val groupRepoIds = book.groupRepos.values.toSet()
        val eligibleGroups = book.book.groups.filter { group -> group.members.any { it.me } }
            .mapNotNull { group -> book.groupRepos[group.address.lowercase()]?.let { group.address to it } }
            .toMap()
        val personalRepo: String? get() = personalRepos.singleOrNull()
    }

    private class ActiveSearch(
        val scope: BurnerSearchScope,
        val repoIds: List<String>,
        val namedGroup: String?,
    ) {
        val token = Any()
        var run: BurnerSearchRun? = null
        val earlier = linkedMapOf<Pair<String, String>, BurnerSearchRow>()
        var page: List<BurnerSearchRow> = emptyList()
        var progress = BurnerSearchProgress()
        var waitingForPage = true
        var done = false
        var fullPage = false
        var answeringNotice = false
        var noticeFailed = false
    }

    private val indexerReads = session.reads(
        ask = { opened, answer -> opened.indexers(answer) },
        take = { result -> if (session.visible) indexers = (result as? BurnerRead.Ok)?.value },
    )

    fun setHost(host: SidecarHostState) = session.setHost(host)

    fun setSidecar(sidecar: S?) = session.setSidecar(sidecar)

    fun show(address: String, category: String = "", groupRepoId: String = "") {
        val place = when {
            category.isNotEmpty() -> BurnerSearchScope.Category(category)
            address.isNotEmpty() -> BurnerSearchScope.Inbox(address, groupRepoId)
            else -> BurnerSearchScope.All
        }
        if (place != initialScope) {
            initialScope = place
            setScope(place)
        }
        session.setVisible(true)
    }

    fun hide() = session.setVisible(false)

    fun close() = session.close()

    fun setText(value: String) {
        val next = value.take(settings.textMaxCharCount)
        if (!session.visible || next == text) {
            return
        }
        text = next
        restart(afterTyping = true)
    }

    fun setScope(next: BurnerSearchScope) {
        if (scope != next) {
            scope = next
            restart()
        }
    }

    fun setTime(next: BurnerSearchTime) {
        if (time != next) {
            time = next
            restart()
        }
    }

    fun retry() {
        if (sourceFailed) {
            cancelSearch()
            source = null
        }
        sourceFailed = false
        if (source == null) {
            session.retry()
        } else {
            startSearch()
        }
    }

    fun searchOlder() {
        if (ui.canSearchOlder) {
            older = true
            startSearch()
        }
    }

    fun permitMetered(shown: BurnerSearchDownload) {
        if (older && active?.let(::pendingDownload) == shown) {
            startSearch(allowMetered = true)
        }
    }

    fun more() {
        val search = active ?: return
        val run = search.run ?: return
        if (!ui.more) {
            return
        }
        search.page.forEach { search.earlier[it.hit.repoId to it.id] = it }
        val earliest = search.earlier.keys.iterator()
        while (search.earlier.size > settings.resultMaxCount && earliest.hasNext()) {
            earliest.next()
            earliest.remove()
        }
        search.page = emptyList()
        search.waitingForPage = true
        search.fullPage = false
        render()
        run.more()
    }

    fun answerNotice(shown: BurnerSearchNotice, allow: Boolean) {
        val search = active ?: return
        val notice = notice(search) ?: return
        if (shown != notice || search.answeringNotice || (allow && notice.group == null)) {
            return
        }
        search.answeringNotice = true
        search.noticeFailed = false
        val sent = session.call(
            ask = { opened, answer -> opened.acknowledge(notice.indexer.memberId, allow, answer) },
            take = { result ->
                if (active === search) {
                    if (result is SidecarAnswer.Done) {
                        indexerReads.read()
                        startSearch()
                    } else {
                        search.answeringNotice = false
                        search.noticeFailed = true
                        render()
                    }
                }
            },
        )
        if (!sent) {
            search.answeringNotice = false
        }
        render()
    }

    override fun refresh() {
        if (!session.visible || session.controller == null || session.owner.isEmpty()) {
            return
        }
        if (indexerTimer == null) {
            refreshIndexers()
        }
        if (source != null || loading != null || readingBook != null) {
            return
        }
        val requested = Any()
        readingBook = requested
        val asked = session.call(
            ask = { opened, answer -> opened.book(answer) },
            take = answer@{ result ->
                if (readingBook === requested && session.visible) {
                    readingBook = null
                    if (bookAgain) {
                        bookAgain = false
                        refresh()
                        return@answer
                    }
                    when (result) {
                        is BurnerRead.Ok -> {
                            session.mailFound()
                            val oldest = nowMillis() - TimeUnit.DAYS.toMillis(settings.landingDayCount.toLong())
                            val read = ScopeRead(result.value, oldest)
                            loading = read
                            source = read
                            scopeChanged()
                            readLandings(read, cursor = "", page = 1)
                        }
                        is BurnerRead.Failed -> {
                            sourceFailed = !session.waitsForMail(result.failure)
                            session.waitForMail(result.failure)
                        }
                    }
                    render()
                }
            },
        )
        if (!asked) {
            readingBook = null
        }
    }

    private fun onBookChanged() {
        val inbox = scope as? BurnerSearchScope.Inbox
        if (!session.visible || inbox == null || inbox.groupRepoId.isBlank()) return
        cancelSearch()
        source = null
        loading = null
        sourceFailed = false
        if (readingBook == null) refresh() else bookAgain = true
        render()
    }

    override fun pause() {
        cancelSearch()
        indexerTimer?.cancel()
        indexerTimer = null
        readingBook = null
        bookAgain = false
        loading = null
        source = null
        sourceFailed = false
        indexers = null
        text = ""
        older = false
    }

    override fun forget() {
        pause()
        scope = initialScope
        time = BurnerSearchTime.ANY
    }

    private fun readLandings(read: ScopeRead, cursor: String, page: Int) {
        session.call(
            ask = { opened, answer -> opened.landings(cursor, settings.landingPageCount, answer) },
            take = { result ->
                if (loading === read && session.visible) {
                    if (result is BurnerRead.Ok) {
                        val value = result.value
                        for (message in value.messages) {
                            read.landings[message.repoId to message.id] = message
                            if (!message.group && message.repoId !in read.groupRepoIds) {
                                read.personalRepos.add(message.repoId)
                            }
                        }
                        read.firstPageRead = true
                        read.unreadable = read.unreadable || value.unreadable
                        val next = value.nextCursor
                        val reachedOldMail = value.messages.lastOrNull()?.timeMillis?.let { it in 1..read.oldestMillis } == true
                        when {
                            next.isNotEmpty() && next != cursor && !reachedOldMail &&
                                page < settings.landingPageMaxCount -> {
                                    scopeChanged()
                                    readLandings(read, next, page + 1)
                                }
                            else -> finishScopeRead(read, next.isNotEmpty())
                        }
                    } else {
                        sourceFailed = true
                        read.firstPageRead = true
                        finishScopeRead(read, incomplete = true)
                    }
                }
            },
        )
    }

    private fun finishScopeRead(read: ScopeRead, incomplete: Boolean) {
        read.incomplete = incomplete
        loading = null
        scopeChanged()
    }

    private fun scopeChanged() {
        if (typing == null && active?.repoIds != context()?.repoIds) {
            startSearch()
        } else {
            render()
        }
    }

    private fun refreshIndexers() {
        indexerReads.read()
        indexerTimer = schedule(settings.indexerRefreshMillis) { refreshIndexers() }
    }

    private fun restart(afterTyping: Boolean = false) {
        cancelSearch()
        older = false
        if (afterTyping && text.isNotBlank()) {
            typing = schedule(settings.typingRestMillis) {
                typing = null
                startSearch()
            }
        } else {
            startSearch()
        }
        render()
    }

    private fun cancelSearch() {
        typing?.cancel()
        typing = null
        val old = active
        active = null
        old?.run?.cancel()
    }

    private fun startSearch(allowMetered: Boolean = false) {
        cancelSearch()
        val opened = session.controller
        val mapping = context()
        if (text.isBlank() || opened == null || !session.visible || mapping == null || mapping.repoIds.isEmpty()) {
            render()
            return
        }
        val search = ActiveSearch(scope, mapping.repoIds, mapping.namedGroup)
        active = search
        val dayCount = when (time) {
            BurnerSearchTime.ANY -> 0
            BurnerSearchTime.WEEK -> settings.weekDayCount
            BurnerSearchTime.MONTH -> settings.monthDayCount
            BurnerSearchTime.YEAR -> settings.yearDayCount
        }
        val query = BurnerSearchQuery(
            text = text.trim(),
            repoIds = search.repoIds,
            older = older,
            sinceMillis = if (dayCount == 0) 0 else nowMillis() - TimeUnit.DAYS.toMillis(dayCount.toLong()),
            fuzzy = true,
            allowMetered = allowMetered,
            pageCount = settings.pageCount,
        )
        search.run = opened.search(query) { page ->
            post {
                if (active === search && session.visible) {
                    takePage(search, page)
                }
            }
        }
        if (search.done) {
            search.run?.cancel()
            search.run = null
        }
        render()
    }

    private fun takePage(search: ActiveSearch, page: BurnerSearchPage) {
        if (page.progress.code == BurnerSearchCode.EXPIRED) {
            search.earlier.clear()
            search.page = emptyList()
        } else {
            search.page = page.hits.mapNotNull { hit ->
                if (hit.repoId in search.repoIds) {
                    burnerMessageIdOfPath(hit.path)?.let { id -> BurnerSearchRow(id, hit, landing = null) }
                } else {
                    null
                }
            }
        }
        search.progress = page.progress
        search.fullPage = page.hits.size >= settings.pageCount
        search.done = page.done
        if (page.done) {
            search.run?.cancel()
            search.run = null
        }
        search.waitingForPage = !page.done && !search.fullPage && page.progress.waiting == BurnerSearchWaiting.NONE
        render()
    }

    private data class ScopeContext(
        val repoIds: List<String>,
        val namedGroup: String?,
        val limited: Boolean,
        val groupUnavailable: Boolean = false,
    )

    private fun context(): ScopeContext? {
        val read = source ?: return null
        val eligibleGroups = read.eligibleGroups
        val personalRepo = read.personalRepo
        return when (val chosen = scope) {
            BurnerSearchScope.All -> ScopeContext(
                repoIds = if (read.firstPageRead) (listOfNotNull(personalRepo) + eligibleGroups.values).distinct() else emptyList(),
                namedGroup = eligibleGroups.keys.singleOrNull(),
                limited = personalRepo == null || read.unreadable || BurnerBookPart.GROUPS in read.book.book.unavailable,
            )
            is BurnerSearchScope.Inbox -> {
                val group = eligibleGroups.entries.firstOrNull { it.key.equals(chosen.address, ignoreCase = true) }
                if (chosen.groupRepoId.isNotBlank()) {
                    if (group != null && group.value.equals(chosen.groupRepoId, ignoreCase = true) &&
                        BurnerBookPart.GROUPS !in read.book.book.unavailable
                    ) {
                        ScopeContext(listOf(group.value), group.key, limited = false)
                    } else {
                        ScopeContext(emptyList(), null, limited = true, groupUnavailable = true)
                    }
                } else {
                    val isMine = read.book.book.addresses.any { it.mine && it.address.equals(chosen.address, ignoreCase = true) }
                    ScopeContext(
                        repoIds = listOfNotNull(group?.value ?: personalRepo.takeIf { isMine }),
                        namedGroup = group?.key,
                        limited = group == null && (personalRepo == null || read.incomplete || read.unreadable || older),
                    )
                }
            }
            is BurnerSearchScope.Category -> ScopeContext(
                repoIds = listOfNotNull(personalRepo),
                namedGroup = null,
                limited = personalRepo == null || read.incomplete || read.unreadable || older,
            )
        }
    }

    private fun notice(search: ActiveSearch): BurnerSearchNotice? {
        val indexer = search.progress.remoteBy ?: return null
        if (search.progress.remote != BurnerRemoteState.NOTICE || indexer.own || indexer.memberId.isBlank()) {
            return null
        }
        val group = search.namedGroup?.takeIf { indexer.name.isNotBlank() && indexer.member.isNotBlank() }
        return BurnerSearchNotice(indexer, group, search.token)
    }

    private fun pendingDownload(search: ActiveSearch): BurnerSearchDownload? {
        val progress = search.progress
        return if (progress.waiting == BurnerSearchWaiting.METERED && progress.fetchByteCount > 0) {
            BurnerSearchDownload(progress.fetchByteCount, search.token)
        } else {
            null
        }
    }

    override fun render() {
        val search = active
        val book = source?.book?.book
        val mapping = context()
        val showing = session.visible && sidecarSurfaceShows(session.host)
        val hasText = showing && text.isNotBlank()
        val progress = search?.progress ?: BurnerSearchProgress()
        val indexer = indexers
        val eligible = indexer?.indexers.orEmpty().filter {
            it.own || (indexer?.mode == BurnerSearchMode.ON && it.acknowledged)
        }
        val offline = eligible.firstOrNull()?.name?.takeIf {
            indexer?.mode != BurnerSearchMode.OFF && eligible.all { it.state == BurnerIndexerState.UNREACHABLE }
        }
        val candidates = if (search == null) {
            emptyList()
        } else {
            search.earlier.toMutableMap().apply {
                search.page.forEach { put(it.hit.repoId to it.id, it) }
            }.values.toList()
        }
        var missingLanding = false
        val landings = source?.landings
        val rows = candidates.mapNotNull { row ->
            val landing = landings?.get(row.hit.repoId to row.id)?.landed
            val matchesScope = when (val searchedScope = search?.scope) {
                is BurnerSearchScope.Inbox -> search.namedGroup != null ||
                    landing?.address.equals(searchedScope.address, ignoreCase = true)
                is BurnerSearchScope.Category -> landing?.burnerLabel.equals(searchedScope.label, ignoreCase = true)
                else -> true
            }
            if (matchesScope) {
                row.copy(landing = landing)
            } else {
                missingLanding = missingLanding || landing == null
                null
            }
        }
        val hasNextPage = search?.run != null && search.fullPage && !search.done &&
            progress.waiting == BurnerSearchWaiting.NONE && progress.remote != BurnerRemoteState.NOTICE
        val sourceUnavailable = showing && (sourceFailed || (session.controller != null && session.owner.isBlank()))
        val selectedInbox = scope as? BurnerSearchScope.Inbox
        val otherInboxes = book?.addresses.orEmpty().filter { it.mine }.map { BurnerSearchScope.Inbox(it.address) } +
            source?.eligibleGroups.orEmpty().map { (address, repoId) -> BurnerSearchScope.Inbox(address, repoId) }
        ui = BurnerSearchUi(
            host = session.host,
            text = text.takeIf { showing }.orEmpty(),
            scope = scope,
            scopes = (listOf(BurnerSearchScope.All, scope) +
                otherInboxes.filterNot { it.address.equals(selectedInbox?.address, ignoreCase = true) } +
                book?.categories.orEmpty().map { BurnerSearchScope.Category(it.label) }).distinct(),
            time = time,
            categories = if (hasText && scope == BurnerSearchScope.All) {
                book?.categories.orEmpty().filter { category ->
                    category.label.contains(text.trim(), ignoreCase = true) ||
                        category.sites.any { site -> site.title.contains(text.trim(), ignoreCase = true) }
                }.map { it.label }.take(settings.categoryMaxCount)
            } else {
                emptyList()
            },
            rows = rows.takeIf { showing }.orEmpty().takeLast(settings.resultMaxCount),
            searching = hasText && mapping?.groupUnavailable != true &&
                (typing != null || (!sourceUnavailable && (source == null || (loading != null && search == null))) ||
                search?.waitingForPage == true),
            done = search?.done == true,
            more = hasNextPage,
            canSearchOlder = hasText && !older && !mapping?.repoIds.isNullOrEmpty(),
            older = older,
            scopeLimited = hasText && (mapping?.limited == true || mapping?.repoIds?.isEmpty() == true ||
                missingLanding || progress.uncovered > 0),
            groupUnavailable = showing && mapping?.groupUnavailable == true,
            sourcesUnavailable = sourceUnavailable,
            offlineIndexer = if (progress.fallback == BurnerFallback.OFFLINE || progress.fallback == BurnerFallback.UNREACHABLE) {
                progress.remoteBy?.name?.takeIf { it.isNotBlank() } ?: offline.orEmpty()
            } else {
                offline
            },
            progress = progress,
            pendingDownload = search?.let(::pendingDownload),
            notice = search?.let(::notice),
            answeringNotice = search?.answeringNotice == true,
            noticeFailed = search?.noticeFailed == true,
        )
    }
}
