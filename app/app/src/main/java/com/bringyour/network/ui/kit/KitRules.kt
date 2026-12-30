package com.bringyour.network.ui.kit

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

/*
 * How the kit lays things out, apart from how it draws them: plain functions
 * of plain values, with no Compose and no Android. They answer only from a
 * count, a width or a font size; what a screen shows and allows its Go view
 * controller decides. Every app gives the same answers
 * for the same inputs, held to one file of vectors
 * (src/test/resources/kit/kit-vectors.json, KitRulesTest), which Apple,
 * Windows, Linux and ur.io/app run through their own copies of these rules.
 */

/** What the rules are held to. A size is a policy of the design, so none is written where it is used. */
internal data class KitRuleSettings(
    // the most a list, a graph or a count shows whole on every device (DESIGN-UI "Size-adaptive display")
    val smallCount: Int,
    // the most it shows grouped; past it, a summary with filters, search and pages
    val mediumCount: Int,
    // the most steps a progress bar draws apart, one segment each (DESIGN-UI "Program progress", Size tiers)
    val segmentCount: Int,
    // the font scale from which a title may take a second line
    val largeFontScale: Float,
    // the most of a row's width its end may take before a text that doesn't fit beside it goes under it
    val endShare: Float,
    // the actions in view on a row or a card; the rest go in its menu
    val actionCount: Int,
    // how many rows from an end of a windowed list the next ones are asked for
    val nearRowCount: Int,
    // the real pixels under which Bot's and Burner's marks have their tiny drawing (DESIGN-ICON.md section 1)
    val tinyMarkPixels: Float,
) {
    companion object {
        fun default() = KitRuleSettings(
            smallCount = 12,
            mediumCount = 100,
            segmentCount = 12,
            largeFontScale = 1.3f,
            endShare = 0.4f,
            actionCount = 2,
            nearRowCount = 10,
            tinyMarkPixels = 30f,
        )
    }
}

// ---------------------------------------------------------------- size tiers

/** The form a list takes for how much it holds. */
internal enum class KitTier { Empty, Small, Medium, Large }

/** The tier of a list of [count] things: what the person may see, across pages, before a search or a filter. */
internal fun kitTier(count: Int, settings: KitRuleSettings = KitRuleSettings.default()): KitTier = when {
    count <= 0 -> KitTier.Empty
    count <= settings.smallCount -> KitTier.Small
    count <= settings.mediumCount -> KitTier.Medium
    else -> KitTier.Large
}

/** What the folding of a list needs to know of one of its groups. */
internal data class KitGroupInfo(
    // stable while the group's rows change
    val key: String,
    val count: Int,
    // something in it waits on the person or failed
    val urgent: Boolean = false,
    // it holds the row whose detail is open
    val selected: Boolean = false,
)

/**
 * The keys of the [groups] whose rows show; the others show their name and
 * count. A small list and a wide pane show every group. A compact pane shows
 * the urgent groups of a longer list, or its first group where none is
 * urgent, and always the group with the open row, so shrinking a window never
 * hides what the person reads. What the person opened or closed ([chosen])
 * wins over all but that.
 */
internal fun kitOpenGroups(
    groups: List<KitGroupInfo>,
    tier: KitTier,
    wide: Boolean,
    chosen: Map<String, Boolean> = emptyMap(),
): Set<String> {
    val held = groups.filter { 0 < it.count }
    val first = held.firstOrNull { it.urgent } ?: held.firstOrNull()
    return held.filter { group ->
        when {
            group.selected || !kitGroupsFold(tier, wide) -> true
            else -> chosen[group.key] ?: (group.urgent || group == first)
        }
    }.map { it.key }.toSet()
}

/** Whether a group's name opens and closes it: only in a compact pane, and only past the small tier. */
internal fun kitGroupsFold(tier: KitTier, wide: Boolean): Boolean =
    !wide && (tier == KitTier.Medium || tier == KitTier.Large)

/**
 * The share of a strip each of [counts] takes, in their order, 0 to 1 and
 * summing to 1. A state with anything in it keeps at least [least] of the
 * strip, so one failure among thousands still shows; an empty one takes none.
 */
internal fun kitStripShares(counts: List<Int>, least: Float = 0.02f): List<Float> {
    val total = counts.sumOf { it.coerceAtLeast(0).toLong() }
    if (total <= 0L) return counts.map { 0f }
    val raw = counts.map { it.coerceAtLeast(0).toFloat() / total }
    val raised = raw.map { if (0f < it) maxOf(it, least) else 0f }
    val sum = raised.sum()
    return raised.map { it / sum }
}

// --------------------------------------------------------------- what a read shows

/**
 * What takes the content's place. The screen's controller decides it: a
 * missing permission or surface never looks like an empty answer, and Empty
 * is only ever a read that answered.
 */
internal enum class KitBody {
    // no answer yet, and none held from before
    Skeleton,
    Content,
    Empty,
    // the first read failed; a failed refresh keeps the content
    Failed,
    // it waits for the person to unlock it on this device
    Locked,
    // this device, network or build has no such read
    Unavailable,
    // the read exists and this person may not make it
    NotAllowed,
}

/** The one quiet line over content that is kept from an earlier read. */
internal enum class KitStale { None, Offline, RefreshFailed }

/** What a read shows, as its controller decided: its [body], the line over it, and whether Retry is offered. */
internal data class KitShown(val body: KitBody, val stale: KitStale = KitStale.None, val retry: Boolean = false)

// --------------------------------------------------------------- layout

/** Where a row lies on its card: which corners are the card's, and whether a hairline parts it from the row above. */
internal enum class KitPlace { Only, First, Middle, Last }

internal fun kitPlace(index: Int, count: Int): KitPlace = when {
    count <= 1 -> KitPlace.Only
    index <= 0 -> KitPlace.First
    index >= count - 1 -> KitPlace.Last
    else -> KitPlace.Middle
}

// --------------------------------------------------------------- a window of a long list

/** A row of a controller's list, as plain values. */
internal interface KitRowValue {
    // stays with its thing
    val key: String

    // the group it stands in, "" for none
    val group: String get() = ""
}

/** Which end of a list its newest row is at: a thread's is last, a mailbox's first. */
internal enum class KitNewest { First, Last }

/** Where a list stands past the rows it holds, at either end. */
internal enum class KitMore {
    // there are more, and they aren't asked for yet
    Ready,
    Loading,
    Failed,
    End,
}

/** What an entry of a windowed list draws. */
internal enum class KitEntryKind { Before, Group, Row, After, Mark }

/** One item of a windowed list: a row, a group's name, the line at an end, or the mark after them all. */
internal data class KitEntry<R : KitRowValue>(
    val key: String,
    val kind: KitEntryKind,
    val row: R? = null,
    val group: String = "",
    val place: KitPlace = KitPlace.Only,
    val gap: KitGap = KitGap.None,
) {
    companion object {
        const val BEFORE = "kit:before"
        const val AFTER = "kit:after"
        const val MARK = "kit:mark"
    }
}

/** The items [window] draws, from top to bottom. A group is a run of rows with one [KitRowValue.group], and "" is none. */
internal fun <R : KitRowValue> kitEntries(window: KitWindow<R>): List<KitEntry<R>> = buildList {
    val rows = window.rows
    if (rows.isNotEmpty() && window.before != KitMore.End) add(KitEntry(KitEntry.BEFORE, KitEntryKind.Before))
    rows.forEachIndexed { index, row ->
        val starts = index == 0 || rows[index - 1].group != row.group
        val ends = index == rows.lastIndex || rows[index + 1].group != row.group
        if (starts && row.group.isNotEmpty()) {
            add(KitEntry("kit:group:" + row.key, KitEntryKind.Group, group = row.group, gap = KitGap.Section))
        }
        add(
            KitEntry(
                key = row.key,
                kind = KitEntryKind.Row,
                row = row,
                group = row.group,
                place = if (starts) (if (ends) KitPlace.Only else KitPlace.First) else if (ends) KitPlace.Last else KitPlace.Middle,
                gap = if (!starts) KitGap.None else if (row.group.isNotEmpty()) KitGap.Tight else KitGap.Block,
            ),
        )
    }
    if (rows.isNotEmpty() && window.after != KitMore.End) add(KitEntry(KitEntry.AFTER, KitEntryKind.After, gap = KitGap.Block))
    add(KitEntry(KitEntry.MARK, KitEntryKind.Mark))
}

/** An item in view: its place in the whole list, and its offset from the top of the view. */
internal data class KitSeen(val key: Any, val index: Int, val offset: Int)

/**
 * Where to put the first row still held of those [seen] when the entries
 * change from [old] to [new], so it stays where the person reads it; null
 * where the list does that by itself. A list keeps its first item, but that
 * may be the line which stood for the rows that came, or a group's name that
 * moved up with them; and it looks for a row that moved only [reach] places
 * around.
 */
internal fun kitAnchor(seen: List<KitSeen>, old: List<KitEntry<*>>, new: List<KitEntry<*>>, reach: Int = 90): KitSeen? {
    val places = HashMap<Any, Int>()
    new.forEachIndexed { index, entry -> if (entry.kind == KitEntryKind.Row) places[entry.key] = index }
    val kept = seen.firstOrNull { it.key in places } ?: return null
    val before = old.indexOfFirst { it.key == kept.key }
    if (before < 0) return null
    val moved = places.getValue(kept.key) - before
    if (moved == 0 || (kept == seen.first() && abs(moved) <= reach)) return null
    // what stands over the window's own items moves nothing
    return kept.copy(index = kept.index + moved)
}

/**
 * Whether the list follows its newest row: while the person is at it, and
 * still when the end moved [away] without the person having [moved].
 */
internal fun kitFollows(following: Boolean, away: Boolean, moved: Boolean): Boolean = !away || (following && !moved)

// --------------------------------------------------------------- a page's column

/** The blocks of a page's column. */
internal enum class KitBlock { Title, Card, Note, Other }

/** The space between two blocks of a page. */
internal enum class KitGap { None, Tight, Block, Section }

/** The space above [next]: a section stands apart, its title and a note keep to their card. */
internal fun kitGap(previous: KitBlock?, next: KitBlock): KitGap = when {
    previous == null -> KitGap.None
    next == KitBlock.Title -> KitGap.Section
    previous == KitBlock.Title || next == KitBlock.Note -> KitGap.Tight
    else -> KitGap.Block
}

/** How a row lays out its two sides: a title and its end, or a label and its value. */
internal enum class KitSplit { Beside, Under }

/**
 * The sides stay beside each other while both fit on one line, or while the
 * end is short enough that the start wraps beside it; a longer end goes
 * under the start, from the same edge, whole. Widths in one unit, measured
 * unwrapped.
 */
internal fun kitSplit(
    start: Float,
    end: Float,
    gap: Float,
    width: Float,
    settings: KitRuleSettings = KitRuleSettings.default(),
): KitSplit =
    if (start + gap + end <= width || end <= width * settings.endShare) KitSplit.Beside else KitSplit.Under

/** What shows of a list and of what it opens. */
internal enum class KitPanesShown { List, Detail, Both }

/**
 * A page that is a list shows it alone until something is [opened]: then the
 * two stand side by side where the page is [wide], and the detail covers the
 * list where it isn't. Where a half-open fold divides a wide page ([folded])
 * the list keeps to its side from the start.
 */
internal fun kitPanesShown(wide: Boolean, opened: Boolean, folded: Boolean): KitPanesShown = when {
    wide && (opened || folded) -> KitPanesShown.Both
    opened -> KitPanesShown.Detail
    else -> KitPanesShown.List
}

/**
 * Whether the end of a request that a page shows in its first blocks is in
 * view: of its [count] blocks the last [after] are no part of it. The last one
 * in view is [last], whose own end is at [lastEnd], and the view's at
 * [viewEnd]. One past it means that the end was scrolled by.
 */
internal fun kitEndInView(last: Int, lastEnd: Int, viewEnd: Int, count: Int, after: Int): Boolean {
    val end = count - 1 - after
    return end < last || last == end && lastEnd <= viewEnd
}

/**
 * Whether the end of a request was in view, whose words scroll in a view of
 * [height], now at [at] of [last]. It ends at [end] of the words, or with them
 * where that is null. While they go on, "More below" covers the last [more].
 */
internal fun kitWordsEnded(end: Int?, at: Int, height: Int, last: Int, more: Int): Boolean =
    last <= at || end != null && end <= at + height - more

/** The lowest edge of a whole line of [count] that is at most [clear] down; 0 where not even the first is whole. */
internal fun kitLinesClear(count: Int, clear: Float, bottom: (Int) -> Float): Float {
    var whole = 0
    var most = count
    while (whole < most) {
        val lines = (whole + most + 1) / 2
        // half a pixel is a line that was rounded
        if (bottom(lines - 1) <= clear + 0.5f) whole = lines else most = lines - 1
    }
    return if (whole == 0) 0f else bottom(whole - 1)
}

/** Whether a mark [pixels] wide on the screen has its tiny drawing, whose shapes stay apart in so few of them. */
internal fun kitMarkIsTiny(pixels: Float, settings: KitRuleSettings = KitRuleSettings.default()): Boolean = pixels < settings.tinyMarkPixels

/** The lines a row's title may take: one, and a second where the person reads large text. */
internal fun kitTitleLines(fontScale: Float, settings: KitRuleSettings = KitRuleSettings.default()): Int =
    if (settings.largeFontScale <= fontScale) 2 else 1

/** Whether a choice of [optionWidths] fits one row of equal segments [width] wide; else it is a list of rows. */
internal fun kitChoiceFits(optionWidths: List<Float>, width: Float): Boolean =
    optionWidths.isNotEmpty() && (optionWidths.max() * optionWidths.size) <= width

/** How many of [count] actions show, in their order; the rest are in the menu after them. */
internal fun kitActionsShown(count: Int, settings: KitRuleSettings = KitRuleSettings.default()): Int =
    minOf(count, settings.actionCount)

// --------------------------------------------------------------- progress

/** One step's part of a bar: how much of it is filled, and how much of that failed; both 0 to 1. */
internal data class KitPart(val filled: Float, val failed: Float = 0f)

/** What a progress bar draws. */
internal sealed interface KitProgress {
    /** One segment for each step of a short plan. */
    data class Segments(val parts: List<KitPart>) : KitProgress

    /** One bar for a count, or for a plan too long for segments. */
    data class Filled(val part: KitPart) : KitProgress

    /** Open-ended work: stripes that never move. Only the busy dot moves. */
    data object Indefinite : KitProgress
}

/** The bar of a plan of [parts], each step counting as one (DESIGN-UI "How the bar fills"). */
internal fun kitProgress(parts: List<KitPart>, settings: KitRuleSettings = KitRuleSettings.default()): KitProgress {
    val clean = parts.map(::cleanPart)
    return when {
        clean.isEmpty() -> KitProgress.Indefinite
        clean.size <= settings.segmentCount -> KitProgress.Segments(clean)
        else -> KitProgress.Filled(
            KitPart(
                filled = clean.sumOf { it.filled.toDouble() }.toFloat() / clean.size,
                failed = clean.sumOf { it.failed.toDouble() }.toFloat() / clean.size,
            ),
        )
    }
}

/** The bar of a count: [done] and [failed] of [total], finished work being both. No total is no bar to fill. */
internal fun kitProgress(done: Long, failed: Long, total: Long): KitProgress =
    if (total <= 0) {
        KitProgress.Indefinite
    } else {
        KitProgress.Filled(cleanPart(KitPart((done + failed).toFloat() / total, failed.toFloat() / total)))
    }

/** The filled share of the whole bar, for a screen reader; null for an indefinite one. */
internal fun kitProgressShare(progress: KitProgress): Float? = when (progress) {
    is KitProgress.Segments -> (progress.parts.sumOf { it.filled.toDouble() } / progress.parts.size).toFloat()
    is KitProgress.Filled -> progress.part.filled
    KitProgress.Indefinite -> null
}

private fun cleanPart(part: KitPart): KitPart {
    val filled = if (part.filled.isFinite()) part.filled.coerceIn(0f, 1f) else 0f
    val failed = if (part.failed.isFinite()) part.failed.coerceIn(0f, filled) else 0f
    return KitPart(filled, failed)
}

// --------------------------------------------------------------- words

/**
 * The facts of a row's one supporting line, the blank ones left out: "This
 * device · 9 min. ago". Null for none. In a language written from right to
 * left each stays whole: a Latin name before it would take a time apart. Facts
 * joined before are whole already: one more pair around them holds no letter
 * that gives them a direction, and they would run from left to right. Where
 * the app writes Arabic-Indic or Persian digits a comma stands between them:
 * their zero is a dot, and "2 · 2 of 4" would be read as 202.
 */
internal fun kitFacts(vararg facts: String?): String? = kitFacts(facts.asList())

internal fun kitFacts(facts: List<String?>): String? {
    val locale = Locale.getDefault()
    val rightToLeft = locale.language in RIGHT_TO_LEFT
    val between = if (DecimalFormatSymbols.getInstance(locale).zeroDigit in DOT_ZEROS) "\u060c " else " · "
    return facts.filterNot { it.isNullOrBlank() }.joinToString(between) { fact ->
        if (rightToLeft && fact?.startsWith('\u2068') == false) "\u2068$fact\u2069" else fact.orEmpty()
    }.ifEmpty { null }
}

/** How many of [widths], the widths of a line of its first part, its first two and so on, fit into [room]: one at the least. */
internal fun kitFactsThatFit(widths: List<Float>, room: Float): Int = widths.indexOfLast { it <= room }.coerceAtLeast(0) + 1

private val RIGHT_TO_LEFT = setOf("ar", "fa", "he", "iw")

/** The Arabic-Indic and the Persian zero. */
private const val DOT_ZEROS = "\u0660\u06f0"

/**
 * A count in the digits and the groups of the app's language. A number put
 * into a text by itself has Latin digits, which in Arabic and Persian stand
 * beside the other kind on the same page.
 */
internal fun kitCount(count: Long): String = NumberFormat.getIntegerInstance().format(count)

internal fun kitCount(count: Int): String = kitCount(count.toLong())

/** In [locale]'s words and digits: java.time leaves the digits Latin unless it is told. */
internal fun DateTimeFormatter.writtenIn(locale: Locale): DateTimeFormatter = withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))

/** How exact an amount of money is. */
internal enum class KitMoney {
    // a balance or a sum: to the cent, and never a small amount as zero ("< $0.01")
    Balance,

    // a price or a running cost: to the cent, to four places under one
    Price,

    // what an approval or a receipt charges: every digit there is, to the nano-dollar
    Exact,
}

/** USD from nano-USD as [locale] writes money. */
internal fun kitMoney(nanoUsd: Long, form: KitMoney, locale: Locale): String {
    val amount = BigDecimal.valueOf(nanoUsd, NANO_DIGITS)
    val underCent = nanoUsd != 0L && amount.abs() < CENT
    val format = NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance("USD")
        roundingMode = RoundingMode.HALF_UP
        minimumFractionDigits = 2
        maximumFractionDigits = when (form) {
            KitMoney.Balance -> 2
            KitMoney.Price -> if (underCent) 4 else 2
            KitMoney.Exact -> NANO_DIGITS
        }
    }
    // a line written from right to left would turn "US$" into "$US"
    fun words(amount: BigDecimal) =
        format.format(amount).let { if (locale.language in RIGHT_TO_LEFT) it.replace("US$", "US$\u200e") else it }
    val roundsToZero = nanoUsd != 0L && amount.setScale(format.maximumFractionDigits, RoundingMode.HALF_UP).signum() == 0
    if (!roundsToZero) return words(amount)
    val least = words(BigDecimal.ONE.movePointLeft(format.maximumFractionDigits).multiply(BigDecimal(amount.signum())))
    return if (0 < nanoUsd) "< $least" else "> $least"
}

/**
 * Where each piece of a thread stands on a page [height] high that holds them
 * all: what is over the rows from the top, and the last [count] pieces, the
 * rows, at the end.
 */
internal fun kitThreadPlaces(height: Int, sizes: IntArray, count: Int): IntArray {
    val places = IntArray(sizes.size)
    val head = (sizes.size - count).coerceAtLeast(0)
    var top = 0
    for (i in 0 until head) {
        places[i] = top
        top += sizes[i]
    }
    var end = height
    for (i in sizes.lastIndex downTo head) {
        end -= sizes[i]
        places[i] = end
    }
    return places
}

private const val NANO_DIGITS = 9
private val CENT = BigDecimal("0.01")
