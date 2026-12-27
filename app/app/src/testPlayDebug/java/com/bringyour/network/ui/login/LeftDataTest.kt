package com.bringyour.network.ui.login

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.bot.balance.PlansKept
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Erase this device's data" for whoever can't sign in any more (owner decision 1471). What is left, and when none may go, is the sdk's and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h800dp")
class LeftDataTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val home = LeftNetwork("1/a", "0a1b2c3d-0000-4000-8000-000000000001", "home", byteCount = 5_000_000, lastUsedAtMillis = 1_735_819_200_000)
    private val work = LeftNetwork("2/b", "9f8e7d6c-0000-4000-8000-000000000002", "work")
    private var here: LeftDataUi? = LeftDataUi(listOf(home))
    private var looks = 0
    private val erases = mutableListOf<(String) -> Unit>()
    private val erased = mutableListOf<List<String>>()
    private val left = LeftData(
        look = { answer ->
            looks += 1
            answer(here)
        },
        take = { networks, answer ->
            erased += networks.filter { it.chosen }.map { it.id }
            erases += answer
        },
    )

    private fun words(id: Int) = application.getString(id)
    private fun offer() = compose.onNode(hasText(words(R.string.left_data_erase)) and hasClickAction())
    private fun question() = compose.onNodeWithText(words(R.string.left_data_title))
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

    private fun row(name: String) = compose.onNode(hasText(name, substring = true) and isToggleable())

    private fun show() {
        compose.setContent { URNetworkTheme { LeftDataOffer(left) } }
        compose.runOnIdle { left.refresh() }
    }

    private fun answer(code: String) = compose.runOnIdle { erases.removeAt(0)(code) }

    @Test
    fun whereNothingIsLeftThereIsNothing() {
        here = null
        show()
        offer().assertDoesNotExist()
    }

    @Test
    fun nothingGoesBeforeTheRedButton() {
        show()
        offer().performClick()
        question().assertExists()
        compose.onNodeWithText(words(R.string.left_data_body)).assertExists()
        button(R.string.cancel).performClick()
        question().assertDoesNotExist()
        offer().assertExists()
        assertEquals(0, erases.size)
    }

    @Test
    fun oneYesErasesOnceAndTheButtonIsGone() {
        show()
        offer().performClick()
        button(R.string.deleted_network_erase).assertIsEnabled().performClick()
        // it can't be left or asked for twice while it runs, nor by a look that comes back
        button(R.string.cancel).assertIsNotEnabled()
        compose.runOnIdle {
            left.close()
            left.erase()
            left.refresh()
        }
        question().assertExists()
        assertEquals(1, erases.size)
        assertEquals(1, looks)
        assertEquals(listOf(listOf("1/a")), erased)
        here = null
        answer("")
        compose.onNodeWithText(words(R.string.deleted_network_erased)).assertExists()
        button(R.string.done).performClick()
        offer().assertDoesNotExist()
    }

    /** A single network is named, with nothing to choose. */
    @Test
    fun theQuestionNamesTheNetwork() {
        show()
        offer().performClick()
        compose.onNodeWithText("home", substring = true).assertExists()
        compose.onNodeWithText("0a1b2c3d", substring = true).assertExists()
        compose.onNode(isToggleable()).assertDoesNotExist()
    }

    /** Nobody loses a second network by an answer about the first. */
    @Test
    fun aNetworkThatIsLeftOutStaysAndIsOfferedAgain() {
        here = LeftDataUi(listOf(home, work, LeftNetwork("3/")))
        show()
        offer().performClick()
        for (name in listOf("home", "work", words(R.string.left_data_unknown))) row(name).assertIsOn()
        row("work").performClick().assertIsOff()
        row(words(R.string.left_data_unknown)).performClick()
        row("home").performClick()
        // no row, no erase
        button(R.string.deleted_network_erase).assertIsNotEnabled()
        compose.runOnIdle { left.erase() }
        assertEquals(emptyList<List<String>>(), erased)
        row("home").performClick()
        button(R.string.deleted_network_erase).performClick()
        assertEquals(listOf(listOf("1/a")), erased)
        // nothing is chosen anew while it runs
        row("work").assertIsNotEnabled()
        compose.runOnIdle { left.choose("2/b", true) }
        row("work").assertIsOff()
        here = LeftDataUi(listOf(work))
        answer("")
        button(R.string.done).performClick()
        offer().performClick()
        compose.onNodeWithText("work", substring = true).assertExists()
        compose.onNodeWithText("home", substring = true).assertDoesNotExist()
    }

    /** What was left out once is chosen again as the question opens anew. */
    @Test
    fun everyNetworkIsChosenAsTheQuestionOpens() {
        here = LeftDataUi(listOf(home, work))
        show()
        offer().performClick()
        row("work").performClick().assertIsOff()
        button(R.string.cancel).performClick()
        offer().performClick()
        row("work").assertIsOn()
    }

    /** What the phone keeps beside the sdk goes with the chosen networks, and stays with one that was left out. */
    @Test
    fun theAppsOwnPartGoesWithTheChosenNetworks() {
        val kept = PlansKept(application)
        val rows = listOf(home, work).map { PlansKept.rowOf(it.networkId, "ana") }
        fun keep() = rows.forEach { kept.keepState(it, "a payment") }
        fun states() = rows.map(kept::state)
        keep()
        forgetErased(kept, listOf(home, work.copy(chosen = false)))
        assertEquals(listOf("", "a payment"), states())
        // another person's part of the same network was left out
        keep()
        forgetErased(kept, listOf(home, home.copy(id = "2/a", chosen = false), work))
        assertEquals(listOf("a payment", ""), states())
        // nothing says whose data can't be read
        keep()
        forgetErased(kept, listOf(LeftNetwork("3/"), work.copy(chosen = false)))
        assertEquals(listOf("a payment", "a payment"), states())
        forgetErased(kept, listOf(home, work))
        assertEquals(listOf("", ""), states())
    }

    @Test
    fun aFailureStaysInTheQuestionAndTheSameGoesOn() {
        show()
        offer().performClick()
        button(R.string.deleted_network_erase).performClick()
        answer("error")
        question().assertExists()
        compose.onNodeWithText(words(R.string.storage_restore_retry)).assertExists()
        button(R.string.deleted_network_erase).assertIsEnabled().performClick()
        assertEquals(1, erases.size)
        compose.onNodeWithText(words(R.string.storage_restore_retry)).assertDoesNotExist()
    }

    @Test
    fun aSignInMeanwhileKeepsItAndClosesTheQuestion() {
        show()
        offer().performClick()
        button(R.string.deleted_network_erase).performClick()
        here = null
        answer(Sdk.SidecarLeftDataInUse)
        question().assertDoesNotExist()
        offer().assertDoesNotExist()
        assertEquals(2, looks)
    }

    @Test
    fun aLookFromBeforeAnActSaysNothing() {
        val answers = mutableListOf<(LeftDataUi?) -> Unit>()
        val late = LeftData(look = { answers += it }, take = { _, _ -> })
        late.refresh()
        late.refresh()
        answers[0](here)
        assertEquals(null, late.ui)
        answers[1](here)
        late.ask()
        answers[1](null)
        assertEquals(LeftDataStep.Asked, late.ui?.step)
    }
}
