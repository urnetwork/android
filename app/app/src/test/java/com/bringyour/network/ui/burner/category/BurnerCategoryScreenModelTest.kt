package com.bringyour.network.ui.burner.category

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerCategory
import com.bringyour.network.ui.burner.BurnerCategoryState
import com.bringyour.network.ui.burner.BurnerCount
import com.bringyour.network.ui.burner.BurnerCoverage
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSite
import com.bringyour.network.ui.burner.BurnerTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerCategoryScreenModelTest {
    @Test
    fun secretsRequireThePersonsRevealAndLeaveWhenTheScreenHides() {
        val fixture = Fixture()
        val model = fixture.model
        assertTrue(fixture.owner.secrets.isEmpty())
        model.reveal(site.entryId, CategoryField.PASSWORD)
        val first = fixture.owner.secrets.removeFirst()
        assertEquals(CategorySelection(site.entryId, CategoryField.PASSWORD), first.target)
        val password = CategorySecret("example password")
        first.reply(BurnerRead.Ok(password))
        fixture.posted()
        assertSame(password, model.ui.secret)
        assertFalse(model.ui.toString().contains(password.text))
        assertTrue(model.mayCopy(password))
        model.hide()
        assertNull(model.ui.secret)
        assertFalse(model.mayCopy(password))
        model.show(detail)
        fixture.book()
        assertNull(model.ui.secret)
        assertTrue(fixture.owner.secrets.isEmpty())
    }

    @Test
    fun aLateRevealCannotRestoreTheSecretAfterTheScreenClosesOrChangesOwner() {
        val fixture = Fixture()
        fixture.model.reveal(site.entryId, CategoryField.NOTES)
        val alice = fixture.owner
        val oldAnswer = alice.secrets.removeFirst()
        fixture.model.setSidecar("bob")
        fixture.book()
        oldAnswer.reply(BurnerRead.Ok(CategorySecret("old notes")))
        fixture.posted()
        assertNull(fixture.model.ui.secret)
        fixture.model.reveal(site.entryId, CategoryField.PASSWORD)
        fixture.owner.secrets.removeFirst().reply(BurnerRead.Ok(CategorySecret("another password")))
        fixture.posted()
        fixture.model.close()
        assertNull(fixture.model.ui.secret)
        assertNull(fixture.model.ui.category)
        assertTrue(alice.closed)
    }

    @Test
    fun selectionAndTheClockRejectStaleCodes() {
        val fixture = Fixture()
        fixture.model.reveal(site.entryId, CategoryField.NOTES)
        val delayedNotes = fixture.owner.secrets.removeFirst()
        fixture.model.reveal(site.entryId, CategoryField.CODE)
        val code = CategorySecret("123456", fixture.now + 900)
        fixture.owner.secrets.removeFirst().reply(BurnerRead.Ok(code))
        delayedNotes.reply(BurnerRead.Ok(CategorySecret("late notes")))
        fixture.posted()
        assertSame(code, fixture.model.ui.secret)
        assertTrue(fixture.model.mayCopy(code))
        fixture.now = code.expiresMillis
        assertFalse(fixture.model.mayCopy(code))
        val timer = fixture.timers.removeFirst()
        assertEquals(900L, timer.delay)
        timer.run()
        assertEquals(CategorySelection(site.entryId, CategoryField.CODE), fixture.owner.secrets.single().target)
        assertNull(fixture.model.ui.secret)
    }

    @Test
    fun pauseAndResumeTargetTheBurnerAndBurnNeedsConfirmation() {
        val fixture = Fixture()
        fixture.model.burn()
        assertTrue(fixture.owner.writes.isEmpty())
        fixture.model.togglePause(BurnerCategoryState.LIVE)
        val pause = fixture.owner.writes.removeFirst()
        val change = pause.change as CategoryChange.Pause
        assertEquals(label, change.label)
        assertTrue(change.paused)
        pause.reply(done)
        fixture.posted()
        assertEquals(BurnerCategoryState.PAUSED, fixture.model.ui.category?.state)
        fixture.model.togglePause(BurnerCategoryState.LIVE)
        assertTrue(fixture.owner.writes.isEmpty())
        fixture.model.togglePause(BurnerCategoryState.PAUSED)
        val resume = fixture.owner.writes.removeFirst()
        assertFalse((resume.change as CategoryChange.Pause).paused)
        resume.reply(done)
        fixture.posted()
        fixture.model.askBurn()
        assertTrue(fixture.model.ui.confirmingBurn)
        fixture.model.dismissBurn()
        fixture.model.burn()
        assertTrue(fixture.owner.writes.isEmpty())
        fixture.model.askBurn()
        fixture.model.burn()
        val burn = fixture.owner.writes.removeFirst()
        assertEquals(label, (burn.change as CategoryChange.Burn).label)
        burn.reply(done)
        fixture.posted()
        assertEquals(BurnerCategoryState.BURNED, fixture.model.ui.category?.state)
        assertEquals(site, fixture.model.ui.category?.sites?.single())
        fixture.model.reveal(site.entryId, CategoryField.CODE)
        assertTrue(fixture.owner.secrets.isEmpty())
    }

    @Test
    fun aPendingCategoryNeedsAnotherExplicitTapAndPartialCreationKeepsItsReceipt() {
        val fixture = Fixture(place = CategoryPlace.New)
        val model = fixture.model
        model.editCreationSite(" example.test ")
        model.create()
        model.create()
        val first = fixture.owner.writes.single()
        fixture.owner.writes.clear()
        assertEquals("example.test", (first.change as CategoryChange.Create).site)
        first.reply(CategoryWrite(SidecarAnswer.ApprovalPending("approval")))
        fixture.posted()
        assertNull(model.ui.created)
        assertTrue(fixture.owner.writes.isEmpty())
        model.create()
        val created = CategoryCreated(label, address, "Receiver coverage", noVaultEntry = true)
        fixture.owner.writes.removeFirst().reply(done.copy(created = created))
        fixture.posted()
        assertEquals(created, model.ui.created)
        assertTrue(model.ui.canCreate)
        model.editCreationSite("other.test")
        assertEquals(" example.test ", model.ui.creationSite)
        model.create()
        val retry = fixture.owner.writes.removeFirst()
        assertEquals("example.test", (retry.change as CategoryChange.Create).site)
        retry.reply(done.copy(created = created.copy(noVaultEntry = false)))
        fixture.posted()
        assertFalse(model.ui.canCreate)
    }

    @Test
    fun addingALoginRequiresAKnownAddressAndEditsLeaveAbsentFieldsAlone() {
        val fixture = Fixture(place = CategoryPlace.Login(label, ""))
        fixture.model.editDraft { it.copy(site = "store.example", address = "other@example", password = "new password") }
        fixture.model.save()
        assertTrue(fixture.owner.writes.isEmpty())
        fixture.model.editDraft { it.copy(address = address) }
        fixture.model.save()
        val login = fixture.owner.writes.removeFirst().change as CategoryChange.Login
        assertNull(login.entryId)
        assertEquals(address, login.address)
        assertEquals("store.example", login.site)
        assertEquals("new password", login.password)

        val edit = Fixture(place = CategoryPlace.Login(label, site.entryId))
        assertEquals(site.username, edit.model.ui.draft?.username)
        assertTrue(edit.owner.secrets.isEmpty())
        edit.model.openDraftNotes()
        edit.owner.secrets.removeFirst().reply(BurnerRead.Ok(CategorySecret("some notes")))
        edit.posted()
        edit.model.editDraft { it.copy(notes = "") }
        edit.model.save()
        val patch = edit.owner.writes.removeFirst().change as CategoryChange.Login
        assertEquals(site.entryId, patch.entryId)
        assertEquals("", patch.notes)
        assertNull(patch.password)
        assertNull(patch.username)
        assertNull(patch.address)
    }

    @Test
    fun aVaultRefusalAndALockedHostKeepSecretActionsClosed() {
        val failure = BurnerFailure(BurnerFailure.CODE_NOT_CONSENTED, "")
        val fixture = Fixture(initialBook = snapshot().copy(unavailable = mapOf(BurnerBookPart.VAULT to failure)))
        fixture.model.reveal(site.entryId, CategoryField.PASSWORD)
        assertTrue(fixture.owner.secrets.isEmpty())
        assertEquals(failure, fixture.model.ui.vaultFailure)
        fixture.model.setHost(SidecarHostState.Locked)
        assertNull(fixture.model.ui.category)
        fixture.model.askBurn()
        fixture.model.burn()
        assertTrue(fixture.owner.writes.isEmpty())
    }

    @Test
    fun aPasswordOnlySaveKeepsUntouchedFieldsAfterTheBookChanges() {
        val fixture = Fixture(place = CategoryPlace.Login(label, site.entryId))
        fixture.model.openDraftNotes()
        fixture.owner.secrets.removeFirst().reply(BurnerRead.Ok(CategorySecret("notes when opened")))
        fixture.posted()
        assertFalse(fixture.model.ui.canSave)

        val changed = snapshot().let { book ->
            book.copy(categories = book.categories.map { category ->
                category.copy(sites = listOf(site.copy(username = "changed on another device")))
            })
        }
        fixture.owner.changed()
        fixture.posted()
        fixture.book(changed)
        assertFalse(fixture.model.ui.canSave)
        fixture.model.editDraft { it.copy(password = "new password") }
        fixture.model.save()
        val patch = fixture.owner.writes.single().change as CategoryChange.Login
        assertEquals("new password", patch.password)
        assertNull(patch.username)
        assertNull(patch.notes)
    }

    @Test
    fun theCategoryPreviewUsesOnlyItsLabelAndRefreshesWhenTheInboxChanges() {
        val fixture = Fixture()
        val first = fixture.owner.previews.removeFirst()
        assertEquals(label, first.label)
        assertEquals(CategorySettings.default().inboxPreviewCount, first.limit)
        val preview = CategoryPreview(BurnerCount(2, false), listOf(CategoryMessage("message", "Sender", "Subject", true)))
        first.reply(BurnerRead.Ok(preview))
        fixture.posted()
        assertEquals(preview, fixture.model.ui.preview)
        fixture.owner.inboxChanged()
        fixture.posted()
        val refresh = fixture.owner.previews.removeFirst()
        assertEquals(label, refresh.label)
        fixture.model.hide()
        refresh.reply(BurnerRead.Ok(preview))
        fixture.posted()
        assertNull(fixture.model.ui.preview)
    }

    private class Fixture(
        place: CategoryPlace = detail,
        initialBook: BurnerBook = snapshot(),
    ) {
        private val queue = ArrayDeque<() -> Unit>()
        private val controllers = mutableMapOf<String, FakeController>()
        val timers = ArrayDeque<Later>()
        var now = 1_000_000L
        val owner: FakeController
            get() = controllers.values.last()
        val model = BurnerCategoryScreenModel<String>(
            openController = { id, changed, inboxChanged ->
                FakeController(id, changed, inboxChanged).also { controllers[id] = it }
            },
            post = { queue.addLast(it) },
            schedule = { delay, run ->
                val timer = Later(delay, run)
                timers.addLast(timer)
                BurnerTimer { timer.cancelled = true }
            },
            nowMillis = { now },
        )

        init {
            model.setHost(SidecarHostState.Online)
            model.setSidecar("alice")
            model.show(place)
            book(initialBook)
        }

        fun book(value: BurnerBook = snapshot()) {
            owner.books.removeFirst()(BurnerRead.Ok(value))
            posted()
        }

        fun posted() {
            while (queue.isNotEmpty()) queue.removeFirst()()
        }
    }

    private class Later(val delay: Long, private val task: () -> Unit) {
        var cancelled = false
        fun run() { if (!cancelled) task() }
    }

    private class ReadSecret(val target: CategorySelection, val reply: (BurnerRead<CategorySecret?>) -> Unit)
    private class Write(val change: CategoryChange, val reply: (CategoryWrite) -> Unit)
    private class Preview(val label: String, val limit: Int, val reply: (BurnerRead<CategoryPreview>) -> Unit)

    private class FakeController(
        override val owner: String,
        val changed: () -> Unit,
        val inboxChanged: () -> Unit,
    ) : BurnerCategoryController {
        val books = ArrayDeque<(BurnerRead<BurnerBook>) -> Unit>()
        val previews = ArrayDeque<Preview>()
        val secrets = ArrayDeque<ReadSecret>()
        val writes = ArrayDeque<Write>()
        var closed = false

        override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) = books.addLast(answer)

        override fun preview(label: String, limit: Int, answer: (BurnerRead<CategoryPreview>) -> Unit) =
            previews.addLast(Preview(label, limit, answer))

        override fun secret(
            entryId: String,
            field: CategoryField,
            sinceMillis: Long,
            answer: (BurnerRead<CategorySecret?>) -> Unit,
        ) = secrets.addLast(ReadSecret(CategorySelection(entryId, field), answer))

        override fun write(change: CategoryChange, answer: (CategoryWrite) -> Unit) = writes.addLast(Write(change, answer))

        override fun close() { closed = true }
    }

    private companion object {
        const val label = "otter-4821"
        const val address = "shop@otter-4821.net.example"
        val detail = CategoryPlace.Detail(label)
        val site = BurnerSite("entry", address, "Shop", emptyList(), true, true, true, false, "shopper")
        val done = CategoryWrite(SidecarAnswer.Done(""))

        fun snapshot() = BurnerBook(
            BurnerCoverage.INDEXER, "", emptyList(), emptyList(),
            listOf(BurnerCategory(label, "otter-4821.net.example", listOf(address), BurnerCategoryState.LIVE, listOf(site))),
            emptyList(), emptyMap(),
        )
    }
}
