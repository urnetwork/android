package com.bringyour.network.ui.bot

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetically signed-in controller seam. No test opens a real connection or starts an agent. */
internal class BotThreadFixture : BotThreadSource {
    val thread = "1".repeat(32)
    val program = "00000000-0000-4000-8000-000000000101"
    val digest = "c".repeat(64)
    val row = BotThreadRow(
        id = thread, revision = "2".repeat(32), state = "open", title = "Build unavailable",
        kind = "problem", what = "problem", source = "Run", waitsOn = "person",
        why = "No toolchain", message = program, untrusted = true, amber = true,
        ageMillis = 700_000_000L, problemRunIds = listOf("b".repeat(32), "a".repeat(32)),
    )
    val review = BotThreadReview(
        cursor = "f".repeat(64), questions = 0, work = 0, problems = 1, amber = true,
        groups = listOf(BotThreadGroup("waiting", "Waiting on you", listOf(row))),
    )
    var current: String? = wire(review)
    var preview = BotThreadPreview(title = "Mark fixed", lines = listOf("Report one", "Report two"), digest = digest)
    var watch: ((String) -> Unit)? = null
    val actions = mutableListOf<Triple<String, String, String>>()
    val requests = mutableListOf<String>()
    val notices = mutableListOf<String>()
    var closed = false
    var signedIn = true
    override fun observed() = !closed && signedIn
    var hold = false
    var pending: ((String?) -> Unit)? = null
    fun grouped(count: Int): BotThreadReview {
        val extra = (1 until count).map { index ->
            row.copy(id = index.toString(16).padStart(32, '0'), title = "Item $index", amber = false)
        }
        return review.copy(
            problems = count,
            groups = review.groups + BotThreadGroup("repository", "app", extra),
        )
    }
    fun wire(review: BotThreadReview): String = SidecarJson.encodeToString(review)
    fun changed(next: BotThreadReview) {
        current = wire(next)
        watch?.invoke(current.orEmpty())
    }
    override fun watch(change: (String) -> Unit) {
        watch = change
        change(current.orEmpty())
    }
    override fun read(complete: (String?) -> Unit) = complete(current)
    override fun preview(choice: String, complete: (String?) -> Unit) {
        requests += choice
        if (hold) pending = complete else complete(SidecarJson.encodeToString(preview))
    }
    override fun apply(verb: String, choice: String, digest: String, complete: (Boolean) -> Unit) {
        actions += Triple(verb, choice, digest)
        complete(true)
    }
    override fun acknowledge(notice: String) { notices += notice }
    override fun close() { closed = true }
}

class BotThreadModelTest {
    private val source = BotThreadFixture()
    private val model = BotThreadModel()

    @Test fun countAndRunReportsComeFromAnExhaustiveReview() {
        model.bind(source)
        assertEquals(1, model.ui.review?.total)
        assertEquals(listOf("b".repeat(32), "a".repeat(32)), model.ui.review?.rows?.single()?.problemRunIds)
        source.changed(source.review.copy(problems = 2))
        assertNull(model.ui.review)
        source.watch?.invoke("{}")
        assertNull(model.ui.review)
        source.changed(source.review.copy(groups = emptyList(), amber = false, problems = 0))
        assertEquals(0, model.ui.review?.total)
        source.changed(source.review.copy(groups = listOf(
            BotThreadGroup("waiting", "Waiting", listOf(source.row.copy(problemRunIds = listOf(source.thread, source.thread)))),
        )))
        assertNull(model.ui.review)
        source.changed(source.review.copy(groups = listOf(
            BotThreadGroup("other", "Waiting on others", listOf(source.row.copy(waitsOn = "ci"))),
        )))
        assertNull(model.ui.review)
        model.bind(null)
        assertNull(model.ui.review)
        assertTrue(source.closed)
    }

    @Test fun losingTheObservedMemberInvalidatesBothRoutesBeforeRebinding() {
        model.bind(source)
        val pair = BotWorkPair("00000000-0000-4000-8000-0000000000ab", "00000000-0000-4000-8000-0000000000cd")
        val open = requireNotNull(model.problemRoute { error("Programs must remain visible") })
        val work = requireNotNull(model.workRoute { it == pair })
        source.signedIn = false
        open(source.program, source.thread)
        work(pair, source.thread)
        assertNull(model.problemRoute {})
        assertNull(model.workRoute { true })
        assertFalse(model.ui.showing)
        assertTrue(source.requests.isEmpty() && source.actions.isEmpty() && source.notices.isEmpty())
    }

    @Test fun aRunActionCannotFollowANewRunOrAnotherMember() {
        model.bind(source)
        val pair = BotWorkPair("00000000-0000-4000-8000-0000000000ab", "00000000-0000-4000-8000-0000000000cd")
        val work = requireNotNull(model.workRoute { it == pair })
        work(pair.copy(run = pair.agent), source.thread)
        assertFalse(model.ui.showing)
        model.bind(BotThreadFixture())
        work(pair, source.thread)
        assertFalse(model.ui.showing)
    }

    @Test fun onlyAnExactObservedWorkRowCanOpenFromTheCurrentRun() {
        val pair = BotWorkPair("00000000-0000-4000-8000-0000000000ab", "00000000-0000-4000-8000-0000000000cd")
        val work = source.row.copy(
            kind = "work", what = "child branch", message = "", source = "Run " + pair.run,
            sourceRunId = pair.run, sourceAgentId = pair.agent, problemRunIds = emptyList(),
        )
        fun reading(row: BotThreadRow) = source.review.copy(
            work = 1, problems = 0, groups = listOf(BotThreadGroup("repository", "Project", listOf(row))),
        )
        source.current = source.wire(reading(work))
        model.bind(source)
        for (stale in listOf(pair.copy(agent = pair.run), pair.copy(run = pair.agent), pair.copy(run = pair.run.uppercase()))) {
            model.openWork(stale, work.id)
            assertNull(model.ui.selected)
            assertTrue(model.ui.failed)
        }
        for (row in listOf(work.copy(sourceAgentId = ""), work.copy(sourceRunId = ""), work.copy(unverified = true),
            work.copy(state = "finishing"), work.copy(what = "editor draft"))) {
            source.current = source.wire(reading(row))
            model.openWork(pair, work.id)
            assertNull(model.ui.selected)
            assertTrue(model.ui.failed)
        }
        source.current = source.wire(reading(work))
        model.openWork(pair, "a".repeat(32))
        assertNull(model.ui.selected)
        requireNotNull(model.workRoute { it == pair })(pair, work.id)
        assertEquals(work, model.ui.selected)
        assertTrue(source.requests.isEmpty() && source.actions.isEmpty() && source.notices.isEmpty())
        model.preview(BotThreadChoice("finish", work.id))
        val sheet = checkNotNull(model.ui.preview)
        source.changed(reading(work.copy(sourceAgentId = pair.run)))
        model.confirm(sheet)
        assertTrue(source.actions.isEmpty())
    }

    @Test fun aProgramLinkCannotCrossAccountsOrOpenAnUnrelatedProblem() {
        model.bind(source)
        var leaves = 0
        val open = requireNotNull(model.problemRoute { leaves++ })
        open("other", source.thread)
        open(source.program, "0".repeat(32))
        assertEquals(0, leaves)
        model.bind(BotThreadFixture())
        open(source.program, source.thread)
        assertFalse(model.ui.showing)
        val fresh = requireNotNull(model.problemRoute { leaves++ })
        fresh(source.program, source.thread)
        assertEquals(1, leaves)
        assertEquals(source.thread, model.ui.selected?.id)
    }

    @Test fun onlyExactCurrentProblemOpensAndOneDigestResolvesAllReports() {
        model.bind(source)
        model.openProblem("wrong", source.thread)
        assertNull(model.ui.selected)
        assertTrue(model.ui.failed)
        model.openProblem(source.program, source.thread)
        assertEquals(source.row, model.ui.selected)
        val choice = BotThreadChoice("finish", source.thread)
        model.preview(choice)
        val displayed = checkNotNull(model.ui.preview)
        model.confirm(displayed.copy())
        assertTrue(source.actions.isEmpty())
        model.confirm(displayed)
        model.confirm(displayed)
        assertEquals(listOf(Triple("finish", choice.wire(), source.digest)), source.actions)
        assertFalse(choice.wire().contains(source.program))
    }

    @Test fun changingVersionAccountOrNavigationRefusesTheOldPreview() {
        model.bind(source)
        model.openProblem(source.program, source.thread)
        val choice = BotThreadChoice("drop", source.thread)
        model.preview(choice)
        val displayed = checkNotNull(model.ui.preview)
        source.changed(source.review.copy(cursor = "e".repeat(64)))
        model.confirm(displayed)
        assertNull(model.ui.preview)
        assertTrue(source.actions.isEmpty())
        model.openProblem(source.program, source.thread)
        source.hold = true
        model.preview(choice)
        model.back()
        source.pending?.invoke(SidecarJson.encodeToString(source.preview))
        assertNull(model.ui.preview)
        model.openProblem(source.program, source.thread)
        model.preview(choice)
        model.bind(null)
        source.pending?.invoke(SidecarJson.encodeToString(source.preview))
        source.changed(source.review)
        assertNull(model.ui.review)
        assertNull(model.ui.preview)
        assertTrue(source.actions.isEmpty())
    }

    @Test fun redactedAndDraftRowsNeverReachGenericWrites() {
        for (what in listOf("redacted", "editor draft", "unreadable")) {
            val kind = if (what == "redacted") "question" else "work"
            source.current = source.wire(source.review.copy(
                questions = if (kind == "question") 1 else 0,
                work = if (kind == "work") 1 else 0,
                problems = 0,
                groups = listOf(BotThreadGroup("waiting", "Waiting", listOf(source.row.copy(kind = kind, what = what)))),
            ))
            model.bind(source)
            model.open()
            model.select(checkNotNull(model.ui.review).rows.single())
            model.preview(BotThreadChoice("finish", source.thread))
            model.preview(BotThreadChoice("drop", source.thread))
        }
        assertTrue(source.requests.isEmpty())
    }

    @Test fun privateRoutesRecheckTheCurrentOwnerAndDraftIdentity() {
        var opens = 0
        val draft = source.row.copy(
            kind = "work", what = "editor draft", device = "e".repeat(32), paths = listOf("project/notes.txt"),
        )
        val group = BotThreadGroup("repository", "project", listOf(draft))
        source.current = source.wire(source.review.copy(work = 1, problems = 0, groups = listOf(group)))
        model.bind(source)
        model.open()
        val row = checkNotNull(model.ui.review).rows.single()
        model.select(row)
        model.openOwned(row, null) { id -> assertEquals(source.thread, id); opens++ }
        assertEquals(1, opens)
        val stale = checkNotNull(model.ui.review).rows.single()
        model.select(stale)
        source.current = null
        model.openOwned(stale, null) { opens++ }
        assertEquals(1, opens)
        assertTrue(model.ui.failed)
        assertTrue(source.requests.isEmpty())
    }

    @Test fun changingADraftAddressNeverOpensItsReplacement() {
        val draft = source.row.copy(
            kind = "work", what = "editor draft", device = "e".repeat(32), paths = listOf("project/notes.txt"),
        )
        fun replacement(row: BotThreadRow) = source.wire(
            source.review.copy(work = 1, problems = 0, groups = listOf(BotThreadGroup("repository", "project", listOf(row)))),
        )
        model.bind(source)
        for (changed in listOf(
            draft.copy(device = "a".repeat(32)), draft.copy(device = ""),
            draft.copy(paths = listOf("other.txt")), draft.copy(paths = listOf("first.txt", "second.txt")),
        )) {
            source.current = replacement(draft)
            model.open()
            val row = checkNotNull(model.ui.review).rows.single()
            model.select(row)
            source.current = replacement(changed)
            model.openOwned(row, null) { error("opened the wrong draft") }
            assertTrue(model.ui.failed)
        }
    }

    @Test fun weeklyNoticeRequiresTheCurrentOpenedReview() {
        val id = "d".repeat(32)
        source.current = source.wire(source.review.copy(cursor = source.review.cursor + "." + id, digest = BotThreadDigest(id)))
        model.bind(source)
        assertTrue(source.notices.isEmpty())
        model.openProblem(source.program, source.thread)
        assertTrue(source.notices.isEmpty())
        model.open()
        assertEquals(listOf(id), source.notices)
        source.current = null
        model.open()
        assertTrue(model.ui.failed)
        assertNull(model.ui.review)
        assertEquals(listOf(id), source.notices)
    }

    @Test fun reviewTiersKeepCurrentDecisionsFirstAndSearchAllRows() {
        assertTrue(source.grouped(12).listing(compact = true).groups.none { it.folded })
        val medium = source.grouped(13)
        assertEquals(listOf(false, true), medium.listing(compact = true).groups.map { it.folded })
        assertTrue(medium.listing(compact = true, expanded = setOf(1)).groups.none { it.folded })
        assertTrue(medium.listing(compact = false).groups.none { it.folded })
        assertFalse(source.grouped(100).listing(compact = true).large)
        val large = source.grouped(101)
        val result = large.listing(compact = true, query = "item 100")
        assertTrue(result.large && result.filtered)
        assertEquals("Item 100", result.groups.single().group.rows.single().title)
        assertFalse(result.groups.single().folded)
        assertTrue(large.listing(compact = true, selected = 0, query = "item 100").groups.isEmpty())
        assertEquals(100, large.listing(compact = true, selected = 1).groups.single().group.rows.size)
    }
}
