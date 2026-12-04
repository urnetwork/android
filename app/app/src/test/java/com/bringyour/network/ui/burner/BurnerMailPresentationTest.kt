package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarHostState
import java.math.BigDecimal
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The lists of mail as data (B3, B4, B20): the body for every state of the
 * host and of the sdk's answers, a list's name, its chips and its rows, what
 * a change does to it, and how it is read again. What the sdk did not say
 * never shows as 0 or as nothing.
 */
class BurnerMailPresentationTest {

    private val settings = BurnerMailSettings.default()
    private val zone: ZoneId = ZoneId.of("America/Chicago")

    // a Thursday, mid afternoon
    private val now = ZonedDateTime.of(2026, 12, 3, 15, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12) =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun mail(
        id: String,
        time: Long = now,
        address: String = "sam@net.example",
        from: String = "Dana <dana@sender.example>",
        seen: Boolean = false,
        flagged: Boolean = false,
        trash: Boolean = false,
        archived: Boolean = false,
        sent: Boolean = false,
        spamReason: BurnerSpamReason? = null,
        score: Int = 0,
        verdict: BurnerVerdict = BurnerVerdict.NONE,
        label: BurnerLabel = BurnerLabel.VALIDATED,
        code: String = "",
        subject: String = "Saturday plans",
    ) = BurnerMail(
        id = id, address = address, burnerLabel = "", timeMillis = time, from = from, subject = subject, snippet = "",
        attachmentCount = 0, seen = seen, flagged = flagged, trash = trash, archived = archived, sent = sent,
        spam = spamReason != null, spamReason = spamReason, spamScore = score, verdict = verdict, label = label, code = code,
    )

    private val admin = BurnerAddress("admin@net.example", BurnerAddressKind.ADMIN, known = true, mine = true)
    private val sam = BurnerAddress("sam@net.example", BurnerAddressKind.ID, known = true, mine = true)
    private val receipts = BurnerAddress("receipts@net.example", BurnerAddressKind.ID, known = false, mine = true)
    private val bot = BurnerAddress("bot@net.example", BurnerAddressKind.AGENT, known = true, mine = true)
    private val family = BurnerGroup(
        "family@net.example", "family", known = true, manages = false, members = listOf(BurnerMember("01", me = true, listOf("sam@net.example"))),
    )

    private fun book(
        addresses: List<BurnerAddress> = listOf(admin, sam),
        groups: List<BurnerGroup> = listOf(family),
        unavailable: Map<BurnerBookPart, BurnerFailure> = mapOf(),
    ) = BurnerBook(
        BurnerCoverage.INDEXER, "", addresses, groups, listOf(), listOf(BurnerPerson("01", "owner", me = true)), unavailable,
    )

    private fun facts(
        mail: List<BurnerMail>? = listOf(),
        host: SidecarHostState = SidecarHostState.Online,
        open: Boolean = true,
        waits: Boolean = false,
        place: BurnerMailPlace = BurnerMailPlace.AllInboxes,
        folder: BurnerFolder = BurnerFolder.INBOX,
        chip: String = "",
        book: BurnerBook? = book(),
        unread: BurnerLoad<BurnerUnread> = BurnerLoad.Loading,
        failure: BurnerFailure? = null,
        more: BurnerMore = BurnerMore.End,
        unreadable: Boolean = false,
    ) = BurnerMailFacts(host, open, waits, place, folder, chip, book, unread, mail, unreadable, failure, more, now, zone)

    private fun body(facts: BurnerMailFacts) = burnerMailBody(facts, settings)

    private fun list(facts: BurnerMailFacts) = (body(facts) as BurnerMailBody.Mail).list

    private fun unread(
        addresses: Map<String, Int> = mapOf(),
        inboxes: Int = 0,
        complete: Boolean = true,
    ) = BurnerLoad.Read(BurnerUnread(addresses, mapOf(), inboxes, complete, newestMillis = 0))

    // ---- what fills the screen

    @Test
    fun wherePeopleCannotReadMailTheHostsWordsStandInItsPlace() {
        for (host in listOf(
            SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Locked, SidecarHostState.Unenrolled(""),
            SidecarHostState.Revoked, SidecarHostState.Unavailable("not_preview"),
        )) {
            // even mail it holds
            assertTrue("$host", body(facts(mail = listOf(mail("1")), host = host)) is BurnerMailBody.Host)
        }
        for (host in listOf(SidecarHostState.Paused, SidecarHostState.Starting)) {
            assertTrue("$host", body(facts(mail = null, host = host, open = false)) is BurnerMailBody.Host)
            // over a background what it holds stays
            assertTrue("$host", body(facts(mail = listOf(mail("1")), host = host, open = false)) is BurnerMailBody.Mail)
        }
    }

    @Test
    fun beforeTheFirstPageItLoadsOrSaysWhyItCannot() {
        assertEquals(BurnerMailBody.Loading, body(facts(mail = null)))
        assertEquals(BurnerMailBody.Loading, body(facts(mail = null, open = false)))
        val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")
        assertEquals(BurnerMailBody.Loading, body(facts(mail = null, failure = noMail, waits = true)))
        assertEquals(BurnerMailBody.NotReady, body(facts(mail = null, failure = noMail)))
        assertEquals(
            BurnerMailBody.MailOff("mail: no mailbox here"),
            body(facts(mail = null, failure = BurnerFailure(BurnerFailure.CODE_NO_MAILBOX, "mail: no mailbox here"))),
        )
        assertEquals(BurnerMailBody.Failed("synthetic"), body(facts(mail = null, failure = BurnerFailure("MAIL_REFUSED", "synthetic"))))
    }

    @Test
    fun anEmptyListSaysSoOnlyOnceNothingMoreCouldBeFound() {
        assertTrue(list(facts()).empty)
        for (more in listOf(BurnerMore.Ready, BurnerMore.Loading, BurnerMore.Paused, BurnerMore.Failed(""))) {
            assertFalse("$more", list(facts(more = more)).empty)
        }
        assertFalse(list(facts(mail = listOf(mail("1")))).empty)
    }

    @Test
    fun aListThatIsNotCurrentSaysWhyAboveIt() {
        fun banner(facts: BurnerMailFacts) = burnerMailBanner(facts, body(facts))
        val held = listOf(mail("1"))
        assertNull(banner(facts(mail = held)))
        assertTrue(banner(facts(mail = held, host = SidecarHostState.Offline(""))) is BurnerBanner.Host)
        assertEquals(BurnerBanner.Stale("synthetic"), banner(facts(mail = held, failure = BurnerFailure("MAIL_REFUSED", "synthetic"))))
        // the sdk's mail that is still attaching has not failed
        val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")
        assertNull(banner(facts(mail = held, failure = noMail, waits = true)))
        assertEquals(BurnerBanner.Stale(""), banner(facts(mail = held, failure = noMail)))
        // in place of the list nothing stands above it
        assertNull(banner(facts(mail = null, failure = BurnerFailure("MAIL_REFUSED", "synthetic"))))
    }

    // ---- what a list is called

    @Test
    fun allInboxesCountsWhatIsUnreadInIt() {
        fun title(unread: BurnerLoad<BurnerUnread>, chip: String = "") = burnerMailTitle(facts(unread = unread, chip = chip), settings)
        assertNull(title(BurnerLoad.Loading).unread)
        assertNull(title(BurnerLoad.Failed(BurnerFailure("MAIL_REFUSED", ""))).unread)
        val counts = unread(addresses = mapOf("sam@net.example" to 4, "family@net.example" to 2), inboxes = 6)
        assertEquals(BurnerCount(6, more = false), title(counts).unread)
        // narrowed to one address it counts that one's
        assertEquals(BurnerCount(2, more = false), title(counts, chip = "family@net.example").unread)
        assertEquals(BurnerMailTitle(name = "", kind = null, unread = BurnerCount(6, more = false), receives = true), title(counts))
    }

    @Test
    fun anInboxIsCalledByItsAddressAndWhatItIs() {
        fun title(address: String, book: BurnerBook? = book(), folder: BurnerFolder = BurnerFolder.INBOX) = burnerMailTitle(
            facts(
                place = BurnerMailPlace.Inbox(address), book = book, folder = folder,
                unread = unread(addresses = mapOf("sam@net.example" to 4)),
            ),
            settings,
        )
        assertEquals(BurnerMailTitle("sam@", BurnerInboxKind.MAIN, BurnerCount(4, more = false), receives = true), title("sam@net.example"))
        assertEquals(BurnerInboxKind.ADMIN, title("admin@net.example").kind)
        // with two of their own neither is called the main one (AN-53)
        val two = book(addresses = listOf(admin, sam, receipts))
        assertEquals(BurnerInboxKind.INBOX, title("sam@net.example", two).kind)
        assertFalse(title("receipts@net.example", two).receives)
        // the counts are the Inbox folder's
        assertNull(title("sam@net.example", folder = BurnerFolder.SPAM).unread)
        // before the book is read, and for an address it does not list, nothing is made up
        assertEquals(BurnerMailTitle("sam@net.example", null, BurnerCount(4, more = false), receives = true), title("sam@net.example", null))
        assertNull(title("gone@net.example").kind)
        assertNull(title("sam@net.example", book(unavailable = mapOf(BurnerBookPart.PEOPLE to BurnerFailure("", "")))).kind)
    }

    @Test
    fun anAddressUnderAnotherDomainIsNamedWhole() {
        assertEquals("sam@", burnerInboxName("sam@net.example", book()))
        assertEquals("sam@team.net.example", burnerInboxName("sam@team.net.example", book()))
        assertEquals("sam@net.example", burnerInboxName("sam@net.example", null))
    }

    @Test
    fun allInboxesNarrowsToTheInboxesAndGroupsTheHomeLists() {
        fun chips(facts: BurnerMailFacts) = burnerMailChips(facts, settings).map { it.name }
        assertEquals(listOf("sam@", "admin@", "family@"), chips(facts()))
        // an agent's address stands with them while it holds unread mail
        val agents = book(addresses = listOf(admin, sam, bot))
        assertEquals(listOf("sam@", "admin@", "family@"), chips(facts(book = agents)))
        assertEquals(
            listOf("sam@", "bot@", "admin@", "family@"),
            chips(facts(book = agents, unread = unread(addresses = mapOf("bot@net.example" to 1)))),
        )
        // one address is the whole list
        assertEquals(listOf<String>(), chips(facts(book = book(addresses = listOf(sam), groups = listOf()))))
        // nothing is known to be the person's without the book and its people
        assertEquals(listOf<String>(), chips(facts(book = null)))
        assertEquals(listOf<String>(), chips(facts(book = book(unavailable = mapOf(BurnerBookPart.PEOPLE to BurnerFailure("", ""))))))
        assertEquals(
            listOf("sam@", "admin@"),
            chips(facts(book = book(unavailable = mapOf(BurnerBookPart.GROUPS to BurnerFailure("", ""))))),
        )
        // one inbox's list has folders in their place
        assertEquals(listOf<String>(), chips(facts(place = BurnerMailPlace.Inbox("sam@net.example"))))
    }

    @Test
    fun aListIsOfOneAddressOrOfEveryInbox() {
        assertEquals("", burnerMailAddress(BurnerMailPlace.AllInboxes, ""))
        assertEquals("family@net.example", burnerMailAddress(BurnerMailPlace.AllInboxes, "family@net.example"))
        assertEquals("sam@net.example", burnerMailAddress(BurnerMailPlace.Inbox("sam@net.example"), ""))
    }

    // ---- the rows

    @Test
    fun theMailIsGroupedByWhenItCame() {
        val sections = list(
            facts(
                mail = listOf(
                    mail("1", now), mail("2", at(2026, 12, 3, 0)), mail("3", at(2026, 12, 2, 23)), mail("4", at(2026, 12, 1)),
                    mail("5", at(2026, 11, 27)), mail("6", at(2026, 11, 26)), mail("7", at(2026, 10, 31)), mail("8", at(2025, 10, 31)),
                ),
            ),
        ).sections
        assertEquals(
            listOf(
                BurnerDay.Today to listOf("1", "2"),
                BurnerDay.Yesterday to listOf("3"),
                BurnerDay.Week to listOf("4", "5"),
                BurnerDay.Month(2026, 11) to listOf("6"),
                BurnerDay.Month(2026, 10) to listOf("7"),
                BurnerDay.Month(2025, 10) to listOf("8"),
            ),
            sections.map { section -> section.day to section.rows.map { it.id } },
        )
        // each day stands once, so no two headings share a key
        assertEquals(sections.size, sections.map { it.day }.toSet().size)
    }

    @Test
    fun aDayIsTheDevicesOwnAndAClockAheadReadsAsToday() {
        val late = at(2026, 12, 2, 23)
        assertEquals(BurnerDay.Yesterday, burnerDay(late, now, zone, settings))
        assertEquals(BurnerDay.Today, burnerDay(late, now, ZoneId.of("UTC"), settings))
        assertEquals(BurnerDay.Today, burnerDay(now + 3 * 24 * 60 * 60 * 1000L, now, zone, settings))
    }

    @Test
    fun aRowIsTaggedWithWhereItLandedOnlyInAListOfMoreThanOneAddress() {
        fun tags(facts: BurnerMailFacts) = list(facts).rows.map { it.tag }
        val mail = listOf(mail("1"), mail("2", address = "family@net.example"), mail("3", address = "sam@team.net.example"))
        assertEquals(listOf("sam@", "family@", "sam@team.net.example"), tags(facts(mail = mail)))
        assertEquals(listOf("", "", ""), tags(facts(mail = mail, chip = "sam@net.example")))
        assertEquals(listOf("", "", ""), tags(facts(mail = mail, place = BurnerMailPlace.Inbox("sam@net.example"))))
    }

    @Test
    fun whyAMessageIsSpamShowsInSpamAlone() {
        val spam = listOf(mail("1", spamReason = BurnerSpamReason.SENDER_CHECK))
        assertNull(list(facts(mail = spam)).rows.single().spam)
        assertEquals(
            BurnerSpamLine(BurnerSpamReason.SENDER_CHECK, null),
            list(facts(mail = spam, folder = BurnerFolder.SPAM)).rows.single().spam,
        )
    }

    @Test
    fun howSureTheFilterWasIsItsOwnAloneAndNeverRoundedUp() {
        fun sure(score: Int, reason: BurnerSpamReason = BurnerSpamReason.FILTER) =
            burnerSpamLine(mail("1", spamReason = reason, score = score), settings)!!.sure
        fun text(score: Int, locale: Locale = Locale.US) = burnerSureText(sure(score)!!, locale)
        assertEquals("97%", text(973))
        assertEquals("99%", text(999))
        assertEquals("100%", text(1000))
        assertEquals("57%", text(570))
        // a score past certain is certain
        assertEquals("100%", text(5000))
        assertEquals("97\u00a0%", text(973, Locale.GERMANY))
        assertNull(sure(0))
        assertNull(sure(1000, BurnerSpamReason.SENDER_CHECK))
        assertNull(sure(900, BurnerSpamReason.VERDICT))
        assertNull(sure(900, BurnerSpamReason.UNKNOWN))
        assertEquals(0, sure(500)!!.compareTo(BigDecimal("0.5")))
        assertNull(burnerSpamLine(mail("1"), settings))
    }

    @Test
    fun aSenderIsTheNameItGivesWithItsAddressBeside() {
        fun sender(from: String) = burnerSender(from, settings).let { listOf(it.name, it.address, it.initial, it.shown) }
        assertEquals(listOf("Dana", "dana@sender.example", "D", "Dana"), sender("Dana <dana@sender.example>"))
        assertEquals(listOf("Dana Ortiz", "dana@sender.example", "D", "Dana Ortiz"), sender("\"Dana Ortiz\" <dana@sender.example>"))
        assertEquals(listOf("", "dana@sender.example", "D", "dana@sender.example"), sender("dana@sender.example"))
        assertEquals(listOf("", "dana@sender.example", "D", "dana@sender.example"), sender("<dana@sender.example>"))
        // a name that is an address is the sender's claim: the true one is beside it
        assertEquals(
            listOf("bank@bank.example", "x@evil.example", "B", "bank@bank.example"),
            sender("bank@bank.example <x@evil.example>"),
        )
        assertEquals(listOf("a <b>", "c@d.example", "A", "a <b>"), sender("a <b> <c@d.example>"))
        assertEquals(listOf("", "", "", ""), sender(""))
        assertEquals(listOf("¡Élan!", "e@d.example", "É", "¡Élan!"), sender("¡Élan! <e@d.example>"))
        assertEquals(listOf("—", "—@d.example", "", "—"), sender("— <—@d.example>").let { listOf(it[0], it[1], it[2], it[3]) })
    }

    @Test
    fun aSendersColorIsItsAddressesAndAlwaysOneThereIs() {
        val one = burnerSender("Dana <dana@sender.example>", settings)
        assertEquals(one.color, burnerSender("D. <DANA@sender.example>", settings).color)
        for (from in listOf("", "a", "Dana <dana@sender.example>", "polygenelubricants", "x".repeat(500))) {
            assertTrue(from, burnerSender(from, settings).color in 0 until settings.senderColorCount)
        }
    }

    @Test
    fun marksThatTurnTextAroundAreTakenOutOfIt() {
        assertEquals("live.example", burnerLine("\u202elive.example\u202c"))
        assertEquals("a b c", burnerLine("a\nb\tc"))
        assertEquals("one\ntwo", burnerText("one\n\u2066two\u2069"))
        // the plain direction marks Arabic and Hebrew need stay
        assertEquals("\u200fשלום", burnerText("\u200fשלום"))
        val row = list(facts(mail = listOf(mail("1", subject = "\u202e gnp.exe", from = "\u202eDana <dana@sender.example>")))).rows.single()
        assertEquals("gnp.exe", row.subject)
        assertEquals("Dana", row.sender.name)
    }

    // ---- a change on its way

    private fun change(id: String, kind: BurnerChangeKind) = BurnerChange(1, id, kind, kind.flags, undoes = false)

    @Test
    fun aFolderHoldsWhatTheCoresRuleSays() {
        fun folders(mail: BurnerMail) = BurnerFolder.entries.filter { burnerInFolder(it, mail) }
        assertEquals(listOf(BurnerFolder.INBOX), folders(mail("1")))
        assertEquals(listOf(BurnerFolder.ARCHIVE), folders(mail("1", archived = true)))
        assertEquals(listOf(BurnerFolder.SPAM), folders(mail("1", spamReason = BurnerSpamReason.FILTER)))
        // spam before the archive, and the trash before any
        assertEquals(listOf(BurnerFolder.SPAM), folders(mail("1", spamReason = BurnerSpamReason.FILTER, archived = true)))
        assertEquals(listOf(BurnerFolder.TRASH), folders(mail("1", trash = true, archived = true, spamReason = BurnerSpamReason.FILTER)))
        assertEquals(listOf(BurnerFolder.SENT), folders(mail("1", sent = true)))
        assertEquals(listOf(BurnerFolder.SENT, BurnerFolder.ARCHIVE), folders(mail("1", sent = true, archived = true)))
    }

    @Test
    fun aMessageThatLeavesAFolderIsGoneFromItAtOnce() {
        fun left(folder: BurnerFolder, held: BurnerMail, kind: BurnerChangeKind) =
            burnerChanged(listOf(held, mail("2")), listOf(change("1", kind)), folder).map { it.id }
        for (kind in listOf(BurnerChangeKind.ARCHIVE, BurnerChangeKind.TRASH, BurnerChangeKind.SPAM)) {
            assertEquals("$kind", listOf("2"), left(BurnerFolder.INBOX, mail("1"), kind))
        }
        val spam = mail("1", spamReason = BurnerSpamReason.FILTER)
        assertEquals(listOf("2"), left(BurnerFolder.SPAM, spam, BurnerChangeKind.NOT_SPAM))
        assertEquals(listOf("2"), left(BurnerFolder.ARCHIVE, mail("1", archived = true), BurnerChangeKind.TO_INBOX))
        assertEquals(listOf("2"), left(BurnerFolder.TRASH, mail("1", trash = true), BurnerChangeKind.PUT_BACK))
        // a copy of what was sent stays in Sent unless it is deleted
        assertEquals(listOf("1", "2"), left(BurnerFolder.SENT, mail("1", sent = true), BurnerChangeKind.ARCHIVE))
        assertEquals(listOf("2"), left(BurnerFolder.SENT, mail("1", sent = true), BurnerChangeKind.TRASH))
    }

    @Test
    fun whatIsReadOrFlaggedStaysWhereItIsWhateverItsFolder() {
        for (kind in listOf(BurnerChangeKind.SEEN, BurnerChangeKind.UNSEEN, BurnerChangeKind.FLAG, BurnerChangeKind.UNFLAG)) {
            // a message the rule would not put here stays, as the sdk listed it
            val odd = mail("1", archived = true)
            assertEquals("$kind", listOf("1"), burnerChanged(listOf(odd), listOf(change("1", kind)), BurnerFolder.INBOX).map { it.id })
        }
        val seen = burnerChanged(listOf(mail("1")), listOf(change("1", BurnerChangeKind.SEEN)), BurnerFolder.INBOX).single()
        assertTrue(seen.seen)
        val flagged = burnerChanged(listOf(mail("1")), listOf(change("1", BurnerChangeKind.FLAG)), BurnerFolder.INBOX).single()
        assertTrue(flagged.flagged)
    }

    @Test
    fun aVerdictTakenBackLeavesTheMessageWhereItIsUntilTheSdkSays() {
        val back = BurnerFlags(verdict = BurnerVerdict.NONE)
        val spam = mail("1", spamReason = BurnerSpamReason.VERDICT, verdict = BurnerVerdict.SPAM)
        assertTrue(burnerApplied(spam, back).spam)
        assertEquals(BurnerVerdict.NONE, burnerApplied(spam, back).verdict)
        assertEquals(BurnerSpamReason.VERDICT, burnerApplied(mail("1"), BurnerChangeKind.SPAM.flags).spamReason)
        assertNull(burnerApplied(spam, BurnerChangeKind.NOT_SPAM.flags).spamReason)
    }

    @Test
    fun whatTakesAChangeBackIsWhatTheMessageHad() {
        val held = mail("1", seen = true, archived = false, verdict = BurnerVerdict.NOT_SPAM)
        assertEquals(BurnerFlags(archive = false), burnerUndo(BurnerChangeKind.ARCHIVE, held))
        assertEquals(BurnerFlags(archive = true), burnerUndo(BurnerChangeKind.TO_INBOX, mail("1", archived = true)))
        assertEquals(BurnerFlags(trash = false), burnerUndo(BurnerChangeKind.TRASH, held))
        assertEquals(BurnerFlags(trash = true), burnerUndo(BurnerChangeKind.PUT_BACK, mail("1", trash = true)))
        assertEquals(BurnerFlags(verdict = BurnerVerdict.NOT_SPAM), burnerUndo(BurnerChangeKind.SPAM, held))
        assertEquals(BurnerFlags(verdict = BurnerVerdict.NONE), burnerUndo(BurnerChangeKind.SPAM, mail("1")))
        assertEquals(BurnerFlags(seen = true), burnerUndo(BurnerChangeKind.UNSEEN, held))
    }

    // ---- reading again

    private fun ids(reread: BurnerReread) = reread.mail.map { it.id }

    private fun page(vararg ids: String, next: String = "") =
        BurnerMailPage(ids.map { mail(it, time = now - it.toLong()) }, next, unreadable = false)

    private fun held(vararg ids: String) = ids.map { mail(it, time = now - it.toLong()) }

    @Test
    fun aListReadAgainWholeIsWhatTheSdkAnswered() {
        val read = burnerReread(held("1", "2", "3"), "c3", page("2", "3"))
        assertEquals(listOf("2", "3"), ids(read))
        assertEquals("", read.nextCursor)
        // none of it matched as far as it looked: what was found past that stays
        val past = burnerReread(held("1", "2"), "c2", page(next = "c9"))
        assertEquals(listOf("1", "2"), ids(past))
        assertEquals("c2", past.nextCursor)
        // and with nothing found yet the next page is looked for
        val empty = burnerReread(listOf(), "c2", page(next = "c9"))
        assertEquals(listOf<String>(), ids(empty))
        assertEquals("c9", empty.nextCursor)
        // a list that ends with nothing in it is empty
        assertEquals(listOf<String>(), ids(burnerReread(held("1", "2"), "c2", page())))
    }

    @Test
    fun whatWasScrolledToPastThePageStays() {
        // three are read again of five held: the two past them stay, with their own next page
        val read = burnerReread(held("1", "2", "3", "4", "5"), "c5", page("1", "2", "3", next = "c3"))
        assertEquals(listOf("1", "2", "3", "4", "5"), ids(read))
        assertEquals("c5", read.nextCursor)
        // new mail pushes the last of them past the page's end
        val pushed = burnerReread(held("1", "2", "3"), "c3", page("0", "1", "2", next = "c2"))
        assertEquals(listOf("0", "1", "2", "3"), ids(pushed))
        assertEquals("c3", pushed.nextCursor)
        // one that was taken out of the part read again is gone
        val gone = burnerReread(held("1", "2", "3", "4"), "c4", page("1", "3", next = "c3"))
        assertEquals(listOf("1", "3", "4"), ids(gone))
        // a page whose last one is new is measured by its time
        val replaced = burnerReread(held("1", "2", "5"), "c5", page("1", "2", "3", next = "c3"))
        assertEquals(listOf("1", "2", "3", "5"), ids(replaced))
        assertEquals("c5", replaced.nextCursor)
    }

    @Test
    fun aPageThatReachesPastWhatIsHeldIsTheListAndItsNextPage() {
        val read = burnerReread(held("1", "2"), "c2", page("1", "3", next = "c3"))
        assertEquals(listOf("1", "3"), ids(read))
        assertEquals("c3", read.nextCursor)
        // a message named twice stands once
        assertEquals(listOf("1", "2"), ids(burnerReread(listOf(), "", page("1", "2", "1"))))
    }

    @Test
    fun aMessagesNeighborsAreTheOnesBesideItInTheList() {
        val list = held("1", "2", "3")
        assertEquals(BurnerNeighbors(newer = "1", older = "3"), burnerNeighbors(list, "2"))
        assertEquals(BurnerNeighbors(newer = null, older = "2"), burnerNeighbors(list, "1"))
        assertEquals(BurnerNeighbors(newer = "2", older = null), burnerNeighbors(list, "3"))
        assertEquals(BurnerNeighbors(newer = null, older = null), burnerNeighbors(list, "9"))
    }

    @Test
    fun aRowIsKeptOutOfACrashReport() {
        val row = list(facts(mail = listOf(mail("1", code = "482913")))).rows.single()
        assertFalse("$row", "$row".contains("Saturday") || "$row".contains("482913") || "${row.sender}".contains("dana"))
    }
}
