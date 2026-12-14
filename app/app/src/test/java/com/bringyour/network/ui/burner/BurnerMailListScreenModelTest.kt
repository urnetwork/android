package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The state machine behind a list of mail (B3, B4, B20) over a fake
 * controller: when it reads and what it asks for, its folders and chips, older
 * mail a page at a time, reading again as the inbox changes, the person's
 * changes, and the races between answers, backgrounds and sign-ins.
 *
 * Every answer is held until the test gives it, what the model posts runs
 * only when the test runs it, and time is the test's own.
 */
class BurnerMailListScreenModelTest {

    private val posted = ArrayDeque<() -> Unit>()
    private val controllers = mutableListOf<FakeController>()
    private val flagControllers = mutableListOf<FakeFlags>()
    private val timers = mutableListOf<Timer>()
    private val now = 1_796_083_200_000L

    private val settings = BurnerMailSettings.default().copy(pageCount = 3, rereadMaxCount = 5, emptyPageMaxCount = 2)

    private class Timer(val delay: Long, val block: () -> Unit) {
        var cancelled = false
    }

    private class FakeController(override val owner: String, val listener: BurnerMailListener) : BurnerMailController {
        val books = ArrayDeque<(BurnerRead<BurnerBook>) -> Unit>()
        val unreads = ArrayDeque<(BurnerRead<BurnerUnread>) -> Unit>()
        val lists = ArrayDeque<Pair<BurnerListRequest, (BurnerRead<BurnerMailPage>) -> Unit>>()
        var closed = false

        // the session's listeners on the sdk's attachments (AN-51)
        val watchers = mutableListOf<() -> Unit>()

        override fun watchComponents(changed: () -> Unit) {
            watchers.add(changed)
        }

        // the sdk attached a component: each listener is told, on the sdk's thread
        fun attached() = watchers.toList().forEach { it() }

        override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) = books.addLast(answer)

        override fun unread(answer: (BurnerRead<BurnerUnread>) -> Unit) = unreads.addLast(answer)

        override fun list(request: BurnerListRequest, answer: (BurnerRead<BurnerMailPage>) -> Unit) =
            lists.addLast(request to answer)

        override fun read(id: String, answer: (BurnerRead<BurnerMessage>) -> Unit) = error("a list reads no message")

        override fun close() {
            closed = true
        }
    }

    private class FakeFlags(override val owner: String) : BurnerChangesController {
        val flags = ArrayDeque<(SidecarAnswer) -> Unit>()

        override fun flag(id: String, flags: BurnerFlags, answer: (SidecarAnswer) -> Unit) = this.flags.addLast(answer)

        override fun close() = Unit
    }

    private class FakeSidecar(val owner: String)

    private val post: (() -> Unit) -> Unit = { posted.addLast(it) }
    private val schedule: BurnerSchedule = { delay, block ->
        val timer = Timer(delay, block)
        timers.add(timer)
        BurnerTimer { timer.cancelled = true }
    }

    private val changes = BurnerChangesModel<FakeSidecar>(
        openController = { sidecar -> FakeFlags(sidecar.owner).also { flagControllers.add(it) } },
        post = post,
        schedule = schedule,
        settings = settings.home.session,
    )

    private fun model() = BurnerMailListScreenModel<FakeSidecar>(
        openController = { sidecar, listener -> FakeController(sidecar.owner, listener).also { controllers.add(it) } },
        post = post,
        schedule = schedule,
        nowMillis = { now },
        zone = { ZoneId.of("UTC") },
        settings = settings,
        changes = changes,
    )

    private val controller: FakeController get() = controllers.last()

    private fun runPosted() {
        while (posted.isNotEmpty()) {
            posted.removeFirst()()
        }
    }

    private fun mail(id: String, address: String = "sam@net.example", spam: Boolean = false) = BurnerMail(
        id = id, address = address, burnerLabel = "", timeMillis = now - id.toLong(), from = "Dana <dana@sender.example>",
        subject = "", snippet = "", attachmentCount = 0, seen = false, flagged = false, trash = false, archived = false,
        sent = false, spam = spam, spamReason = if (spam) BurnerSpamReason.FILTER else null, spamScore = 0,
        verdict = BurnerVerdict.NONE, label = BurnerLabel.VALIDATED, code = "",
    )

    private fun page(vararg ids: Int, next: String = "", unreadable: Boolean = false) =
        BurnerMailPage(ids.map { mail("$it") }, next, unreadable)

    private val book = BurnerBook(
        coverage = BurnerCoverage.INDEXER, coverageCopy = "",
        addresses = listOf(
            BurnerAddress("admin@net.example", BurnerAddressKind.ADMIN, known = true, mine = true),
            BurnerAddress("sam@net.example", BurnerAddressKind.ID, known = true, mine = true),
        ),
        groups = listOf(
            BurnerGroup("family@net.example", "family", known = true, manages = true,
                members = listOf(BurnerMember("01", me = true, listOf())), repoId = "family-repo"),
        ),
        categories = listOf(), people = listOf(BurnerPerson("01", "owner", me = true)), unavailable = mapOf(),
    )

    private val counts = BurnerUnread(mapOf("sam@net.example" to 5), mapOf(), 5, complete = true, newestMillis = 0)

    @Test
    fun mailToolsWaitForOwnInboxAndFreshBookWithoutChangingTheMailList() {
        val model = shown(BurnerMailPlace.Inbox("sam@net.example"))
        answerList(page(1))
        assertNull(model.ui.mailTools)
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        assertEquals("01", model.ui.mailTools?.target?.memberId)
        assertEquals("01", model.mailToolsOrigin()?.target?.memberId)

        controller.listener.onBookChanged()
        runPosted()
        assertNull(model.ui.mailTools)
        controller.books.removeFirst()(BurnerRead.Failed(BurnerFailure("MAIL_UNAVAILABLE", "")))
        runPosted()
        assertTrue(model.ui.body is BurnerMailBody.Mail)
        assertNull(model.ui.mailTools)

        controller.listener.onBookChanged()
        runPosted()
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        assertEquals("01", model.ui.mailTools?.target?.memberId)
        model.setVisible(false)
        assertNull(model.mailToolsOrigin())
    }

    @Test
    fun categoryAndAggregateCannotOpenMailTools() {
        val model = shown(BurnerMailPlace.Category("banking"))
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        answerList(page())
        assertNull(model.ui.mailTools)
        assertNull(model.mailToolsOrigin())

        model.setPlace(BurnerMailPlace.AllInboxes)
        answerList(page(1))
        assertNull(model.ui.mailTools)
        assertNull(model.mailToolsOrigin())
    }

    @Test
    fun mailToolsDisappearWhenTheSameGroupAddressHasAnotherRepository() {
        val group = book.groups.single()
        val model = shown(BurnerMailPlace.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId))
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        answerList(page())
        assertEquals("01", model.ui.mailTools?.target?.memberId)

        controller.listener.onBookChanged()
        runPosted()
        assertNull(model.ui.mailTools)
        controller.books.removeFirst()(BurnerRead.Ok(book.copy(groups = listOf(group.copy(repoId = "new-repo")))))
        runPosted()
        assertEquals(BurnerMailBody.GroupUnavailable, model.ui.body)
        assertNull(model.mailToolsOrigin())
    }

    @Test
    fun heldBookCannotOfferMailToolsAfterGroupChangeWasAnnounced() {
        val group = book.groups.single()
        val model = shown(BurnerMailPlace.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId))
        val old = controller.books.removeFirst()
        controller.listener.onBookChanged()
        runPosted()
        assertTrue(controller.books.isEmpty())

        old(BurnerRead.Ok(book))
        runPosted()
        answerList(page())
        assertTrue(model.ui.body is BurnerMailBody.Mail)
        assertNull(model.ui.mailTools)
        assertNull(model.mailToolsOrigin())

        val replacement = book.copy(groups = listOf(group.copy(repoId = "replacement")))
        controller.books.removeFirst()(BurnerRead.Ok(replacement))
        runPosted()
        assertEquals(BurnerMailBody.GroupUnavailable, model.ui.body)
        assertNull(model.ui.mailTools)

        controller.listener.onBookChanged()
        runPosted()
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        answerList(page())
        val recovered = requireNotNull(model.mailToolsOrigin())

        controller.listener.onBookChanged()
        assertNull(model.mailToolsOrigin())
        runPosted()
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        val reread = requireNotNull(model.mailToolsOrigin())
        assertEquals(recovered.target, reread.target)
        assertTrue(recovered.bookRead !== reread.bookRead)
    }

    private fun answerList(page: BurnerMailPage, from: FakeController = controller): BurnerListRequest {
        val (request, answer) = from.lists.removeFirst()
        answer(BurnerRead.Ok(page))
        runPosted()
        return request
    }

    private fun failList(failure: BurnerFailure = BurnerFailure("MAIL_REFUSED", "synthetic")) {
        controller.lists.removeFirst().second(BurnerRead.Failed(failure))
        runPosted()
    }

    /** The first reads of a list that shows on an open Sidecar, all held. */
    private fun shown(place: BurnerMailPlace = BurnerMailPlace.AllInboxes, owner: String = "a"): BurnerMailListScreenModel<FakeSidecar> {
        changes.setHost(SidecarHostState.Online)
        changes.setSidecar(FakeSidecar(owner))
        val model = model()
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar(owner))
        model.setPlace(place)
        model.setVisible(true)
        return model
    }

    /** A list that shows with everything read. */
    private fun openModel(
        vararg ids: Int,
        next: String = "",
        place: BurnerMailPlace = BurnerMailPlace.AllInboxes,
    ): BurnerMailListScreenModel<FakeSidecar> {
        val model = shown(place)
        controller.books.removeFirst()(BurnerRead.Ok(book))
        controller.unreads.removeFirst()(BurnerRead.Ok(counts))
        answerList(page(*ids, next = next))
        return model
    }

    private fun list(model: BurnerMailListScreenModel<*>) = (model.ui.body as BurnerMailBody.Mail).list

    private fun ids(model: BurnerMailListScreenModel<*>) = list(model).rows.map { it.id.toInt() }

    private fun more(model: BurnerMailListScreenModel<*>) = list(model).more

    @Test
    fun groupInboxPagesFollowTheNativeCursorAndKeepOnlyThePinnedRepo() {
        val group = book.groups.single()
        val model = shown(BurnerMailPlace.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId))
        assertTrue(controller.lists.isEmpty())
        assertTrue(controller.unreads.isEmpty())
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()

        val mixed = listOf(
            mail("1", group.address).copy(repoId = "former-repo"),
            mail("2", group.address).copy(repoId = group.repoId),
            mail("3", group.address),
        )
        assertEquals(group.address, answerList(BurnerMailPage(mixed, "c3", false)).address)
        assertEquals(listOf(2), ids(model))
        assertTrue(list(model).unreadable)
        assertNull(model.ui.title.unread)

        model.loadMore()
        assertEquals("c3", answerList(BurnerMailPage(listOf(mail("4", group.address).copy(repoId = "former-repo")), "c4", false)).cursor)
        assertEquals(listOf(2), ids(model))
        assertEquals(BurnerMore.Ready, more(model))
        model.loadMore()
        val older = listOf(mail("5", group.address).copy(repoId = group.repoId), mail("6").copy(repoId = group.repoId))
        assertEquals("c4", answerList(BurnerMailPage(older, "", false)).cursor)
        assertEquals(listOf(2, 5), ids(model))
        assertEquals(BurnerMore.End, more(model))
    }

    @Test
    fun replacingTheGroupDropsItsInboxAndIgnoresAnOlderPageAlreadyOnItsWay() {
        val group = book.groups.single()
        val model = shown(BurnerMailPlace.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId))
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        answerList(BurnerMailPage(listOf(mail("1", group.address).copy(repoId = group.repoId)), "c1", false))
        model.loadMore()
        val pending = controller.lists.removeFirst().second

        controller.listener.onBookChanged()
        runPosted()
        controller.books.removeFirst()(BurnerRead.Ok(book.copy(groups = listOf(group.copy(repoId = "replacement")))))
        runPosted()
        assertEquals(BurnerMailBody.GroupUnavailable, model.ui.body)
        assertNull(model.mail("1"))
        pending(BurnerRead.Ok(BurnerMailPage(listOf(mail("2", group.address).copy(repoId = group.repoId)), "", false)))
        runPosted()
        assertEquals(BurnerMailBody.GroupUnavailable, model.ui.body)
        assertNull(model.mail("2"))
        model.loadMore()
        assertTrue(controller.lists.isEmpty())
    }

    @Test
    fun reopeningAGroupInboxIgnoresBookAndMailFromItsPreviousAppearance() {
        val group = book.groups.single()
        val model = shown(BurnerMailPlace.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId))
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        val groupMail = mail("1", group.address).copy(repoId = group.repoId)
        answerList(BurnerMailPage(listOf(groupMail), "c1", false))
        model.loadMore()
        val formerPage = controller.lists.removeFirst().second
        controller.listener.onBookChanged()
        runPosted()
        val formerBook = controller.books.removeFirst()

        model.setVisible(false)
        controller.listener.onBookChanged()
        runPosted()
        assertTrue(controller.books.isEmpty())
        assertNull(model.mail("1"))
        model.setVisible(true)
        val freshBook = controller.books.removeFirst()
        assertEquals(BurnerMailBody.Loading, model.ui.body)
        assertTrue(controller.lists.isEmpty())
        formerBook(BurnerRead.Ok(book))
        formerPage(BurnerRead.Ok(BurnerMailPage(listOf(groupMail), "", false)))
        runPosted()
        assertEquals(BurnerMailBody.Loading, model.ui.body)
        assertNull(model.mail("1"))
        assertTrue(controller.lists.isEmpty())

        freshBook(BurnerRead.Ok(book.copy(groups = listOf(group.copy(repoId = "replacement")))))
        runPosted()
        assertEquals(BurnerMailBody.GroupUnavailable, model.ui.body)
        model.notSpam("1")
        assertTrue(changes.ui.underway.isEmpty())
        assertTrue(controller.lists.isEmpty())
    }

    @Test
    fun aReopenedControllerReadsAGroupFromTheTopOnlyAfterFreshBookEvidence() {
        val group = book.groups.single()
        val model = shown(BurnerMailPlace.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId))
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        val groupMail = mail("1", group.address).copy(repoId = group.repoId)
        answerList(BurnerMailPage(listOf(groupMail), "c1", false))
        val firstController = controller

        model.setSidecar(null)
        assertTrue(firstController.closed)
        assertNull(model.mail("1"))
        model.setSidecar(FakeSidecar("a"))
        assertEquals(BurnerMailBody.Loading, model.ui.body)
        assertTrue(controller.lists.isEmpty())
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()

        assertEquals("", answerList(BurnerMailPage(listOf(groupMail), "fresh", false)).cursor)
        assertEquals(listOf(1), ids(model))
        model.loadMore()
        assertEquals("fresh", controller.lists.single().first.cursor)
    }

    @Test
    fun aForeignHeadRefreshKeepsItsCursorEvenAfterTheGroupHadReachedTheEnd() {
        for (missingRepo in listOf(false, true)) {
            val group = book.groups.single()
            val model = shown(BurnerMailPlace.Inbox(group.address, fromGroup = true, groupRepoId = group.repoId))
            controller.books.removeFirst()(BurnerRead.Ok(book))
            runPosted()
            val held = mail("3", group.address).copy(repoId = group.repoId)
            val removed = mail("5", group.address).copy(repoId = group.repoId)
            answerList(BurnerMailPage(listOf(held, removed), "", false))
            assertEquals(BurnerMore.End, more(model))

            controller.listener.onInboxChanged()
            runPosted()
            val foreign = mail("4", group.address).copy(repoId = "former", timeMillis = now)
            val next = mail("1", group.address).copy(repoId = if (missingRepo) "" else "former")
            assertEquals("", answerList(BurnerMailPage(listOf(foreign, next), "fresh continuation", false)).cursor)
            assertEquals(listOf(3, 5), ids(model))
            assertEquals(BurnerMore.Ready, more(model))

            model.loadMore()
            val newer = mail("2", group.address).copy(repoId = group.repoId)
            val bridge = BurnerMailPage(listOf(newer, held.copy(seen = true)), "verified bridge", false)
            assertEquals("fresh continuation", answerList(bridge).cursor)
            assertEquals(listOf(2, 3, 5), ids(model))
            assertEquals(true, model.mail("3")?.seen)
            model.loadMore()
            assertEquals("verified bridge", answerList(BurnerMailPage(emptyList(), "", false)).cursor)
            assertEquals(if (missingRepo) listOf(2, 3, 5) else listOf(2, 3), ids(model))
            assertEquals(missingRepo, list(model).unreadable)
            assertEquals(BurnerMore.End, more(model))
            model.close()
        }
    }

    @Test
    fun aGroupInboxWithoutARepoDoesNotFallBackToAnAddressOnlyRead() {
        val model = shown(BurnerMailPlace.Inbox(book.groups.single().address, fromGroup = true))
        controller.books.removeFirst()(BurnerRead.Ok(book))
        runPosted()
        assertEquals(BurnerMailBody.GroupUnavailable, model.ui.body)
        assertTrue(controller.lists.isEmpty())
        assertNull(model.ui.title.unread)
    }

    // ---- when it reads, and what

    @Test
    fun itReadsOnlyWhileItShowsAndKnowsWhichListItIs() {
        changes.setHost(SidecarHostState.Online)
        val model = model()
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar("a"))
        assertEquals(0, controller.lists.size)
        // before it knows its place it asks for no mail
        model.setVisible(true)
        assertEquals(0, controller.lists.size)
        model.setPlace(BurnerMailPlace.Inbox("sam@net.example"))
        assertEquals(
            BurnerListRequest(BurnerFolder.INBOX, "sam@net.example", cursor = "", limit = 3),
            controller.lists.single().first,
        )
        assertEquals(BurnerMailBody.Loading, model.ui.body)
        model.setVisible(false)
        controller.listener.onInboxChanged()
        runPosted()
        assertEquals(1, controller.lists.size)
    }

    @Test
    fun allInboxesAsksForEveryInboxAndAnInboxForItsOwn() {
        shown()
        assertEquals("", controller.lists.single().first.address)
        shown(BurnerMailPlace.Inbox("receipts@net.example"))
        assertEquals("receipts@net.example", controller.lists.single().first.address)
    }

    @Test
    fun anAnswerThatComesAfterTheListHidIsDroppedAndItsNextAppearanceReadsAgain() {
        val model = shown()
        model.setVisible(false)
        answerList(page(1))
        assertEquals(BurnerMailBody.Loading, model.ui.body)
        model.setVisible(true)
        answerList(page(1, 2))
        assertEquals(listOf(1, 2), ids(model))
        assertEquals(BurnerCount(5, more = false), run {
            controller.unreads.removeFirst()(BurnerRead.Ok(counts))
            runPosted()
            model.ui.title.unread
        })
    }

    @Test
    fun theSdksMailThatAttachesLateIsReadAsSoonAsTheSdkSaysSo() {
        val model = shown()
        val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")
        failList(noMail)
        assertEquals(BurnerMailBody.Loading, model.ui.body)
        // one wait, and nothing read on time meanwhile
        val wait = timers.last { timer -> !timer.cancelled }
        assertEquals(settings.home.session.mailWaitMillis, wait.delay)
        assertTrue(controller.lists.isEmpty())
        // the sdk says it attached a component: the list is read again at once
        controller.attached()
        runPosted()
        answerList(page(1))
        assertEquals(listOf(1), ids(model))
        // mail is there: the wait is over
        assertTrue(wait.cancelled)
    }

    @Test
    fun theSdksMailThatDoesNotAttachInTimeIsNotReadyUntilItDoes() {
        val model = shown()
        val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")
        failList(noMail)
        val wait = timers.last { timer -> !timer.cancelled }
        assertEquals(settings.home.session.mailWaitMillis, wait.delay)
        // the wait runs out: the list is read once more, and mail is not ready
        wait.block()
        failList(noMail)
        assertEquals(BurnerMailBody.NotReady, model.ui.body)
        assertTrue(timers.none { timer -> !timer.cancelled && timer !== wait && timer.delay == settings.home.session.mailWaitMillis })
        // mail that attaches later is still read at once
        controller.attached()
        runPosted()
        answerList(page(1))
        assertEquals(listOf(1), ids(model))
    }

    @Test
    fun aFailedFirstReadSaysWhyAndTryAgainReads() {
        val model = shown()
        failList()
        assertEquals(BurnerMailBody.Failed("synthetic"), model.ui.body)
        model.retry()
        answerList(page(1))
        assertEquals(listOf(1), ids(model))
        assertNull(model.ui.banner)
    }

    @Test
    fun aFailedReadLaterKeepsTheListAndSaysItIsStale() {
        val model = openModel(1, 2)
        controller.listener.onInboxChanged()
        runPosted()
        failList()
        assertEquals(listOf(1, 2), ids(model))
        assertEquals(BurnerBanner.Stale("synthetic"), model.ui.banner)
        model.retry()
        answerList(page(1, 2))
        assertNull(model.ui.banner)
    }

    // ---- folders and chips

    @Test
    fun aFolderIsAListOfItsOwnShownFromItsTop() {
        val model = openModel(1, 2, next = "c2", place = BurnerMailPlace.Inbox("sam@net.example"))
        val starts = model.starts
        model.setFolder(BurnerFolder.SPAM)
        assertEquals(starts + 1, model.starts)
        assertEquals(BurnerFolder.SPAM, model.ui.folder)
        // nothing of the folder before shows in it
        assertEquals(BurnerMailBody.Loading, model.ui.body)
        assertEquals(BurnerListRequest(BurnerFolder.SPAM, "sam@net.example", "", 3), answerList(page(7)))
        assertEquals(listOf(7), ids(model))
        assertEquals(BurnerMore.End, more(model))
        // the one that shows goes back to its top, and reads nothing
        model.setFolder(BurnerFolder.SPAM)
        assertEquals(starts + 2, model.starts)
        assertEquals(0, controller.lists.size)
    }

    @Test
    fun anAnswerForTheFolderBeforeIsDropped() {
        val model = shown(BurnerMailPlace.Inbox("sam@net.example"))
        model.setFolder(BurnerFolder.ARCHIVE)
        assertEquals(BurnerFolder.INBOX, answerList(page(1)).folder)
        assertEquals(BurnerMailBody.Loading, model.ui.body)
        assertEquals(BurnerFolder.ARCHIVE, answerList(page(2)).folder)
        assertEquals(listOf(2), ids(model))
    }

    @Test
    fun aChipNarrowsAllInboxesToOneAddress() {
        val model = openModel(1, 2)
        assertEquals(listOf("sam@", "admin@", "family@"), model.ui.chips.map { it.name })
        model.setChip("family@net.example")
        assertEquals("family@net.example", answerList(page(2)).address)
        assertEquals(listOf(2), ids(model))
        assertEquals("family@net.example", model.ui.chip)
        model.setChip("")
        assertEquals("", answerList(page(1, 2)).address)
    }

    @Test
    fun aChipWhoseAddressIsGoneNarrowsNothing() {
        val model = openModel(1, 2)
        model.setChip("family@net.example")
        answerList(page(2))
        controller.listener.onBookChanged()
        runPosted()
        controller.books.removeFirst()(BurnerRead.Ok(book.copy(groups = listOf())))
        runPosted()
        assertEquals("", model.ui.chip)
        assertEquals("", answerList(page(1)).address)
        // a book that could not be read takes nothing away
        model.setChip("sam@net.example")
        answerList(page(1))
        controller.listener.onBookChanged()
        runPosted()
        controller.books.removeFirst()(BurnerRead.Failed(BurnerFailure("MAIL_UNAVAILABLE", "")))
        runPosted()
        assertEquals("sam@net.example", model.ui.chip)
    }

    // ---- older mail

    @Test
    fun olderMailComesAPageAtATimeUntilTheListEnds() {
        val model = openModel(1, 2, 3, next = "c3")
        assertEquals(BurnerMore.Ready, more(model))
        model.loadMore()
        model.loadMore()
        assertEquals(BurnerMore.Loading, more(model))
        // one page at a time
        assertEquals(1, controller.lists.size)
        assertEquals(BurnerListRequest(BurnerFolder.INBOX, "", cursor = "c3", limit = 3), answerList(page(3, 4, 5, next = "c5")))
        // a message on both pages stands once
        assertEquals(listOf(1, 2, 3, 4, 5), ids(model))
        model.loadMore()
        answerList(page(6))
        assertEquals(listOf(1, 2, 3, 4, 5, 6), ids(model))
        assertEquals(BurnerMore.End, more(model))
        model.loadMore()
        assertEquals(0, controller.lists.size)
    }

    @Test
    fun olderMailThatCouldNotBeReadSaysSoAndIsAskedForAgainByThePerson() {
        val model = openModel(1, next = "c1")
        model.loadMore()
        failList()
        assertEquals(BurnerMore.Failed("synthetic"), more(model))
        // the list itself is as it was
        assertNull(model.ui.banner)
        model.loadMore()
        assertEquals(0, controller.lists.size)
        model.retryMore()
        assertEquals("c1", answerList(page(2)).cursor)
        assertEquals(listOf(1, 2), ids(model))
    }

    @Test
    fun pagesWithNoneOfTheListsMailAreReadOnAFewTimesThenThePersonSaysWhether() {
        val model = openModel(next = "c1")
        // the first held none: nothing says the list is empty yet
        assertFalse(list(model).empty)
        assertEquals(BurnerMore.Ready, more(model))
        model.loadMore()
        answerList(page(next = "c2"))
        assertEquals(BurnerMore.Paused, more(model))
        model.loadMore()
        assertEquals(0, controller.lists.size)
        model.retryMore()
        answerList(page(9, next = "c9"))
        assertEquals(listOf(9), ids(model))
        assertEquals(BurnerMore.Ready, more(model))
    }

    @Test
    fun whatWasFoundFarBackStaysAsMailComesToOtherInboxes() {
        val model = openModel(next = "c1")
        model.loadMore()
        answerList(page(next = "c2"))
        model.retryMore()
        answerList(page(9, next = "c9"))
        controller.listener.onInboxChanged()
        runPosted()
        answerList(page(next = "c1"))
        assertEquals(listOf(9), ids(model))
        // and the next page is the one after it
        assertEquals(BurnerMore.Ready, more(model))
        model.loadMore()
        assertEquals("c9", controller.lists.single().first.cursor)
    }

    @Test
    fun aCursorThatGoesNowhereNeverReadsOnWithoutEnd() {
        val model = openModel(1, next = "c1")
        repeat(settings.emptyPageMaxCount) {
            assertEquals(BurnerMore.Ready, more(model))
            model.loadMore()
            answerList(page(1, next = "c1"))
        }
        assertEquals(BurnerMore.Paused, more(model))
    }

    @Test
    fun mailThisDeviceCannotReadIsSaid() {
        val model = shown()
        answerList(page(1, next = "c1", unreadable = true))
        assertTrue(list(model).unreadable)
        model.loadMore()
        answerList(page(2))
        assertTrue(list(model).unreadable)
        // read again whole, it is as the sdk says
        controller.listener.onInboxChanged()
        runPosted()
        answerList(page(1, 2))
        assertFalse(list(model).unreadable)
    }

    // ---- reading again

    @Test
    fun theInboxThatChangedIsReadAgainAsFarAsTheListGoesUpToABound() {
        val model = openModel(1, 2, 3, next = "c3")
        model.loadMore()
        answerList(page(4, next = "c4"))
        controller.listener.onInboxChanged()
        runPosted()
        assertEquals(BurnerListRequest(BurnerFolder.INBOX, "", cursor = "", limit = 4), answerList(page(0, 1, 2, 3, next = "c3")))
        // new mail is on top, and the one it pushed past the page stays
        assertEquals(listOf(0, 1, 2, 3, 4), ids(model))
        model.loadMore()
        assertEquals("c4", answerList(page(5, 6, 7, next = "c7")).cursor)
        controller.listener.onInboxChanged()
        runPosted()
        assertEquals(settings.rereadMaxCount, controller.lists.single().first.limit)
    }

    @Test
    fun changesCostOneReadAtATimeAndTheAnswerIsTaken() {
        val model = openModel(1)
        repeat(3) { controller.listener.onInboxChanged() }
        runPosted()
        assertEquals(1, controller.lists.size)
        // busy mail never keeps the list from being shown
        answerList(page(0, 1))
        assertEquals(listOf(0, 1), ids(model))
        // and one more read follows for what came meanwhile
        assertEquals(1, controller.lists.size)
        answerList(page(7, 0, 1))
        assertEquals(0, controller.lists.size)
    }

    @Test
    fun anOlderPageOnItsWayIsDroppedOnceTheListWasReadAgain() {
        val model = openModel(1, 2, 3, next = "c3")
        model.loadMore()
        controller.listener.onInboxChanged()
        runPosted()
        val (older, newest) = controller.lists.toList()
        newest.second(BurnerRead.Ok(page(2, 3, 4, next = "c4")))
        runPosted()
        older.second(BurnerRead.Ok(page(4, 5, 6, next = "c6")))
        runPosted()
        assertEquals(listOf(2, 3, 4), ids(model))
        assertEquals(BurnerMore.Ready, more(model))
        controller.lists.clear()
        model.loadMore()
        assertEquals("c4", controller.lists.single().first.cursor)
    }

    // ---- the person's changes

    @Test
    fun aMessageThatWasMovedIsGoneAtOnceAndComesBackWhereItWasRefused() {
        val model = openModel(1, 2, 3)
        changes.make(BurnerChangeKind.ARCHIVE, model.mail("2")!!)
        assertEquals(listOf(1, 3), ids(model))
        assertEquals(BurnerNeighbors(newer = "1", older = null), model.neighbors("3"))
        flagControllers.last().flags.removeFirst()(SidecarAnswer.Refused("MAIL_REFUSED", "synthetic"))
        runPosted()
        assertEquals(listOf(1, 2, 3), ids(model))
        // and the list is read again for what is true
        assertEquals(1, controller.lists.size)
    }

    @Test
    fun aMovedMessageNeverFlashesBackBetweenTheChangeAndTheNextRead() {
        val model = openModel(1, 2, 3)
        // a read is on its way as the change is made
        controller.listener.onInboxChanged()
        runPosted()
        changes.make(BurnerChangeKind.TRASH, model.mail("2")!!)
        flagControllers.last().flags.removeFirst()(SidecarAnswer.Done("""{"ok":true}"""))
        runPosted()
        assertEquals(listOf(1, 3), ids(model))
        // its answer is from before the change: it is dropped and asked again
        answerList(page(1, 2, 3))
        assertEquals(listOf(1, 3), ids(model))
        answerList(page(1, 3))
        assertEquals(listOf(1, 3), ids(model))
        assertEquals(0, controller.lists.size)
    }

    @Test
    fun aMessageReadElsewhereReadsAsReadHere() {
        val model = openModel(1, 2)
        assertEquals(listOf(true, true), list(model).rows.map { it.unread })
        changes.make(BurnerChangeKind.SEEN, model.mail("1")!!)
        assertEquals(listOf(false, true), list(model).rows.map { it.unread })
        flagControllers.last().flags.removeFirst()(SidecarAnswer.Done("""{"ok":true}"""))
        runPosted()
        assertEquals(listOf(false, true), list(model).rows.map { it.unread })
        // the count is read again too
        assertEquals(1, controller.unreads.size)
    }

    @Test
    fun notSpamTakesTheMessageOutOfSpam() {
        val model = openModel(1, place = BurnerMailPlace.Inbox("sam@net.example"))
        model.setFolder(BurnerFolder.SPAM)
        answerList(BurnerMailPage(listOf(mail("4", spam = true), mail("5", spam = true)), "", false))
        assertTrue(list(model).rows.all { it.spam != null })
        model.notSpam("4")
        assertEquals(listOf(5), ids(model))
        assertEquals(BurnerChangeKind.NOT_SPAM, changes.ui.underway.single().kind)
        // one it does not hold is nobody's
        model.notSpam("9")
        assertEquals(1, changes.ui.underway.size)
    }

    @Test
    fun anUndoBringsTheMessageBackWithTheNextRead() {
        val model = openModel(1, 2)
        changes.make(BurnerChangeKind.ARCHIVE, model.mail("1")!!)
        flagControllers.last().flags.removeFirst()(SidecarAnswer.Done("""{"ok":true}"""))
        runPosted()
        answerList(page(2))
        changes.undo()
        flagControllers.last().flags.removeFirst()(SidecarAnswer.Done("""{"ok":true}"""))
        runPosted()
        answerList(page(1, 2))
        assertEquals(listOf(1, 2), ids(model))
    }

    // ---- whose mail it is

    @Test
    fun aBackgroundKeepsTheListAndTheWayBackReadsItAgain() {
        val model = openModel(1, 2)
        val first = controller
        model.setHost(SidecarHostState.Paused)
        model.setSidecar(null)
        assertTrue(first.closed)
        assertEquals(listOf(1, 2), ids(model))
        assertTrue(model.ui.banner is BurnerBanner.Host)
        // an answer of the Sidecar that closed is nobody's
        first.listener.onInboxChanged()
        runPosted()
        model.setHost(SidecarHostState.Online)
        model.setSidecar(FakeSidecar("a"))
        assertEquals(listOf(1, 2), ids(model))
        answerList(page(1))
        assertEquals(listOf(1), ids(model))
    }

    @Test
    fun anotherPersonsSidecarOrASignOutDropsWhatItHeld() {
        for (leave in listOf<(BurnerMailListScreenModel<FakeSidecar>) -> Unit>(
            { it.setSidecar(FakeSidecar("b")) },
            { it.setSidecar(FakeSidecar("")) },
            { it.setHost(SidecarHostState.NotSignedIn); it.setHost(SidecarHostState.Online) },
        )) {
            val model = openModel(1, 2)
            model.setChip("family@net.example")
            answerList(page(2))
            leave(model)
            assertEquals(BurnerMailBody.Loading, model.ui.body)
            assertEquals("", model.ui.chip)
            assertEquals(listOf<BurnerMailChip>(), model.ui.chips)
            assertNull(model.ui.title.unread)
            assertNull(model.mail("2"))
        }
    }

    @Test
    fun aScreenThatIsGoneHoldsNothingAndHearsNothing() {
        val model = openModel(1, 2)
        val first = controller
        first.listener.onInboxChanged()
        model.close()
        assertTrue(first.closed)
        assertEquals(BurnerMailUi(), model.ui)
        runPosted()
        model.setSidecar(FakeSidecar("a"))
        model.setVisible(true)
        changes.make(BurnerChangeKind.ARCHIVE, mail("1"))
        assertEquals(BurnerMailUi(), model.ui)
        assertEquals(1, controllers.size)
    }
}
