package com.bringyour.network.ui.burner

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarStateWords
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import java.text.NumberFormat
import java.util.Locale

/*
 * Burner's home as data (DESIGN-UI.md B1, B2): what the screen shows for the
 * host's state and what the sdk answered. Plain functions, so the JVM tests
 * cover every state; BurnerHomeScreenModel holds the facts and the screen
 * draws the result. What the sdk did not say is left out, never shown as 0 or
 * as nothing.
 */

/** A value the screen reads: not answered yet, answered, or failed. */
internal sealed interface BurnerLoad<out T> {
    data object Loading : BurnerLoad<Nothing>

    data class Read<T>(val value: T) : BurnerLoad<T>

    data class Failed(val failure: BurnerFailure) : BurnerLoad<Nothing>
}

/** What the screen knows: the host's state and what the sdk last answered. */
internal data class BurnerFacts(
    val host: SidecarHostState,
    // a controller is open, so reads and creates can run
    val open: Boolean,
    // null before the first read of the signed-in person's book
    val book: BurnerBook?,
    // why the last read of the book failed, null where it did not
    val bookFailure: BurnerFailure?,
    // the sdk has no mail yet, and the screen still waits for it
    val waitsForMail: Boolean,
    val unread: BurnerLoad<BurnerUnread>,
    val status: BurnerLoad<BurnerMailStatus>,
    val indexers: BurnerLoad<List<BurnerIndexer>>,
    // newest first, as the sdk lists them
    val codes: List<BurnerCode>,
    val nowMillis: Long,
    // B2's form
    val create: BurnerAddressForm,
)

/** What fills the tab. */
internal sealed interface BurnerBody {
    // Burner cannot run where the host stands: the host's words for a person
    data class Host(val words: SidecarStateWords) : BurnerBody

    data object Loading : BurnerBody

    // this device's mail did not start; the sdk gives no reason
    data object NotReady : BurnerBody

    // the book could not be read; the sdk's message
    data class Failed(val message: String) : BurnerBody

    // the network has no mail: the sdk's message
    data class MailOff(val message: String) : BurnerBody

    data class Home(val home: BurnerHome) : BurnerBody
}

/** The line above the home that shows while something keeps it from being current. */
internal sealed interface BurnerBanner {
    data class Host(val words: SidecarStateWords) : BurnerBanner

    // the last read failed; what shows is the one before it
    data class Stale(val message: String) : BurnerBanner
}

/** B1 and B2. */
internal data class BurnerHome(
    val indexer: BurnerIndexerLine,
    val storageFull: Boolean,
    val inboxes: BurnerSection<BurnerInboxRow>,
    // B2's Create your address, null once the person has one
    val create: BurnerAddressForm?,
    // B9 is offered
    val canAddInbox: Boolean,
    val groups: BurnerSection<BurnerGroupRow>,
    val categories: BurnerSection<BurnerCategoryRow>,
    // the burned ones, which hold no address any more
    val burned: List<BurnerCategoryRow>,
    // why the logins under the categories are missing, null where they are not
    val logins: BurnerLogins?,
) {
    private val inboxRows: List<BurnerInboxRow> get() = (inboxes as? BurnerSection.Rows)?.rows.orEmpty()

    // there is an address to write from
    val canWrite: Boolean get() = inboxRows.isNotEmpty()

    // admin@ is one of the person's inboxes
    val showsAdmin: Boolean get() = inboxRows.any { it.kind == BurnerInboxKind.ADMIN }
}

/** A list on the home, or why there is none. */
internal sealed interface BurnerSection<out T> {
    data class Rows<T>(val rows: List<T>) : BurnerSection<T>

    data class Failed(val message: String) : BurnerSection<Nothing>
}

/** Why the logins cannot be read: our words, and the sdk's where we have none. */
internal data class BurnerLogins(@StringRes val lineId: Int, val message: String)

/** An unread count as shown. [more]: there are more than it says. */
internal data class BurnerCount(val number: Int, val more: Boolean) {
    val some: Boolean get() = 0 < number
}

/** What a list row of Inboxes is, for its icon and its line. */
internal enum class BurnerInboxKind { ALL, MAIN, INBOX, AGENT, ADMIN }

internal data class BurnerInboxRow(
    val kind: BurnerInboxKind,
    // "" for All inboxes
    val address: String,
    // null where the count is not known
    val unread: BurnerCount?,
    // false: no receiver takes its mail
    val receives: Boolean,
)

internal data class BurnerGroupRow(
    val address: String,
    // the person is one of its people
    val you: Boolean,
    // the others who can be named, by the name before their @
    val names: List<String>,
    // how many more there are
    val others: Int,
    val unread: BurnerCount?,
    val receives: Boolean,
)

internal data class BurnerCategoryRow(
    val label: String,
    // the sites' names that fit, and how many more there are
    val sites: List<String>,
    val moreSites: Int,
    // its address, or its domain where no login names one
    val address: String,
    val siteCount: Int,
    val hasPassword: Boolean,
    val hasCode: Boolean,
    val hasNotes: Boolean,
    val paused: Boolean,
    val codes: List<BurnerCodeChip>,
    val unread: BurnerCount?,
)

/** One live code on a category's row. Never logged. */
internal data class BurnerCodeChip(
    // as shown, in groups
    val text: String,
    // as copied
    val code: String,
    // the site it is for, "" where the category has one site or none is known
    val site: String,
    // when it began and when it ends, 0 for a message's code, which has no end
    val startMillis: Long,
    val endMillis: Long,
) {
    // kept out of a crash report's text
    override fun toString(): String = "BurnerCodeChip"
}

/** The indexer's line at the top of B1. */
internal sealed interface BurnerIndexerLine {
    data object Loading : BurnerIndexerLine

    // an indexer receives the mail
    data class Receives(
        // the search indexers' state, null where none is listed
        val state: BurnerIndexerState?,
        val name: String,
        // when the newest message came, 0 for unknown
        val lastMailMillis: Long,
    ) : BurnerIndexerLine

    // no indexer stands
    data class None(
        // something receives while the app is open
        val receivesWhileOpen: Boolean,
        // the sdk's words on what that means
        val copy: String,
        // why this device does not receive, "" when it does
        val problem: String,
        // who may set one up (Q-UI-8)
        val ask: BurnerIndexerAsk,
    ) : BurnerIndexerLine

    // it could not be told
    data object Unknown : BurnerIndexerLine
}

/** What the no-indexer line offers the person. */
internal enum class BurnerIndexerAsk {
    // an Owner or an Admin
    SET_UP,

    // anyone else
    ASK_AN_ADMIN,

    // the person's role is not known
    NOTHING,
}

/** What fills the tab for [facts]. */
internal fun burnerBody(facts: BurnerFacts, settings: BurnerHomeSettings): BurnerBody {
    val words = BurnerBody.Host(sidecarStateWords(facts.host))
    if (!sidecarSurfaceShows(facts.host)) {
        return words
    }
    val book = facts.book
        ?: return when {
            !facts.open && facts.host != SidecarHostState.Online -> words
            !facts.open || facts.waitsForMail -> BurnerBody.Loading
            facts.bookFailure == null -> BurnerBody.Loading
            facts.bookFailure.code == BurnerFailure.CODE_NO_MAIL -> BurnerBody.NotReady
            else -> BurnerBody.Failed(facts.bookFailure.message)
        }
    burnerMailOff(book, facts.status)?.let { return BurnerBody.MailOff(it) }
    if (facts.status == BurnerLoad.Loading && book.addresses.isEmpty() && BurnerBookPart.ADDRESSES !in book.unavailable) {
        // no address at all: the status says whether mail is off, and until it
        // does nobody is asked for an address
        return BurnerBody.Loading
    }
    return BurnerBody.Home(burnerHome(facts, book, settings))
}

internal fun burnerBanner(facts: BurnerFacts, body: BurnerBody): BurnerBanner? = when {
    body !is BurnerBody.Home && body !is BurnerBody.MailOff -> null
    facts.host != SidecarHostState.Online -> BurnerBanner.Host(sidecarStateWords(facts.host))
    facts.bookFailure != null -> BurnerBanner.Stale(facts.bookFailure.message)
    else -> null
}

/**
 * The sdk's message where the network has no mail, null where it has: no mail
 * config to list addresses from, or no address at all under a status that
 * says mail is off. A status alone does not say so, since offline it can be
 * a word from before the first answer.
 */
internal fun burnerMailOff(book: BurnerBook, status: BurnerLoad<BurnerMailStatus>): String? {
    val addresses = book.unavailable[BurnerBookPart.ADDRESSES]
    return when {
        addresses != null ->
            if (addresses.code == BurnerFailure.CODE_NO_MAILBOX) addresses.message else null
        book.addresses.isEmpty() && status is BurnerLoad.Read && !status.value.enabled -> ""
        else -> null
    }
}

/** B1, or B2 while the person has no address of their own. */
internal fun burnerHome(facts: BurnerFacts, book: BurnerBook, settings: BurnerHomeSettings): BurnerHome {
    val notMine = burnerNotMine(book)
    val own = book.addresses.filter { it.mine && it.kind == BurnerAddressKind.ID }
    val first = notMine == null && own.isEmpty()
    val (burned, live) = book.categories.partition { it.state == BurnerCategoryState.BURNED }
    return BurnerHome(
        indexer = burnerIndexerLine(facts, book),
        storageFull = facts.status is BurnerLoad.Read && facts.status.value.storageFull,
        inboxes = if (notMine != null) {
            BurnerSection.Failed(notMine.message)
        } else {
            BurnerSection.Rows(burnerInboxRows(book, facts.unread, settings))
        },
        create = if (first) facts.create else null,
        canAddInbox = notMine == null && !first,
        groups = book.unavailable[BurnerBookPart.GROUPS]?.let { BurnerSection.Failed(it.message) }
            ?: BurnerSection.Rows(burnerGroupRows(book, facts.unread, settings)),
        categories = book.unavailable[BurnerBookPart.CATEGORIES]?.let { BurnerSection.Failed(it.message) }
            ?: BurnerSection.Rows(live.map { burnerCategoryRow(it, facts, settings) }),
        burned = if (BurnerBookPart.CATEGORIES in book.unavailable) {
            listOf()
        } else {
            burned.map { burnerCategoryRow(it, facts, settings) }
        },
        logins = book.unavailable[BurnerBookPart.VAULT]?.let { failure ->
            when {
                // with no categories there are no logins to miss
                book.categories.isEmpty() -> null
                failure.code == BurnerFailure.CODE_NOT_CONSENTED ->
                    BurnerLogins(R.string.burner_logins_not_consented, "")
                else -> BurnerLogins(R.string.burner_logins_failed, failure.message)
            }
        },
    )
}

/**
 * Why none of the book's addresses is known to be the person's, null where
 * they are: whose each address is comes from the people, and without them
 * nothing is asked of the person.
 */
internal fun burnerNotMine(book: BurnerBook): BurnerFailure? =
    book.unavailable[BurnerBookPart.ADDRESSES] ?: book.unavailable[BurnerBookPart.PEOPLE]

/**
 * The person's inboxes: all of them together, their main one, the others,
 * their agents' that hold unread mail, and admin@ for Owners and Admins, who
 * alone see it in a team (Q-UI-5). Until the person has an address of their
 * own, admin@ stands alone (B2).
 *
 * Which of several is the main one the sdk does not say (AN-53): with one, it
 * is that one; with more, none is called it.
 */
internal fun burnerInboxRows(
    book: BurnerBook,
    unread: BurnerLoad<BurnerUnread>,
    settings: BurnerHomeSettings,
): List<BurnerInboxRow> {
    fun row(kind: BurnerInboxKind, address: BurnerAddress) = BurnerInboxRow(
        kind = kind,
        address = address.address,
        unread = burnerAddressCount(address.address, unread, settings),
        receives = address.known,
    )

    val mine = book.addresses.filter { it.mine }
    val own = mine.filter { it.kind == BurnerAddressKind.ID }
    val rows = mutableListOf<BurnerInboxRow>()
    if (own.isNotEmpty()) {
        rows.add(
            BurnerInboxRow(
                kind = BurnerInboxKind.ALL,
                address = "",
                unread = (unread as? BurnerLoad.Read)?.let { burnerCount(it.value.inboxes, it.value.complete, settings) },
                receives = true,
            ),
        )
    }
    own.mapTo(rows) { row(if (own.size == 1) BurnerInboxKind.MAIN else BurnerInboxKind.INBOX, it) }
    mine.filter { it.kind == BurnerAddressKind.AGENT }
        .map { row(BurnerInboxKind.AGENT, it) }
        .filterTo(rows) { it.unread?.some == true }
    val administers = book.people.any { it.me && it.ownerOrAdmin }
    book.addresses.filter { it.kind == BurnerAddressKind.ADMIN && (it.mine || administers) }
        .mapTo(rows) { row(BurnerInboxKind.ADMIN, it) }
    return rows
}

/**
 * The groups the person is in or manages, each with its people. People are
 * named by the part of their address before the @, since the sdk has no
 * names (AN-12): the person themselves first, then those with one address of
 * their own, the rest counted.
 */
internal fun burnerGroupRows(
    book: BurnerBook,
    unread: BurnerLoad<BurnerUnread>,
    settings: BurnerHomeSettings,
): List<BurnerGroupRow> {
    val kinds = book.addresses.associate { it.address to it.kind }
    val zone = burnerZone(book)
    // without the people no group is known to be the person's: all show
    val peopleKnown = BurnerBookPart.PEOPLE !in book.unavailable
    return book.groups
        .filter { group -> !peopleKnown || group.manages || group.members.any { it.me } }
        .map { group ->
            val you = group.members.any { it.me }
            val named = group.members.filter { !it.me }.mapNotNull { member ->
                member.addresses.singleOrNull { kinds[it] == BurnerAddressKind.ID }
                    ?.let { burnerShortAddress(it, zone) }
            }
            val names = named.take((settings.groupPeopleMaxCount - if (you) 1 else 0).coerceAtLeast(0))
            BurnerGroupRow(
                address = group.address,
                you = you,
                names = names,
                others = group.members.size - names.size - if (you) 1 else 0,
                unread = burnerAddressCount(group.address, unread, settings),
                receives = group.known,
            )
        }
}

/** A category's row: its sites, its address, what its logins hold and the codes live now. */
internal fun burnerCategoryRow(
    category: BurnerCategory,
    facts: BurnerFacts,
    settings: BurnerHomeSettings,
): BurnerCategoryRow {
    val sites = category.sites.filter { !it.burned }
    val names = sites.map { burnerSiteName(it) }.filter { it.isNotEmpty() }.distinct()
    val shown = names.take(settings.categorySiteMaxCount)
    val live = category.state == BurnerCategoryState.LIVE
    return BurnerCategoryRow(
        label = category.label,
        sites = shown,
        moreSites = names.size - shown.size,
        address = category.addresses.firstOrNull() ?: category.domain,
        siteCount = sites.size,
        hasPassword = sites.any { it.hasPassword },
        hasCode = sites.any { it.hasCode },
        hasNotes = sites.any { it.hasNotes },
        paused = category.state == BurnerCategoryState.PAUSED,
        // a burned address has no live code; a paused one's logins still work
        codes = if (live || category.state == BurnerCategoryState.PAUSED) {
            burnerCodeChips(category, sites, facts.codes, facts.nowMillis, settings)
        } else {
            listOf()
        },
        unread = (facts.unread as? BurnerLoad.Read)?.let {
            burnerCount(it.value.categories[category.label] ?: 0, it.value.complete, settings)
        },
    )
}

/** The codes live now that belong to [category], in the sdk's order. */
internal fun burnerCodeChips(
    category: BurnerCategory,
    sites: List<BurnerSite>,
    codes: List<BurnerCode>,
    nowMillis: Long,
    settings: BurnerHomeSettings,
): List<BurnerCodeChip> = codes
    .filter { burnerCodeEnd(it, settings) > nowMillis }
    .mapNotNull { code ->
        val site = sites.firstOrNull { it.entryId.isNotEmpty() && it.entryId == code.entryId }
        if (site == null && !burnerCategoryHolds(category, code.address)) {
            return@mapNotNull null
        }
        BurnerCodeChip(
            text = burnerCodeText(code.code),
            code = code.code,
            site = if (1 < sites.size && site != null) burnerSiteName(site) else "",
            startMillis = if (code.expiresMillis == 0L) 0 else code.timeMillis,
            endMillis = code.expiresMillis,
        )
    }
    .take(settings.categoryCodeMaxCount)

/** When a code stops being shown: its own end, or for a message's code a while after it came. */
internal fun burnerCodeEnd(code: BurnerCode, settings: BurnerHomeSettings): Long = when {
    0 < code.expiresMillis -> code.expiresMillis
    // a login's code with no end, or a code with no time: nothing says it is live
    code.fromLogin || code.timeMillis <= 0 -> 0
    else -> code.timeMillis + settings.mailCodeLiveMillis
}

/** When the codes are to be read again: as the first of those live now ends, null with none. */
internal fun burnerNextCodeEnd(codes: List<BurnerCode>, nowMillis: Long, settings: BurnerHomeSettings): Long? =
    codes.map { burnerCodeEnd(it, settings) }.filter { nowMillis < it }.minOrNull()

/** The line at the top of B1: whether an indexer receives the network's mail. */
internal fun burnerIndexerLine(facts: BurnerFacts, book: BurnerBook): BurnerIndexerLine {
    val status = (facts.status as? BurnerLoad.Read)?.value
    val coverageKnown = BurnerBookPart.COVERAGE !in book.unavailable
    val standing: Boolean? = when {
        status != null && status.mailIndexerKnown -> status.mailIndexer
        coverageKnown && book.coverage == BurnerCoverage.INDEXER -> true
        facts.status == BurnerLoad.Loading -> return BurnerIndexerLine.Loading
        coverageKnown -> false
        else -> null
    }
    return when (standing) {
        null -> BurnerIndexerLine.Unknown
        true -> {
            val listed = (facts.indexers as? BurnerLoad.Read)?.value.orEmpty()
            // the sdk lists this person's own first; the one that answers says the most
            val shown = listed.firstOrNull { it.state == BurnerIndexerState.ONLINE } ?: listed.firstOrNull()
            BurnerIndexerLine.Receives(
                state = shown?.state,
                name = shown?.name.orEmpty(),
                lastMailMillis = (facts.unread as? BurnerLoad.Read)?.value?.newestMillis ?: 0,
            )
        }
        false -> BurnerIndexerLine.None(
            receivesWhileOpen = book.coverage != BurnerCoverage.NONE,
            copy = book.coverageCopy,
            problem = status?.receiverProblem.orEmpty(),
            ask = when (book.people.firstOrNull { it.me }?.ownerOrAdmin) {
                true -> BurnerIndexerAsk.SET_UP
                false -> BurnerIndexerAsk.ASK_AN_ADMIN
                null -> BurnerIndexerAsk.NOTHING
            },
        )
    }
}

/**
 * A count as shown, null where it is not known: a count cut short is at least
 * what it says, so it carries a plus, and a 0 of a cut count says nothing.
 */
internal fun burnerCount(count: Int, complete: Boolean, settings: BurnerHomeSettings): BurnerCount? = when {
    settings.unreadMaxCount < count -> BurnerCount(settings.unreadMaxCount, more = true)
    complete -> BurnerCount(count, more = false)
    0 < count -> BurnerCount(count, more = true)
    else -> null
}

/** A count in the digits of [locale], with a plus where there are more. */
internal fun burnerCountText(count: BurnerCount, locale: Locale): String =
    NumberFormat.getIntegerInstance(locale).format(count.number) + if (count.more) "+" else ""

/** The unread mail of one address, null where the counts are not known. */
internal fun burnerAddressCount(
    address: String,
    unread: BurnerLoad<BurnerUnread>,
    settings: BurnerHomeSettings,
): BurnerCount? = (unread as? BurnerLoad.Read)?.let {
    burnerCount(it.value.addresses[address.lowercase()] ?: 0, it.value.complete, settings)
}

/**
 * The network's own domain, "" while it is not known: admin@'s, which sits
 * right under it (§15.8).
 */
internal fun burnerZone(book: BurnerBook): String =
    book.addresses.firstOrNull { it.kind == BurnerAddressKind.ADMIN }
        ?.let { burnerSuffixOf(it.address).removePrefix("@") }
        .orEmpty()

/** An address without the network's own domain, whole under any other. */
internal fun burnerShortAddress(address: String, zone: String): String =
    if (zone.isEmpty()) address else address.removeSuffix("@$zone")

/** A site's name: its title, or the host of its first address on the web. */
internal fun burnerSiteName(site: BurnerSite): String =
    site.title.trim().ifEmpty { site.urls.firstOrNull()?.let { burnerHostOf(it) }.orEmpty() }

private fun burnerHostOf(url: String): String =
    url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        .substringAfterLast('@').substringBefore(':').removePrefix("www.")

/** Whether [address] is one of [category]'s: under its domain, or under its label, which no other category takes. */
internal fun burnerCategoryHolds(category: BurnerCategory, address: String): Boolean {
    val domain = burnerSuffixOf(address).removePrefix("@").lowercase()
    if (domain.isEmpty()) {
        return false
    }
    return domain == category.domain.lowercase() || domain.startsWith("${category.label.lowercase()}.")
}

/** A code as a person reads it: digits in groups of three or four, anything else as it is. */
internal fun burnerCodeText(code: String): String {
    if (!code.all { it in '0'..'9' }) {
        return code
    }
    return when (code.length) {
        6 -> "${code.take(3)} ${code.drop(3)}"
        7, 8 -> "${code.take(code.length - 4)} ${code.drop(code.length - 4)}"
        else -> code
    }
}
