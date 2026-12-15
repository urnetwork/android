package com.bringyour.network.ui.feedback

import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The feedback form's send, driven by a fake sender that completes only when
 * the test says so. Reported defect: a failed send still showed the thank-you
 * overlay and cleared the message, and Send gave no sign of progress.
 */
class FeedbackSendFlowTest {

    /** Records sends and holds each completion until the test releases it. */
    private class HeldSender(val available: Boolean = true) : FeedbackSender {
        val sends = mutableListOf<Pair<String, Int>>()
        val completions = mutableListOf<(FeedbackSendResult) -> Unit>()

        override fun send(text: String, starCount: Int, done: (result: FeedbackSendResult) -> Unit): Boolean {
            if (!available) {
                return false
            }
            sends.add(text to starCount)
            completions.add(done)
            return true
        }
    }

    // stands in for the sdk's rule (Sdk.feedbackSendEnabled: some text or a
    // 1 to 5 star rating), which needs the native library these tests lack
    private fun flow(
        sender: FeedbackSender,
        formSendable: (String, Int) -> Boolean = { text, stars -> text.isNotBlank() || stars in 1..5 },
    ) = FeedbackSendFlow(sender = sender, post = { it() }, formSendable = formSendable)

    // a send whose outcome is unknown (android audit AND-12) may have arrived:
    // the form says so, keeps the message, and confirms nothing
    @Test
    fun anUnconfirmedSendSaysItMayHaveArrivedAndKeepsTheMessage() {
        val sender = HeldSender()
        val flow = flow(sender)
        flow.updateMessage(TextFieldValue("the app is great"))
        var confirmations = 0

        flow.submit { confirmations++ }
        sender.completions.single()(FeedbackSendResult.Unconfirmed)

        assertEquals(0, confirmations)
        assertEquals(FeedbackSendStatus.Unconfirmed, flow.status)
        assertEquals("the app is great", flow.message.text)
    }

    @Test
    fun aFailedSendDoesNotConfirmAndKeepsTheMessage() {
        val sender = HeldSender()
        val flow = flow(sender)
        flow.updateMessage(TextFieldValue("the app is great"))
        flow.updateStarCount(4)
        var confirmations = 0

        flow.submit { confirmations++ }
        sender.completions.single()(FeedbackSendResult.Failed)

        assertEquals(0, confirmations)
        assertEquals("the app is great", flow.message.text)
        assertEquals(4, flow.starCount)
        assertEquals(FeedbackSendStatus.Failed, flow.status)
        // the kept message makes Send the retry
        assertTrue(flow.isSendEnabled)
    }

    @Test
    fun theConfirmationWaitsForTheSendToSucceed() {
        val sender = HeldSender()
        val flow = flow(sender)
        flow.updateMessage(TextFieldValue("hello"))
        var confirmations = 0

        flow.submit { confirmations++ }

        assertEquals(0, confirmations)
        assertEquals("hello", flow.message.text)

        sender.completions.single()(FeedbackSendResult.Sent)

        assertEquals(1, confirmations)
        assertEquals("", flow.message.text)
        assertEquals(0, flow.starCount)
        assertEquals(FeedbackSendStatus.Sent, flow.status)
    }

    @Test
    fun sendIsDisabledAndShowsSendingWhileTheRequestIsOut() {
        val sender = HeldSender()
        val flow = flow(sender)
        flow.updateMessage(TextFieldValue("hello"))

        flow.submit {}

        assertEquals(FeedbackSendStatus.Sending, flow.status)
        assertFalse(flow.isSendEnabled)

        // a second tap while sending sends nothing more
        flow.submit {}
        assertEquals(1, sender.sends.size)
    }

    @Test
    fun noApiIsAFailureNotASilentNoOp() {
        val flow = flow(HeldSender(available = false))
        flow.updateMessage(TextFieldValue("hello"))
        var confirmations = 0

        flow.submit { confirmations++ }

        assertEquals(0, confirmations)
        assertEquals("hello", flow.message.text)
        assertEquals(FeedbackSendStatus.Failed, flow.status)
    }

    /**
     * Send is the sdk's answer for the form: the flow used to enable it on its
     * own rule, and a form the rule refuses (no text, no rating) sends nothing.
     */
    @Test
    fun sendFollowsTheSdksRuleForTheForm() {
        val sender = HeldSender()
        val asked = mutableListOf<Pair<String, Int>>()
        val flow = flow(sender) { text, stars ->
            asked.add(text to stars)
            false
        }
        flow.updateMessage(TextFieldValue("hello"))
        flow.updateStarCount(3)

        assertFalse(flow.isSendEnabled)
        flow.submit {}

        assertEquals(0, sender.sends.size)
        assertEquals("hello" to 3, asked.last())
    }

    @Test
    fun anEditClearsTheErrorButNotASendInFlight() {
        val sender = HeldSender()
        val flow = flow(sender)
        flow.updateMessage(TextFieldValue("hello"))
        flow.submit {}
        sender.completions.single()(FeedbackSendResult.Failed)

        flow.updateMessage(TextFieldValue("hello again"))
        assertEquals(FeedbackSendStatus.Idle, flow.status)

        flow.submit {}
        flow.updateStarCount(5)
        assertEquals(FeedbackSendStatus.Sending, flow.status)
    }
}
