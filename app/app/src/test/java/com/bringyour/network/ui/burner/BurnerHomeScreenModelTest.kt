package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The state machine behind BurnerHomeViewModel (B1, B2, B9) over a fake
 * controller: when it opens and whose mail it holds, reading only while the
 * screen shows and one read of a kind at a time, the sdk's mail that attaches
 * late, the codes and their ends, the first address, another inbox, and the
 * races between answers, backgrounds and sign-ins.
 *
 * Every answer is held until the test gives it, what the model posts runs
 * only when the test runs it, and time is the test's own.
 */
class BurnerHomeScreenModelTest {

    private val events = mutableListOf<String>()
    private val posted = ArrayDeque<() -> Unit>()
    private val controllers = mutableListOf<FakeController>()
    private val timers = mutableListOf<Timer>()
    private var now = 1_796_083_200_000L

    private val settings = BurnerHomeSettings.default()

    private class Timer(val at: Long, val block: () -> Unit) {
        var cancelled = false
        var ran = false
        val waits: Boolean get() = !cancelled && !ran
    }

    /** One open Sidecar's mail, its calls held until the test answers them. */
    private inner class FakeController(
        val name: String,
        override val owner: String,
        val listener: BurnerMailListener,
    ) : BurnerHomeController {
        val books = ArrayDeque<(BurnerRead<BurnerBook>) -> Unit>()
        val unreads = ArrayDeque<(BurnerRead<BurnerUnread>) -> Unit>()
        val statuses = ArrayDeque<(BurnerRead<BurnerMailStatus>) -> Unit>()
        val codeLists = ArrayDeque<Pair<Long, (BurnerRead<List<BurnerCode>>) -> Unit>>()
        val checks = ArrayDeque<Pair<String, (BurnerRead<BurnerAddressCheck>) -> Unit>>()
        val creates = ArrayDeque<Pair<String, (SidecarAnswer) -> Unit>>()
        var closed = false

        // the session's listeners on the sdk's attachments (AN-51), and how
        // many reads it had asked when it first listened
        val watchers = mutableListOf<() -> Unit>()
        var readsAtFirstWatch = -1

        override fun watchComponents(changed: () -> Unit) {
            if (watchers.isEmpty()) {
                readsAtFirstWatch = books.size + unreads.size + statuses.size + codeLists.size + checks.size
            }
            watchers.add(changed)
        }

        // the sdk attached a component: each listener is told, on the sdk's thread
        fun attached() {
            watchers.toList().forEach { it() }
        }

        override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) {
            events.add("$name:book")
            books.addLast(answer)
        }

        override fun unread(answer: (BurnerRead<BurnerUnread>) -> Unit) {
            events.add("$name:unread")
            unreads.addLast(answer)
        }

        override fun status(answer: (BurnerRead<BurnerMailStatus>) -> Unit) {
            events.add("$name:status")
            statuses.addLast(answer)
        }

        override fun codes(sinceMillis: Long, answer: (BurnerRead<List<BurnerCode>>) -> Unit) {
            events.add("$name:codes")
            codeLists.addLast(sinceMillis to answer)
        }

        override fun checkAddress(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit) {
            events.add("$name:check:$localPart")
            checks.addLast(localPart to answer)
        }

        override fun createAddress(localPart: String, answer: (SidecarAnswer) -> Unit) {
            events.add("$name:create:$localPart")
            creates.addLast(localPart to answer)
        }

        // no screen lets the approval make the address by itself (QD-2011)
        override fun createAddress(
            localPart: String,
            pending: (BurnerPendingApproval) -> Unit,
            answer: (SidecarAnswer) -> Unit,
        ) = throw AssertionError("The person did not ask for that")

        override fun close() {
            closed = true
            events.add("$name:close")
        }
    }

    // a Sidecar, by the name of the sign-in it belongs to
    private class FakeSidecar(val owner: String)

    private fun model() = BurnerHomeScreenModel<FakeSidecar>(
        openController = { sidecar, listener ->
            val name = "${sidecar.owner}#${controllers.size + 1}"
            events.add("$name:open")
            FakeController(name, sidecar.owner, listener).also { controllers.add(it) }
        },
        post = { posted.addLast(it) },
        schedule = { delayMillis, block ->
            val timer = Timer(now + delayMillis, block)
            timers.add(timer)
            BurnerTimer { timer.cancelled = true }
        },
        nowMillis = { now },
        settings = settings,
    )

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    /** Moves the clock, running each timer as its time comes. */
    private fun advance(millis: Long) {
        val end = now + millis
        while (true) {
            val next = timers.filter { it.waits && it.at <= end }.minByOrNull { it.at } ?: break
            now = maxOf(now, next.at)
            next.ran = true
            next.block()
            runPosted()
        }
        now = end
    }

    private val controller: FakeController get() = controllers.last()

    private val admin = BurnerAddress("admin@net.example", BurnerAddressKind.ADMIN, known = true, mine = true)
    private val sam = BurnerAddress("sam@net.example", BurnerAddressKind.ID, known = true, mine = true)
    private val site = BurnerSite("21", "", "shop.example", listOf(), hasPassword = true, hasNotes = false, hasCode = true, burned = false)
    private val shop = BurnerCategory(
        "otter-4821", "otter-4821.net.example", listOf("shop@otter-4821.net.example"), BurnerCategoryState.LIVE, listOf(site),
    )

    private fun book(vararg addresses: BurnerAddress = arrayOf(admin, sam)) = BurnerBook(
        coverage = BurnerCoverage.FOREGROUND_ONLY, coverageCopy = "", addresses = addresses.toList(), groups = listOf(),
        categories = listOf(shop), people = listOf(BurnerPerson("01", "owner", me = true)), unavailable = mapOf(),
    )

    private val counts = BurnerUnread(mapOf("sam@net.example" to 5), mapOf(), 5, complete = true, newestMillis = 0)
    private val mailStatus = BurnerMailStatus(
        enabled = true, storageFull = false, mailIndexer = false,
    )

    private fun code(expiresIn: Long, value: String = "418207") =
        BurnerCode(value, fromLogin = true, entryId = "21", address = "", timeMillis = now, expiresMillis = now + expiresIn)

    private fun answerBook(book: BurnerBook = book()) {
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
    }

    private fun answerUnread(unread: BurnerUnread = counts) {
        controller.unreads.removeFirst()(BurnerRead.Ok(unread))
        runPosted()
    }

    private fun answerStatus(status: BurnerMailStatus = mailStatus) {
        controller.statuses.removeFirst()(BurnerRead.Ok(status))
        runPosted()
    }

    private fun answerCodes(vararg codes: BurnerCode): Long {
        val (since, answer) = controller.codeLists.removeFirst()
        answer(BurnerRead.Ok(codes.toList()))
        runPosted()
        return since
    }

    private fun answerCheck(available: Boolean = true, reason: String = "") {
        val (name, answer) = controller.checks.removeFirst()
        answer(BurnerRead.Ok(BurnerAddressCheck("$name@net.example", available, reason)))
        runPosted()
    }

    private fun answerCreate(answer: SidecarAnswer) {
        controller.creates.removeFirst().second(answer)
        runPosted()
    }

    private val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")

    private fun failAll(failure: BurnerFailure) {
        controller.books.removeFirst()(BurnerRead.Failed(failure))
        controller.unreads.removeFirst()(BurnerRead.Failed(failure))
        controller.statuses.removeFirst()(BurnerRead.Failed(failure))
        controller.codeLists.removeFirst().second(BurnerRead.Failed(failure))
        runPosted()
    }

    private val reads = listOf("book", "unread", "status", "codes")

    private fun readsOf(name: String) = reads.map { "$name:$it" }

    /** The first reads of a screen that shows on an open Sidecar, all held. */
    private fun shown(owner: String = "a"): BurnerHomeScreenModel<FakeSidecar> {
        val model = model()
        model.setVisible(true)
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(owner))
        return model
    }

    /** A screen that shows with everything read, [codes] among it. */
    private fun openModel(vararg codes: BurnerCode, book: BurnerBook = book()): BurnerHomeScreenModel<FakeSidecar> {
        val model = shown()
        answerBook(book)
        answerUnread()
        answerStatus()
        answerCodes(*codes)
        events.clear()
        return model
    }

    /** A screen that shows B2: admin@ alone, the name checked as free. */
    private fun firstModel(): BurnerHomeScreenModel<FakeSidecar> {
        val model = openModel(book = book(admin))
        model.editName("sam")
        advance(settings.checkDelayMillis)
        answerCheck()
        events.clear()
        return model
    }

    private fun home(model: BurnerHomeScreenModel<FakeSidecar>) = (model.ui.body as BurnerBody.Home).home

    private fun chips(model: BurnerHomeScreenModel<FakeSidecar>) =
        (home(model).categories as BurnerSection.Rows).rows.flatMap { it.codes }

    // ---- opening, and whose mail it is

    @Test
    fun itOpensOnlyWhereTheSidecarRunsAndReadsOnlyWhileTheScreenShows() {
        val model = model()
        model.setSidecar(FakeSidecar("a"))
        for (state in listOf(
            SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Paused, SidecarHostState.Starting,
            SidecarHostState.Locked, SidecarHostState.Unenrolled(""), SidecarHostState.Revoked,
            SidecarHostState.Unavailable("not_preview"),
        )) {
            model.setHost(state)
            assertTrue("$state", model.ui.body is BurnerBody.Host)
        }
        assertEquals(listOf<String>(), events)

        // hidden, it opens and reads nothing
        model.setHost(SidecarHostState.Online)
        assertEquals(listOf("a#1:open"), events)
        controller.listener.onBookChanged()
        controller.listener.onInboxChanged()
        runPosted()
        assertEquals(listOf("a#1:open"), events)

        model.setVisible(true)
        assertEquals(listOf("a#1:open") + readsOf("a#1"), events)
        assertEquals(BurnerBody.Loading, model.ui.body)
    }

    @Test
    fun theHomeFillsInAsEachReadAnswers() {
        val model = shown()
        answerBook()
        assertEquals(listOf(null, null, null), (home(model).inboxes as BurnerSection.Rows).rows.map { it.unread })
        assertEquals(BurnerIndexerLine.Loading, home(model).indexer)
        answerUnread()
        assertEquals(listOf(5, 5, 0), (home(model).inboxes as BurnerSection.Rows).rows.map { it.unread?.number })
        answerStatus()
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.SET_UP), home(model).indexer)
        // the codes of the last minutes alone are asked for
        assertEquals(now - settings.mailCodeLiveMillis, answerCodes(code(20_000)))
        assertEquals(listOf("418 207"), chips(model).map { it.text })
        assertTrue(model.ui.open)
        assertNull(model.ui.banner)
    }

    @Test
    fun eachAppearanceReadsAgainAndAHiddenScreenReadsNothing() {
        val model = openModel()
        model.setVisible(false)
        controller.listener.onBookChanged()
        controller.listener.onInboxChanged()
        runPosted()
        advance(10 * settings.statusRefreshMillis)
        assertEquals(listOf<String>(), events)
        // the home still holds what it showed
        assertTrue(model.ui.body is BurnerBody.Home)
        model.setVisible(true)
        assertEquals(readsOf("a#1"), events)
    }

    @Test
    fun changesReadWhatChangedOneReadAtATime() {
        openModel()
        repeat(3) { controller.listener.onBookChanged() }
        runPosted()
        // the three cost one read of each, and one more after it
        assertEquals(listOf("a#1:book", "a#1:status", "a#1:codes"), events)
        events.clear()
        answerBook()
        answerCodes()
        assertEquals(listOf("a#1:book", "a#1:codes"), events)
        answerBook()
        events.clear()
        repeat(2) { controller.listener.onInboxChanged() }
        runPosted()
        // new mail: the counts, and the codes, whose read is under way
        assertEquals(listOf("a#1:unread"), events)
    }

    @Test
    fun theIndexerLineRefreshesThroughTheInboxStatus() {
        val model = openModel()
        advance(settings.statusRefreshMillis)
        assertEquals(listOf("a#1:status"), events)
        answerStatus(mailStatus.copy(mailIndexer = true))
        assertEquals(BurnerIndexerLine.Standing, home(model).indexer)
        events.clear()
        advance(settings.statusRefreshMillis)
        assertEquals(listOf("a#1:status"), events)
    }

    @Test
    fun aRefusedOrUnknownStatusClearsTheClaimWhileOtherMailStatusStays() {
        val model = shown()
        answerBook()
        answerStatus(mailStatus.copy(mailIndexer = true, storageFull = true))
        assertEquals(BurnerIndexerLine.Standing, home(model).indexer)

        advance(settings.statusRefreshMillis)
        controller.statuses.removeFirst()(BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")))
        runPosted()
        assertEquals(BurnerIndexerLine.Unknown, home(model).indexer)
        assertTrue(home(model).storageFull)

        advance(settings.statusRefreshMillis)
        answerStatus()
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.SET_UP), home(model).indexer)

        advance(settings.statusRefreshMillis)
        answerStatus(mailStatus.copy(mailIndexer = null))
        assertEquals(BurnerIndexerLine.Unknown, home(model).indexer)
    }

    @Test
    fun theIndexerSlotStopsLoadingWhenTheFirstStatusIsRefused() {
        val model = shown()
        answerBook()
        assertEquals(BurnerIndexerLine.Loading, home(model).indexer)
        controller.statuses.removeFirst()(BurnerRead.Failed(noMail))
        runPosted()
        assertEquals(BurnerIndexerLine.Unknown, home(model).indexer)
    }

    @Test
    fun theGenericHomeLoadingPaintHasNoIndexerCheckBeforeAdmission() {
        val model = model()
        model.setVisible(true)
        model.setHost(SidecarHostState.Online)
        assertEquals(BurnerBody.Loading, model.ui.body)
        assertNull(model.ui.indexerWhileLoading)
        assertTrue(events.isEmpty())

        model.setSidecar(FakeSidecar("a"))
        assertEquals(BurnerBody.Loading, model.ui.body)
        assertEquals(listOf("a#1:status"), events.filter { it.endsWith(":status") })
        assertEquals(BurnerIndexerLine.Loading, model.ui.indexerWhileLoading)
    }

    @Test
    fun theIndexerSlotSettlesAndRefreshesWhileHomeStillNeedsTheBook() {
        val model = shown()
        assertEquals(BurnerBody.Loading, model.ui.body)
        answerStatus(mailStatus.copy(mailIndexer = true))
        assertEquals(BurnerBody.Loading, model.ui.body)
        assertEquals(BurnerIndexerLine.Standing, model.ui.indexerWhileLoading)

        advance(settings.statusRefreshMillis)
        assertEquals(BurnerIndexerLine.Standing, model.ui.indexerWhileLoading)
        controller.statuses.removeFirst()(BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")))
        runPosted()
        assertEquals(BurnerIndexerLine.Unknown, model.ui.indexerWhileLoading)

        advance(settings.statusRefreshMillis)
        assertEquals(BurnerIndexerLine.Loading, model.ui.indexerWhileLoading)
        answerStatus()
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.NOTHING), model.ui.indexerWhileLoading)
        answerBook()
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.SET_UP), home(model).indexer)
    }

    @Test
    fun newControllerStatusDoesNotUseRolesFromTheOldBook() {
        val model = openModel()
        model.setSidecar(null)
        assertEquals(BurnerIndexerLine.Unknown, home(model).indexer)

        model.setSidecar(FakeSidecar("a"))
        answerStatus()
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.NOTHING), home(model).indexer)
        answerBook()
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.SET_UP), home(model).indexer)
    }

    @Test
    fun aBookChangeRetiresRoleGuidanceUntilTheReadThatFollowedItAnswers() {
        val model = openModel()
        model.retry()
        controller.listener.onBookChanged()
        runPosted()
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.NOTHING), home(model).indexer)

        answerBook()
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.NOTHING), home(model).indexer)
        answerBook(book().copy(people = listOf(BurnerPerson("01", "member", me = true))))
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.ASK_AN_ADMIN), home(model).indexer)
    }

    @Test
    fun aStatusFromThePreviousOwnerCannotCompleteTheCurrentIndexerSlot() {
        val model = shown()
        answerBook()
        val oldStatus = controller.statuses.removeFirst()

        model.setSidecar(FakeSidecar("b"))
        answerBook()
        oldStatus(BurnerRead.Ok(mailStatus.copy(mailIndexer = true)))
        runPosted()
        assertEquals(BurnerIndexerLine.Loading, home(model).indexer)

        answerStatus(mailStatus.copy(mailIndexer = null))
        assertEquals(BurnerIndexerLine.Unknown, home(model).indexer)
    }

    @Test
    fun aValueAlreadyReadStaysThroughAFailedReadOfIt() {
        val model = openModel()
        controller.listener.onInboxChanged()
        runPosted()
        controller.unreads.removeFirst()(BurnerRead.Failed(BurnerFailure("MAIL_UNAVAILABLE", "x")))
        runPosted()
        assertEquals(5, (home(model).inboxes as BurnerSection.Rows).rows[0].unread?.number)
        // the book's own says the home is stale, and the next read that works ends it
        controller.listener.onBookChanged()
        runPosted()
        controller.books.removeFirst()(BurnerRead.Failed(BurnerFailure("MAIL_UNAVAILABLE", "x")))
        runPosted()
        assertEquals(BurnerBanner.Stale("x"), model.ui.banner)
        assertTrue(model.ui.body is BurnerBody.Home)
        events.clear()
        model.retry()
        assertTrue("a#1:book" in events)
        answerBook()
        assertNull(model.ui.banner)
    }

    @Test
    fun aBackgroundKeepsTheHomeAndWhatIsTypedAndDropsTheCodes() {
        val model = openModel(code(20_000), book = book(admin))
        model.editName("sam")
        advance(settings.checkDelayMillis)
        answerCheck()
        assertEquals(1, chips(model).size)
        model.setSidecar(null)
        model.setHost(SidecarHostState.Paused)
        assertTrue(controllers[0].closed)
        assertFalse(model.ui.open)
        assertTrue(model.ui.banner is BurnerBanner.Host)
        assertEquals("sam", home(model).create?.text)
        assertEquals(listOf<BurnerCodeChip>(), chips(model))
        // nothing can be made meanwhile, and no timer is left
        events.clear()
        model.createAddress()
        model.openNewInbox()
        assertEquals(listOf<String>(), events)
        assertEquals(listOf<Timer>(), timers.filter { it.waits })

        // the same person's Sidecar, opened again
        model.setHost(SidecarHostState.Starting)
        model.setSidecar(FakeSidecar("a"))
        model.setHost(SidecarHostState.Online)
        assertEquals(listOf("a#2:open") + readsOf("a#2"), events)
        assertEquals("sam", home(model).create?.text)
        assertNull(model.ui.banner)
    }

    @Test
    fun anAnswerOfAClosedSidecarIsDropped() {
        val model = shown()
        val old = controller
        model.setSidecar(null)
        old.books.removeFirst()(BurnerRead.Ok(book()))
        old.unreads.removeFirst()(BurnerRead.Ok(counts))
        old.codeLists.removeFirst().second(BurnerRead.Ok(listOf(code(20_000))))
        old.listener.onBookChanged()
        runPosted()
        assertEquals(BurnerBody.Loading, model.ui.body)
    }

    @Test
    fun anotherPersonsSidecarFindsNothingOfTheFirst() {
        val model = firstModel()
        model.setSidecar(null)
        model.setSidecar(FakeSidecar("b"))
        assertEquals(BurnerBody.Loading, model.ui.body)
        answerBook(book(admin))
        assertEquals("", home(model).create?.text)
        assertEquals(listOf<BurnerCodeChip>(), chips(model))
        // nor does one whose id cannot be told
        model.editName("mine")
        model.setSidecar(null)
        model.setSidecar(FakeSidecar(""))
        model.setSidecar(null)
        model.setSidecar(FakeSidecar(""))
        assertEquals(BurnerBody.Loading, model.ui.body)
    }

    @Test
    fun aSignOutARemovalAndAnEndedSessionDropWhatIsHeld() {
        for (left in listOf(
            SidecarHostState.NotSignedIn, SidecarHostState.Off, SidecarHostState.Revoked,
            SidecarHostState.Unenrolled("session_ended"),
        )) {
            controllers.clear()
            val model = firstModel()
            model.setSidecar(null)
            model.setHost(left)
            assertTrue("$left", model.ui.body is BurnerBody.Host)
            // and nothing of it comes back with the next sign-in of the same id
            model.setHost(SidecarHostState.Online)
            model.setSidecar(FakeSidecar("a"))
            assertEquals("$left", BurnerBody.Loading, model.ui.body)
            answerBook(book(admin))
            assertEquals("$left", "", home(model).create?.text)
        }
    }

    @Test
    fun aClosedScreenOpensAndHoldsNothingMore() {
        val model = openModel(code(20_000))
        model.close()
        assertTrue(controller.closed)
        assertEquals(BurnerHomeUi(), model.ui)
        assertEquals(listOf<Timer>(), timers.filter { it.waits })
        events.clear()
        model.setSidecar(FakeSidecar("b"))
        model.setVisible(true)
        model.setProfileName("Sam")
        model.retry()
        model.close()
        assertEquals(listOf<String>(), events)
        assertEquals(BurnerHomeUi(), model.ui)
    }

    // ---- the sdk's mail that attaches late

    @Test
    fun aSidecarWithNoMailYetWaitsForTheSdkThenSaysMailIsNotReady() {
        val model = shown()
        // the session listened to the sdk before it read anything
        assertEquals(0, controller.readsAtFirstWatch)
        failAll(noMail)
        assertEquals(BurnerBody.Loading, model.ui.body)
        // nothing is read on time while the sdk may still attach mail
        events.clear()
        advance(settings.session.mailWaitMillis - 1)
        assertEquals(listOf<String>(), events)
        assertEquals(BurnerBody.Loading, model.ui.body)
        // the wait ran out: everything is read once more, and mail is not ready
        advance(1)
        assertEquals(readsOf("a#1").toSet(), events.toSet())
        failAll(noMail)
        assertEquals(BurnerBody.NotReady, model.ui.body)
        events.clear()
        advance(settings.session.mailWaitMillis)
        assertEquals(listOf<String>(), events)
        // it is still asked, each minute
        advance(settings.statusRefreshMillis)
        assertEquals(readsOf("a#1").toSet(), events.toSet())
        failAll(noMail)
        assertEquals(BurnerBody.NotReady, model.ui.body)
        // and waited for again once the person asks
        events.clear()
        model.retry()
        assertEquals(BurnerBody.Loading, model.ui.body)
        answerBook()
        assertTrue(model.ui.body is BurnerBody.Home)
    }

    @Test
    fun mailThatAttachesIsReadWholeAtOnce() {
        val model = shown()
        failAll(noMail)
        events.clear()
        // the sdk says it attached a component: read again then, not on time
        controller.attached()
        assertEquals(listOf<String>(), events)
        runPosted()
        assertEquals(readsOf("a#1").toSet(), events.toSet())
        answerBook()
        answerUnread()
        answerStatus()
        assertEquals(5, (home(model).inboxes as BurnerSection.Rows).rows[0].unread?.number)
        assertEquals(BurnerIndexerLine.Absent(BurnerIndexerAsk.SET_UP), home(model).indexer)
        // no failure from before is kept as one, and the wait for mail is over
        assertNull(model.ui.banner)
        events.clear()
        advance(settings.session.mailWaitMillis)
        assertEquals(listOf<String>(), events)
        assertTrue(model.ui.body is BurnerBody.Home)
    }

    @Test
    fun anAttachmentWhileTheFirstReadsAreOutReadsThemOnceMoreWhenTheyAnswer() {
        val model = shown()
        events.clear()
        // the sdk attaches mail while the first reads are out: they may have
        // asked before it did, and nothing more is asked yet
        controller.attached()
        runPosted()
        assertEquals(listOf<String>(), events)
        // they asked before it attached and found no mail: each reads once more at once
        failAll(noMail)
        assertEquals(readsOf("a#1").toSet(), events.toSet())
        assertEquals(BurnerBody.Loading, model.ui.body)
        answerBook()
        answerUnread()
        answerStatus()
        answerCodes()
        assertEquals(5, (home(model).inboxes as BurnerSection.Rows).rows[0].unread?.number)
        // mail is there: nothing waits for it, and nothing more is read on time
        events.clear()
        advance(settings.session.mailWaitMillis)
        assertEquals(listOf<String>(), events)
        assertTrue(model.ui.body is BurnerBody.Home)
    }

    @Test
    fun anAttachmentReadsAgainOnlyWhereMailWasMissingOnTheOpenSidecar() {
        val model = openModel()
        // mail was there: another component attaching reads nothing
        controller.attached()
        runPosted()
        assertEquals(listOf<String>(), events)
        // a listener of a Sidecar no longer open reads nothing either
        val first = controller
        model.setSidecar(FakeSidecar("a"))
        failAll(noMail)
        events.clear()
        first.attached()
        runPosted()
        assertEquals(listOf<String>(), events)
        controller.attached()
        runPosted()
        assertEquals(readsOf("a#2").toSet(), events.toSet())
    }

    @Test
    fun aHiddenScreenDoesNotWaitForMail() {
        val model = shown()
        failAll(noMail)
        model.setVisible(false)
        assertEquals(listOf<Timer>(), timers.filter { it.waits })
        events.clear()
        advance(60 * settings.session.mailWaitMillis)
        controller.attached()
        runPosted()
        assertEquals(listOf<String>(), events)
        // its next appearance reads everything
        model.setVisible(true)
        assertEquals(readsOf("a#1").toSet(), events.toSet())
    }

    // ---- the codes

    @Test
    fun theCodesAreReadAgainAsTheFirstEndsAndOnePastItsEndIsGoneAtOnce() {
        val model = openModel(code(20_000), code(5_000, "092551"))
        assertEquals(listOf("418 207", "092 551"), chips(model).map { it.text })
        advance(4_999)
        assertEquals(listOf<String>(), events)
        advance(1)
        assertEquals(listOf("a#1:codes"), events)
        // before the answer, the one that ended is gone
        assertEquals(listOf("418 207"), chips(model).map { it.text })
        answerCodes(code(15_000), code(30_000, "551092"))
        assertEquals(listOf("418 207", "551 092"), chips(model).map { it.text })
        events.clear()
        advance(15_000)
        assertEquals(listOf("a#1:codes"), events)
    }

    @Test
    fun noLiveCodeSchedulesNothingAndNewMailReadsThem() {
        openModel()
        advance(30_000)
        assertEquals(listOf<String>(), events)
        controller.listener.onInboxChanged()
        runPosted()
        assertEquals(listOf("a#1:unread", "a#1:codes"), events)
    }

    @Test
    fun aMessagesCodeEndsAWhileAfterItCame() {
        val mail = BurnerCode("092551", fromLogin = false, entryId = "", address = "shop@otter-4821.net.example", timeMillis = now - 60_000, expiresMillis = 0)
        val model = openModel(mail)
        assertEquals(listOf("092 551"), chips(model).map { it.text })
        advance(settings.mailCodeLiveMillis - 60_000)
        assertEquals(listOf<BurnerCodeChip>(), chips(model))
        assertTrue("a#1:codes" in events)
    }

    @Test
    fun aClockThatDisagreesNeverMakesItReadWithoutRest() {
        openModel(code(1))
        advance(999)
        assertEquals(listOf<String>(), events)
        advance(1)
        assertEquals(listOf("a#1:codes"), events)
    }

    @Test
    fun codesThatCouldNotBeReadAreGoneAndAskedAgainLater() {
        val model = openModel(code(5_000))
        advance(5_000)
        controller.codeLists.removeFirst().second(BurnerRead.Failed(BurnerFailure("MAIL_UNAVAILABLE", "x")))
        runPosted()
        assertEquals(listOf<BurnerCodeChip>(), chips(model))
        events.clear()
        advance(settings.codeRetryMillis - 1)
        assertEquals(listOf<String>(), events)
        advance(1)
        assertEquals(listOf("a#1:codes"), events)
    }

    @Test
    fun aHiddenScreenHoldsNoCodeNotEvenOneOnItsWay() {
        val model = openModel(code(20_000))
        controller.listener.onInboxChanged()
        runPosted()
        model.setVisible(false)
        assertEquals(listOf<BurnerCodeChip>(), chips(model))
        answerCodes(code(20_000))
        assertEquals(listOf<BurnerCodeChip>(), chips(model))
        assertEquals(listOf<Timer>(), timers.filter { it.waits })
    }

    // ---- B2, the person's own address

    @Test
    fun theProfilesNameIsFilledInAndCheckedOnceTheBookSaysThereIsNone() {
        val model = shown()
        model.setProfileName("Sam")
        assertEquals(listOf<String>(), events.filter { ":check:" in it })
        answerBook(book(admin))
        assertEquals("sam", home(model).create?.text)
        assertEquals("@net.example", home(model).create?.suffix)
        advance(settings.checkDelayMillis)
        answerCheck()
        assertEquals(BurnerCheck.Available, home(model).create?.check)
        // a name that comes later does not replace it
        model.setProfileName("Samantha")
        assertEquals("sam", home(model).create?.text)
    }

    @Test
    fun aProfileNameThatComesLateIsFilledInUnlessThePersonTyped() {
        val late = openModel(book = book(admin))
        late.setProfileName("Sam")
        assertEquals("sam", home(late).create?.text)

        controllers.clear()
        val typed = openModel(book = book(admin))
        typed.editName("boss")
        typed.setProfileName("Sam")
        assertEquals("boss", home(typed).create?.text)

        // with an address already there is nothing to fill in, or to check
        controllers.clear()
        timers.clear()
        val had = openModel()
        had.setProfileName("Sam")
        assertNull(home(had).create)
        advance(settings.checkDelayMillis)
        assertEquals(listOf<String>(), events.filter { ":check:" in it })
    }

    @Test
    fun anAddressMadeTakesTheCardsPlaceOnceTheBookListsIt() {
        val model = firstModel()
        model.createAddress()
        assertEquals(listOf("a#1:create:sam"), events)
        assertEquals(true, home(model).create?.creating)
        events.clear()
        answerCreate(SidecarAnswer.Done(""))
        // the card waits for the book, so it never shows empty between
        assertEquals(listOf("a#1:book"), events)
        assertEquals("sam", home(model).create?.text)
        assertEquals(true, home(model).create?.creating)
        answerBook()
        assertNull(home(model).create)
        assertTrue(home(model).canAddInbox)
    }

    @Test
    fun aRefusalKeepsTheCardAndReadsTheBookAgain() {
        val model = firstModel()
        model.createAddress()
        events.clear()
        answerCreate(SidecarAnswer.Refused("MAIL_REFUSED", "why"))
        assertEquals("sam", home(model).create?.text)
        assertTrue(home(model).create?.result is BurnerCreateResult.Refused)
        // an answer that was lost can still have made it
        assertEquals(listOf("a#1:book"), events)
        answerBook(book(admin))
        assertEquals("sam", home(model).create?.text)
        answerless(model)
    }

    // nothing is asked by itself after a refusal
    private fun answerless(model: BurnerHomeScreenModel<FakeSidecar>) {
        events.clear()
        advance(settings.statusRefreshMillis - 1)
        assertEquals(listOf<String>(), events.filter { ":create:" in it || ":check:" in it })
        assertTrue(model.ui.body is BurnerBody.Home)
    }

    @Test
    fun aCreateThatWaitsForApprovalIsAskedAgainByThePersonAlone() {
        val model = firstModel()
        model.createAddress()
        answerCreate(SidecarAnswer.ApprovalPending("01"))
        assertEquals(BurnerCreateResult.Waiting, home(model).create?.result)
        answerBook(book(admin))
        events.clear()
        // not by a change, an appearance or the clock
        controller.listener.onBookChanged()
        runPosted()
        model.setVisible(false)
        model.setVisible(true)
        advance(settings.statusRefreshMillis)
        assertEquals(listOf<String>(), events.filter { ":create:" in it })
        assertEquals(BurnerCreateResult.Waiting, home(model).create?.result)
        model.createAddress()
        assertEquals(listOf("a#1:create:sam"), events.filter { ":create:" in it })
    }

    @Test
    fun aCreateAnsweredAfterABackgroundStillSaysWhatBecameOfIt() {
        val model = firstModel()
        model.createAddress()
        val (_, answer) = controller.creates.removeFirst()
        model.setSidecar(null)
        model.setHost(SidecarHostState.Paused)
        answer(SidecarAnswer.Refused("MAIL_UNAVAILABLE", "the sidecar closed"))
        runPosted()
        assertEquals(false, home(model).create?.creating)
        assertTrue(home(model).create?.result is BurnerCreateResult.Refused)
    }

    @Test
    fun aCreateOfAnotherPersonSaysNothingHere() {
        val model = firstModel()
        model.createAddress()
        val (_, answer) = controller.creates.removeFirst()
        model.setSidecar(null)
        model.setSidecar(FakeSidecar("b"))
        answerBook(book(admin))
        answer(SidecarAnswer.Refused("MAIL_REFUSED", "a's"))
        runPosted()
        assertNull(home(model).create?.result)
    }

    @Test
    fun aNameWhoseCheckWasLostInABackgroundIsCheckedAgain() {
        val model = openModel(book = book(admin))
        model.editName("sam")
        advance(settings.checkDelayMillis)
        val (_, lost) = controller.checks.removeFirst()
        model.setSidecar(null)
        model.setSidecar(FakeSidecar("a"))
        lost(BurnerRead.Ok(BurnerAddressCheck("sam@net.example", available = true, reason = "")))
        runPosted()
        assertEquals(BurnerCheck.Checking, home(model).create?.check)
        answerCheck(available = false, reason = "taken")
        assertTrue(home(model).create?.check is BurnerCheck.Refused)
    }

    // ---- B9, another inbox

    @Test
    fun theSheetMakesAnInboxAndClosesOnceItIsMade() {
        val model = openModel()
        model.openNewInbox()
        assertEquals(BurnerAddressForm(suffix = "@net.example"), model.ui.newInbox)
        model.editNewInbox("Receipts")
        assertEquals("receipts", model.ui.newInbox?.text)
        advance(settings.checkDelayMillis)
        answerCheck()
        model.createInbox()
        assertEquals(true, model.ui.newInbox?.creating)
        events.clear()
        answerCreate(SidecarAnswer.Done(""))
        assertNull(model.ui.newInbox)
        assertEquals(listOf("a#1:book"), events)
        // the next one starts empty
        answerBook()
        model.openNewInbox()
        assertEquals("", model.ui.newInbox?.text)
    }

    @Test
    fun theSheetKeepsARefusalAndAWaitAndDropsThemWhenClosed() {
        val model = openModel()
        model.openNewInbox()
        model.editNewInbox("receipts")
        advance(settings.checkDelayMillis)
        answerCheck()
        model.createInbox()
        answerCreate(SidecarAnswer.ApprovalPending("01"))
        assertEquals(BurnerCreateResult.Waiting, model.ui.newInbox?.result)
        model.dismissNewInbox()
        assertNull(model.ui.newInbox)
        model.openNewInbox()
        assertNull(model.ui.newInbox?.result)
        assertEquals("", model.ui.newInbox?.text)
    }

    @Test
    fun aSheetClosedOverACreateTakesNoAnswerAndTheListStillFollowsTheBook() {
        val model = openModel()
        model.openNewInbox()
        model.editNewInbox("receipts")
        advance(settings.checkDelayMillis)
        answerCheck()
        model.createInbox()
        model.dismissNewInbox()
        model.openNewInbox()
        answerCreate(SidecarAnswer.Done(""))
        // the new sheet is the person's: it is not closed over them
        assertNotNull(model.ui.newInbox)
        // the book says it changed, as it does for any change
        events.clear()
        controller.listener.onBookChanged()
        runPosted()
        assertTrue("a#1:book" in events)
    }

    @Test
    fun theSheetIsOfferedOnlyOnceThereIsAnAddressAndAControllerToMakeOne() {
        val first = openModel(book = book(admin))
        first.openNewInbox()
        assertNull(first.ui.newInbox)

        controllers.clear()
        val model = openModel()
        model.openNewInbox()
        model.editNewInbox("receipts")
        // a background keeps the sheet and what is typed
        model.setSidecar(null)
        model.setHost(SidecarHostState.Paused)
        assertEquals("receipts", model.ui.newInbox?.text)
        model.createInbox()
        assertEquals(false, model.ui.newInbox?.creating)
        // a sign-out does not
        model.setHost(SidecarHostState.NotSignedIn)
        assertNull(model.ui.newInbox)
    }
}
