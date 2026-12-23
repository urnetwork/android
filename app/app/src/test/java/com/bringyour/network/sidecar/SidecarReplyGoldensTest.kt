package com.bringyour.network.sidecar

import com.bringyour.network.ui.bot.BotRunJson
import org.junit.Assert.assertEquals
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

    @Test
    fun inferencePolicies() {
        for (name in listOf("policy", "localized", "network-acknowledged")) {
            example("disclosures/$name") {
                val views = BotRunJson.disclosures(it)
                assertEquals(listOf("inference:engy", "inference:local"), views.map { view -> view.id })
                assertEquals(if (name == "policy") "en" else "de", views.first().locale)
                assertEquals(1L, views.first().version)
            }
        }
    }

    @Test
    fun callsWithoutAndroidReadersStillRequireAnSdkVersion() {
        for (name in listOf(
            "book/entry-deleted", "book/password-invalid", "book/settings-saved", "book/settings-unavailable", "book/used-at",
            "support/state-no-host", "support/state-no-token", "support/state-open", "support/state-paused",
            "support/state-reached", "support/state-release-off", "support/state-support-off",
            // the sdk's own view controller reads these
            "support/conversation-empty", "support/conversation-reply", "support/conversation-read-failed",
            "support/conversation-status", "support/conversation-outbox", "support/logs-preview", "support/logs-retained",
            "support/settings", "support/settings-legacy", "support/send-queued", "support/send-continuation",
            "support/send-pending", "support/send-disclosure", "support/send-file-refused", "support/send-files-refused",
            "support/send-file-warning", "support/send-warning", "support/send-hidden", "support/send-limited",
            "support/send-off", "support/send-paused", "support/send-release-off", "support/send-too-long",
        )) {
            checkedSidecarReply(sdkReply(name), allowUnversioned = false)
        }
    }
}
