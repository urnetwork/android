package com.bringyour.network.ui.bot.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A rendered message may contain ids of its own. Only the checked run field can open T10. */
class DeliveryTargetTest {
    private val typedRun = "7646289c-6f4c-416f-8a97-d726d9707de0"
    private val device = "40c9c168-4117-4aba-8753-c41810794250"
    private val approval = "bbc29016-d4cd-4980-8393-d2cf44766308"

    @Test
    fun onlyTheEligibleSingleRequestHasAnOpenRunTarget() {
        fun target(
            kind: String = "request",
            action: String = DELIVERY_REVIEW,
            run: String = typedRun,
            id: String = approval,
            requester: String = device,
            template: Boolean = false,
            uses: Long = 1L,
            channel: String = "device",
            refused: String = "",
            text: String = "Run $device\nRecipient and action",
        ) = deliveryTarget(kind, action, run, id, requester, template, uses, channel, refused, text)

        assertEquals(typedRun, target())
        assertEquals(typedRun, target(channel = "presence"))
        assertNull(target(kind = "access_request"))
        assertNull(target(action = "mail_send"))
        assertNull(target(run = ""))
        assertNull(target(run = "00000000-0000-0000-0000-000000000000"))
        assertNull(target(id = ""))
        assertNull(target(requester = ""))
        assertNull(target(template = true))
        assertNull(target(uses = 2L))
        assertNull(target(channel = "harness"))
        assertNull(target(channel = ""))
        assertNull(target(refused = "withheld"))
        assertNull(target(text = ""))
        assertNull(target(text = "recipient\u202e@example.test"))
    }
}
