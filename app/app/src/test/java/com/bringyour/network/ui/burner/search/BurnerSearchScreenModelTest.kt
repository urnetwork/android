package com.bringyour.network.ui.burner.search

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerAddress
import com.bringyour.network.ui.burner.BurnerAddressKind
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerCoverage
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerGroup
import com.bringyour.network.ui.burner.BurnerIndexerState
import com.bringyour.network.ui.burner.BurnerMember
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerSearchScreenModelTest {
    @Test
    fun typedSearchStaysLocalAndAnObsoletePageCannotReturnAfterCancel() {
        val fixture = Fixture()
        fixture.ready()
        fixture.model.setText("invoc")
        fixture.model.setText("invoce")
        assertTrue(fixture.controller.searches.isEmpty())
        fixture.runTyping()
        val search = fixture.controller.searches.single()
        assertEquals("invoce", search.query.text)
        assertTrue(search.query.fuzzy)
        assertFalse(search.query.older)
        assertFalse(search.query.allowMetered)
        assertEquals(listOf(PERSONAL_REPO, GROUP_REPO), search.query.repoIds)
        assertFalse(search.query.toString().contains("invoce"))
        search.deliver(hit(1))
        assertEquals(listOf(id(1)), fixture.model.ui.rows.map { it.id })
        fixture.model.hide()
        search.deliver(hit(2), done = true)
        assertTrue(search.cancelled)
        assertTrue(fixture.model.ui.text.isEmpty())
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    @Test
    fun aSharedMailboxOnlyShowsHitsWhoseLandingMatchesTheOpenedAddress() {
        val fixture = Fixture()
        fixture.ready(address = FIRST_ADDRESS)
        val search = fixture.enter()
        assertEquals(listOf(PERSONAL_REPO), search.query.repoIds)
        search.deliver(hit(1), hit(2), hit(3), hit(4, GROUP_REPO), done = true)
        assertEquals(listOf(id(1)), fixture.model.ui.rows.map { it.id })
        assertTrue(fixture.model.ui.scopeLimited)
    }

    @Test
    fun aGroupSearchCanShowOlderHitsFromItsOwnRepoWithoutLocalLandings() {
        val fixture = Fixture()
        fixture.ready(address = GROUP_ADDRESS)
        fixture.enter()
        fixture.model.searchOlder()
        val older = fixture.controller.searches.last()
        assertEquals(listOf(GROUP_REPO), older.query.repoIds)
        assertTrue(older.query.older)
        older.deliver(hit(4, GROUP_REPO), hit(2), done = true)
        assertEquals(listOf(id(4)), fixture.model.ui.rows.map { it.id })
        assertFalse(fixture.model.ui.scopeLimited)
    }

    @Test
    fun aKnownGroupSearchDoesNotWaitForMailLandingPages() {
        val fixture = Fixture()
        fixture.open(address = GROUP_ADDRESS)
        fixture.controller.bookRequests.removeFirst()(BurnerRead.Ok(book))
        assertEquals(1, fixture.controller.landingRequests.size)
        val search = fixture.enter()
        assertEquals(listOf(GROUP_REPO), search.query.repoIds)
        search.deliver(hit(4, GROUP_REPO), done = true)
        assertEquals(listOf(id(4)), fixture.model.ui.rows.map { it.id })
    }

    @Test
    fun aLateLandingCanIdentifyAnEarlierHitWithoutRestartingTheSearch() {
        val fixture = Fixture()
        fixture.open(address = FIRST_ADDRESS)
        fixture.controller.bookRequests.removeFirst()(BurnerRead.Ok(book))
        fixture.controller.landingRequests.removeFirst().answer(BurnerRead.Ok(BurnerLandingPage(recentLandings, "next")))
        val search = fixture.enter()
        search.deliver(hit(1), hit(3), done = true)
        assertEquals(listOf(id(1)), fixture.model.ui.rows.map { it.id })
        assertTrue(fixture.model.ui.scopeLimited)
        val next = listOf(BurnerLanding(id(3), PERSONAL_REPO, BurnerLanded(FIRST_ADDRESS, ""), group = false, timeMillis = NOW))
        fixture.controller.landingRequests.removeFirst().answer(BurnerRead.Ok(BurnerLandingPage(next, "")))
        assertEquals(listOf(id(1), id(3)), fixture.model.ui.rows.map { it.id })
        assertFalse(fixture.model.ui.scopeLimited)
        assertEquals(1, fixture.controller.searches.size)
    }

    @Test
    fun incompleteScopeNeverStartsAnUnscopedSdkSearch() {
        val fixture = Fixture()
        fixture.ready(address = "other@example.net", landings = emptyList())
        fixture.model.setText("invoice")
        fixture.runTyping()
        assertTrue(fixture.controller.searches.isEmpty())
        assertTrue(fixture.model.ui.scopeLimited)
        assertFalse(fixture.model.ui.canSearchOlder)
    }

    @Test
    fun pagesReplaceCurrentResultsAndMoreKeepsGoingPastTheDisplayLimit() {
        val fixture = Fixture(resultMaxCount = 2)
        fixture.ready()
        val search = fixture.enter()
        search.deliver(hit(1))
        search.deliver(hit(1), hit(2))
        assertEquals(listOf(id(1), id(2)), fixture.model.ui.rows.map { it.id })
        fixture.model.more()
        assertEquals(1, search.moreCount)
        search.deliver(hit(3), hit(4, GROUP_REPO))
        assertEquals(listOf(id(3), id(4)), fixture.model.ui.rows.map { it.id })
        assertTrue(fixture.model.ui.more)
        fixture.model.more()
        search.deliver(hit(5), done = true)
        assertEquals(2, search.moreCount)
        assertEquals(listOf(id(4), id(5)), fixture.model.ui.rows.map { it.id })
        assertFalse(fixture.model.ui.more)
        assertTrue(search.cancelled)
    }

    @Test
    fun expiryDropsEarlierPagesBeforeOfferingRetry() {
        val fixture = Fixture()
        fixture.ready()
        val search = fixture.enter()
        search.deliver(hit(1), hit(2))
        fixture.model.more()
        search.deliver(hit(3), progress = BurnerSearchProgress(code = BurnerSearchCode.EXPIRED), done = true)
        assertEquals(BurnerSearchCode.EXPIRED, fixture.model.ui.progress.code)
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    @Test
    fun olderMailAndMeteredDownloadsEachRequireAnExplicitAction() {
        val fixture = Fixture()
        fixture.ready()
        val recent = fixture.enter()
        fixture.model.searchOlder()
        assertTrue(recent.cancelled)
        val older = fixture.controller.searches.last()
        assertTrue(older.query.older)
        assertFalse(older.query.allowMetered)
        older.deliver(progress = metered(30_000_000))
        assertFalse(fixture.model.ui.searching)
        fixture.model.permitMetered(checkNotNull(fixture.model.ui.pendingDownload))
        assertTrue(fixture.controller.searches.last().query.allowMetered)
        val edited = fixture.enter("another term")
        assertFalse(edited.query.older)
        assertFalse(edited.query.allowMetered)
    }

    @Test
    fun meteredConsentRequiresTheShownTransferSizeAndSearch() {
        val fixture = Fixture()
        fixture.ready()
        fixture.enter()
        fixture.model.searchOlder()
        val older = fixture.controller.searches.last()
        older.deliver(progress = metered(30_000_000))
        val shown = checkNotNull(fixture.model.ui.pendingDownload)
        older.deliver(progress = metered(70_000_000))
        fixture.model.permitMetered(shown)
        assertTrue(older === fixture.controller.searches.last())

        fixture.enter("other terms")
        fixture.model.searchOlder()
        val next = fixture.controller.searches.last()
        next.deliver(progress = metered(30_000_000))
        fixture.model.permitMetered(shown)
        assertTrue(next === fixture.controller.searches.last())
        fixture.model.permitMetered(checkNotNull(fixture.model.ui.pendingDownload))
        assertTrue(fixture.controller.searches.last().query.allowMetered)
    }

    @Test
    fun newlyDiscoveredReposDoNotInheritMeteredConsent() {
        val fixture = Fixture()
        fixture.open()
        fixture.controller.bookRequests.removeFirst()(BurnerRead.Ok(book))
        fixture.controller.landingRequests.removeFirst().answer(BurnerRead.Ok(BurnerLandingPage(emptyList(), "next")))
        fixture.enter()
        fixture.model.searchOlder()
        fixture.controller.searches.last().deliver(progress = metered(30_000_000))
        fixture.model.permitMetered(checkNotNull(fixture.model.ui.pendingDownload))
        val permitted = fixture.controller.searches.last().query
        assertEquals(listOf(GROUP_REPO), permitted.repoIds)
        assertTrue(permitted.allowMetered)

        fixture.controller.landingRequests.removeFirst().answer(BurnerRead.Ok(BurnerLandingPage(recentLandings, "")))
        val expanded = fixture.controller.searches.last().query
        assertEquals(listOf(PERSONAL_REPO, GROUP_REPO), expanded.repoIds)
        assertTrue(expanded.older)
        assertFalse(expanded.allowMetered)
    }

    @Test
    fun offlineStatusFollowsTheSearchAndDoesNotBlameAnUnusedSecondaryIndexer() {
        val fixture = Fixture()
        val primary = indexer("primary", BurnerIndexerState.ONLINE)
        val secondary = indexer("secondary", BurnerIndexerState.UNREACHABLE)
        fixture.controller.indexerState = BurnerSearchIndexers(listOf(primary, secondary), BurnerSearchMode.ON)
        fixture.ready()
        fixture.enter()
        assertNull(fixture.model.ui.offlineIndexer)
        fixture.model.searchOlder()
        fixture.controller.searches.last().deliver(
            progress = BurnerSearchProgress(
                remote = BurnerRemoteState.FALLBACK,
                fallback = BurnerFallback.OFFLINE,
                remoteBy = secondary,
            ),
            done = true,
        )
        assertEquals("secondary", fixture.model.ui.offlineIndexer)
    }

    @Test
    fun retryRefreshesTheScopeAfterALandingReadFailure() {
        val fixture = Fixture()
        fixture.open(address = FIRST_ADDRESS)
        fixture.controller.bookRequests.removeFirst()(BurnerRead.Ok(book))
        fixture.controller.landingRequests.removeFirst().answer(BurnerRead.Failed(BurnerFailure("temporary", "")))
        fixture.model.setText("invoice")
        fixture.runTyping()
        assertTrue(fixture.model.ui.sourcesUnavailable)
        assertTrue(fixture.controller.searches.isEmpty())

        fixture.model.retry()
        fixture.controller.answerBookAndLandings()
        assertFalse(fixture.model.ui.sourcesUnavailable)
        assertEquals(listOf(PERSONAL_REPO), fixture.controller.searches.single().query.repoIds)
    }

    @Test
    fun unreadableLandingsKeepAOneAddressResultPartial() {
        val fixture = Fixture()
        fixture.open(address = FIRST_ADDRESS)
        fixture.controller.answerBookAndLandings(unreadable = true)
        fixture.enter().deliver(hit(1), done = true)
        assertTrue(fixture.model.ui.scopeLimited)
    }

    @Test
    fun crossMemberNoticeNeedsAnIdentifiableGroupBeforeAllowing() {
        val fixture = Fixture()
        fixture.ready(address = GROUP_ADDRESS)
        fixture.enter()
        fixture.model.searchOlder()
        val outside = indexer("indexer", BurnerIndexerState.ONLINE).copy(own = false, member = "Riley")
        fixture.controller.searches.last().deliver(
            progress = BurnerSearchProgress(remote = BurnerRemoteState.NOTICE, remoteBy = outside),
        )
        assertEquals(GROUP_ADDRESS, fixture.model.ui.notice?.group)
        fixture.model.answerNotice(checkNotNull(fixture.model.ui.notice), true)
        assertEquals(listOf(outside.memberId to true), fixture.controller.acknowledgments)
    }

    @Test
    fun aNoticeWithoutACompleteIdentityCannotAuthorizeDisclosure() {
        val fixture = Fixture()
        fixture.ready(address = GROUP_ADDRESS)
        fixture.enter()
        fixture.model.searchOlder()
        val outside = indexer("indexer", BurnerIndexerState.ONLINE).copy(own = false, member = "")
        fixture.controller.searches.last().deliver(
            progress = BurnerSearchProgress(remote = BurnerRemoteState.NOTICE, remoteBy = outside),
            done = true,
        )
        assertNull(fixture.model.ui.notice?.group)
        val shown = checkNotNull(fixture.model.ui.notice)
        fixture.model.answerNotice(shown, true)
        assertTrue(fixture.controller.acknowledgments.isEmpty())
        fixture.model.answerNotice(shown, false)
        assertEquals(listOf(outside.memberId to false), fixture.controller.acknowledgments)
    }

    @Test
    fun aNoticeAnswerCannotAuthorizeAnotherSearchOrMember() {
        val fixture = Fixture()
        fixture.ready(address = GROUP_ADDRESS)
        fixture.enter()
        fixture.model.searchOlder()
        val first = indexer("first", BurnerIndexerState.ONLINE).copy(own = false, member = "Riley")
        val second = first.copy(name = "second", memberId = "second-member")
        val search = fixture.controller.searches.last()
        search.deliver(progress = BurnerSearchProgress(remote = BurnerRemoteState.NOTICE, remoteBy = first))
        val shown = checkNotNull(fixture.model.ui.notice)
        search.deliver(progress = BurnerSearchProgress(remote = BurnerRemoteState.NOTICE, remoteBy = second))
        fixture.model.answerNotice(shown, true)
        assertTrue(fixture.controller.acknowledgments.isEmpty())

        fixture.enter("another term")
        fixture.model.searchOlder()
        fixture.controller.searches.last().deliver(
            progress = BurnerSearchProgress(remote = BurnerRemoteState.NOTICE, remoteBy = first),
        )
        fixture.model.answerNotice(shown, true)
        assertTrue(fixture.controller.acknowledgments.isEmpty())
    }

    @Test
    fun closingASignInDiscardsInputAndQueuedScopeAnswers() {
        val fixture = Fixture()
        fixture.open()
        val stale = fixture.controller.bookRequests.removeFirst()
        fixture.model.setText("private terms")
        fixture.model.setHost(SidecarHostState.NotSignedIn)
        stale(BurnerRead.Ok(book))
        fixture.runTyping()
        assertTrue(fixture.controller.landingRequests.isEmpty())
        assertTrue(fixture.controller.searches.isEmpty())
        assertTrue(fixture.model.ui.text.isEmpty())
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    @Test
    fun hitPathsMustNameCanonicalMailMessages() {
        assertEquals(id(1), burnerMessageIdOfPath(path(1)))
        assertNull(burnerMessageIdOfPath(path(1).replace("/e7/", "/ff/")))
        assertNull(burnerMessageIdOfPath(path(1).replace("202611", "202613")))
        assertNull(burnerMessageIdOfPath(path(1).replace("m/", "other/")))
    }

    @Test
    fun searchFromACategoryInboxStartsInThatCategory() {
        val fixture = Fixture()
        fixture.model.show(address = "", category = "otter-4821")
        assertEquals(BurnerSearchScope.Category("otter-4821"), fixture.model.ui.scope)
    }

    @Test
    fun aPinnedGroupSearchOmitsHitsFromAnotherRepoAtTheSameAddress() {
        val fixture = Fixture()
        fixture.ready(
            address = GROUP_ADDRESS,
            groupRepoId = GROUP_REPO,
            landings = listOf(
                BurnerLanding(id(1), GROUP_REPO, BurnerLanded(GROUP_ADDRESS, ""), group = true, timeMillis = NOW),
                BurnerLanding(id(2), "former", BurnerLanded(GROUP_ADDRESS, ""), group = true, timeMillis = NOW),
            ),
        )
        val asked = fixture.enter()
        assertEquals(listOf(GROUP_REPO), asked.query.repoIds)
        asked.deliver(hit(1, GROUP_REPO), hit(2, "former"))
        assertEquals(listOf(id(1)), fixture.model.ui.rows.map { it.id })
    }

    @Test
    fun aGroupSearchDoesNotFollowAReplacementAtTheSameAddress() {
        val replacement = "replacement"
        val updated = book.copy(
            book = book.book.copy(groups = book.book.groups.map { it.copy(repoId = replacement) }),
            groupRepos = mapOf(GROUP_ADDRESS to replacement),
        )
        val alreadyChanged = Fixture()
        alreadyChanged.open(GROUP_ADDRESS, groupRepoId = GROUP_REPO)
        alreadyChanged.controller.answerBookAndLandings(snapshot = updated)
        alreadyChanged.model.setText("invoice")
        alreadyChanged.runTyping()
        assertTrue(alreadyChanged.controller.searches.isEmpty())
        assertTrue(alreadyChanged.model.ui.groupUnavailable)

        val fixture = Fixture()
        fixture.ready(GROUP_ADDRESS, groupRepoId = GROUP_REPO)
        val old = fixture.enter()
        old.deliver(hit(1, GROUP_REPO))
        assertEquals(listOf(id(1)), fixture.model.ui.rows.map { it.id })

        fixture.controller.bookChanged()
        assertTrue(old.cancelled)
        assertTrue(fixture.model.ui.rows.isEmpty())
        fixture.controller.answerBookAndLandings(snapshot = updated)
        old.deliver(hit(2, GROUP_REPO), hit(3, replacement))
        assertEquals(1, fixture.controller.searches.size)
        assertTrue(fixture.model.ui.groupUnavailable)
        assertTrue(fixture.model.ui.rows.isEmpty())
    }

    private class Fixture(resultMaxCount: Int = 500) {
        val controller = FakeController()
        private val settings = BurnerSearchSettings.default().copy(pageCount = 2, resultMaxCount = resultMaxCount)
        private val timers = mutableListOf<Timer>()
        val model = BurnerSearchScreenModel<FakeController>(
            openController = { opened, bookChanged -> opened.also { it.bookChanged = bookChanged } },
            post = { it() },
            schedule = { delay, block ->
                val timer = Timer(delay, block)
                timers.add(timer)
                BurnerTimer { timer.cancelled = true }
            },
            nowMillis = { NOW },
            settings = settings,
        )

        fun open(address: String = "", groupRepoId: String = "") {
            model.show(address, groupRepoId = groupRepoId)
            model.setHost(SidecarHostState.Online)
            model.setSidecar(controller)
        }

        fun ready(address: String = "", landings: List<BurnerLanding> = recentLandings, groupRepoId: String = "") {
            open(address, groupRepoId)
            controller.answerBookAndLandings(landings)
        }

        fun enter(text: String = "invoice"): Asked {
            model.setText(text)
            runTyping()
            return controller.searches.last()
        }

        fun runTyping() {
            val timer = timers.lastOrNull { !it.cancelled && it.delayMillis == settings.typingRestMillis }
            if (timer != null) {
                timer.cancelled = true
                timer.block()
            }
        }
    }

    private class Timer(val delayMillis: Long, val block: () -> Unit, var cancelled: Boolean = false)

    private class Asked(val query: BurnerSearchQuery, private val listener: (BurnerSearchPage) -> Unit) : BurnerSearchRun {
        var moreCount = 0
        var cancelled = false

        fun deliver(vararg hits: BurnerHit, progress: BurnerSearchProgress = BurnerSearchProgress(), done: Boolean = false) =
            listener(BurnerSearchPage(hits.toList(), progress, done))

        override fun more() { moreCount += 1 }
        override fun cancel() { cancelled = true }
    }

    private class LandingRequest(val cursor: String, val answer: (BurnerRead<BurnerLandingPage>) -> Unit)

    private class FakeController : BurnerSearchController {
        override val owner = "owner"
        lateinit var bookChanged: () -> Unit
        val bookRequests = ArrayDeque<(BurnerRead<BurnerSearchBook>) -> Unit>()
        val landingRequests = ArrayDeque<LandingRequest>()
        val searches = mutableListOf<Asked>()
        val acknowledgments = mutableListOf<Pair<String, Boolean>>()
        var indexerState = BurnerSearchIndexers(emptyList(), BurnerSearchMode.ON)

        override fun book(answer: (BurnerRead<BurnerSearchBook>) -> Unit) { bookRequests.addLast(answer) }

        override fun landings(cursor: String, limit: Int, answer: (BurnerRead<BurnerLandingPage>) -> Unit) {
            landingRequests.addLast(LandingRequest(cursor, answer))
        }

        override fun indexers(answer: (BurnerRead<BurnerSearchIndexers>) -> Unit) = answer(BurnerRead.Ok(indexerState))

        override fun search(query: BurnerSearchQuery, listener: (BurnerSearchPage) -> Unit): BurnerSearchRun =
            Asked(query, listener).also(searches::add)

        override fun acknowledge(memberId: String, allow: Boolean, answer: (SidecarAnswer) -> Unit) {
            acknowledgments.add(memberId to allow)
            answer(SidecarAnswer.Done(""))
        }

        override fun close() = Unit

        fun answerBookAndLandings(
            landings: List<BurnerLanding> = recentLandings,
            unreadable: Boolean = false,
            snapshot: BurnerSearchBook = book,
        ) {
            bookRequests.removeFirst()(BurnerRead.Ok(snapshot))
            val request = landingRequests.removeFirst()
            assertEquals("", request.cursor)
            request.answer(BurnerRead.Ok(BurnerLandingPage(landings, nextCursor = "", unreadable = unreadable)))
        }
    }

    private companion object {
        const val PERSONAL_REPO = "personal"
        const val GROUP_REPO = "group"
        const val GROUP_ADDRESS = "shared@example.net"
        const val FIRST_ADDRESS = "first@example.net"
        const val OTHER_ADDRESS = "second@example.net"
        const val NOW = 1_800_000_000_000L

        val book = BurnerSearchBook(
            book = BurnerBook(
                coverage = BurnerCoverage.INDEXER,
                coverageCopy = "",
                addresses = listOf(FIRST_ADDRESS, OTHER_ADDRESS).map {
                    BurnerAddress(it, BurnerAddressKind.ID, known = true, mine = true)
                },
                groups = listOf(BurnerGroup(
                    GROUP_ADDRESS, "shared", known = true, manages = false,
                    members = listOf(BurnerMember("member", me = true, addresses = listOf(FIRST_ADDRESS))),
                )),
                categories = emptyList(),
                people = emptyList(),
                unavailable = emptyMap(),
            ),
            groupRepos = mapOf(GROUP_ADDRESS to GROUP_REPO),
        )

        val recentLandings = listOf(
            BurnerLanding(id(1), PERSONAL_REPO, BurnerLanded(FIRST_ADDRESS, ""), group = false, timeMillis = NOW),
            BurnerLanding(id(2), PERSONAL_REPO, BurnerLanded(OTHER_ADDRESS, ""), group = false, timeMillis = NOW),
        )

        fun id(n: Int) = "202611/4d0${n}0000-0000-0000-0000-000000000000"

        fun path(n: Int) = listOf(
            "m/202611/e7/juaqaaaaaaaaaaaaaaaaaaaaaa",
            "m/202611/0e/jubaaaaaaaaaaaaaaaaaaaaaaa",
            "m/202611/e9/jubqaaaaaaaaaaaaaaaaaaaaaa",
            "m/202611/14/jucaaaaaaaaaaaaaaaaaaaaaaa",
            "m/202611/de/jucqaaaaaaaaaaaaaaaaaaaaaa",
        )[n - 1]

        fun hit(n: Int, repoId: String = PERSONAL_REPO) =
            BurnerHit(repoId, path(n), NOW, "Example subject", "", "", BurnerHitState.CONFIRMED, "", "")

        fun indexer(name: String, state: BurnerIndexerState) =
            BurnerSearchIndexer(name, "member", "Taylor", own = true, state, acknowledged = false)

        fun metered(bytes: Long) = BurnerSearchProgress(fetchByteCount = bytes, waiting = BurnerSearchWaiting.METERED)
    }
}
