package com.bringyour.network.ui.kit

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The kit's rules against the vectors every app runs (kit/kit-vectors.json). */
class KitRulesTest {

    private val vectors: JsonObject = checkNotNull(javaClass.getResourceAsStream("/kit/kit-vectors.json"))
        .bufferedReader().use { Json.parseToJsonElement(it.readText()).jsonObject }

    private fun cases(name: String): List<JsonObject> =
        vectors.getValue(name).jsonArray.map { it.jsonObject }.also { assertTrue(name, it.isNotEmpty()) }

    private fun JsonObject.text(key: String): String? =
        get(key)?.takeIf { it !is JsonNull }?.jsonPrimitive?.content

    private inline fun <reified E : Enum<E>> JsonObject.enum(key: String): E? =
        text(key)?.let { name -> enumValues<E>().single { it.name.equals(name.replace("_", ""), ignoreCase = true) } }

    private fun JsonElement.floats(): List<Float> = (this as JsonArray).map { it.jsonPrimitive.float }

    @Test
    fun aListTakesItsFormFromItsSize() {
        for (case in cases("tiers")) {
            assertEquals("$case", case.enum<KitTier>("tier"), kitTier(case.getValue("count").jsonPrimitive.int))
        }
    }

    @Test
    fun aNarrowPaneOpensWhatIsUrgentAndFoldsTheRest() {
        for (case in cases("open_groups")) {
            val groups = case.getValue("groups").jsonArray.map { it.jsonObject }.map {
                KitGroupInfo(
                    key = it.getValue("key").jsonPrimitive.content,
                    count = it.getValue("count").jsonPrimitive.int,
                    urgent = it["urgent"]?.jsonPrimitive?.booleanOrNull == true,
                    selected = it["selected"]?.jsonPrimitive?.booleanOrNull == true,
                )
            }
            val tier = kitTier(case.getValue("total").jsonPrimitive.int)
            val wide = case.getValue("wide").jsonPrimitive.boolean
            val chosen = case.getValue("chosen").jsonObject.mapValues { it.value.jsonPrimitive.boolean }
            val open = case.getValue("open").jsonArray.map { it.jsonPrimitive.content }.toSet()
            assertEquals("$case", open, kitOpenGroups(groups, tier, wide, chosen))
            assertEquals("$case", case.getValue("folds").jsonPrimitive.boolean, kitGroupsFold(tier, wide))
        }
    }

    @Test
    fun aRowTakesItsPartOfTheCard() {
        for (case in cases("place")) {
            val place = kitPlace(case.getValue("index").jsonPrimitive.int, case.getValue("count").jsonPrimitive.int)
            assertEquals("$case", case.enum<KitPlace>("place"), place)
        }
    }

    @Test
    fun aSectionStandsApartAndATitleKeepsToItsCard() {
        for (case in cases("gap")) {
            val gap = kitGap(case.enum<KitBlock>("previous"), checkNotNull(case.enum<KitBlock>("next")))
            assertEquals("$case", case.enum<KitGap>("gap"), gap)
        }
    }

    @Test
    fun aLongValueGoesUnderItsLabel() {
        for (case in cases("split")) {
            val split = kitSplit(
                start = case.getValue("start").jsonPrimitive.float,
                end = case.getValue("end").jsonPrimitive.float,
                gap = case.getValue("gap").jsonPrimitive.float,
                width = case.getValue("width").jsonPrimitive.float,
            )
            assertEquals("$case", case.enum<KitSplit>("split"), split)
        }
    }

    @Test
    fun largeTextGetsASecondTitleLine() {
        for (case in cases("title_lines")) {
            assertEquals("$case", case.getValue("lines").jsonPrimitive.int, kitTitleLines(case.getValue("font_scale").jsonPrimitive.float))
        }
    }

    @Test
    fun aMarkUnderThirtyRealPixelsHasItsTinyDrawing() {
        // a side bar's 20 on a screen of 1, 1.25 and 1.5, the 16 in the head of Bot's page on 1.5 and 2, and the phone's tab on 1
        val drawn = listOf(20f * 1f, 20f * 1.25f, 20f * 1.5f, 16f * 1.5f, 16f * 2f, 32f * 1f).map { kitMarkIsTiny(it) }
        assertEquals(listOf(true, true, false, true, false, false), drawn)
    }

    @Test
    fun aChoiceIsSegmentsOnlyWhereEveryLabelFits() {
        for (case in cases("choice")) {
            val fits = kitChoiceFits(case.getValue("widths").floats(), case.getValue("width").jsonPrimitive.float)
            assertEquals("$case", case.getValue("fits").jsonPrimitive.boolean, fits)
        }
    }

    @Test
    fun noMoreThanTwoActionsShow() {
        for (case in cases("actions")) {
            assertEquals("$case", case.getValue("shown").jsonPrimitive.int, kitActionsShown(case.getValue("count").jsonPrimitive.int))
        }
    }

    @Test
    fun aPlanFillsAStepAtATime() {
        for (case in cases("progress_steps")) {
            val parts = case.getValue("parts").jsonArray.map { part -> part.floats().let { KitPart(it[0], it[1]) } }
            val progress = kitProgress(parts)
            check(case, progress, failed = case.text("failed")?.toFloat())
        }
    }

    @Test
    fun aCountFillsWithWhatFinished() {
        for (case in cases("progress_count")) {
            val progress = kitProgress(
                done = case.getValue("done").jsonPrimitive.long,
                failed = case.getValue("failed").jsonPrimitive.long,
                total = case.getValue("total").jsonPrimitive.long,
            )
            check(case, progress, failed = case.text("failed_share")?.toFloat())
        }
    }

    private fun check(case: JsonObject, progress: KitProgress, failed: Float?) {
        assertEquals("$case", case.text("form"), progress::class.simpleName?.lowercase(Locale.ROOT))
        val share = kitProgressShare(progress)
        val expected = case.text("share")?.toFloat()
        if (expected == null) assertEquals("$case", null, share) else assertEquals("$case", expected, checkNotNull(share), 0.00001f)
        if (failed == null) return
        val shown = when (progress) {
            is KitProgress.Filled -> progress.part.failed
            is KitProgress.Segments -> progress.parts.map { it.failed }.average().toFloat()
            KitProgress.Indefinite -> 0f
        }
        assertEquals("$case", failed, shown, 0.00001f)
    }

    @Test
    fun aStripKeepsTheSmallestStateInSight() {
        for (case in cases("strip")) {
            val shares = kitStripShares(case.getValue("counts").jsonArray.map { it.jsonPrimitive.int })
            val expected = case.getValue("shares").floats()
            assertEquals("$case", expected.size, shares.size)
            expected.zip(shares).forEach { (want, got) -> assertEquals("$case", want, got, 0.00001f) }
        }
    }

    @Test
    fun aListStandsAloneUntilSomethingIsOpened() {
        for (folded in listOf(false, true)) {
            assertEquals(KitPanesShown.List, kitPanesShown(wide = false, opened = false, folded = folded))
            assertEquals(KitPanesShown.Detail, kitPanesShown(wide = false, opened = true, folded = folded))
            assertEquals(KitPanesShown.Both, kitPanesShown(wide = true, opened = true, folded = folded))
        }
        assertEquals(KitPanesShown.List, kitPanesShown(wide = true, opened = false, folded = false))
        assertEquals(KitPanesShown.Both, kitPanesShown(wide = true, opened = false, folded = true))
    }

    @Test
    fun aRequestEndsWithItsLastBlock() {
        // five blocks, the last two no part of the request, in a view 100 high
        fun inView(last: Int, lastEnd: Int, after: Int = 2) = kitEndInView(last, lastEnd, viewEnd = 100, count = 5, after = after)
        assertFalse(inView(last = 1, lastEnd = 100))
        assertFalse(inView(last = 2, lastEnd = 101))
        assertTrue(inView(last = 2, lastEnd = 100))
        // what follows it is in view, so its own end is, or was scrolled by
        assertTrue(inView(last = 3, lastEnd = 400))
        assertFalse(inView(last = 3, lastEnd = 90, after = 0))
        assertTrue(inView(last = 4, lastEnd = 90, after = 0))
    }

    @Test
    fun wordsThatScrollEndWithTheLastOrWhereTheyAreMarked() {
        // 300 of words in a view of 100, whose last 20 are under "More below" until the end
        fun ended(at: Int, end: Int? = null) = kitWordsEnded(end, at, height = 100, last = 200, more = 20)
        assertFalse(ended(at = 199))
        assertTrue(ended(at = 200))
        // what is decided on ends at 150, and the rest are other answers
        assertFalse(ended(at = 69, end = 150))
        assertTrue(ended(at = 70, end = 150))
        // words that fit are read at once, wherever the mark stands
        assertTrue(kitWordsEnded(end = 90, at = 0, height = 100, last = 0, more = 20))
    }

    @Test
    fun aCutTextEndsOnAWholeLine() {
        val bottoms = listOf(24f, 48f, 72.2f, 96f)
        fun clear(most: Float) = kitLinesClear(bottoms.size, most, bottoms::get)
        assertEquals(0f, clear(23f), 0f)
        assertEquals(24f, clear(24f), 0f)
        assertEquals(24f, clear(47f), 0f)
        assertEquals(72.2f, clear(72f), 0f)
        assertEquals(96f, clear(500f), 0f)
        assertEquals(0f, kitLinesClear(0, 10f) { error("no line") }, 0f)
    }

    @Test
    fun aSupportingLineJoinsItsFacts() {
        for (case in cases("facts")) {
            val facts = case.getValue("facts").jsonArray.map { if (it is JsonNull) null else it.jsonPrimitive.content }
            assertEquals("$case", case.text("text"), kitFacts(*facts.toTypedArray()))
        }
    }

    @Test
    fun factsStayWholeFromRightToLeft() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar"))
            assertEquals("\u2068nas\u2069\u060c \u206811:20 ص\u2069", kitFacts("nas", null, "11:20 ص"))
            // joined facts among others: a pair around the pairs would turn them from left to right
            assertEquals("\u2068٣ من ٥\u2069\u060c \u2068nas\u2069\u060c \u206811:20 ص\u2069", kitFacts(kitFacts("٣ من ٥", "nas"), "11:20 ص"))
            // in the Emirates Arabic is written with Latin digits, which a dot can stand beside
            Locale.setDefault(Locale.forLanguageTag("ar-AE"))
            assertEquals("\u2068nas\u2069 · \u206811:20 ص\u2069", kitFacts("nas", null, "11:20 ص"))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun aSmallAmountIsNeverShownAsNothing() {
        for (case in cases("money")) {
            val form = checkNotNull(case.enum<KitMoney>("form"))
            assertEquals("$case", case.text("text"), kitMoney(case.getValue("nano_usd").jsonPrimitive.long, form, Locale.US))
        }
    }

    // a count, a time and a sentence of one page: Arabic in Egypt and Persian have digits of their own, in the Emirates they are Latin
    @Test
    fun onePageWritesOneKindOfDigits() {
        val before = Locale.getDefault()
        try {
            for ((tag, zero) in listOf("ar-EG" to '\u0660', "fa-IR" to '\u06f0', "ar-AE" to '0', "en-US" to '0')) {
                val locale = Locale.forLanguageTag(tag)
                Locale.setDefault(locale)
                val texts = listOf(
                    kitCount(20_406), kitCount(7L),
                    LocalTime.of(20, 45).format(DateTimeFormatter.ofPattern("HH:mm").writtenIn(locale)),
                    LocalDate.of(2026, 12, 23).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).writtenIn(locale)),
                    String.format(locale, "%d", 60),
                )
                for (text in texts) assertTrue("$tag: $text", text.filter { it.isDigit() }.all { it - it.digitToInt() == zero })
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    // the mark after it keeps "US$" from being turned round
    @Test
    fun theDollarStaysTheRightWayRoundFromRightToLeft() {
        val arabic = kitMoney(12_400_000_000, KitMoney.Balance, Locale.forLanguageTag("ar"))
        assertTrue(arabic, "US$\u200e" in arabic)
        assertTrue("\u200e" !in kitMoney(12_400_000_000, KitMoney.Balance, Locale.CANADA_FRENCH))
    }

    // in no shared vector: only this list asks for the places, the other apps' own layouts give them
    @Test
    fun aShortThreadStandsAtItsEndUnderItsHead() {
        fun places(height: Int, rowCount: Int, vararg sizes: Int) = kitThreadPlaces(height, sizes, rowCount).toList()
        assertEquals("a head and its rows", listOf(0, 480, 540), places(600, 2, 50, 60, 60))
        assertEquals("a head of two", listOf(0, 50, 540), places(600, 1, 50, 40, 60))
        assertEquals("no head", listOf(480, 540), places(600, 2, 60, 60))
        assertEquals("no rows", listOf(0, 50), places(600, 0, 50, 40))
        assertEquals("exactly full", listOf(0, 50, 110), places(170, 2, 50, 60, 60))
        assertEquals("nothing", listOf<Int>(), places(600, 0))
    }

    // in no shared vector: Compose has no layout of its own that leaves a whole part out
    @Test
    fun aLineOfFactsLeavesWholeOnesOutAtItsEnd() {
        assertEquals(3, kitFactsThatFit(listOf(60f, 120f, 200f), 200f))
        assertEquals(2, kitFactsThatFit(listOf(60f, 120f, 200f), 199f))
        assertEquals("the first stays, cut by the line's end", 1, kitFactsThatFit(listOf(60f, 120f), 40f))
    }
}
