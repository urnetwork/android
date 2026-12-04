package com.bringyour.network.ui.burner.category

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.burner.BurnerFolder
import com.bringyour.network.ui.burner.BurnerListRequest
import com.bringyour.network.ui.burner.BurnerMailJson
import com.bringyour.network.ui.burner.BurnerRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerCategoryJsonTest {
    // sdk/sidecar_mail_book_test.go, TestMailBookPutEntryAndEntry.
    private val entry = "21000000-0000-0000-0000-000000000000"
    private val entryReply =
        """{"ok":true,"entry":{"entry_id":"$entry","address":"shop@otter-4821.net.example","password":"a synthetic password","notes":"a synthetic note","urls":[],"has_totp":false,"state":"live"}}"""

    @Test
    fun entryReturnsOnlyTheFieldRequestedForTheSameEntry() {
        val read = BurnerCategoryJson.secret(entryReply, entry, CategoryField.PASSWORD) as BurnerRead.Ok
        assertEquals("a synthetic password", read.value?.text)
        assertFalse(read.toString().contains("a synthetic password"))
        val notes = BurnerCategoryJson.secret(entryReply, entry, CategoryField.NOTES) as BurnerRead.Ok
        assertEquals("a synthetic note", notes.value?.text)
        assertTrue(BurnerCategoryJson.secret(entryReply, "different", CategoryField.NOTES) is BurnerRead.Failed)
    }

    @Test
    fun putLeavesUnchangedFieldsOutAndAnEmptyNoteIn() {
        assertJson(
            """{"entry_id":"$entry","notes":""}""",
            BurnerCategoryJson.request(CategoryChange.Login(entryId = entry, notes = "")),
        )
        assertJson(
            """{"address":"shop@otter-4821.net.example","title":"sign.example","urls":["sign.example"],"password":"sample"}""",
            BurnerCategoryJson.request(
                CategoryChange.Login(
                    entryId = null, address = "shop@otter-4821.net.example", site = "sign.example", password = "sample",
                ),
            ),
        )
        val response = entryReply.replace("{\"ok\":true,", "{\"ok\":true,\"entry_id\":\"$entry\",")
        val ack = BurnerCategoryJson.written(CategoryChange.Login(entry), SidecarAnswers.ofJson(response))
        assertEquals(SidecarAnswer.Done(""), ack.answer)
        assertNull(ack.created)
        assertFalse(ack.toString().contains("a synthetic"))
    }

    @Test
    fun aCreatedAddressCanBeMissingItsLoginAndARefusalIsNotACreation() {
        // TestMailBookActionsAnswerAndTellListeners and the SDK's no_vault_entry answer.
        val create = CategoryChange.Create("shop.example")
        assertJson("""{"site":"shop.example"}""", BurnerCategoryJson.request(create))
        val partial = SidecarAnswers.ofJson(
            """{"ok":true,"address":"shop@otter-4821.net.example","label":"otter-4821","no_vault_entry":true,"coverage_copy":"Coverage"}""",
        )
        assertEquals(
            CategoryCreated("otter-4821", "shop@otter-4821.net.example", "Coverage", true),
            BurnerCategoryJson.written(create, partial).created,
        )
        val waiting = SidecarAnswer.ApprovalPending("approval")
        assertEquals(CategoryWrite(waiting), BurnerCategoryJson.written(create, waiting))
        val malformed = BurnerCategoryJson.written(create, SidecarAnswers.ofJson("""{"ok":true}"""))
        assertEquals(SidecarAnswers.CODE_MALFORMED_ANSWER, (malformed.answer as SidecarAnswer.Refused).code)
        assertNull(malformed.created)
    }

    @Test
    fun categoryMailListsUseTheBurnerLabelPlusFolderAndCursor() {
        // sdk/sidecar_mail_inbox_test.go, TestMailInboxListTakesItsRequest.
        assertJson(
            """{"folder":"archive","burner_labels":["otter-4821"],"cursor":"next","limit":20}""",
            BurnerMailJson.listRequest(BurnerListRequest(BurnerFolder.ARCHIVE, "", "next", 20, "otter-4821")),
        )
        assertJson(
            """{"folder":"inbox","burner_labels":[""],"limit":20}""",
            BurnerMailJson.listRequest(BurnerListRequest(BurnerFolder.INBOX, "", "", 20, "")),
        )
    }

    private fun assertJson(wanted: String, actual: String) {
        assertEquals(SidecarJson.parseToJsonElement(wanted), SidecarJson.parseToJsonElement(actual))
    }
}
