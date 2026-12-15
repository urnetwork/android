package com.bringyour.network.ui.settings

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The email change sheet closed while its request runs (owner decision 8):
 * the call isn't cancelled and its late answer still applies. The sheet used
 * to own its flow, so an answer after it closed was dropped, and the next
 * open sent a second request, which voids the codes the first one sent.
 */
class EmailChangeFlowHolderTest {

    private class HeldSession : EmailChangeSession {
        var sends = 0
        var pendingSend: ((EmailChangeSendAnswer) -> Unit)? = null

        override fun send(newEmail: String, done: (EmailChangeSendAnswer) -> Unit) {
            sends += 1
            pendingSend = done
        }

        override fun confirm(currentCode: String, newCode: String, newEmail: String, done: (EmailChangeConfirmAnswer) -> Unit) {}

        override fun cancel() {}

        override fun signInEmail(done: (String?) -> Unit) {}
    }

    @Test
    fun aRequestAnsweredAfterTheSheetClosedIsWhereItReopens() {
        val session = HeldSession()
        val holder = EmailChangeFlowHolder { EmailChangeFlow(session) { 0L } }

        val first = holder.open()
        first.send("new@example.com")
        holder.closed()

        session.pendingSend!!(EmailChangeSendAnswer(Sdk.RecheckOutcomeDone, currentEmail = "o***@example.com", newEmail = "new@example.com"))

        val reopened = holder.open()
        assertSame(first, reopened)
        assertEquals(EmailChangeStep.ENTER_CODES, reopened.step)
        assertEquals("no second request voids the codes", 1, session.sends)
    }

    @Test
    fun aSheetWithNoRequestOutStartsOverNextTime() {
        val holder = EmailChangeFlowHolder { EmailChangeFlow(HeldSession()) { 0L } }

        val first = holder.open()
        holder.closed()

        assertNotSame(first, holder.open())
    }

    @Test
    fun aSignOutDropsTheChange() {
        val session = HeldSession()
        val holder = EmailChangeFlowHolder { EmailChangeFlow(session) { 0L } }

        val first = holder.open()
        first.send("new@example.com")
        holder.closed()
        holder.reset()

        assertNotSame(first, holder.open())
    }
}
