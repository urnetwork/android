package com.bringyour.network.ui.bot.exits

import com.bringyour.network.ui.bot.BotRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T24's sheet over a fake ModelEgresses(): every call is recorded and
 * answered by the test, and every answer reaches the model through the
 * posted queue, as the main thread would run it. Nothing here loads the sdk.
 */
class ModelExitsScreenModelTest {

    private class FakeExits : ModelExitsController {
        val calls = mutableListOf<String>()
        private val choicesAnswers = ArrayDeque<(BotRead<ModelExitsList>) -> Unit>()
        private val chooseAnswers = ArrayDeque<(BotRead<Unit>) -> Unit>()

        override fun choices(answer: (BotRead<ModelExitsList>) -> Unit) {
            calls += "choices"
            choicesAnswers.addLast(answer)
        }

        override fun choose(scope: String, exit: ModelExit, answer: (BotRead<Unit>) -> Unit) {
            calls += "choose:$scope:${modelExitValue(exit)}"
            chooseAnswers.addLast(answer)
        }

        override fun close() {
            calls += "close"
        }

        fun answerChoices(read: BotRead<ModelExitsList>) = choicesAnswers.removeFirst()(read)

        fun answerChoose(read: BotRead<Unit>) = chooseAnswers.removeFirst()(read)
    }

    private val posted = ArrayDeque<() -> Unit>()
    private val model = ModelExitsScreenModel(post = { posted += it })
    private val exits = FakeExits()

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private val device = ModelExitChoice(ModelExit.Device, "device", ModelExitRefusal.NONE, "")
    private val auto = ModelExitChoice(ModelExit.Auto(""), "network_exit", ModelExitRefusal.NONE, "")
    private val office = ModelExitChoice(ModelExit.Exit("office"), "network_exit", ModelExitRefusal.NONE, "")
    private val autoRefused = auto.copy(refusal = ModelExitRefusal.EGRESS_MODE, refusalText = "the network's egress mode does not allow automatic exits")

    private fun opened(scope: String = ModelExits.DEFAULT, list: ModelExitsList) {
        model.setTarget(exits)
        model.open(scope)
        exits.answerChoices(BotRead.Ok(list))
        drain()
    }

    @Test
    fun theSheetReadsTheWaysForItsScope() {
        model.setTarget(exits)
        assertNull(model.ui.scope)
        model.open("chutes")
        assertEquals("chutes", model.ui.scope)
        assertEquals(ModelExitsPart.Loading, model.ui.choices)
        assertEquals(listOf("choices"), exits.calls)
        exits.answerChoices(BotRead.Ok(ModelExitsList.Ready(listOf(device, auto))))
        drain()
        assertEquals(ModelExitsPart.Ready(listOf(device, auto)), model.ui.choices)
    }

    @Test
    fun whileTheSdkListsNoWaysTheSheetIsComingAndOffersNothing() {
        opened(list = ModelExitsList.Coming)
        assertEquals(ModelExitsPart.Coming, model.ui.choices)
        model.choose(ModelExit.Device)
        assertEquals(listOf("choices"), exits.calls)
    }

    @Test
    fun theComingControllerNeverReachesTheSdkWithAChoice() {
        val coming = ComingModelExitsController()
        var listed: BotRead<ModelExitsList>? = null
        coming.choices { listed = it }
        assertEquals(BotRead.Ok(ModelExitsList.Coming), listed)
        var chosen: BotRead<Unit>? = null
        coming.choose(ModelExits.DEFAULT, ModelExit.Device) { chosen = it }
        assertTrue(chosen is BotRead.Failed)
    }

    @Test
    fun eachWayIsSentForTheScopeAsTheKeySpellsIt() {
        opened(list = ModelExitsList.Ready(listOf(device, auto, office)))
        model.choose(ModelExit.Exit("office"))
        assertTrue(model.ui.choosing)
        // nothing else is sent while the choice is on its way
        model.choose(ModelExit.Device)
        assertEquals(listOf("choices", "choose:default:exit:office"), exits.calls)
        exits.answerChoose(BotRead.Ok(Unit))
        drain()
        // done: the sheet closes, and T4 reads the key again when Models() tells it
        assertNull(model.ui.scope)

        opened(scope = "chutes", list = ModelExitsList.Ready(listOf(device, auto)))
        model.choose(ModelExit.Device)
        assertEquals("choose:chutes:device", exits.calls.last())
    }

    @Test
    fun aRefusedWayShowsAndIsNeverSent() {
        opened(list = ModelExitsList.Ready(listOf(device, autoRefused)))
        val ready = model.ui.choices as ModelExitsPart.Ready
        // listed, never hidden
        assertEquals(listOf(device, autoRefused), ready.choices)
        assertFalse(model.choosable(autoRefused))
        model.choose(ModelExit.Auto(""))
        // a way the list does not hold is not sent either
        model.choose(ModelExit.Exit("elsewhere"))
        assertEquals(listOf("choices"), exits.calls)
        assertTrue(model.choosable(device))
    }

    @Test
    fun anExitAwayIsMarkedAndTheOthersOfferedWithNothingTakenForThePerson() {
        model.setTarget(exits)
        model.openAway(ModelExits.DEFAULT, "exit:office")
        exits.answerChoices(BotRead.Ok(ModelExitsList.Ready(listOf(device, auto, office))))
        drain()
        assertEquals(ModelExit.Exit("office"), model.ui.away)
        // the sheet takes nothing on its own
        assertEquals(listOf("choices"), exits.calls)
        assertFalse(model.choosable(office))
        model.choose(ModelExit.Exit("office"))
        assertEquals(listOf("choices"), exits.calls)
        assertTrue(model.choosable(device))
        assertTrue(model.choosable(auto))
        model.choose(ModelExit.Device)
        assertEquals("choose:default:device", exits.calls.last())
    }

    @Test
    fun aChoiceThatDidNotTakeSaysSoAndKeepsTheSheet() {
        opened(list = ModelExitsList.Ready(listOf(device, auto)))
        model.choose(ModelExit.Device)
        exits.answerChoose(BotRead.Failed(""))
        drain()
        assertEquals(ModelExits.DEFAULT, model.ui.scope)
        assertTrue(model.ui.failed)
        assertFalse(model.ui.choosing)
        model.dismissFailure()
        assertFalse(model.ui.failed)
    }

    @Test
    fun aFailedReadRetries() {
        model.setTarget(exits)
        model.open(ModelExits.DEFAULT)
        exits.answerChoices(BotRead.Failed(""))
        drain()
        assertEquals(ModelExitsPart.Failed, model.ui.choices)
        model.retry()
        assertEquals(ModelExitsPart.Loading, model.ui.choices)
        assertEquals(listOf("choices", "choices"), exits.calls)
    }

    @Test
    fun anAnswerForAnEarlierOpeningOrTargetIsDropped() {
        model.setTarget(exits)
        model.open(ModelExits.DEFAULT)
        model.open("chutes")
        // the first opening's answer arrives after the second opened
        exits.answerChoices(BotRead.Ok(ModelExitsList.Ready(listOf(device))))
        drain()
        assertEquals(ModelExitsPart.Loading, model.ui.choices)
        exits.answerChoices(BotRead.Ok(ModelExitsList.Ready(listOf(auto))))
        drain()
        assertEquals(ModelExitsPart.Ready(listOf(auto)), model.ui.choices)

        model.choose(ModelExit.Auto(""))
        // a new sign-in closes the sheet; the old choice's answer changes nothing
        model.setTarget(FakeExits())
        exits.answerChoose(BotRead.Failed(""))
        drain()
        assertNull(model.ui.scope)
        assertFalse(model.ui.failed)
    }

    @Test
    fun dismissClosesTheSheet() {
        opened(list = ModelExitsList.Ready(listOf(device)))
        model.dismiss()
        assertNull(model.ui.scope)
        model.choose(ModelExit.Device)
        assertEquals(listOf("choices"), exits.calls)
    }
}
