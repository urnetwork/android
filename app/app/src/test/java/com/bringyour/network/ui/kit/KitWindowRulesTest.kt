package com.bringyour.network.ui.kit

import org.junit.Assert.assertEquals
import org.junit.Test

/** What a windowed list draws, where it stands when its rows change, and when it follows the newest. */
class KitWindowRulesTest {

    private data class Line(override val key: String, override val group: String = "") : KitRowValue

    private fun rows(range: IntRange, group: String = "") = range.map { Line("r$it", group) }

    private fun window(rows: List<Line>, before: KitMore = KitMore.End, after: KitMore = KitMore.End) =
        kitEntries(KitWindow(rows, KitNewest.Last, older = before, newer = after))

    @Test
    fun aGroupIsNamedOnceOverItsOwnCard() {
        val entries = window(rows(1..2, "today") + rows(3..3, "yesterday"), before = KitMore.Ready)
        assertEquals(
            listOf(
                KitEntryKind.Before to KitPlace.Only,
                KitEntryKind.Group to KitPlace.Only,
                KitEntryKind.Row to KitPlace.First,
                KitEntryKind.Row to KitPlace.Last,
                KitEntryKind.Group to KitPlace.Only,
                KitEntryKind.Row to KitPlace.Only,
                KitEntryKind.Mark to KitPlace.Only,
            ),
            entries.map { it.kind to it.place },
        )
        assertEquals(listOf("today", "yesterday"), entries.filter { it.kind == KitEntryKind.Group }.map { it.group })
        assertEquals(entries.size, entries.map { it.key }.toSet().size)
        // an empty window has nothing before or after its rows
        assertEquals(listOf(KitEntryKind.Mark), window(listOf(), KitMore.Ready, KitMore.Ready).map { it.kind })
    }

    @Test
    fun theRowBeingReadStaysWhenOthersComeAndGo() {
        class Case(val why: String, val old: List<KitEntry<Line>>, val new: List<KitEntry<Line>>, val seen: List<KitSeen>, val want: KitSeen?)
        for (case in listOf(
            Case("the list keeps its first item by itself", window(rows(50..90)), window(rows(20..90)), listOf(KitSeen("r50", 0, -8)), null),
            Case("nothing moved", window(rows(1..9)), window(rows(1..12)), listOf(KitSeen("r1", 0, 0)), null),
            Case(
                "the line for older rows is in view, and they come under it",
                window(rows(50..90), before = KitMore.Loading), window(rows(20..90), before = KitMore.Ready),
                listOf(KitSeen("kit:before", 0, -4), KitSeen("r50", 1, 60)), KitSeen("r50", 31, 60),
            ),
            Case(
                "the last older rows came, and their line went",
                window(rows(50..90), before = KitMore.Loading), window(rows(20..90)),
                listOf(KitSeen("kit:before", 0, -4), KitSeen("r50", 1, 60)), KitSeen("r50", 30, 60),
            ),
            Case(
                "a group's name goes up with the rows that joined it",
                window(rows(50..90, "today")), window(rows(20..90, "today")),
                listOf(KitSeen("kit:group:r50", 0, 0), KitSeen("r50", 1, 28)), KitSeen("r50", 31, 28),
            ),
            Case(
                "a page longer than the list looks around",
                window(rows(200..300)), window(rows(1..300)),
                listOf(KitSeen("r210", 10, -3)), KitSeen("r210", 209, -3),
            ),
            Case(
                "the first row in view was dropped",
                window(rows(1..40)), window(rows(21..60)),
                listOf(KitSeen("r20", 19, -5), KitSeen("r21", 20, 51)), KitSeen("r21", 0, 51),
            ),
            Case(
                "a search field over the rows is not one of them",
                window(rows(5..9), before = KitMore.Ready), window(rows(1..9)),
                listOf(KitSeen("search", 0, 0), KitSeen("kit:before", 1, 56), KitSeen("r5", 2, 112)), KitSeen("r5", 5, 112),
            ),
            Case("another list has no row to keep", window(rows(1..9)), window(rows(20..29)), listOf(KitSeen("r1", 0, 0)), null),
            Case("nothing was drawn yet", window(rows(1..9)), window(rows(1..12)), listOf(), null),
        )) {
            assertEquals(case.why, case.want, kitAnchor(case.seen, case.old, case.new))
        }
    }

    @Test
    fun onlyThePersonLeavesTheNewestRow() {
        // following, away, moved to whether it follows
        for ((given, want) in listOf(
            Triple(true, false, false) to true,
            Triple(true, false, true) to true,
            Triple(true, true, false) to true,
            Triple(true, true, true) to false,
            Triple(false, true, false) to false,
            Triple(false, true, true) to false,
            Triple(false, false, true) to true,
        )) {
            assertEquals("$given", want, kitFollows(given.first, given.second, given.third))
        }
    }

    @Test
    fun aSnapshotsEditsAreMadeInTheirOrder() {
        val held = listOf("a", "b", "c", "d")
        class Case(val why: String, val reset: Boolean, val edits: List<KitEdit>, val added: List<String>, val want: List<String>)
        for (case in listOf(
            Case("rows at both ends", false, listOf(KitEdit(0, 0, 2), KitEdit(6, 0, 1)), listOf("y", "z", "e"), listOf("y", "z", "a", "b", "c", "d", "e")),
            Case("a changed row", false, listOf(KitEdit(1, 1, 1)), listOf("B"), listOf("a", "B", "c", "d")),
            Case("a later edit counts from the earlier one", false, listOf(KitEdit(0, 2, 0), KitEdit(1, 1, 2)), listOf("x", "y"), listOf("c", "x", "y")),
            Case("the whole window again", true, listOf(KitEdit(0, 0, 2)), listOf("m", "n"), listOf("m", "n")),
            Case("a window that emptied", true, listOf(), listOf(), listOf()),
        )) {
            val read = mutableListOf<Int>()
            val rows = kitSpliced(held, case.reset, case.edits) { index -> read += index; case.added[index] }
            assertEquals(case.why, case.want, rows)
            // each row that came is read once, and no other
            assertEquals(case.why, case.added.indices.toList(), read)
        }
        assertEquals(true, kitSpliced(held, false, listOf()) { error("nothing came") } === held)
    }

    @Test
    fun aStreamedTextGrowsByWhatCame() {
        val held = mapOf("a" to KitText("Hel"), "b" to KitText("old"))
        val edits = listOf(
            KitTextEdit("a", "lo", append = true, drop = false),
            KitTextEdit("b", "new", append = false, drop = false),
            KitTextEdit("c", "first", append = true, drop = false),
        )
        fun read(texts: Map<String, KitText>) = texts.mapValues { it.value.string }
        assertEquals(mapOf("a" to "Hello", "b" to "new", "c" to "first"), read(kitTexts(held, false, edits)))
        assertEquals(mapOf("a" to "Hel"), read(kitTexts(held, false, listOf(KitTextEdit("b", "", append = false, drop = true)))))
        assertEquals(mapOf("c" to "first"), read(kitTexts(held, true, listOf(edits.last()))))
        assertEquals(true, kitTexts(held, false, listOf()) === held)
        // what an earlier snapshot holds is what it was
        assertEquals(mapOf("a" to "Hel", "b" to "old"), read(held))
    }

    @Test
    fun aTextKeepsWhatItWasWhileItGoesOn() {
        val first = KitText("one")
        val second = first + " two"
        val third = second + " three"
        // two that go on from the same text don't write into each other
        val other = second + " four"
        assertEquals(listOf("one", "one two", "one two three", "one two four"), listOf(first, second, third, other).map { it.string })
        assertEquals("one two four five", (other + " five").string)
        assertEquals("one two three", third.string)
        assertEquals(third, KitText("one two three"))
        assertEquals(false, third == other)
        assertEquals(false, second == third)
    }

    // a copy of all of it for each word is 100 GB here
    @Test(timeout = 20_000)
    fun aWordDoesNotCopyALongAnswer() {
        var text = KitText("a".repeat(1_000_000))
        repeat(100_000) { text += "b" }
        assertEquals(1_100_000, text.string.length)
    }

    @Test
    fun aTextIsReadWhileItGoesOn() {
        val drawn = mutableListOf<KitText>()
        var text = KitText("") + "é"
        val writing = Thread {
            repeat(20_000) {
                text += if (it % 1_000 == 999) "字" else "b"
                if (it % 100 == 0) synchronized(drawn) { drawn += text }
            }
        }
        writing.start()
        while (writing.isAlive) synchronized(drawn) { drawn.lastOrNull() }?.string
        writing.join()
        val whole = text.string
        assertEquals(20_001, whole.length)
        assertEquals(true, drawn.all { whole.startsWith(it.string) })
    }

    @Test
    fun aStateThisBuildDoesNotKnowIsNotContent() {
        for ((state, body) in listOf(
            "loading" to KitBody.Skeleton, "content" to KitBody.Content, "empty" to KitBody.Empty, "failed" to KitBody.Failed,
            "locked" to KitBody.Locked, "unavailable" to KitBody.Unavailable, "not_allowed" to KitBody.NotAllowed, "later" to KitBody.Unavailable,
        )) {
            assertEquals(KitShown(body), kitShown(state, "none", canRetry = false))
        }
        assertEquals(KitShown(KitBody.Content, KitStale.Offline), kitShown("content", "offline", canRetry = false))
        assertEquals(KitShown(KitBody.Empty, KitStale.RefreshFailed, retry = true), kitShown("empty", "refresh_failed", canRetry = true))
        assertEquals(
            listOf(KitMore.End, KitMore.Ready, KitMore.Loading, KitMore.Failed),
            listOf(kitMore(false, "loading"), kitMore(true, "idle"), kitMore(true, "loading"), kitMore(true, "failed")),
        )
    }
}
