package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sdk's mail answers as the app reads them. Each fixture is the exact
 * JSON the sdk made over its own test backends (newTestMailBookBackend and
 * newTestMailReadBackend, sdk 6ddbf487), for the sdk test it is named after,
 * until the sdk publishes goldens (AN-4). Synthetic values only.
 */
class BurnerJsonTest {

    private val copy =
        "A phone alone cannot reliably receive mail: an indexer, an always-on device (a desktop ur daemon, a NAS or VPS), is needed; time-sensitive codes may not arrive"

    // sdk sidecar_mail_book_test.go, TestMailBookStateJoinsCategoriesAndCarriesNoSecrets
    private val book =
        """{"coverage":"foreground-only","coverage_copy":"$copy","addresses":[{"address":"admin@net.example","kind":"admin","known":true,"mine":true},{"address":"sam@net.example","kind":"id","known":true,"mine":true},{"address":"dana@net.example","kind":"id","known":true,"mine":false}],"groups":[{"address":"family@net.example","local_part":"family","repo_id":"0f000000-0000-0000-0000-000000000000","known":true,"manages":true,"members":[{"member_id":"01000000-0000-0000-0000-000000000000","me":true,"addresses":["admin@net.example","sam@net.example"]},{"member_id":"02000000-0000-0000-0000-000000000000","addresses":["dana@net.example"]}]}],"categories":[{"label":"otter-4821","domain":"otter-4821.net.example","addresses":["shop@otter-4821.net.example"],"state":"live","created_millis":1000,"sites":[{"entry_id":"21000000-0000-0000-0000-000000000000","address":"shop@otter-4821.net.example","title":"shop.example","username":"shop@otter-4821.net.example","urls":["https://shop.example/login"],"has_password":true,"has_notes":true,"has_totp":true,"created_millis":1100,"state":"live"}]},{"label":"heron-0937","domain":"heron-0937.net.example","addresses":[],"state":"paused","created_millis":2000,"sites":[]}],"entries":[{"entry_id":"22000000-0000-0000-0000-000000000000","address":"sam@net.example","title":"a login for the main address","urls":[],"has_password":false,"has_notes":false,"has_totp":false,"state":"live"}],"people":[{"member_id":"01000000-0000-0000-0000-000000000000","role":"owner","me":true,"addresses":["admin@net.example","sam@net.example"]},{"member_id":"02000000-0000-0000-0000-000000000000","role":"member","addresses":["dana@net.example"]}]}"""

    private fun <T> value(read: BurnerRead<T>): T {
        assertTrue("$read", read is BurnerRead.Ok)
        return (read as BurnerRead.Ok<T>).value
    }

    private fun failure(read: BurnerRead<*>): BurnerFailure {
        assertTrue("$read", read is BurnerRead.Failed)
        return (read as BurnerRead.Failed).failure
    }

    @Test
    fun theBookIsReadWhole() {
        val state = value(BurnerJson.book(book))
        assertEquals(BurnerCoverage.FOREGROUND_ONLY, state.coverage)
        assertEquals(copy, state.coverageCopy)
        assertEquals(
            listOf(
                BurnerAddress("admin@net.example", BurnerAddressKind.ADMIN, known = true, mine = true),
                BurnerAddress("sam@net.example", BurnerAddressKind.ID, known = true, mine = true),
                BurnerAddress("dana@net.example", BurnerAddressKind.ID, known = true, mine = false),
            ),
            state.addresses,
        )
        assertEquals(
            listOf(
                BurnerGroup(
                    address = "family@net.example", localPart = "family", known = true, manages = true,
                    members = listOf(
                        BurnerMember("01000000-0000-0000-0000-000000000000", me = true, listOf("admin@net.example", "sam@net.example")),
                        BurnerMember("02000000-0000-0000-0000-000000000000", me = false, listOf("dana@net.example")),
                    ),
                    repoId = "0f000000-0000-0000-0000-000000000000",
                ),
            ),
            state.groups,
        )
        assertEquals(
            listOf(
                BurnerCategory(
                    label = "otter-4821", domain = "otter-4821.net.example",
                    addresses = listOf("shop@otter-4821.net.example"), state = BurnerCategoryState.LIVE,
                    sites = listOf(
                        BurnerSite(
                            entryId = "21000000-0000-0000-0000-000000000000", address = "shop@otter-4821.net.example",
                            title = "shop.example", urls = listOf("https://shop.example/login"),
                            hasPassword = true, hasNotes = true, hasCode = true, burned = false,
                            username = "shop@otter-4821.net.example",
                        ),
                    ),
                    createdMillis = 1000,
                ),
                BurnerCategory(
                    label = "heron-0937", domain = "heron-0937.net.example", addresses = listOf(),
                    state = BurnerCategoryState.PAUSED, sites = listOf(),
                    createdMillis = 2000,
                ),
            ),
            state.categories,
        )
        assertEquals(
            listOf(
                BurnerPerson(
                    "01000000-0000-0000-0000-000000000000", "owner", me = true,
                    addresses = listOf("admin@net.example", "sam@net.example"),
                ),
                BurnerPerson(
                    "02000000-0000-0000-0000-000000000000", "member", me = false,
                    addresses = listOf("dana@net.example"),
                ),
            ),
            state.people,
        )
        assertEquals(mapOf<BurnerBookPart, BurnerFailure>(), state.unavailable)
    }

    @Test
    fun aPartTheSdkCouldNotReadKeepsItsCodeAndWordsAndTheRestIsRead() {
        // TestMailBookStateNamesThePartsItCouldNotRead
        val state = value(
            BurnerJson.book(
                """{"coverage":"foreground-only","coverage_copy":"$copy","addresses":[],"groups":[],"categories":[{"label":"otter-4821","domain":"otter-4821.net.example","addresses":[],"state":"live","created_millis":1000,"sites":[]}],"entries":[],"people":[],"unavailable":[{"part":"coverage","code":"MAIL_REFUSED","message":"synthetic"},{"part":"vault","code":"MAIL_NOT_CONSENTED","message":"mail vault: not a consented device of the mailbox's owner"}]}""",
            ),
        )
        assertEquals(
            mapOf(
                BurnerBookPart.COVERAGE to BurnerFailure("MAIL_REFUSED", "synthetic"),
                BurnerBookPart.VAULT to BurnerFailure(
                    BurnerFailure.CODE_NOT_CONSENTED,
                    "mail vault: not a consented device of the mailbox's owner",
                ),
            ),
            state.unavailable,
        )
        assertEquals(1, state.categories.size)
        // every part the sdk names is one the app knows
        for (word in listOf("coverage", "addresses", "groups", "categories", "vault", "people")) {
            assertTrue(word, BurnerBookPart.entries.any { it.word == word })
        }
    }

    @Test
    fun theCoverageClaimsAnIndexerOnlyWhereTheSdkSaysSo() {
        fun coverage(word: String) =
            value(BurnerJson.book("""{"coverage":"$word","addresses":[],"groups":[],"categories":[],"entries":[],"people":[]}""")).coverage
        assertEquals(BurnerCoverage.INDEXER, coverage("indexer"))
        assertEquals(BurnerCoverage.NONE, coverage("none"))
        assertEquals(BurnerCoverage.FOREGROUND_ONLY, coverage("foreground-only"))
        assertEquals(BurnerCoverage.FOREGROUND_ONLY, coverage("a word of a newer sdk"))
        // under an indexer the sdk writes no copy
        assertEquals("", value(BurnerJson.book("""{"coverage":"indexer","addresses":[],"groups":[],"categories":[],"entries":[],"people":[]}""")).coverageCopy)
    }

    @Test
    fun aBookThatIsNotWholeIsAFailedReadNeverAnEmptyBook() {
        // an empty book would ask the person for an address they may have
        for (json in listOf(
            "", "no", "[]", "{}",
            """{"coverage":"none"}""",
            """{"coverage":"none","addresses":[],"groups":[],"categories":[]}""",
            """{"coverage":"none","addresses":null,"groups":[],"categories":[],"people":[]}""",
            """{"addresses":[],"groups":[],"categories":[],"people":[]}""",
            """{"coverage":"none","addresses":[{"address":7}],"groups":[],"categories":[],"people":[]}""",
        )) {
            assertEquals(json, SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerJson.book(json)).code)
        }
    }

    @Test
    fun aMalformedAnswersTextIsNeverKept() {
        // the decoder's own words quote what it read
        val quoted = """{"coverage":"none","addresses":[{"address":"secret@net.example","known":"x"}],"groups":[],"categories":[],"people":[]}"""
        assertEquals(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""), failure(BurnerJson.book(quoted)))
        assertEquals("", failure(BurnerJson.codes("""{"ok":true,"codes":[{"code":418207,"time_millis":"x"}]}""")).message)
        assertEquals("", failure(BurnerJson.unread("""{"addresses":[{"address":"secret@net.example","unread":"x"}]}""")).message)
        assertEquals("", failure(BurnerJson.check("""{"ok":true,"address":"secret@net.example"}""")).message)
    }

    @Test
    fun anAddressKindTheAppDoesNotKnowIsLeftOut() {
        val state = value(
            BurnerJson.book(
                """{"coverage":"none","addresses":[{"address":"bot@net.example","kind":"agent","mine":true},{"address":"x@net.example","kind":"new-kind","mine":true},{"address":"","kind":"id","mine":true}],"groups":[],"categories":[{"label":"maple-5512","state":"a new state"},{"label":""}],"people":[]}""",
            ),
        )
        assertEquals(listOf("bot@net.example"), state.addresses.map { it.address })
        // not said to be known: no receiver takes its mail
        assertFalse(state.addresses.single().known)
        assertEquals(listOf(BurnerCategoryState.UNKNOWN), state.categories.map { it.state })
    }

    @Test
    fun theCountsAreReadByAddressAndByCategory() {
        // sdk sidecar_mail_inbox_test.go, TestMailInboxStateCarriesTheCounts
        val unread = value(
            BurnerJson.unread(
                """{"addresses":[{"address":"sam@net.example","kind":"id","unread":5}],"burners":[{"label":"otter-4821","unread":2}],"inboxes":5,"complete":true,"newest_id":"202611/4d010000-0000-0000-0000-000000000000","newest_time_millis":1794312000010}""",
            ),
        )
        assertEquals(
            BurnerUnread(
                addresses = mapOf("sam@net.example" to 5), categories = mapOf("otter-4821" to 2),
                inboxes = 5, complete = true, newestMillis = 1_794_312_000_010,
            ),
            unread,
        )
        // the core spells an address as it came: counts are looked up in lower case
        val spelled = value(
            BurnerJson.unread("""{"addresses":[{"address":"Sam@Net.example","unread":1}],"burners":[],"inboxes":1,"complete":false}"""),
        )
        assertEquals(mapOf("sam@net.example" to 1), spelled.addresses)
        assertFalse(spelled.complete)
        assertEquals(0L, spelled.newestMillis)
    }

    @Test
    fun countsThatCouldNotBeReadAreNoCounts() {
        // the same test's refusal: zeros that are not counts
        assertEquals(
            BurnerFailure("MAIL_NO_MAILBOX", "mail: no mailbox here"),
            failure(
                BurnerJson.unread(
                    """{"addresses":[],"burners":[],"inboxes":0,"complete":false,"unavailable":[{"part":"unread","code":"MAIL_NO_MAILBOX","message":"mail: no mailbox here"}]}""",
                ),
            ),
        )
        for (json in listOf(
            "", "no", "{}",
            """{"addresses":[],"burners":[],"complete":true}""",
            """{"addresses":[],"burners":[],"inboxes":0}""",
            """{"addresses":[],"inboxes":0,"complete":true}""",
            """{"addresses":[],"burners":[],"inboxes":-1,"complete":true}""",
            """{"addresses":[{"address":"sam@net.example","unread":-2}],"burners":[],"inboxes":0,"complete":true}""",
        )) {
            assertEquals(json, SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerJson.unread(json)).code)
        }
    }

    @Test
    fun theStatusIsReadAndItsRefusalKeepsItsCode() {
        // TestMailInboxStatusAndNoReadBackend
        assertEquals(
            BurnerMailStatus(enabled = true, storageFull = false, mailIndexer = false),
            value(
                BurnerJson.status(
                    """{"ok":true,"status":{"enabled":true,"receiving":true,"listening":false,"serving":false,"mail_indexer":false,"mail_indexer_known":true,"prompt":"$copy"}}""",
                ),
            ),
        )
        assertEquals(
            BurnerMailStatus(enabled = true, storageFull = true, mailIndexer = true),
            value(
                BurnerJson.status(
                    """{"ok":true,"status":{"enabled":true,"storage_full":true,"receiving":true,"listening":true,"serving":true,"mail_indexer":true,"mail_indexer_known":true}}""",
                ),
            ),
        )
        assertEquals(
            BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "this sidecar cannot read mail yet"),
            failure(BurnerJson.status("""{"ok":false,"code":"MAIL_UNAVAILABLE","message":"this sidecar cannot read mail yet"}""")),
        )
        for (json in listOf("", "no", "{}", """{"ok":true}""", """{"ok":true,"status":{}}""")) {
            assertEquals(json, SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerJson.status(json)).code)
        }
    }

    @Test
    fun theIndexerEnclavesNoticeIsItsWordsAndNeverDropped() {
        val status = { fields: String -> BurnerJson.status("""{"ok":true,"status":{"enabled":true$fields}}""") }
        assertEquals("", value(status("")).indexerNotice)
        assertEquals("", value(status(""","indexer_notice":null""")).indexerNotice)
        assertEquals(
            "An indexer in an enclave at a synthetic provider was set up by dana.",
            value(
                status(
                    ""","indexer_notice":{"enclave_id":"31000000-0000-0000-0000-000000000000","set_up_by_name":"dana","reads_from_ms":1,""" +
                        """"text":"An indexer in an enclave at a synthetic provider was set up by dana."}""",
                ),
            ).indexerNotice,
        )
        for (notice in listOf("""{"enclave_id":"31000000-0000-0000-0000-000000000000"}""", """{"text":""}""", """{"text":7}""", "[]", "\"words\"")) {
            assertEquals(notice, SidecarAnswers.CODE_MALFORMED_ANSWER, failure(status(""","indexer_notice":$notice""")).code)
        }
    }

    @Test
    fun indexerStandingRequiresAnExplicitBooleanPair() {
        for (indexerFields in listOf(
            "",
            ""","mail_indexer_known":true""",
            ""","mail_indexer":false""",
            ""","mail_indexer":true""",
            ""","mail_indexer":false,"mail_indexer_known":false""",
            ""","mail_indexer":true,"mail_indexer_known":false""",
            ""","mail_indexer":null,"mail_indexer_known":true""",
            ""","mail_indexer":true,"mail_indexer_known":null""",
            ""","mail_indexer":"false","mail_indexer_known":true""",
            ""","mail_indexer":false,"mail_indexer_known":"true" """,
            ""","mail_indexer":0,"mail_indexer_known":true""",
            ""","mail_indexer":{},"mail_indexer_known":true""",
            ""","mail_indexer":true,"mail_indexer_known":[]""",
            ""","MAIL_INDEXER":false,"mail_indexer_known":true""",
        )) {
            val json = """{"ok":true,"status":{"enabled":true,"receiving":true,"serving":true$indexerFields}}"""
            assertNull(json, value(BurnerJson.status(json)).mailIndexer)
        }
    }

    @Test
    fun mixedCaseBooleanLiteralsCannotProveIndexerStandingOrAbsence() {
        for (fields in listOf(
            """"mail_indexer":False,"mail_indexer_known":true""",
            """"mail_indexer":TrUe,"mail_indexer_known":true""",
            """"mail_indexer":true,"mail_indexer_known":TRUE""",
        )) {
            val json = """{"ok":true,"status":{"enabled":true,$fields}}"""
            when (val status = BurnerJson.status(json)) {
                is BurnerRead.Ok -> assertNull(json, status.value.mailIndexer)
                is BurnerRead.Failed -> assertEquals(json, SidecarAnswers.CODE_MALFORMED_ANSWER, status.failure.code)
            }
        }
    }

    @Test
    fun duplicateIndexerFieldsAndStatusContainersAreRefused() {
        for (fields in listOf(
            """"mail_indexer":true,"mail_indexer":false,"mail_indexer_known":true""",
            """"mail_indexer":false,"mail_indexer":true,"mail_indexer_known":true""",
            """"mail_indexer_known":false,"mail_indexer":false,"mail_indexer_known":true""",
            """"mail_indexer_known":true,"mail_indexer":false,"mail_indexer_known":false""",
        )) {
            val json = """{"ok":true,"status":{"enabled":true,$fields}}"""
            assertEquals(json, SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerJson.status(json)).code)
        }
        val absent = """{"enabled":true,"mail_indexer_known":true,"mail_indexer":false}"""
        val standing = """{"enabled":true,"mail_indexer_known":true,"mail_indexer":true}"""
        val json = """{"ok":true,"status":$absent,"status":$standing}"""
        assertEquals(json, SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerJson.status(json)).code)
    }

    @Test
    fun theCodesKeepTheSdksOrderAndAnAnswerWithNoneIsNone() {
        val codes = value(
            BurnerJson.codes(
                """{"ok":true,"codes":[{"code":"418207","source":"vault","entry_id":"21000000-0000-0000-0000-000000000000","address":"shop@otter-4821.net.example","time_millis":1796083200000,"expires_millis":1796083230000},{"code":"092551","source":"mail","address":"shop@otter-4821.net.example","message_id":"4d010000-0000-0000-0000-000000000000","month":202611,"time_millis":1796083190000}]}""",
            ),
        )
        assertEquals(
            listOf(
                BurnerCode(
                    code = "418207", fromLogin = true, entryId = "21000000-0000-0000-0000-000000000000",
                    address = "shop@otter-4821.net.example", timeMillis = 1_796_083_200_000, expiresMillis = 1_796_083_230_000,
                ),
                BurnerCode(
                    code = "092551", fromLogin = false, entryId = "",
                    address = "shop@otter-4821.net.example", timeMillis = 1_796_083_190_000, expiresMillis = 0,
                ),
            ),
            codes,
        )
        // the sdk leaves an empty list out
        assertEquals(listOf<BurnerCode>(), value(BurnerJson.codes("""{"ok":true}""")))
        assertEquals(
            BurnerFailure(BurnerFailure.CODE_NO_MAILBOX, "mail: no mailbox here"),
            failure(BurnerJson.codes("""{"ok":false,"code":"MAIL_NO_MAILBOX","message":"mail: no mailbox here"}""")),
        )
        // an answer that does not say ok is none, and a code without its text is no code
        assertEquals(SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerJson.codes("{}")).code)
        assertEquals(listOf<BurnerCode>(), value(BurnerJson.codes("""{"ok":true,"codes":[null,{"source":"mail"}]}""")))
    }

    @Test
    fun aCodeIsKeptOutOfALogsText() {
        val code = BurnerCode("418207", fromLogin = true, entryId = "", address = "", timeMillis = 0, expiresMillis = 0)
        assertFalse(code.toString().contains("418207"))
        assertFalse(BurnerRead.Ok(listOf(code)).toString().contains("418207"))
        val chip = BurnerCodeChip(text = "418 207", code = "418207", site = "", startMillis = 0, endMillis = 0)
        assertFalse(chip.toString().contains("418"))
    }

    @Test
    fun aNamesCheckIsReadWithItsReason() {
        // TestMailBookCheckAddress
        assertEquals(
            BurnerAddressCheck("receipts@net.example", available = true, reason = ""),
            value(BurnerJson.check("""{"ok":true,"address":"receipts@net.example","available":true}""")),
        )
        assertEquals(
            BurnerAddressCheck("sam@net.example", available = false, reason = BurnerAddressCheck.REASON_TAKEN),
            value(BurnerJson.check("""{"ok":true,"address":"sam@net.example","available":false,"reason":"taken"}""")),
        )
        assertEquals(
            BurnerAddressCheck.REASON_RESERVED,
            value(BurnerJson.check("""{"ok":true,"address":"postmaster@net.example","available":false,"reason":"reserved"}""")).reason,
        )
        assertEquals(
            BurnerAddressCheck.REASON_INVALID,
            value(BurnerJson.check("""{"ok":true,"address":"-bad@net.example","available":false,"reason":"invalid"}""")).reason,
        )
        // no domain to spell it under
        assertEquals("", value(BurnerJson.check("""{"ok":true,"available":true}""")).address)
        assertEquals(
            BurnerFailure(BurnerFailure.CODE_NO_MAILBOX, "mail: the network has no mailcfg"),
            failure(BurnerJson.check("""{"ok":false,"code":"MAIL_NO_MAILBOX","message":"mail: the network has no mailcfg"}""")),
        )
        // no verdict is never a yes
        assertEquals(SidecarAnswers.CODE_MALFORMED_ANSWER, failure(BurnerJson.check("""{"ok":true}""")).code)
    }

    @Test
    fun aCreatesRequestNamesTheNameAloneAndItsAnswersAreTheSharedShapes() {
        // the sdk refuses a field it does not know
        assertEquals("""{"local_part":"receipts"}""", BurnerJson.createAddressRequest("receipts"))
        assertEquals("""{"local_part":"a\"b"}""", BurnerJson.createAddressRequest("a\"b"))
        // TestMailBookActionsAnswerAndTellListeners, through the shared reader
        assertTrue(SidecarAnswers.ofJson("""{"ok":true,"address":"receipts@net.example"}""") is SidecarAnswer.Done)
        assertEquals(
            SidecarAnswer.Refused("MAIL_TAKEN", "mail config: the address is taken"),
            SidecarAnswers.ofJson("""{"ok":false,"code":"MAIL_TAKEN","message":"mail config: the address is taken"}"""),
        )
        assertEquals(
            SidecarAnswer.ApprovalPending("01020300-0000-0000-0000-000000000000"),
            SidecarAnswers.ofJson("""{"ok":false,"approval_id":"01020300-0000-0000-0000-000000000000"}"""),
        )
    }
}
