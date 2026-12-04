package com.bringyour.network.ui.burner.compose

import com.bringyour.network.ui.burner.BurnerAddress
import com.bringyour.network.ui.burner.BurnerAddressKind
import com.bringyour.network.ui.burner.BurnerAttachment
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerCoverage
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerGroup
import com.bringyour.network.ui.burner.BurnerHeader
import com.bringyour.network.ui.burner.BurnerLabel
import com.bringyour.network.ui.burner.BurnerMail
import com.bringyour.network.ui.burner.BurnerMember
import com.bringyour.network.ui.burner.BurnerMessage
import com.bringyour.network.ui.burner.BurnerPerson
import com.bringyour.network.ui.burner.BurnerVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a person writes, as plain functions: entering addresses, what may be
 * asked of the sdk, the address a message goes out from, and what an answer
 * and a message sent on start as.
 */
class BurnerComposeFormTest {

    private val settings = BurnerComposeSettings.default()

    private val words = object : BurnerQuoteWords {
        override fun wrote(message: BurnerMessage) = "At ${message.mail.timeMillis}, ${message.mail.from} wrote:"

        override fun forwarded() = "Forwarded"
    }

    private fun message(
        from: String = "Dana Ortiz <dana@sender.example>",
        subject: String = "Saturday plans",
        text: String = "Still on?\n\n> earlier",
        headers: List<BurnerHeader> = listOf(BurnerHeader("From", from)),
        sent: Boolean = false,
        replyFrom: String = "sam@net.example",
        attachments: List<BurnerAttachment> = listOf(),
    ) = BurnerMessage(
        mail = BurnerMail(
            id = "202611/4d01", address = "sam@net.example", burnerLabel = "", timeMillis = 7, from = from, subject = subject,
            snippet = "", attachmentCount = attachments.size, seen = true, flagged = false, trash = false, archived = false,
            sent = sent, spam = false, spamReason = null, spamScore = 0, verdict = BurnerVerdict.NONE,
            label = BurnerLabel.VALIDATED, code = "",
        ),
        headers = headers, text = text, attachments = attachments, labelStatement = "", replyFrom = replyFrom,
    )

    private fun typed(vararg texts: String): BurnerRecipients =
        texts.fold(BurnerRecipients()) { held, text -> burnerTyped(held, text) }

    private fun form(to: String = "someone@plain.example", from: String = "sam@net.example") =
        BurnerComposeForm(from = from, to = BurnerRecipients(entered = listOf(to)))

    @Test
    fun aMarkEndsAnAddressAndTheRestIsStillBeingTyped() {
        assertEquals(BurnerRecipients(listOf(), "dana"), typed("d", "dana"))
        assertEquals(BurnerRecipients(listOf("dana@x.example"), ""), typed("dana@x.example,"))
        assertEquals(BurnerRecipients(listOf("dana@x.example"), "al"), typed("dana@x.example; al"))
        assertEquals(
            BurnerRecipients(listOf("dana@x.example", "alex@y.example"), ""),
            typed("dana@x.example\nalex@y.example\n"),
        )
        // what was entered stays, once
        assertEquals(
            BurnerRecipients(listOf("dana@x.example"), ""),
            burnerTyped(BurnerRecipients(listOf("dana@x.example")), "dana@X.example,"),
        )
    }

    @Test
    fun aSpaceEndsAnAddressAndNotAName() {
        assertEquals(BurnerRecipients(listOf("dana@x.example"), ""), typed("dana@x.example "))
        assertEquals(BurnerRecipients(listOf(), "Dana "), typed("Dana "))
        assertEquals(BurnerRecipients(listOf(), "Dana Ortiz <dana@x"), typed("Dana Ortiz <dana@x"))
        assertEquals(BurnerRecipients(listOf("dana@x.example"), ""), typed("Dana Ortiz <dana@x.example>,"))
    }

    @Test
    fun whatIsBeingTypedCountsAndIsEnteredWithoutItsSpaces() {
        val held = BurnerRecipients(listOf("a@x.example"), " b@x.example ")
        assertEquals(listOf("a@x.example", "b@x.example"), held.all)
        assertEquals(BurnerRecipients(listOf("a@x.example", "b@x.example"), ""), burnerEntered(held))
        assertEquals(listOf("a@x.example"), burnerRemoved(burnerEntered(held), "b@x.example").entered)
        assertEquals(BurnerRecipients(), burnerEntered(BurnerRecipients(listOf(), "   ")))
    }

    @Test
    fun aLineOfAddressesLosesItsNamesAndKeepsWhatIsWrong() {
        assertEquals(
            listOf("dana@x.example", "alex@y.example", "not an address"),
            burnerRecipientsIn("\"Ortiz, Dana\" <dana@x.example>, Alex Kim <alex@y.example>; not an address"),
        )
        // two addresses a paste put on one line
        assertEquals(listOf("a@x.example", "b@y.example"), burnerRecipientsIn("a@x.example b@y.example"))
        // a quote or a bracket that is never closed hides nothing after it
        assertEquals(listOf("\"Dana", "b@y.example"), burnerRecipientsIn("\"Dana, b@y.example"))
        assertEquals(listOf("<dana@x.example", "b@y.example"), burnerRecipientsIn("<dana@x.example, b@y.example"))
        assertEquals(listOf<String>(), burnerRecipientsIn(" , ;\n"))
    }

    @Test
    fun anAddressHoldsNothingNobodySees() {
        // a zero width space, a mark that turns text around, a soft hyphen
        val unseen = String(charArrayOf(Char(0x200b), Char(0x202e), Char(0xad), Char(0xfeff)))
        assertEquals(listOf("dana@x.example"), burnerRecipientsIn("da${unseen}na@x.example"))
    }

    @Test
    fun onlyWhatAMailServerCouldReadIsAnAddress() {
        for (address in listOf("dana@x.example", "d.o+tag@sub.x.example", "x@y.zz", "Dana@X.Example")) {
            assertTrue(address, burnerIsAddress(address, settings))
        }
        for (address in listOf(
            "", "dana", "dana@", "@x.example", "dana@x", "dana@.example", "dana@x.", "da na@x.example", "a@b@x.example",
            "<dana@x.example>", "dana@x.example,", "dana@x..example", "\"dana\"@x.example", "dana@[192.0.2.1]", "dana\t@x.example",
        )) {
            assertFalse(address, burnerIsAddress(address, settings))
        }
        val longest = "a".repeat(settings.addressMaxByteCount - "@x.example".length) + "@x.example"
        assertTrue(burnerIsAddress(longest, settings))
        assertFalse(burnerIsAddress("a$longest", settings))
    }

    @Test
    fun aDraftIsAskedForOnlyWholeAndWithinTheBounds() {
        assertEquals(
            BurnerDraft("sam@net.example", listOf("someone@plain.example"), listOf("c@x.example"), listOf("b@x.example"), "s", "t"),
            burnerDraft(
                form().copy(
                    cc = BurnerRecipients(typed = "c@x.example"),
                    bcc = BurnerRecipients(listOf("b@x.example")),
                    subject = "s",
                    text = "t",
                ),
                settings,
            ),
        )
        assertNull(burnerDraft(form(from = ""), settings))
        assertNull(burnerDraft(form().copy(to = BurnerRecipients()), settings))
        assertNull(burnerDraft(form().copy(bcc = BurnerRecipients(listOf("wrong"))), settings))
        assertNull(burnerDraft(form().copy(cc = BurnerRecipients(typed = "wrong")), settings))
        val many = (1..settings.recipientMaxCount).map { "a$it@x.example" }
        assertEquals(many, burnerDraft(form().copy(to = BurnerRecipients(many)), settings)?.to)
        assertNull(burnerDraft(form().copy(to = BurnerRecipients(many), cc = BurnerRecipients(listOf("one@more.example"))), settings))
        // the same address again is the one it is
        assertEquals(many, burnerDraft(form().copy(to = BurnerRecipients(many), cc = BurnerRecipients(listOf("a1@X.example"))), settings)?.to)
    }

    @Test
    fun anAddressToWriteFromIsNoContent() {
        val start = form(from = "")
        assertFalse(burnerWritten(start.copy(from = "sam@net.example"), start))
        assertTrue(burnerWritten(start.copy(subject = "s"), start))
        assertTrue(burnerWritten(start.copy(text = " "), start))
        // typing it again changes nothing
        assertFalse(burnerWritten(start.copy(to = BurnerRecipients(typed = "someone@plain.example")), start))
    }

    @Test
    fun aSubjectIsOneLineWithinTheCoresBound() {
        assertEquals("a b c", burnerSubject("a\nb\tc", settings))
        assertEquals(settings.subjectMaxByteCount, burnerSubject("x".repeat(600), settings).length)
        // a letter of two or four bytes is never cut in half
        val letters = burnerSubject("é".repeat(600), settings)
        assertEquals(settings.subjectMaxByteCount, letters.toByteArray().size)
        val faces = burnerSubject("x" + "😀".repeat(300), settings)
        assertEquals(509, faces.toByteArray().size)
        assertFalse(faces.last().isHighSurrogate())
    }

    private fun book(
        addresses: List<BurnerAddress> = listOf(
            BurnerAddress("admin@net.example", BurnerAddressKind.ADMIN, known = true, mine = false),
            BurnerAddress("bot@net.example", BurnerAddressKind.AGENT, known = true, mine = true),
            BurnerAddress("sam@net.example", BurnerAddressKind.ID, known = true, mine = true),
            BurnerAddress("dana@net.example", BurnerAddressKind.ID, known = true, mine = false),
        ),
        role: String = "owner",
        unavailable: Map<BurnerBookPart, BurnerFailure> = mapOf(),
    ) = BurnerBook(
        coverage = BurnerCoverage.INDEXER,
        coverageCopy = "",
        addresses = addresses,
        groups = listOf(
            BurnerGroup("family@net.example", "family", known = true, manages = true, members = listOf(BurnerMember("1", me = true, addresses = listOf()))),
            BurnerGroup("others@net.example", "others", known = true, manages = true, members = listOf(BurnerMember("2", me = false, addresses = listOf()))),
        ),
        categories = listOf(),
        people = listOf(BurnerPerson("1", role, me = true)),
        unavailable = unavailable,
    )

    @Test
    fun aMessageGoesOutFromThePersonsOwnAddressesAndTheirGroups() {
        assertEquals(listOf("sam@net.example", "family@net.example", "admin@net.example"), burnerFroms(book()))
        assertEquals(listOf("sam@net.example", "family@net.example"), burnerFroms(book(role = "member")))
        assertEquals(
            listOf("sam@net.example", "admin@net.example"),
            burnerFroms(book(unavailable = mapOf(BurnerBookPart.GROUPS to BurnerFailure("MAIL_UNAVAILABLE", "")))),
        )
        // whose each address is comes from the people: without them none is the person's
        assertEquals(listOf<String>(), burnerFroms(book(unavailable = mapOf(BurnerBookPart.PEOPLE to BurnerFailure("MAIL_UNAVAILABLE", "")))))
        assertEquals(listOf<String>(), burnerFroms(book(unavailable = mapOf(BurnerBookPart.ADDRESSES to BurnerFailure("MAIL_UNAVAILABLE", "")))))
    }

    @Test
    fun theAddressFilledInIsTheOneAskedForTheOnlyOneOrTheLast() {
        val froms = listOf("receipts@net.example", "sam@net.example")
        assertEquals("sam@net.example", burnerDefaultFrom(froms, asked = "sam@net.example", last = "receipts@net.example"))
        assertEquals("sam@net.example", burnerDefaultFrom(listOf("sam@net.example"), asked = "other@net.example", last = ""))
        assertEquals("receipts@net.example", burnerDefaultFrom(froms, asked = "", last = "receipts@net.example"))
        // with several and nothing to go by the person says
        assertEquals("", burnerDefaultFrom(froms, asked = "", last = ""))
        assertEquals("", burnerDefaultFrom(froms, asked = "gone@net.example", last = "gone@net.example"))
        assertEquals("", burnerDefaultFrom(listOf(), asked = "", last = ""))
    }

    @Test
    fun anAnswerGoesToWhoItAsksForFromTheAddressItLandedAt() {
        val form = burnerReplyForm(message(), words, settings)
        assertEquals("sam@net.example", form.from)
        assertEquals(listOf("dana@sender.example"), form.to.entered)
        assertEquals(BurnerRecipients(), form.cc)
        assertEquals("Re: Saturday plans", form.subject)
        assertEquals("\n\nAt 7, Dana Ortiz <dana@sender.example> wrote:\n> Still on?\n>\n>> earlier", form.text)
        // a reply address of the sender's own wins
        assertEquals(
            listOf("lists@sender.example", "dana@sender.example"),
            burnerReplyForm(
                message(
                    headers = listOf(
                        BurnerHeader("From", "Dana <dana@sender.example>"),
                        BurnerHeader("reply-to", "Lists <lists@sender.example>, dana@sender.example"),
                    ),
                ),
                words, settings,
            ).to.entered,
        )
        // with no header read, who the list says it is from
        assertEquals(listOf("dana@sender.example"), burnerReplyForm(message(headers = listOf()), words, settings).to.entered)
        // one from nobody goes to nobody
        assertEquals(listOf<String>(), burnerReplyForm(message(from = "<>", headers = listOf()), words, settings).to.entered)
    }

    @Test
    fun anAnswerToWhatThePersonSentGoesToWhomTheySentIt() {
        val form = burnerReplyForm(
            message(
                from = "sam@net.example",
                sent = true,
                headers = listOf(BurnerHeader("From", "sam@net.example"), BurnerHeader("To", "Alex <alex@y.example>, z@y.example")),
            ),
            words, settings,
        )
        assertEquals(listOf("alex@y.example", "z@y.example"), form.to.entered)
    }

    @Test
    fun aSubjectIsMarkedOnceAndAQuoteIsCutWithAMark() {
        assertEquals("RE: plans", burnerReplyForm(message(subject = "RE: plans"), words, settings).subject)
        assertEquals("Re:", burnerReplyForm(message(subject = ""), words, settings).subject)
        assertEquals("Fwd: Re: plans", burnerForwardForm(message(subject = "Re: plans"), words, settings).subject)
        val short = settings.copy(quoteMaxCharCount = 5)
        assertEquals("\n\nAt 7, ${message().mail.from} wrote:\n> 12345\n> …", burnerReplyForm(message(text = "123456"), words, short).text)
        assertTrue(burnerReplyForm(message(text = "12345"), words, short).text.endsWith("\n> 12345"))
        // a letter made of two is never cut in half
        assertTrue(burnerReplyForm(message(text = "1234😀"), words, short).text.endsWith("\n> 1234\n> …"))
    }

    @Test
    fun aSendersMarksThatTurnTextAroundAreTakenOutOfAQuote() {
        val mark = Char(0x202e)
        assertTrue(burnerReplyForm(message(text = "safe${mark}text"), words, settings).text.endsWith("> safetext"))
        assertTrue(burnerForwardForm(message(text = "safe${mark}text"), words, settings).text.endsWith("safetext"))
        assertEquals("Re: plans", burnerReplyForm(message(subject = "pl${mark}ans"), words, settings).subject)
    }

    @Test
    fun aMessageSentOnNamesWhoItWasFromAndGoesToNobodyYet() {
        val form = burnerForwardForm(
            message(
                headers = listOf(
                    BurnerHeader("To", "sam@net.example"),
                    BurnerHeader("From", "Dana <dana@sender.example>"),
                    BurnerHeader("Date", "Wed, 25 Nov 2026 11:02:00 +0000"),
                    BurnerHeader("Subject", "Saturday plans"),
                    BurnerHeader("Message-ID", "<1@sender.example>"),
                ),
                text = "Still on?",
            ),
            words, settings,
        )
        assertEquals("", form.from)
        assertEquals(listOf<String>(), form.recipients)
        assertEquals("Fwd: Saturday plans", form.subject)
        assertEquals(
            "\n\n---------- Forwarded ----------\nFrom: Dana <dana@sender.example>\nDate: Wed, 25 Nov 2026 11:02:00 +0000\n" +
                "Subject: Saturday plans\nTo: sam@net.example\n\nStill on?",
            form.text,
        )
    }

    @Test
    fun nothingOfAMessageIsInACrashReport() {
        val form = BurnerComposeForm(from = "sam@net.example", to = BurnerRecipients(listOf("dana@x.example")), subject = "s", text = "t")
        assertEquals("BurnerComposeForm", form.toString())
        assertEquals("BurnerRecipients", form.to.toString())
        assertEquals("BurnerDraft", burnerDraft(form, settings).toString())
    }
}
