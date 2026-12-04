package com.bringyour.network.ui.burner

import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Burner's home as data (B1, B2): the body for every state of the host and of
 * the sdk's answers, the inboxes, groups and categories, the unread counts,
 * the live codes and the indexer's line. What the sdk did not say never shows
 * as 0, as nothing, or as the person's.
 */
class BurnerPresentationTest {

    private val settings = BurnerHomeSettings.default()
    private val now = 1_796_083_200_000L

    private val admin = BurnerAddress("admin@net.example", BurnerAddressKind.ADMIN, known = true, mine = true)
    private val sam = BurnerAddress("sam@net.example", BurnerAddressKind.ID, known = true, mine = true)
    private val dana = BurnerAddress("dana@net.example", BurnerAddressKind.ID, known = true, mine = false)
    private val owner = BurnerPerson("01", "owner", me = true)

    private fun site(
        id: String,
        title: String = "shop.example",
        urls: List<String> = listOf(),
        password: Boolean = false,
        notes: Boolean = false,
        code: Boolean = false,
        burned: Boolean = false,
    ) = BurnerSite(id, "", title, urls, hasPassword = password, hasNotes = notes, hasCode = code, burned = burned)

    private fun category(
        label: String,
        sites: List<BurnerSite> = listOf(),
        state: BurnerCategoryState = BurnerCategoryState.LIVE,
        addresses: List<String> = listOf("shop@$label.net.example"),
        domain: String = "$label.net.example",
    ) = BurnerCategory(label, domain, addresses, state, sites)

    private fun book(
        addresses: List<BurnerAddress> = listOf(admin, sam, dana),
        groups: List<BurnerGroup> = listOf(),
        categories: List<BurnerCategory> = listOf(),
        people: List<BurnerPerson> = listOf(owner, BurnerPerson("02", "member", me = false)),
        coverage: BurnerCoverage = BurnerCoverage.FOREGROUND_ONLY,
        copy: String = "the sdk's words",
        unavailable: Map<BurnerBookPart, BurnerFailure> = mapOf(),
    ) = BurnerBook(coverage, copy, addresses, groups, categories, people, unavailable)

    private fun unread(
        addresses: Map<String, Int> = mapOf(),
        categories: Map<String, Int> = mapOf(),
        inboxes: Int = 0,
        complete: Boolean = true,
        newestMillis: Long = 0,
    ) = BurnerLoad.Read(BurnerUnread(addresses, categories, inboxes, complete, newestMillis))

    private fun status(
        indexer: Boolean = false,
        known: Boolean = true,
        enabled: Boolean = true,
        full: Boolean = false,
        problem: String = "",
    ) = BurnerLoad.Read(BurnerMailStatus(enabled, full, problem, indexer, known))

    private fun facts(
        book: BurnerBook? = book(),
        host: SidecarHostState = SidecarHostState.Online,
        open: Boolean = true,
        failure: BurnerFailure? = null,
        waits: Boolean = false,
        unread: BurnerLoad<BurnerUnread> = BurnerLoad.Loading,
        status: BurnerLoad<BurnerMailStatus> = status(),
        indexers: BurnerLoad<List<BurnerIndexer>> = BurnerLoad.Read(listOf()),
        codes: List<BurnerCode> = listOf(),
        create: BurnerAddressForm = BurnerAddressForm(),
    ) = BurnerFacts(host, open, book, failure, waits, unread, status, indexers, codes, now, create)

    private fun body(facts: BurnerFacts) = burnerBody(facts, settings)

    private fun home(facts: BurnerFacts) = (body(facts) as BurnerBody.Home).home

    private fun <T> rows(section: BurnerSection<T>) = (section as BurnerSection.Rows<T>).rows

    private fun inboxes(book: BurnerBook, unread: BurnerLoad<BurnerUnread> = BurnerLoad.Loading) =
        burnerInboxRows(book, unread, settings)

    // ---- the body

    @Test
    fun aHostThatCannotRunSaysWhyInPlaceOfTheHome() {
        for (state in listOf(
            SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Locked,
            SidecarHostState.Unenrolled(""), SidecarHostState.Unenrolled("keystore_lost"),
            SidecarHostState.Revoked, SidecarHostState.Unavailable("not_preview", "why"),
        )) {
            // even over a book still held
            assertEquals("$state", BurnerBody.Host(sidecarStateWords(state)), body(facts(host = state)))
            assertEquals("$state", BurnerBody.Host(sidecarStateWords(state)), body(facts(book = null, host = state, open = false)))
        }
    }

    @Test
    fun aBackgroundKeepsTheHomeWithTheHostsWordsAboveIt() {
        for (state in listOf(SidecarHostState.Paused, SidecarHostState.Starting, SidecarHostState.Offline(""))) {
            val facts = facts(host = state, open = false)
            assertTrue("$state", body(facts) is BurnerBody.Home)
            assertEquals("$state", BurnerBanner.Host(sidecarStateWords(state)), burnerBanner(facts, body(facts)))
            // with nothing held yet, the host's words alone
            assertEquals("$state", BurnerBody.Host(sidecarStateWords(state)), body(facts(book = null, host = state, open = false)))
        }
        // back, and opening
        assertEquals(BurnerBody.Loading, body(facts(book = null, open = false)))
        assertNull(burnerBanner(facts(), body(facts())))
    }

    @Test
    fun aBookThatWasNeverReadIsLoadingThenItsFailureNeverAnEmptyHome() {
        assertEquals(BurnerBody.Loading, body(facts(book = null)))
        assertEquals(
            BurnerBody.Failed("the sidecar closed"),
            body(facts(book = null, failure = BurnerFailure("error", "the sidecar closed"))),
        )
        // the sdk's mail attaches a moment after the Sidecar opens
        val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")
        assertEquals(BurnerBody.Loading, body(facts(book = null, failure = noMail, waits = true)))
        assertEquals(BurnerBody.NotReady, body(facts(book = null, failure = noMail, waits = false)))
    }

    @Test
    fun aFailedReadKeepsTheLastBookAndSaysItIsStale() {
        val facts = facts(failure = BurnerFailure("MAIL_UNAVAILABLE", "the sdk's words"))
        assertTrue(body(facts) is BurnerBody.Home)
        assertEquals(BurnerBanner.Stale("the sdk's words"), burnerBanner(facts, body(facts)))
        // no line over a body that says it itself
        val loading = facts(book = null)
        assertNull(burnerBanner(loading, body(loading)))
    }

    @Test
    fun mailThatIsOffIsSaidSoNeverAnEmptyHomeThatAsksForAnAddress() {
        // the network has no mail config to list addresses from
        val none = book(
            addresses = listOf(),
            people = listOf(),
            unavailable = mapOf(
                BurnerBookPart.ADDRESSES to BurnerFailure(BurnerFailure.CODE_NO_MAILBOX, "mail: the network has no mailcfg"),
            ),
        )
        assertEquals(BurnerBody.MailOff("mail: the network has no mailcfg"), body(facts(book = none)))
        // whatever the status says, and before it says anything
        assertEquals(BurnerBody.MailOff("mail: the network has no mailcfg"), body(facts(book = none, status = BurnerLoad.Loading)))

        // no address at all: the status says whether mail is off, and until
        // it does nobody is asked for one
        val empty = book(addresses = listOf())
        assertEquals(BurnerBody.Loading, body(facts(book = empty, status = BurnerLoad.Loading)))
        assertEquals(BurnerBody.MailOff(""), body(facts(book = empty, status = status(enabled = false))))
        assertNotNull(home(facts(book = empty, status = status(enabled = true))).create)
        // a status that could not be read does not turn mail off
        assertTrue(body(facts(book = empty, status = BurnerLoad.Failed(BurnerFailure("", "")))) is BurnerBody.Home)

        // offline, a status can be a word from before the first answer: with
        // addresses there, mail is on
        assertTrue(body(facts(status = status(enabled = false))) is BurnerBody.Home)
        // another refusal of the addresses is no word on mail
        val unreadable = book(
            addresses = listOf(),
            unavailable = mapOf(BurnerBookPart.ADDRESSES to BurnerFailure("MAIL_UNAVAILABLE", "not synced")),
        )
        assertEquals(BurnerSection.Failed("not synced"), home(facts(book = unreadable)).inboxes)
        assertNull(home(facts(book = unreadable)).create)
    }

    // ---- the inboxes, B1 and B2

    @Test
    fun theInboxesAreAllOfThemTheMainOneAndAdmin() {
        val shown = inboxes(book(), unread(mapOf("sam@net.example" to 5, "admin@net.example" to 1), inboxes = 6))
        assertEquals(
            listOf(BurnerInboxKind.ALL, BurnerInboxKind.MAIN, BurnerInboxKind.ADMIN),
            shown.map { it.kind },
        )
        assertEquals(listOf("", "sam@net.example", "admin@net.example"), shown.map { it.address })
        assertEquals(listOf(6, 5, 1), shown.map { it.unread?.number })
        // another member's address is not the person's inbox
        assertFalse(shown.any { it.address == "dana@net.example" })
    }

    @Test
    fun withSeveralOfTheirOwnNoneIsCalledMain() {
        // the sdk does not say which is (AN-53), and its order is alphabetical
        val receipts = BurnerAddress("receipts@net.example", BurnerAddressKind.ID, known = true, mine = true)
        val shown = inboxes(book(addresses = listOf(admin, dana, receipts, sam)))
        assertEquals(
            listOf(BurnerInboxKind.ALL, BurnerInboxKind.INBOX, BurnerInboxKind.INBOX, BurnerInboxKind.ADMIN),
            shown.map { it.kind },
        )
        assertEquals(listOf("", "receipts@net.example", "sam@net.example", "admin@net.example"), shown.map { it.address })
    }

    @Test
    fun beforeAnAddressOfTheirOwnAdminStandsAloneAndTheCardAsks() {
        val form = BurnerAddressForm(text = "sam")
        val first = home(facts(book = book(addresses = listOf(admin, dana)), create = form))
        assertEquals(listOf(BurnerInboxKind.ADMIN), rows(first.inboxes).map { it.kind })
        assertEquals(form, first.create)
        assertFalse(first.canAddInbox)
        // with one, the card is gone and an inbox can be added
        val second = home(facts(create = form))
        assertNull(second.create)
        assertTrue(second.canAddInbox)
        // admin@ can be written from before then
        assertTrue(first.canWrite && first.showsAdmin)
        assertTrue(second.canWrite && second.showsAdmin)
    }

    @Test
    fun aMemberWhoDoesNotSeeAdminIsNotToldOfItAndWritesOnceTheyHaveAnAddress() {
        val member = listOf(BurnerPerson("01", "member", me = true))
        val teamAdmin = admin.copy(mine = false)
        val first = home(facts(book = book(addresses = listOf(teamAdmin), people = member)))
        assertNotNull(first.create)
        assertFalse(first.canWrite || first.showsAdmin)
        val second = home(facts(book = book(addresses = listOf(teamAdmin, sam), people = member)))
        assertTrue(second.canWrite)
        assertFalse(second.showsAdmin)
        // inboxes that could not be told offer nothing to write from
        val blind = book(unavailable = mapOf(BurnerBookPart.PEOPLE to BurnerFailure("", "")))
        assertFalse(home(facts(book = blind)).canWrite)
    }

    @Test
    fun adminShowsToOwnersAndAdminsAlone() {
        // in a team admin@ is a group's inbox, so it is nobody's own (§15.8)
        val teamAdmin = admin.copy(mine = false)
        fun shows(role: String) = inboxes(book(addresses = listOf(teamAdmin, sam), people = listOf(BurnerPerson("01", role, me = true))))
            .any { it.kind == BurnerInboxKind.ADMIN }
        assertTrue(shows("owner"))
        assertTrue(shows("admin"))
        for (role in listOf("network_admin", "it_admin", "billing_admin", "auditor", "member", "unknown", "")) {
            assertFalse(role, shows(role))
        }
        // another person's role does not show it
        val others = listOf(BurnerPerson("01", "member", me = true), BurnerPerson("02", "owner", me = false))
        assertFalse(inboxes(book(addresses = listOf(teamAdmin, sam), people = others)).any { it.kind == BurnerInboxKind.ADMIN })
        // in a personal network it delivers to the owner's own mailbox
        assertTrue(inboxes(book(people = listOf())).any { it.kind == BurnerInboxKind.ADMIN })
    }

    @Test
    fun anAgentsAddressShowsOnlyWhileItHoldsUnreadMail() {
        val bot = BurnerAddress("build-bot@net.example", BurnerAddressKind.AGENT, known = true, mine = true)
        val with = book(addresses = listOf(admin, bot, sam))
        assertFalse(inboxes(with).any { it.kind == BurnerInboxKind.AGENT })
        assertFalse(inboxes(with, unread(inboxes = 0)).any { it.kind == BurnerInboxKind.AGENT })
        val shown = inboxes(with, unread(mapOf("build-bot@net.example" to 2), inboxes = 2))
        assertEquals(
            listOf(BurnerInboxKind.ALL, BurnerInboxKind.MAIN, BurnerInboxKind.AGENT, BurnerInboxKind.ADMIN),
            shown.map { it.kind },
        )
        // an agent's address is no address of the person's own
        assertNotNull(home(facts(book = book(addresses = listOf(admin, bot)))).create)
    }

    @Test
    fun anAddressNoReceiverTakesSaysSo() {
        val deaf = sam.copy(known = false)
        assertFalse(inboxes(book(addresses = listOf(admin, deaf)))[1].receives)
        assertTrue(inboxes(book())[1].receives)
    }

    @Test
    fun withoutThePeopleNothingIsKnownToBeThePersonsAndNothingIsAsked() {
        val blind = book(unavailable = mapOf(BurnerBookPart.PEOPLE to BurnerFailure("MAIL_UNAVAILABLE", "no verified state")))
        val shown = home(facts(book = blind))
        assertEquals(BurnerSection.Failed("no verified state"), shown.inboxes)
        assertNull(shown.create)
        assertFalse(shown.canAddInbox)
        // the rest of the home still shows
        assertTrue(shown.categories is BurnerSection.Rows)
    }

    // ---- the groups

    private fun group(vararg members: BurnerMember, manages: Boolean = false, address: String = "family@net.example") =
        BurnerGroup(address, address.substringBefore('@'), known = true, manages = manages, members = members.toList())

    private val me = BurnerMember("01", me = true, listOf("admin@net.example", "sam@net.example"))
    private val danaMember = BurnerMember("02", me = false, listOf("dana@net.example"))

    private fun groups(book: BurnerBook, unread: BurnerLoad<BurnerUnread> = BurnerLoad.Loading) =
        burnerGroupRows(book, unread, settings)

    @Test
    fun aGroupNamesItsPeopleByTheirAddressThePersonFirst() {
        val row = groups(book(groups = listOf(group(danaMember, me))), unread(mapOf("family@net.example" to 2))).single()
        assertTrue(row.you)
        assertEquals(listOf("dana"), row.names)
        assertEquals(0, row.others)
        assertEquals(2, row.unread?.number)
    }

    @Test
    fun aPersonWithNoOneAddressOfTheirOwnIsCountedNeverNamedByAnother() {
        // an agent's address, two of their own, admin@ alone, none at all
        val addresses = listOf(
            admin, sam, dana,
            BurnerAddress("bot@net.example", BurnerAddressKind.AGENT, known = true, mine = false),
            BurnerAddress("priya@net.example", BurnerAddressKind.ID, known = true, mine = false),
            BurnerAddress("orders@net.example", BurnerAddressKind.ID, known = true, mine = false),
        )
        val row = groups(
            book(
                addresses = addresses,
                groups = listOf(
                    group(
                        me,
                        BurnerMember("03", me = false, listOf("bot@net.example")),
                        BurnerMember("04", me = false, listOf("orders@net.example", "priya@net.example")),
                        BurnerMember("05", me = false, listOf("admin@net.example")),
                        BurnerMember("06", me = false, listOf()),
                        // named by their own address, whatever agents they have
                        BurnerMember("02", me = false, listOf("bot@net.example", "dana@net.example")),
                    ),
                ),
            ),
        ).single()
        assertEquals(listOf("dana"), row.names)
        assertEquals(4, row.others)
    }

    @Test
    fun onlySoManyPeopleAreNamed() {
        val people = (1..5).map { "p$it@net.example" }
        val row = groups(
            book(
                addresses = listOf(admin, sam) + people.map { BurnerAddress(it, BurnerAddressKind.ID, known = true, mine = false) },
                groups = listOf(group(me, *people.mapIndexed { i, it -> BurnerMember("1$i", me = false, listOf(it)) }.toTypedArray())),
            ),
        ).single()
        // the person and two more, of the three that fit
        assertEquals(3, settings.groupPeopleMaxCount)
        assertEquals(listOf("p1", "p2"), row.names)
        assertEquals(3, row.others)
    }

    @Test
    fun anAddressUnderAnotherDomainIsNamedWhole() {
        val scoped = BurnerAddress("bo@ops.net.example", BurnerAddressKind.ID, known = true, mine = false)
        val row = groups(book(addresses = listOf(admin, sam, scoped), groups = listOf(group(me, BurnerMember("07", me = false, listOf("bo@ops.net.example")))))).single()
        assertEquals(listOf("bo@ops.net.example"), row.names)
        // with no admin@ to tell the network's domain, every name is whole
        assertEquals("", burnerZone(book(addresses = listOf(sam))))
        assertEquals("dana@net.example", burnerShortAddress("dana@net.example", ""))
        assertEquals("net.example", burnerZone(book()))
    }

    @Test
    fun aGroupThePersonIsNotInShowsOnlyToWhoeverManagesIt() {
        val theirs = group(danaMember, address = "band@net.example")
        val managed = group(danaMember, manages = true, address = "help@net.example")
        assertEquals(
            listOf("family@net.example", "help@net.example"),
            groups(book(groups = listOf(group(me, danaMember), theirs, managed))).map { it.address },
        )
        // without the people nobody is known to be the person: all show,
        // their people counted alone
        val blind = book(
            groups = listOf(group(BurnerMember("01", me = false, listOf()), BurnerMember("02", me = false, listOf()))),
            people = listOf(),
            unavailable = mapOf(BurnerBookPart.PEOPLE to BurnerFailure("", "")),
        )
        val row = groups(blind).single()
        assertFalse(row.you)
        assertEquals(listOf<String>(), row.names)
        assertEquals(2, row.others)
    }

    @Test
    fun groupsThatCouldNotBeReadSayWhyInTheirPlace() {
        val failed = book(unavailable = mapOf(BurnerBookPart.GROUPS to BurnerFailure("MAIL_REFUSED", "why")))
        assertEquals(BurnerSection.Failed("why"), home(facts(book = failed)).groups)
    }

    // ---- the categories

    private fun row(category: BurnerCategory, facts: BurnerFacts = facts()) = burnerCategoryRow(category, facts, settings)

    @Test
    fun aCategoryShowsItsSitesItsAddressAndWhatItHolds() {
        val shown = row(
            category("otter-4821", listOf(site("21", password = true, notes = true, code = true))),
            facts(unread = unread(categories = mapOf("otter-4821" to 2))),
        )
        assertEquals(listOf("shop.example"), shown.sites)
        assertEquals(0, shown.moreSites)
        assertEquals("shop@otter-4821.net.example", shown.address)
        assertEquals(1, shown.siteCount)
        assertTrue(shown.hasPassword && shown.hasNotes && shown.hasCode)
        assertFalse(shown.paused)
        assertEquals(2, shown.unread?.number)
    }

    @Test
    fun manySitesAreNamedInPartAndCountedWhole() {
        val shown = row(
            category("maple-5512", (1..5).map { site("$it", title = "s$it.example", password = it == 5) }),
        )
        assertEquals(listOf("s1.example", "s2.example"), shown.sites)
        assertEquals(3, shown.moreSites)
        assertEquals(5, shown.siteCount)
        // any one of them holds it
        assertTrue(shown.hasPassword)
        assertFalse(shown.hasNotes || shown.hasCode)
        // two logins for one site are one name and two logins
        val twice = row(category("ember-2508", listOf(site("1"), site("2"))))
        assertEquals(listOf("shop.example"), twice.sites)
        assertEquals(2, twice.siteCount)
    }

    @Test
    fun aSiteWithNoTitleIsNamedByItsAddressOnTheWeb() {
        assertEquals("shop.example", burnerSiteName(site("1", title = " ", urls = listOf("https://www.shop.example/login?x=1"))))
        assertEquals("shop.example", burnerSiteName(site("1", title = "", urls = listOf("https://user:pass@shop.example:8443/a"))))
        assertEquals("", burnerSiteName(site("1", title = "")))
        // a category with no login that says anything is its label, with the domain below
        val bare = row(category("heron-0937", addresses = listOf()))
        assertEquals(listOf<String>(), bare.sites)
        assertEquals("heron-0937", bare.label)
        assertEquals("heron-0937.net.example", bare.address)
    }

    @Test
    fun burnedCategoriesAreApartAndAPausedOneIsMarked() {
        val shown = home(
            facts(
                book = book(
                    categories = listOf(
                        category("otter-4821", listOf(site("1"))),
                        category("heron-0937", state = BurnerCategoryState.PAUSED),
                        category("cedar-3317", listOf(site("3", burned = true, password = true)), state = BurnerCategoryState.BURNED),
                        category("ember-2508", state = BurnerCategoryState.UNKNOWN),
                    ),
                ),
            ),
        )
        assertEquals(listOf("otter-4821", "heron-0937", "ember-2508"), rows(shown.categories).map { it.label })
        assertEquals(listOf(false, true, false), rows(shown.categories).map { it.paused })
        assertEquals(listOf("cedar-3317"), shown.burned.map { it.label })
        // what a burned login held is gone with it
        assertFalse(shown.burned.single().hasPassword)
        // categories that could not be read show no burned ones either
        val failed = home(
            facts(
                book = book(
                    categories = listOf(category("cedar-3317", state = BurnerCategoryState.BURNED)),
                    unavailable = mapOf(BurnerBookPart.CATEGORIES to BurnerFailure("", "why")),
                ),
            ),
        )
        assertEquals(BurnerSection.Failed("why"), failed.categories)
        assertEquals(listOf<BurnerCategoryRow>(), failed.burned)
    }

    @Test
    fun loginsThisDeviceMayNotReadAreSaidSoOverTheCategories() {
        fun logins(code: String, categories: List<BurnerCategory> = listOf(category("otter-4821"))) = home(
            facts(book = book(categories = categories, unavailable = mapOf(BurnerBookPart.VAULT to BurnerFailure(code, "the sdk's words")))),
        ).logins
        assertEquals(BurnerLogins(R.string.burner_logins_not_consented, ""), logins(BurnerFailure.CODE_NOT_CONSENTED))
        assertEquals(BurnerLogins(R.string.burner_logins_failed, "the sdk's words"), logins("MAIL_UNAVAILABLE"))
        // with no category there are no logins to miss
        assertNull(logins(BurnerFailure.CODE_NOT_CONSENTED, listOf()))
        assertNull(home(facts()).logins)
    }

    // ---- the counts

    @Test
    fun aCountIsWhatTheSdkCountedAndNothingWhereItDidNot() {
        assertEquals(BurnerCount(5, more = false), burnerCount(5, complete = true, settings))
        // a whole count of none is a fact
        assertEquals(BurnerCount(0, more = false), burnerCount(0, complete = true, settings))
        // a count cut short is at least what it says, and its 0 says nothing
        assertEquals(BurnerCount(5, more = true), burnerCount(5, complete = false, settings))
        assertNull(burnerCount(0, complete = false, settings))
        assertEquals(BurnerCount(999, more = false), burnerCount(999, complete = true, settings))
        assertEquals(BurnerCount(999, more = true), burnerCount(1_000, complete = true, settings))
        assertEquals(BurnerCount(999, more = true), burnerCount(1_000, complete = false, settings))
        assertTrue(BurnerCount(1, more = false).some)
        assertFalse(BurnerCount(0, more = false).some)
    }

    @Test
    fun aCountIsWrittenInTheReadersDigits() {
        assertEquals("5", burnerCountText(BurnerCount(5, more = false), Locale.ENGLISH))
        assertEquals("999+", burnerCountText(BurnerCount(999, more = true), Locale.ENGLISH))
        assertEquals("5", burnerCountText(BurnerCount(5, more = false), Locale.forLanguageTag("de")))
        assertEquals("\u096B+", burnerCountText(BurnerCount(5, more = true), Locale.forLanguageTag("hi-u-nu-deva")))
    }

    @Test
    fun countsNotReadYetOrNotReadableShowNothing() {
        for (unread in listOf(BurnerLoad.Loading, BurnerLoad.Failed(BurnerFailure("MAIL_NO_MAILBOX", "")))) {
            assertEquals(listOf(null, null, null), inboxes(book(), unread).map { it.unread })
            assertNull(groups(book(groups = listOf(group(me))), unread).single().unread)
            assertNull(row(category("otter-4821"), facts(unread = unread)).unread)
        }
        // counted, and not listed: none unread
        assertEquals(listOf(0, 0, 0), inboxes(book(), unread()).map { it.unread?.number })
        // an address is matched whatever its case
        val spelled = book(addresses = listOf(admin, sam.copy(address = "Sam@net.example")))
        assertEquals(3, inboxes(spelled, unread(mapOf("sam@net.example" to 3)))[1].unread?.number)
    }

    // ---- the codes

    private fun loginCode(entryId: String, expiresIn: Long = 20_000, code: String = "418207", address: String = "") =
        BurnerCode(code, fromLogin = true, entryId = entryId, address = address, timeMillis = now + expiresIn - 30_000, expiresMillis = now + expiresIn)

    private fun mailCode(address: String, age: Long = 60_000, code: String = "092551") =
        BurnerCode(code, fromLogin = false, entryId = "", address = address, timeMillis = now - age, expiresMillis = 0)

    private fun chips(codes: List<BurnerCode>, category: BurnerCategory = category("otter-4821", listOf(site("21")))) =
        row(category, facts(codes = codes)).codes

    @Test
    fun aCategoryShowsItsLoginsCodeWithItsTimeAndItsMailsCode() {
        val shown = chips(listOf(mailCode("shop@otter-4821.net.example"), loginCode("21")))
        assertEquals(
            listOf(
                BurnerCodeChip(text = "092 551", code = "092551", site = "", startMillis = 0, endMillis = 0),
                BurnerCodeChip(text = "418 207", code = "418207", site = "", startMillis = now - 10_000, endMillis = now + 20_000),
            ),
            shown,
        )
    }

    @Test
    fun anotherCategorysCodesAndThePersonsOwnInboxesCodesAreNotIts() {
        assertEquals(
            listOf<BurnerCodeChip>(),
            chips(
                listOf(
                    loginCode("22"),
                    mailCode("bank@heron-0937.net.example"),
                    mailCode("sam@net.example"),
                    mailCode("shop@otter-48210.net.example"),
                    mailCode("otter-4821.net.example"),
                    mailCode(""),
                ),
            ),
        )
        // any name at the label is the category's, whatever its case
        assertEquals(1, chips(listOf(mailCode("Orders@Otter-4821.net.example"))).size)
        // and under a label alone where the domain is not known
        assertEquals(1, chips(listOf(mailCode("shop@otter-4821.net.example")), category("otter-4821", domain = "")).size)
    }

    @Test
    fun aCodePastItsEndIsNotShownAndOneWithNoTimeNeverIs() {
        assertEquals(0, chips(listOf(loginCode("21", expiresIn = 0))).size)
        assertEquals(1, chips(listOf(loginCode("21", expiresIn = 1))).size)
        // a message's code is live for a while after it came
        assertEquals(1, chips(listOf(mailCode("shop@otter-4821.net.example", age = settings.mailCodeLiveMillis - 1))).size)
        assertEquals(0, chips(listOf(mailCode("shop@otter-4821.net.example", age = settings.mailCodeLiveMillis))).size)
        // nothing says these are live
        val noEnd = loginCode("21").copy(expiresMillis = 0)
        val noTime = mailCode("shop@otter-4821.net.example").copy(timeMillis = 0)
        assertEquals(0, chips(listOf(noEnd, noTime)).size)
    }

    @Test
    fun withSeveralSitesACodeNamesItsOwnAndOnlySoManyShow() {
        val two = category("otter-4821", listOf(site("21", title = "a.example"), site("22", title = "b.example")))
        val shown = chips(listOf(loginCode("22"), mailCode("shop@otter-4821.net.example")), two)
        // a message's code says no site
        assertEquals(listOf("b.example", ""), shown.map { it.site })
        val many = (1..5).map { loginCode("21", code = "00000$it") }
        assertEquals(settings.categoryCodeMaxCount, chips(many).size)
    }

    @Test
    fun aBurnedCategoryShowsNoCodeAndAPausedOneStillDoes() {
        val code = listOf(loginCode("21"))
        assertEquals(0, chips(code, category("otter-4821", listOf(site("21")), state = BurnerCategoryState.BURNED)).size)
        assertEquals(0, chips(code, category("otter-4821", listOf(site("21")), state = BurnerCategoryState.UNKNOWN)).size)
        assertEquals(1, chips(code, category("otter-4821", listOf(site("21")), state = BurnerCategoryState.PAUSED)).size)
    }

    @Test
    fun theCodesAreReadAgainAsTheFirstLiveOneEnds() {
        assertNull(burnerNextCodeEnd(listOf(), now, settings))
        assertNull(burnerNextCodeEnd(listOf(loginCode("21", expiresIn = 0)), now, settings))
        assertEquals(
            now + 5_000,
            burnerNextCodeEnd(
                listOf(loginCode("21", expiresIn = 20_000), loginCode("22", expiresIn = 5_000), mailCode("a@b", age = 0)),
                now,
                settings,
            ),
        )
        assertEquals(
            now + settings.mailCodeLiveMillis - 60_000,
            burnerNextCodeEnd(listOf(mailCode("a@b", age = 60_000)), now, settings),
        )
    }

    @Test
    fun aCodeReadsInGroupsOfDigits() {
        assertEquals("418 207", burnerCodeText("418207"))
        assertEquals("418 2073", burnerCodeText("4182073"))
        assertEquals("4182 0731", burnerCodeText("41820731"))
        assertEquals("4182", burnerCodeText("4182"))
        assertEquals("G-418207", burnerCodeText("G-418207"))
        // another script's digits are left as they came
        assertEquals("٤١٨٢٠٧", burnerCodeText("٤١٨٢٠٧"))
    }

    // ---- the indexer's line

    private fun line(facts: BurnerFacts) = home(facts).indexer

    @Test
    fun anIndexerThatReceivesSaysHowItIsAndWhenMailLastCame() {
        val online = BurnerIndexer("nas", BurnerIndexerState.ONLINE)
        assertEquals(
            BurnerIndexerLine.Receives(BurnerIndexerState.ONLINE, "nas", lastMailMillis = 7),
            line(facts(status = status(indexer = true), indexers = BurnerLoad.Read(listOf(online)), unread = unread(newestMillis = 7))),
        )
        // the one that answers says the most, the first of them
        val away = BurnerIndexer("laptop", BurnerIndexerState.UNREACHABLE)
        assertEquals(
            BurnerIndexerLine.Receives(BurnerIndexerState.ONLINE, "nas", 0),
            line(facts(status = status(indexer = true), indexers = BurnerLoad.Read(listOf(away, online)))),
        )
        assertEquals(
            BurnerIndexerLine.Receives(BurnerIndexerState.UNREACHABLE, "laptop", 0),
            line(facts(status = status(indexer = true), indexers = BurnerLoad.Read(listOf(away)))),
        )
        // none listed, or the list not read: one is set up, and no more is said
        for (indexers in listOf(BurnerLoad.Read(listOf<BurnerIndexer>()), BurnerLoad.Loading, BurnerLoad.Failed(BurnerFailure("", "")))) {
            assertEquals(
                BurnerIndexerLine.Receives(state = null, name = "", lastMailMillis = 0),
                line(facts(status = status(indexer = true), indexers = indexers)),
            )
        }
    }

    @Test
    fun noIndexerSaysWhatThatMeansInTheSdksWordsAndWhoMaySetOneUp() {
        assertEquals(
            BurnerIndexerLine.None(receivesWhileOpen = true, copy = "the sdk's words", problem = "", ask = BurnerIndexerAsk.SET_UP),
            line(facts()),
        )
        assertEquals(
            BurnerIndexerLine.None(receivesWhileOpen = false, copy = "the sdk's words", problem = "no grant", ask = BurnerIndexerAsk.SET_UP),
            line(facts(book = book(coverage = BurnerCoverage.NONE), status = status(problem = "no grant"))),
        )
        // Q-UI-8: Owners and Admins set one up, others ask
        fun ask(people: List<BurnerPerson>) = (line(facts(book = book(people = people))) as BurnerIndexerLine.None).ask
        assertEquals(BurnerIndexerAsk.SET_UP, ask(listOf(BurnerPerson("01", "admin", me = true))))
        assertEquals(BurnerIndexerAsk.ASK_AN_ADMIN, ask(listOf(BurnerPerson("01", "it_admin", me = true), BurnerPerson("02", "owner", me = false))))
        // a role that is not known offers nothing
        assertEquals(BurnerIndexerAsk.NOTHING, ask(listOf()))
    }

    @Test
    fun theLineWaitsForTheStatusAndGuessesNothing() {
        assertEquals(BurnerIndexerLine.Loading, line(facts(status = BurnerLoad.Loading)))
        // the book alone says one receives
        assertTrue(line(facts(book = book(coverage = BurnerCoverage.INDEXER), status = BurnerLoad.Loading)) is BurnerIndexerLine.Receives)
        // a status that cannot tell leaves it to the coverage
        assertTrue(line(facts(status = status(known = false))) is BurnerIndexerLine.None)
        assertTrue(line(facts(book = book(coverage = BurnerCoverage.INDEXER), status = status(known = false))) is BurnerIndexerLine.Receives)
        // neither can tell: nothing is claimed, not even that there is none
        val blind = book(unavailable = mapOf(BurnerBookPart.COVERAGE to BurnerFailure("", "")))
        assertEquals(BurnerIndexerLine.Unknown, line(facts(book = blind, status = status(known = false))))
        assertEquals(BurnerIndexerLine.Unknown, line(facts(book = blind, status = BurnerLoad.Failed(BurnerFailure("", "")))))
        // the status knows, whatever the coverage
        assertTrue(line(facts(book = blind, status = status(indexer = true))) is BurnerIndexerLine.Receives)
        assertTrue(line(facts(book = blind, status = status(indexer = false))) is BurnerIndexerLine.None)
    }

    @Test
    fun fullStorageIsSaidOnlyWhereTheStatusSaysSo() {
        assertTrue(home(facts(status = status(full = true))).storageFull)
        assertFalse(home(facts()).storageFull)
        assertFalse(home(facts(status = BurnerLoad.Loading)).storageFull)
    }
}
