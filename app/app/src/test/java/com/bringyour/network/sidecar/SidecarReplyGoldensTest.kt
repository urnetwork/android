package com.bringyour.network.sidecar

import com.bringyour.network.ui.account.bridge.bridgeDisclosure
import com.bringyour.network.ui.bot.BotRunJson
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

    // Check the exact SDK output before testing unknown fields and older, unversioned answers.
    private fun example(name: String, checkAnswer: (String) -> Unit) {
        val reply = sdkReply(name)
        checkedSidecarReply(reply, allowUnversioned = false)
        checkAnswer(reply)
        checkAnswer(reply.replaceFirst("{", """{"future":[{"v":7}],"""))
        checkAnswer(reply.replaceFirst("  \"v\": 1,\n", ""))
    }

    private fun <T> value(read: SupportRead<T>) = (read as SupportRead.Ok).value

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
