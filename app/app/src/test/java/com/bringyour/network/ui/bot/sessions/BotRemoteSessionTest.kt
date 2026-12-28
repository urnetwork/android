package com.bringyour.network.ui.bot.sessions

import com.bringyour.network.ui.bot.run.BotThreadCan
import com.bringyour.network.ui.bot.run.BotThreadRequest
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadTold
import com.bringyour.network.ui.bot.run.BotThreadUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the page of a session elsewhere offers (T9, T2): only what that session takes, and an answer once. */
class BotRemoteSessionTest {

    private val enclave = BotThreadUi(PageRead(KitShown(KitBody.Content)), running = true, can = BotThreadCan(prompt = true, steer = true, stop = true, answer = true))
    private val choice = BotThreadRequest("r1", "Which release?", method = Sdk.SidecarRunRequestSelect, options = listOf("1.9", "2.0"))

    private fun card(ui: BotThreadUi, request: BotThreadRequest = choice, text: String = "") =
        remoteRequest(BotThreadRow("q", 1, Sdk.SidecarThreadRequest), request, ui, text)

    @Test
    fun aBusyAgentReadsTheTextAfterItsWork() {
        assertEquals(Sdk.SidecarThreadSayFollowUp, remoteSay(enclave))
        assertEquals(Sdk.SidecarThreadSayPrompt, remoteSay(enclave.copy(running = false)))
        // a joined session of another device takes prompts alone
        assertEquals(Sdk.SidecarThreadSayPrompt, remoteSay(enclave.copy(can = BotThreadCan(prompt = true))))
    }

    @Test
    fun aDialogIsAnsweredOnlyWhereTheSessionTakesIt() {
        assertTrue(card(enclave).canAnswer)
        assertEquals(listOf("1.9", "2.0"), card(enclave).options.map { it.option })
        val joined = card(enclave.copy(can = BotThreadCan(prompt = true)))
        assertFalse(joined.canAnswer || joined.canCancel)
        assertEquals("", joined.kind)
    }

    @Test
    fun aNoticeAConnectionAndADeliverysReviewAreAnsweredOnTheirOwnDevice() {
        val elsewhere = listOf(
            choice.copy(method = Sdk.SidecarRunRequestDisclosure), choice.copy(method = Sdk.SidecarRunRequestConnect),
            choice.copy(method = "from_a_later_release"), choice.copy(deliveryReview = true),
        )
        for (request in elsewhere) {
            val card = card(enclave, request)
            assertFalse(request.method, card.canAnswer || card.canCancel)
            assertEquals("", card.kind)
        }
    }

    @Test
    fun anAnswerThatMayHaveArrivedIsNotOfferedAgain() {
        fun failed(id: String, requestId: String = "r1") =
            card(enclave.copy(told = BotThreadTold(failed = Sdk.SidecarThreadToldAnswer, failedId = id, requestId = requestId)))
        assertFalse(failed(Sdk.SidecarThreadTellUnsure).canAnswer)
        assertTrue(failed(Sdk.SidecarThreadTellNotSent).canAnswer)
        assertEquals(Sdk.SidecarRunRequestFailed, failed(Sdk.SidecarThreadTellNotSent).failedReason)
        // what failed is another dialog's
        assertTrue(failed(Sdk.SidecarThreadTellUnsure, "r0").canAnswer)
    }

    // a second try costs again, so the card of a session elsewhere says that the first may have been paid (decision 1246)
    @Test
    fun aCallThatMayHaveBeenPaidIsSaidToBe() {
        assertTrue(card(enclave, choice.copy(maybeCharged = true)).maybeCharged)
        assertFalse(card(enclave).maybeCharged)
    }

    // the harness's own question is asked in the person's words, as far as the dialog says enough for them
    @Test
    fun aFailedModelsQuestionIsInThePersonsWords() {
        val failed = choice.copy(
            purpose = Sdk.SidecarRunPurposeModelFailure, options = listOf("Try again", "Another model"),
            choices = listOf(Sdk.SidecarRunChoiceRetry, Sdk.SidecarRunChoiceAnotherModel),
        )
        assertEquals(Sdk.SidecarRunPurposeModelFailure, card(enclave, failed).purpose)
        assertEquals(failed.choices, card(enclave, failed).options.map { it.choice })
        // what goes back is the option as it came
        assertEquals(failed.options, card(enclave, failed).options.map { it.option })
        // a plan's name and end, and a paid model's price, stand only in the texts
        val limit = failed.copy(purpose = Sdk.SidecarRunPurposePlanLimit, choices = listOf(Sdk.SidecarRunChoiceWaitForReset, Sdk.SidecarRunChoicePaidModel))
        assertEquals("", card(enclave, limit).purpose)
        assertEquals(listOf(Sdk.SidecarRunChoiceWaitForReset, ""), card(enclave, limit).options.map { it.choice })
        assertEquals(listOf("", ""), card(enclave, failed.copy(choices = emptyList())).options.map { it.choice })
    }

    @Test
    fun anAnswerOnItsWayWaits() = assertTrue(card(enclave.copy(told = BotThreadTold(answeringId = "r1"))).sending)

    @Test
    fun aWordIsSentOnceThereIsOne() {
        val input = choice.copy(method = Sdk.SidecarRunRequestInput, options = emptyList())
        assertFalse(card(enclave, input, " ").canAnswer)
        assertTrue(card(enclave, input, "2.0").canAnswer)
        assertTrue(card(enclave, input).canCancel)
    }
}
