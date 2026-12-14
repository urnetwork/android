package com.bringyour.network.sidecar

import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerMailJson
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.category.BurnerCategoryJson
import com.bringyour.network.ui.burner.category.CategoryField
import com.bringyour.network.ui.burner.group.BurnerGroupJson
import com.bringyour.network.ui.burner.group.GroupAction
import com.bringyour.network.ui.burner.group.GroupResult
import com.bringyour.network.ui.burner.group.GroupTarget
import com.bringyour.network.ui.burner.search.BurnerSearchJson
import com.bringyour.network.ui.support.SupportJson
import com.bringyour.network.ui.support.SupportRead
import com.bringyour.network.ui.support.SupportSendAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SidecarReplyVersionTest {
    private val malformed = SidecarAnswer.Refused(SidecarAnswers.CODE_MALFORMED_ANSWER, "")
    private val failed = BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))
    private val invalidFields = listOf(
        "0", "2", "1.0", "1e0", "\"1\"", "null", "true", "{}", "[1]",
    ).map { "\"v\":$it" } + listOf(
        "\"v\":1,\"v\":1", "\"v\":2,\"v\":1", "\"v\":1,\"v\":2",
        "\"\\u0076\":2,\"v\":1", "\"v\":1,\"\\u0076\":1",
    )

    @Test
    fun theSdkContractRequiresOneRootIntegerEvenWhenAnOlderSdkMayOmitIt() {
        // The SDK's TestAppAnswerVersion, including a nested version and an escaped key.
        for (reply in listOf("""{"v":1}""", """{ "items":[{"v":3}], "v": 1 }""", """{"\u0076":1}""")) {
            assertEquals(reply, checkedSidecarReply(reply, allowUnversioned = false))
        }
        for (reply in listOf("{}", """{"nested":{"v":1}}""", """{"V":1}""")) {
            assertThrows(IllegalArgumentException::class.java) { checkedSidecarReply(reply, allowUnversioned = false) }
        }
        val legacy = """{"ok":true,"future":{"v":4}}"""
        assertEquals(legacy, checkedSidecarReply(legacy))
        for (reply in listOf("", "null", """[{"v":1}]""", """{"v":1}{}""") + invalidFields.map { "{$it}" }) {
            for (legacyAllowed in listOf(false, true)) {
                assertThrows(IllegalArgumentException::class.java) { checkedSidecarReply(reply, legacyAllowed) }
            }
        }
    }

    @Test
    fun mailRejectsUnsupportedReadsRefusalsAndPendingActionsBeforeUsingTheirPayload() {
        val group = GroupTarget("family@net.example", "family", "0f000000-0000-0000-0000-000000000000")
        for (field in invalidFields) {
            fun bad(name: String) = sdkReply(name).replaceFirst("\"v\": 1", field)
            assertEquals(failed, BurnerJson.book(bad("book/state")))
            assertEquals(failed, BurnerSearchJson.book(bad("book/state")))
            assertEquals(failed, BurnerJson.codes(bad("book/no-codes")))
            assertEquals(failed, BurnerJson.check(bad("book/available")))
            val id = "21000000-0000-0000-0000-000000000000"
            assertEquals(failed, BurnerCategoryJson.secret(bad("book/entry"), id, CategoryField.NOTES))
            for (name in listOf("book/address", "book/refused", "book/pending", "book/entry-saved", "inbox/teach-failed")) {
                assertEquals(malformed, BurnerJson.action(bad(name)))
            }
            // No member failures or pending approvals from an unsupported reply may reach the screen.
            val add = GroupAction.Add(group, listOf(id), id)
            assertEquals(GroupResult(malformed), BurnerGroupJson.result(add, bad("book/member-pending")))
            assertEquals(failed, BurnerJson.unread(bad("inbox/unread")))
            assertEquals(failed, BurnerJson.status(bad("inbox/status")))
            assertEquals(failed, BurnerMailJson.page(bad("inbox/page")))
            assertEquals(failed, BurnerSearchJson.landings(bad("inbox/page")))
            assertEquals(failed, BurnerMailJson.message(bad("inbox/refused")))
        }
    }

    @Test
    fun unreadableSupportAndDisclosureRepliesNeverIndicateSuccess() {
        for (field in invalidFields) {
            fun bad(name: String) = sdkReply(name).replaceFirst("\"v\": 1", field)
            assertTrue(SupportJson.conversation(bad("support/conversation-reply")) is SupportRead.Failed)
            assertTrue(SupportJson.bundle(bad("support/logs-preview")) is SupportRead.Failed)
            assertTrue(SupportJson.agents(bad("support/settings")) is SupportRead.Failed)
            for (name in listOf("send-queued", "send-pending", "send-off")) {
                assertEquals(SupportSendAnswer.Unreadable, SupportJson.send(bad("support/$name")))
            }
            assertThrows(IllegalArgumentException::class.java) { BotRunJson.disclosures(bad("disclosures/policy")) }
        }
        val error = SupportJson.conversation("""{"items":[],"v":"private text"}""") as SupportRead.Failed
        assertTrue("private text" !in error.message)
    }

    @Test
    fun unrelatedTeamActionsAndAsynchronousNotificationsKeepTheirOwnContracts() {
        val invite = GroupAction.Invite("owner", "guest@example.test")
        val reply = """{"ok":true,"invite":"synthetic","v":2}"""
        assertEquals(SidecarAnswer.Done(""), BurnerGroupJson.result(invite, reply).outcome)
        assertEquals("100171", SupportJson.notification("""{"entry":"100171","kind":"reply","v":2}""")?.entry)
    }
}
