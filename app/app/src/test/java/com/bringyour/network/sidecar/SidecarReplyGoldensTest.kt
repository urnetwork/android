package com.bringyour.network.sidecar

import com.bringyour.network.ui.account.bridge.bridgeDisclosure
import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerMailJson
import com.bringyour.network.ui.burner.BurnerMailStatus
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.category.BurnerCategoryJson
import com.bringyour.network.ui.burner.category.CategoryChange
import com.bringyour.network.ui.burner.category.CategoryField
import com.bringyour.network.ui.burner.group.BurnerGroupJson
import com.bringyour.network.ui.burner.group.GroupAction
import com.bringyour.network.ui.burner.group.GroupTarget
import com.bringyour.network.ui.burner.search.BurnerSearchJson
import com.bringyour.network.ui.support.SupportAgentSettings
import com.bringyour.network.ui.support.SupportJson
import com.bringyour.network.ui.support.SupportRead
import com.bringyour.network.ui.support.SupportSendAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SDK's own synthetic testdata/app examples, tree f4484016e4f0d5852558b6186d399380d381fc64.
 * Keep the exact bytes in test resources until the versioned AAR and fixtures ship together.
 */
internal fun sdkReply(name: String): String {
    val stream = checkNotNull(SidecarReplyGoldensTest::class.java.getResourceAsStream("/sdk/testdata/app/$name.json")) {
        "Missing SDK golden $name"
    }
    return stream.bufferedReader().use { it.readText() }
}

class SidecarReplyGoldensTest {
    private val entry = "21000000-0000-0000-0000-000000000000"
    private val member = "02000000-0000-0000-0000-000000000000"
    private val group = GroupTarget("family@net.example", "family", "0f000000-0000-0000-0000-000000000000")

    // Check the exact SDK output before testing unknown fields and older, unversioned answers.
    private fun example(name: String, checkAnswer: (String) -> Unit) {
        val reply = sdkReply(name)
        checkedSidecarReply(reply, allowUnversioned = false)
        checkAnswer(reply)
        checkAnswer(reply.replaceFirst("{", """{"future":[{"v":7}],"""))
        checkAnswer(reply.replaceFirst("  \"v\": 1,\n", ""))
    }

    private fun <T> value(read: BurnerRead<T>) = (read as BurnerRead.Ok).value
    private fun <T> value(read: SupportRead<T>) = (read as SupportRead.Ok).value
    private fun failure(read: BurnerRead<*>) = (read as BurnerRead.Failed).failure.code

    @Test
    fun bookInventoryAvailabilityAndReads() {
        example("book/state") {
            val book = value(BurnerJson.book(it))
            assertEquals(3, book.addresses.size)
            assertEquals(entry, book.categories.first().sites.single().entryId)
            assertTrue(book.categories.first().sites.single().hasCode)
            assertEquals(member, book.people.last().memberId)
            assertEquals(group.repoId, value(BurnerSearchJson.book(it)).groupRepos[group.address])
        }
        example("book/state-preferences") {
            assertEquals("sam@net.example", value(BurnerJson.book(it)).addresses.single().address)
        }
        example("book/state-unavailable") {
            assertEquals("MAIL_NOT_CONSENTED", value(BurnerJson.book(it)).unavailable[BurnerBookPart.VAULT]?.code)
        }
        example("book/state-unbound") {
            assertEquals("MAIL_UNAVAILABLE", value(BurnerJson.book(it)).unavailable[BurnerBookPart.PEOPLE]?.code)
        }
        example("book/available") { assertTrue(value(BurnerJson.check(it)).available) }
        example("book/taken") {
            assertFalse(value(BurnerJson.check(it)).available)
            assertEquals("taken", value(BurnerJson.check(it)).reason)
        }
        example("book/no-codes") { assertTrue(value(BurnerJson.codes(it)).isEmpty()) }
        example("book/entry") { assertNull(value(BurnerCategoryJson.secret(it, entry, CategoryField.NOTES))) }
        example("book/entry-absent") {
            assertEquals("MAIL_INVALID", failure(BurnerCategoryJson.secret(it, entry, CategoryField.NOTES)))
        }
    }

    @Test
    fun addressAndCategoryActions() {
        example("book/address") { assertEquals(SidecarAnswer.Done(it), BurnerJson.action(it)) }
        example("book/refused") { assertEquals("MAIL_TAKEN", (BurnerJson.action(it) as SidecarAnswer.Refused).code) }
        val create = CategoryChange.Create("shop.example")
        for (name in listOf("category", "category-saved", "category-without-entry")) {
            example("book/$name") {
                val written = BurnerCategoryJson.written(create, BurnerJson.action(it))
                assertEquals(SidecarAnswer.Done(""), written.answer)
                val created = checkNotNull(written.created)
                assertEquals(name == "category-without-entry", created.noVaultEntry)
                assertEquals(if (created.noVaultEntry) "heron-0937" else "otter-4821", created.label)
            }
        }
        for ((name, change) in mapOf(
            "paused" to CategoryChange.Pause("otter-4821", true),
            "burned" to CategoryChange.Burn("otter-4821"),
            "entry-saved" to CategoryChange.Login(entry),
        )) {
            example("book/$name") {
                assertEquals(SidecarAnswer.Done(""), BurnerCategoryJson.written(change, BurnerJson.action(it)).answer)
            }
        }
    }

    @Test
    fun groupActionsKeepEachMembersOutcome() {
        val actor = "01000000-0000-0000-0000-000000000000"
        val create = GroupAction.Create("family", "Family", false, listOf(member), actor)
        val add = GroupAction.Add(group, listOf(member), actor)
        val remove = GroupAction.Remove(group, member)
        example("book/group") {
            val result = BurnerGroupJson.result(create, it)
            assertEquals(SidecarAnswer.Done(""), result.outcome)
            assertEquals(listOf(member), result.added)
            assertEquals("MAIL_REFUSED", (result.failed.single().answer as SidecarAnswer.Refused).code)
        }
        example("book/member-pending") {
            val result = BurnerGroupJson.result(add, it)
            assertEquals(member, result.failed.single().memberId)
            assertTrue(result.failed.single().answer is SidecarAnswer.ApprovalPending)
        }
        for ((name, code) in mapOf("member-refused" to "MAIL_REFUSED", "member-stale" to "group_changed")) {
            example("book/$name") {
                val result = BurnerGroupJson.result(add, it)
                assertEquals(code, (result.failed.single().answer as SidecarAnswer.Refused).code)
            }
        }
        example("book/member-removed") { assertEquals(SidecarAnswer.Done(""), BurnerGroupJson.result(remove, it).outcome) }
        example("book/group-stale") {
            assertEquals("group_changed", (BurnerGroupJson.result(remove, it).outcome as SidecarAnswer.Refused).code)
        }
        example("book/pending") {
            assertTrue(BurnerGroupJson.result(GroupAction.Delete(group), it).outcome is SidecarAnswer.ApprovalPending)
        }
    }

    @Test
    fun inboxCountsPagesReadsFlagsAndStatus() {
        example("inbox/unread") {
            val counts = value(BurnerJson.unread(it))
            assertEquals(5, counts.inboxes)
            assertEquals(2, counts.categories["otter-4821"])
            assertTrue(counts.complete)
        }
        for (name in listOf("state-unavailable", "unread-unbound")) {
            example("inbox/$name") { assertEquals("MAIL_UNAVAILABLE", failure(BurnerJson.unread(it))) }
        }
        example("inbox/page") {
            val message = value(BurnerMailJson.page(it)).mail.single()
            val landing = value(BurnerSearchJson.landings(it)).messages.single()
            assertEquals("Saturday plans", message.subject)
            assertFalse(message.seen)
            assertEquals(message.repoId, landing.repoId)
            assertEquals(message.id, landing.id)
        }
        example("inbox/empty-page") {
            assertTrue(value(BurnerMailJson.page(it)).mail.isEmpty())
            assertTrue(value(BurnerSearchJson.landings(it)).messages.isEmpty())
        }
        example("inbox/list-unbound") {
            assertEquals("MAIL_UNAVAILABLE", failure(BurnerMailJson.page(it)))
            assertEquals("MAIL_UNAVAILABLE", failure(BurnerSearchJson.landings(it)))
        }
        example("inbox/message") {
            val mail = value(BurnerMailJson.message(it))
            assertEquals("Still on for the market?", mail.text)
            assertTrue(mail.attachments.isEmpty())
        }
        example("inbox/attachment") { assertEquals("agenda.txt", value(BurnerMailJson.message(it)).attachments.single().name) }
        example("inbox/refused") { assertEquals("MAIL_INVALID", failure(BurnerMailJson.message(it))) }
        for ((name, failed) in mapOf("taught" to 0, "teach-failed" to 1)) {
            example("inbox/$name") {
                val result = BurnerJson.action(it) as SidecarAnswer.Done
                assertEquals(failed, BurnerMailJson.teachFailed(result.value))
            }
        }
        example("inbox/status") { assertEquals(BurnerMailStatus(true, false, false), value(BurnerJson.status(it))) }
        example("inbox/status-unbound") { assertEquals(BurnerMailStatus(false, false, null), value(BurnerJson.status(it))) }
        example("inbox/unavailable") { assertEquals("MAIL_UNAVAILABLE", failure(BurnerJson.status(it))) }
    }

    @Test
    fun conversationsLogsAndPersonalSettings() {
        example("support/conversation-empty") { assertTrue(value(SupportJson.conversation(it)).isEmpty()) }
        example("support/conversation-reply") {
            val item = value(SupportJson.conversation(it)).single()
            assertEquals("100171", item.entry)
            assertEquals(2, item.messages.size)
            assertTrue(item.messages.last().reply)
            assertEquals(2000L, item.messages.last().atMillis)
        }
        example("support/conversation-read-failed") {
            val item = value(SupportJson.conversation(it)).single()
            assertEquals("in_progress", item.status)
            assertTrue(item.messages.isEmpty())
        }
        example("support/conversation-status") { assertEquals("1.2.3", value(SupportJson.conversation(it)).single().fixedIn) }
        example("support/conversation-outbox") {
            val items = value(SupportJson.conversation(it))
            assertEquals("01".repeat(16), items[0].waiting.single())
            assertEquals("02".repeat(16), items[1].approvalPending.single())
            assertEquals("03".repeat(16), items[2].notSent.single())
        }
        for (name in listOf("logs-preview", "logs-retained")) {
            example("support/$name") {
                val bundle = value(SupportJson.bundle(it))
                assertEquals(10_000L, bundle.firstMillis)
                assertEquals("started", bundle.events.single().code)
                assertEquals("version" to "1.2.3", bundle.header.first())
            }
        }
        for (name in listOf("settings", "settings-legacy")) {
            example("support/$name") { assertEquals(SupportAgentSettings(false, true), value(SupportJson.agents(it))) }
        }
    }

    @Test
    fun sendOutcomesAndRefusals() {
        for (name in listOf("send-queued", "send-continuation")) {
            example("support/$name") { assertEquals(SupportSendAnswer.Queued("01".repeat(16)), SupportJson.send(it)) }
        }
        example("support/send-pending") {
            assertEquals(SupportSendAnswer.ApprovalPending("02".repeat(16)), SupportJson.send(it))
        }
        for ((name, code) in mapOf(
            "send-disclosure" to "disclosure_required",
            "send-file-refused" to "file_refused",
            "send-files-refused" to "file_refused",
            "send-file-warning" to "secret_warned",
            "send-warning" to "secret_warned",
            "send-hidden" to "hidden_text",
            "send-limited" to "rate_limited",
            "send-off" to "support_off",
            "send-paused" to "support_paused",
            "send-release-off" to "release_off",
            "send-too-long" to "too_long",
        )) {
            example("support/$name") {
                val answer = SupportJson.send(it) as SupportSendAnswer.Refused
                assertEquals(code, answer.code)
                assertTrue(answer.detail.isNotBlank())
            }
        }
    }

    @Test
    fun inferencePoliciesDoNotAuthorizeSupportOrPublishing() {
        for (name in listOf("policy", "localized", "network-acknowledged")) {
            example("disclosures/$name") {
                val views = BotRunJson.disclosures(it)
                assertEquals(listOf("inference:engy", "inference:local"), views.map { view -> view.id })
                assertEquals(if (name == "policy") "en" else "de", views.first().locale)
                assertEquals(1L, views.first().version)
                assertTrue(SupportJson.disclosure(it) is SupportRead.Failed)
                val locale = if (name == "policy") "en" else "de-AT"
                assertTrue(runCatching { bridgeDisclosure(it, locale) }.isFailure)
            }
        }
    }

    @Test
    fun callsWithoutAndroidReadersStillRequireAnSdkVersion() {
        for (name in listOf(
            "book/entry-deleted", "book/password-invalid", "book/settings-saved", "book/settings-unavailable", "book/used-at",
            "support/state-no-host", "support/state-no-token", "support/state-open", "support/state-paused",
            "support/state-reached", "support/state-release-off", "support/state-support-off",
        )) {
            checkedSidecarReply(sdkReply(name), allowUnversioned = false)
        }
    }
}
