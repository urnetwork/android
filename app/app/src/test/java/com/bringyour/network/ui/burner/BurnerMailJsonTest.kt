package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sdk's inbox answers as the app reads them, and the requests it makes.
 * Each fixture is the exact JSON the sdk made over its own test backend
 * (newTestMailReadBackend, sdk 6ddbf487), for the sdk test it is named after,
 * until the sdk publishes goldens (AN-4). Synthetic values only.
 */
class BurnerMailJsonTest {

    private val one =
        """{"id":"202611/4d010000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"sam@net.example","address_kind":"id","time_millis":1794312000010,"from":"Dana <dana@sender.example>","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":false,"flagged":false,"trash":false,"archived":false,"labels":[],"spam":false,"spam_score":0,"trust":"untrusted","tls_label":"validated","code":"482913"}"""

    private val member =
        """{"id":"202611/4d020000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"family@net.example","address_kind":"group","time_millis":1794312000010,"from":"Alex <alex@net.example>","subject":"Potluck list","snippet":"I'll do the pies.","byte_count":4096,"attachment_count":3,"seen":true,"flagged":true,"trash":false,"archived":true,"labels":["archive","receipts"],"spam":false,"spam_score":0,"trust":"member","tls_label":"member-signed"}"""

    private val burner =
        """{"id":"202611/4d030000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"shop@otter-4821.net.example","address_kind":"burner","burner_label":"otter-4821","time_millis":1794312000010,"from":"Dana <dana@sender.example>","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":false,"flagged":false,"trash":false,"archived":false,"labels":[],"spam":false,"spam_score":0,"trust":"untrusted","tls_label":"opportunistic","code":"482913"}"""

    private val spamVerdict =
        """{"id":"202611/4d040000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"sam@net.example","address_kind":"id","time_millis":1794312000010,"from":"Dana <dana@sender.example>","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":false,"flagged":false,"trash":false,"archived":false,"labels":["spam"],"spam":true,"spam_reason":"verdict","spam_score":0,"verdict":"spam","trust":"untrusted","tls_label":"validated"}"""

    private val spamSender =
        """{"id":"202611/4d050000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"sam@net.example","address_kind":"id","time_millis":1794312000010,"from":"Dana <dana@sender.example>","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":false,"flagged":false,"trash":false,"archived":false,"labels":[],"spam":true,"spam_reason":"sender_check","spam_score":1000,"trust":"untrusted","tls_label":"validated"}"""

    private val spamFilter =
        """{"id":"202611/4d060000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"sam@net.example","address_kind":"id","time_millis":1794312000010,"from":"Dana <dana@sender.example>","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":false,"flagged":false,"trash":false,"archived":false,"labels":[],"spam":true,"spam_reason":"filter","spam_score":973,"trust":"untrusted","tls_label":"validated"}"""

    private val sent =
        """{"id":"202611/4d070000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"sam@net.example","address_kind":"id","time_millis":1794312000010,"from":"sam@net.example","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":true,"flagged":false,"trash":false,"archived":false,"labels":["sent"],"spam":false,"spam_score":0,"trust":"member","tls_label":"no label"}"""

    private val notSpam =
        """{"id":"202611/4d080000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"sam@net.example","address_kind":"id","time_millis":1794312000010,"from":"Dana <dana@sender.example>","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":false,"flagged":false,"trash":true,"archived":false,"labels":["not-spam"],"spam":false,"spam_score":0,"verdict":"not_spam","trust":"untrusted","tls_label":"validated","code":"482913"}"""

    private fun page(vararg messages: String, end: String = ""","unreadable":0}""") =
        """{"ok":true,"messages":[${messages.joinToString(",")}]""" + end

    private fun <T> value(read: BurnerRead<T>): T {
        assertTrue("$read", read is BurnerRead.Ok)
        return (read as BurnerRead.Ok<T>).value
    }

    private fun failure(read: BurnerRead<*>): BurnerFailure {
        assertTrue("$read", read is BurnerRead.Failed)
        return (read as BurnerRead.Failed).failure
    }

    private fun mail(json: String): BurnerMail = value(BurnerMailJson.page(page(json))).mail.single()

    // sidecar_mail_inbox_test.go, TestMailInboxListTakesItsRequest

    @Test
    fun aMessageIsReadWhole() {
        assertEquals(
            BurnerMail(
                id = "202611/4d010000-0000-0000-0000-000000000000",
                address = "sam@net.example",
                burnerLabel = "",
                timeMillis = 1794312000010,
                from = "Dana <dana@sender.example>",
                subject = "Saturday plans",
                snippet = "",
                attachmentCount = 0,
                seen = false,
                flagged = false,
                trash = false,
                archived = false,
                sent = false,
                spam = false,
                spamReason = null,
                spamScore = 0,
                verdict = BurnerVerdict.NONE,
                label = BurnerLabel.VALIDATED,
                code = "482913",
                repoId = "0b000000-0000-0000-0000-000000000000",
            ),
            mail(one),
        )
        val group = mail(member)
        assertEquals("family@net.example", group.address)
        assertEquals("0b000000-0000-0000-0000-000000000000", group.repoId)
        assertEquals("I'll do the pies.", group.snippet)
        assertEquals(3, group.attachmentCount)
        assertEquals(listOf(true, true, true), listOf(group.seen, group.flagged, group.archived))
        assertEquals(BurnerLabel.MEMBER, group.label)
        assertEquals("", group.code)
        val category = mail(burner)
        assertEquals("otter-4821", category.burnerLabel)
        assertEquals(BurnerLabel.OPPORTUNISTIC, category.label)
    }

    @Test
    fun aGroupPageKeepsItsCursorAndDoesNotGuessAMissingRepo() {
        val repo = "0b000000-0000-0000-0000-000000000000"
        val previous = member.replace(repo, "1b000000-0000-0000-0000-000000000000")
        val unknown = member.replace(""""repo_id":"$repo",""", "")
        val read = value(BurnerMailJson.page(page(one, previous, unknown, member, end = ""","next_cursor":"older","unreadable":0}""")))
        val scoped = read.forGroup("FAMILY@net.example", repo)
        assertEquals(listOf(mail(member)), scoped.mail)
        assertEquals("older", scoped.nextCursor)
        assertTrue(scoped.unreadable)
    }

    @Test
    fun whySpamIsSpamAndWhatThePersonSaidAreRead() {
        assertEquals(BurnerSpamReason.VERDICT, mail(spamVerdict).spamReason)
        assertEquals(BurnerVerdict.SPAM, mail(spamVerdict).verdict)
        assertEquals(BurnerSpamReason.SENDER_CHECK, mail(spamSender).spamReason)
        assertEquals(BurnerSpamReason.FILTER, mail(spamFilter).spamReason)
        assertEquals(973, mail(spamFilter).spamScore)
        val rescued = mail(notSpam)
        assertEquals(BurnerVerdict.NOT_SPAM, rescued.verdict)
        assertEquals(null, rescued.spamReason)
        assertTrue(rescued.trash)
        assertTrue(mail(sent).sent)
        assertEquals(BurnerLabel.NONE, mail(sent).label)
        assertFalse(mail(one).sent)
    }

    @Test
    fun aWordTheAppDoesNotKnowIsNeverTakenForOneItDoes() {
        assertEquals(BurnerLabel.UNKNOWN, mail(one.replace("\"validated\"", "\"verified\"")).label)
        assertEquals(BurnerSpamReason.UNKNOWN, mail(spamFilter.replace("\"filter\"", "\"model\"")).spamReason)
        assertEquals(BurnerVerdict.NONE, mail(spamVerdict.replace("\"verdict\":\"spam\"", "\"verdict\":\"maybe\"")).verdict)
    }

    @Test
    fun aPageSaysWhereTheNextStartsAndThatMailWasLeftOut() {
        val first = value(
            BurnerMailJson.page(
                page(one, member, end = ""","next_cursor":"1794312000010.4d010000-0000-0000-0000-000000000000","unreadable":2}"""),
            ),
        )
        assertEquals(2, first.mail.size)
        assertEquals("1794312000010.4d010000-0000-0000-0000-000000000000", first.nextCursor)
        assertTrue(first.unreadable)
        // the last page names no next, and an empty one is empty
        val last = value(BurnerMailJson.page("""{"ok":true,"messages":[],"unreadable":0}"""))
        assertEquals(BurnerMailPage(listOf(), nextCursor = "", unreadable = false), last)
    }

    @Test
    fun aRefusedListKeepsItsCodeAndItsWords() {
        assertEquals(
            BurnerFailure("MAIL_INVALID", "mail: invalid: a cursor is one a page named"),
            failure(BurnerMailJson.page("""{"ok":false,"code":"MAIL_INVALID","message":"mail: invalid: a cursor is one a page named"}""")),
        )
        assertEquals(
            BurnerFailure(BurnerFailure.CODE_NO_MAILBOX, "mail: no mailbox here"),
            failure(BurnerMailJson.page("""{"ok":false,"code":"MAIL_NO_MAILBOX","message":"mail: no mailbox here"}""")),
        )
        assertEquals(
            BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "this sidecar cannot read mail yet"),
            failure(BurnerMailJson.page("""{"ok":false,"code":"MAIL_UNAVAILABLE","message":"this sidecar cannot read mail yet"}""")),
        )
    }

    @Test
    fun aPageThatIsNotWholeIsAFailedReadNeverAnEmptyList() {
        for (json in listOf(
            "", "null", "[]", "not json",
            """{"messages":[]}""",
            """{"ok":true}""",
            """{"ok":true,"messages":null}""",
            """{"ok":true,"messages":[{"spam":false,"seen":true}]}""",
            // without these a message would be in the wrong folder, or read
            """{"ok":true,"messages":[{"id":"202611/4d","seen":true}]}""",
            """{"ok":true,"messages":[{"id":"202611/4d","spam":false}]}""",
        )) {
            assertEquals(json, SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerMailJson.page(json)).code)
        }
    }

    // TestMailInboxReadAnswersTheMessage

    @Test
    fun aMessagesOwnPartsAreRead() {
        val message = value(
            BurnerMailJson.message(
                """{"ok":true,"read":{"id":"202611/4d010000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"sam@net.example","address_kind":"id","time_millis":1794312000010,"from":"Dana <dana@sender.example>","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":false,"flagged":false,"trash":false,"archived":false,"labels":[],"spam":false,"spam_score":0,"trust":"untrusted","tls_label":"validated","code":"482913","headers":[{"name":"Subject","value":"Saturday plans"}],"text":"Still on for the market?","attachments":null,"tls_statement":"Validated: a synthetic statement","list_mail":true,"reply_from":"sam@net.example"}}""",
            ),
        )
        assertEquals(mail(one), message.mail)
        assertEquals("Still on for the market?", message.text)
        assertEquals(listOf(BurnerHeader("Subject", "Saturday plans")), message.headers)
        assertEquals(listOf<BurnerAttachment>(), message.attachments)
        assertEquals("Validated: a synthetic statement", message.labelStatement)
        assertEquals("sam@net.example", message.replyFrom)
        assertTrue(message.listMail)
    }

    @Test
    fun aMessagesAttachmentsAreReadAndNoAddressToReplyFromIsNone() {
        val message = value(
            BurnerMailJson.message(
                """{"ok":true,"read":{"id":"202611/4d060000-0000-0000-0000-000000000000","repo_id":"0b000000-0000-0000-0000-000000000000","address":"sam@net.example","address_kind":"id","time_millis":1794312000010,"from":"Dana <dana@sender.example>","subject":"Saturday plans","snippet":"","byte_count":0,"attachment_count":0,"seen":false,"flagged":false,"trash":false,"archived":false,"labels":[],"spam":true,"spam_reason":"filter","spam_score":973,"trust":"untrusted","tls_label":"validated","headers":[{"name":"From","value":"Dana <dana@sender.example>"},{"name":"To","value":"sam@net.example"}],"text":"line one\nline two","attachments":[{"index":0,"name":"plan.pdf","type":"application/pdf","byte_count":204800,"link":"ur://mail/0b000000-0000-0000-0000-000000000000/202611/4d010000-0000-0000-0000-000000000000/0"},{"index":1,"name":"","type":"image/png","byte_count":12,"link":"ur://mail/0b000000-0000-0000-0000-000000000000/202611/4d010000-0000-0000-0000-000000000000/1"}],"tls_statement":"Opportunistic: a synthetic statement"}}""",
            ),
        )
        assertEquals("line one\nline two", message.text)
        assertEquals(
            listOf(BurnerAttachment("plan.pdf", "application/pdf", 204_800), BurnerAttachment("", "image/png", 12)),
            message.attachments,
        )
        assertEquals("", message.replyFrom)
        assertFalse(message.listMail)
        assertEquals(BurnerSpamReason.FILTER, message.mail.spamReason)
    }

    @Test
    fun aMessageThatIsNotThereOrNotWholeIsAFailedRead() {
        assertEquals(
            BurnerFailure(BurnerFailure.CODE_INVALID, "mail view: no such entry"),
            failure(BurnerMailJson.message("""{"ok":false,"code":"MAIL_INVALID","message":"mail view: no such entry"}""")),
        )
        for (json in listOf(
            "", "{}", """{"ok":true}""", """{"ok":true,"read":null}""", """{"ok":true,"read":{}}""",
            // a message without its text is no message with no text
            """{"ok":true,"read":$one}""",
        )) {
            assertEquals(json, SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerMailJson.message(json)).code)
        }
    }

    // TestMailInboxFlagChangesAndTells

    @Test
    fun aFlagsAnswerSaysWhatTheFilterCouldNotLearn() {
        assertEquals(1, BurnerMailJson.teachFailed("""{"ok":true,"teach_failed":1}"""))
        assertEquals(0, BurnerMailJson.teachFailed("""{"ok":true,"taught":1}"""))
        assertEquals(0, BurnerMailJson.teachFailed("not json"))
    }

    // the sdk refuses a field it does not know, so these are its names exactly

    @Test
    fun aListIsAskedForInTheSdksNames() {
        assertEquals(
            """{"folder":"inbox","inboxes":true,"limit":50}""",
            BurnerMailJson.listRequest(BurnerListRequest(BurnerFolder.INBOX, address = "", cursor = "", limit = 50)),
        )
        assertEquals(
            """{"folder":"spam","addresses":["sam@net.example"],"cursor":"1794312000010.4d01","limit":20}""",
            BurnerMailJson.listRequest(
                BurnerListRequest(BurnerFolder.SPAM, address = "sam@net.example", cursor = "1794312000010.4d01", limit = 20),
            ),
        )
        // every folder is a word of the sdk's (sidecar.ParseMailFolder)
        assertEquals(listOf("inbox", "sent", "spam", "archive", "trash"), BurnerFolder.entries.map { it.word })
    }

    @Test
    fun aChangeIsAskedForWithOnlyWhatChanges() {
        val id = "202611/4d010000-0000-0000-0000-000000000000"
        fun request(kind: BurnerChangeKind) = BurnerMailJson.flagRequest(id, kind.flags)
        assertEquals("""{"ids":["$id"],"seen":true}""", request(BurnerChangeKind.SEEN))
        assertEquals("""{"ids":["$id"],"seen":false}""", request(BurnerChangeKind.UNSEEN))
        assertEquals("""{"ids":["$id"],"flagged":true}""", request(BurnerChangeKind.FLAG))
        assertEquals("""{"ids":["$id"],"flagged":false}""", request(BurnerChangeKind.UNFLAG))
        assertEquals("""{"ids":["$id"],"archive":true}""", request(BurnerChangeKind.ARCHIVE))
        assertEquals("""{"ids":["$id"],"archive":false}""", request(BurnerChangeKind.TO_INBOX))
        assertEquals("""{"ids":["$id"],"trash":true}""", request(BurnerChangeKind.TRASH))
        assertEquals("""{"ids":["$id"],"trash":false}""", request(BurnerChangeKind.PUT_BACK))
        assertEquals("""{"ids":["$id"],"verdict":"spam"}""", request(BurnerChangeKind.SPAM))
        assertEquals("""{"ids":["$id"],"verdict":"not_spam"}""", request(BurnerChangeKind.NOT_SPAM))
        // what takes a verdict back where the person had said nothing
        assertEquals(
            """{"ids":["$id"],"verdict":"none"}""",
            BurnerMailJson.flagRequest(id, BurnerFlags(verdict = BurnerVerdict.NONE)),
        )
    }

    @Test
    fun aMessagesTextIsKeptOutOfACrashReport() {
        val message = value(BurnerMailJson.page(page(one)))
        assertFalse("$message", "$message".contains("Saturday"))
        assertFalse("$message", "$message".contains("482913"))
        val malformed = failure(BurnerMailJson.page("""{"ok":true,"messages":[{"subject":"Saturday plans","id":7}]}"""))
        assertEquals(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""), malformed)
    }
}
