package com.bringyour.network.sidecar

import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.support.supportNotificationOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SidecarReplyVersionTest {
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
    fun unreadableDisclosureRepliesNeverIndicateSuccess() {
        for (field in invalidFields) {
            val bad = sdkReply("disclosures/policy").replaceFirst("\"v\": 1", field)
            assertThrows(IllegalArgumentException::class.java) { BotRunJson.disclosures(bad) }
        }
    }

    @Test
    fun asynchronousNotificationsKeepTheirOwnContract() {
        assertEquals("100171", supportNotificationOf("""{"entry":"100171","kind":"reply","v":2}""")?.entry)
    }
}
