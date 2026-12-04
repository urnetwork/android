package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One message as data (B12): the body for every state of the host and of the
 * sdk's answers, what its screen shows and what can be done with it, and the
 * addresses on the web that may be opened from it.
 */
class BurnerMessagePresentationTest {

    private val settings = BurnerMailSettings.default()

    private fun mail(
        trash: Boolean = false,
        archived: Boolean = false,
        sent: Boolean = false,
        spam: Boolean = false,
        flagged: Boolean = false,
        burnerLabel: String = "",
        label: BurnerLabel = BurnerLabel.VALIDATED,
    ) = BurnerMail(
        id = "202611/4d01", address = "sam@net.example", burnerLabel = burnerLabel, timeMillis = 1794312000010,
        from = "Dana <dana@sender.example>", subject = "Saturday plans", snippet = "", attachmentCount = 0, seen = true,
        flagged = flagged, trash = trash, archived = archived, sent = sent, spam = spam,
        spamReason = if (spam) BurnerSpamReason.FILTER else null, spamScore = 900, verdict = BurnerVerdict.NONE, label = label, code = "482913",
    )

    private fun message(
        mail: BurnerMail = mail(),
        text: String = "Still on for the market?",
        headers: List<BurnerHeader> = listOf(),
        attachments: List<BurnerAttachment> = listOf(),
        replyFrom: String = "sam@net.example",
    ) = BurnerMessage(mail, headers, text, attachments, "Validated: a synthetic statement", replyFrom)

    private fun facts(
        message: BurnerMessage? = message(),
        host: SidecarHostState = SidecarHostState.Online,
        open: Boolean = true,
        waits: Boolean = false,
        failure: BurnerFailure? = null,
    ) = BurnerMessageFacts(host, open, waits, message, failure, BurnerNeighbors(null, null))

    private fun body(facts: BurnerMessageFacts) = burnerMessageBody(facts, settings)

    private fun view(message: BurnerMessage = message()) = burnerMessageView(message, settings)

    // ---- what fills the screen

    @Test
    fun theBodySaysWhereTheMessageStands() {
        assertTrue(body(facts()) is BurnerMessageBody.Message)
        assertEquals(BurnerMessageBody.Loading, body(facts(message = null)))
        assertEquals(BurnerMessageBody.Loading, body(facts(message = null, open = false)))
        val noMail = BurnerFailure(BurnerFailure.CODE_NO_MAIL, "")
        assertEquals(BurnerMessageBody.Loading, body(facts(message = null, failure = noMail, waits = true)))
        assertEquals(BurnerMessageBody.NotReady, body(facts(message = null, failure = noMail)))
        assertEquals(BurnerMessageBody.Failed("synthetic"), body(facts(message = null, failure = BurnerFailure("MAIL_REFUSED", "synthetic"))))
        for (host in listOf(SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Locked, SidecarHostState.Revoked)) {
            assertTrue("$host", body(facts(host = host)) is BurnerMessageBody.Host)
        }
        assertTrue(body(facts(message = null, host = SidecarHostState.Paused, open = false)) is BurnerMessageBody.Host)
        assertTrue(body(facts(host = SidecarHostState.Paused, open = false)) is BurnerMessageBody.Message)
    }

    @Test
    fun aMessageThisDeviceNoLongerHoldsIsGoneNeverStale() {
        val gone = BurnerFailure(BurnerFailure.CODE_INVALID, "mail view: no such entry")
        assertEquals(BurnerMessageBody.Gone, body(facts(message = null, failure = gone)))
        assertEquals(BurnerMessageBody.Gone, body(facts(failure = gone)))
        assertNull(burnerMessageBanner(facts(failure = gone), BurnerMessageBody.Gone))
        // any other failure keeps it, and says it is not current
        val stale = facts(failure = BurnerFailure("MAIL_UNAVAILABLE", "synthetic"))
        assertEquals(BurnerBanner.Stale("synthetic"), burnerMessageBanner(stale, body(stale)))
        val offline = facts(host = SidecarHostState.Offline(""))
        assertTrue(burnerMessageBanner(offline, body(offline)) is BurnerBanner.Host)
        val waiting = facts(failure = BurnerFailure(BurnerFailure.CODE_NO_MAIL, ""), waits = true)
        assertNull(burnerMessageBanner(waiting, body(waiting)))
    }

    // ---- what it shows

    @Test
    fun theViewHoldsTheSdksWordsOnTheLabelAndWhereAReplyGoesOutFrom() {
        val view = view()
        assertEquals("Saturday plans", view.subject)
        assertEquals("Dana", view.sender.name)
        assertEquals("dana@sender.example", view.sender.address)
        assertEquals("sam@net.example", view.address)
        assertEquals("Validated: a synthetic statement", view.labelStatement)
        assertEquals("482913", view.code)
        assertEquals("sam@net.example", view.replyFrom)
        assertEquals("", view.category)
        assertEquals("otter-4821", view(message(mail(burnerLabel = "otter-4821"))).category)
        assertNull(view.spam)
        assertFalse(view.inTrash)
    }

    @Test
    fun aSendersTextIsMadeSafeToShow() {
        val view = view(
            message(
                text = "\n\u202eone\u202c\ntwo\n\n",
                headers = listOf(BurnerHeader("From", "Dana\u202e <dana@sender.example>")),
                attachments = listOf(BurnerAttachment("\u202egnp.exe", "image\n/png", 12)),
            ),
        )
        assertEquals("one\ntwo", view.text)
        assertEquals(listOf(BurnerHeader("From", "Dana <dana@sender.example>")), view.headers)
        assertEquals(listOf(BurnerAttachment("gnp.exe", "image /png", 12)), view.attachments)
    }

    @Test
    fun onlyTheHeaderFieldsAPersonCanReadAreShown() {
        val view = view(
            message(
                headers = listOf("From", "Sender", "Reply-To", "To", "Cc", "Subject", "Date", "Message-ID", "Authentication-Results")
                    .map { BurnerHeader(it, "x") } + BurnerHeader("Cc", " "),
            ),
        )
        assertEquals(listOf("From", "Sender", "Reply-To", "To", "Cc", "Date"), view.headers.map { it.name })
    }

    // ---- what can be done with it

    @Test
    fun theBarOffersWhatFitsWhereTheMessageIs() {
        val reply = listOf(BurnerMessageAct.REPLY, BurnerMessageAct.FORWARD)
        assertEquals(reply + BurnerMessageAct.ARCHIVE + BurnerMessageAct.TRASH, burnerMessageBar(mail(), canReply = true))
        assertEquals(reply + BurnerMessageAct.TO_INBOX + BurnerMessageAct.TRASH, burnerMessageBar(mail(archived = true), canReply = true))
        // a copy of what was sent is in no inbox
        assertEquals(reply + BurnerMessageAct.TRASH, burnerMessageBar(mail(sent = true), canReply = true))
        assertEquals(listOf(BurnerMessageAct.NOT_SPAM, BurnerMessageAct.TRASH), burnerMessageBar(mail(spam = true), canReply = true))
        assertEquals(listOf(BurnerMessageAct.PUT_BACK), burnerMessageBar(mail(trash = true, spam = true, archived = true), canReply = true))
        // with no address to answer from there is no answer
        assertFalse(BurnerMessageAct.REPLY in burnerMessageBar(mail(), canReply = false))
    }

    @Test
    fun theMenuOffersTheRest() {
        assertEquals(listOf(BurnerMessageAct.FLAG, BurnerMessageAct.UNREAD, BurnerMessageAct.SPAM), burnerMessageMenu(mail()))
        assertEquals(listOf(BurnerMessageAct.UNFLAG, BurnerMessageAct.UNREAD, BurnerMessageAct.SPAM), burnerMessageMenu(mail(flagged = true)))
        for (mail in listOf(mail(spam = true), mail(sent = true), mail(trash = true))) {
            assertFalse("$mail", BurnerMessageAct.SPAM in burnerMessageMenu(mail))
        }
    }

    @Test
    fun everyActIsAChangeOrAnotherScreenAndOnlyTheOnesThatAreDoneWithItCloseIt() {
        for (act in BurnerMessageAct.entries) {
            val opens = act == BurnerMessageAct.REPLY || act == BurnerMessageAct.FORWARD
            assertEquals("$act", opens, burnerChangeKind(act) == null)
            if (opens) {
                assertFalse("$act", burnerActLeaves(act))
            }
        }
        // each change is some act's, but the one that marks a message read as it opens
        assertEquals(
            BurnerChangeKind.entries.toSet() - BurnerChangeKind.SEEN,
            BurnerMessageAct.entries.mapNotNull { burnerChangeKind(it) }.toSet(),
        )
        assertFalse(burnerActLeaves(BurnerMessageAct.FLAG))
        assertFalse(burnerActLeaves(BurnerMessageAct.UNFLAG))
        for (kind in BurnerChangeKind.entries.filter { it.moves }) {
            assertTrue("$kind", BurnerMessageAct.entries.any { burnerChangeKind(it) == kind && burnerActLeaves(it) })
        }
    }

    // ---- addresses on the web

    private fun links(text: String) = burnerLinks(text, settings).map { it.url }

    @Test
    fun anAddressOnTheWebIsFoundWithoutTheSentenceAroundIt() {
        assertEquals(listOf("https://bank.example/help"), links("See https://bank.example/help."))
        assertEquals(listOf("http://bank.example"), links("(http://bank.example)"))
        assertEquals(listOf("https://wiki.example/A_(b)"), links("https://wiki.example/A_(b), then"))
        assertEquals(listOf("https://a.example/?q=1&r=2#top"), links("<https://a.example/?q=1&r=2#top>"))
        assertEquals(listOf("https://a.example", "HTTPS://B.example/x"), links("https://a.example\nHTTPS://B.example/x"))
        assertEquals(listOf("https://a.example:8443/x"), links("https://a.example:8443/x!"))
        val text = "go to https://bank.example/help now"
        val link = burnerLinks(text, settings).single()
        assertEquals("https://bank.example/help", text.substring(link.start, link.end))
        assertEquals("bank.example", link.host)
    }

    @Test
    fun whatIsNotPlainlySomeonesStaysText() {
        for (text in listOf(
            "", "bank.example", "www.bank.example", "mailto:dana@sender.example", "javascript:alert(1)", "intent://x#Intent;end",
            "file:///etc/hosts", "https://", "https:///x", "xhttps://bank.example",
            // a name before the host makes one host look like another
            "https://bank.example@evil.example/", "https://bank.example:pass@evil.example/",
            "https://bank.example%2f@evil.example/", "https://bank.example\\@evil.example/",
            "https://under_score.example/",
        )) {
            assertEquals(text, listOf<String>(), links(text))
        }
        assertEquals(1, links("https://a.example/" + "x".repeat(settings.linkMaxCharCount - 18)).size)
        assertEquals(0, links("https://a.example/" + "x".repeat(settings.linkMaxCharCount)).size)
    }

    @Test
    fun lettersThatOnlyLookLikeOthersShowTheCodeTheyStandFor() {
        // a Cyrillic \u0430 in bank
        assertEquals("xn--bnk-6cd.example", burnerLinks("https://b\u0430nk.example/", settings).single().host)
        assertEquals("bank.example", burnerLinks("https://BANK.example/", settings).single().host)
    }

    @Test
    fun aMessageIsKeptOutOfACrashReport() {
        val message = message(headers = listOf(BurnerHeader("To", "sam@net.example")), attachments = listOf(BurnerAttachment("plan.pdf", "", 1)))
        val view = view(message(text = "https://bank.example/help"))
        for (text in listOf("$message", "${message.headers}", "${message.attachments}", "$view", "${view.links}", "${BurnerMessageUi(body = BurnerMessageBody.Message(view))}")) {
            assertFalse(text, text.contains("market") || text.contains("sam@") || text.contains("plan") || text.contains("bank"))
        }
    }
}
