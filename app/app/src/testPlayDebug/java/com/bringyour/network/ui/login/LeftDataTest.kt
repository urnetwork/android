package com.bringyour.network.ui.login

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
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
    private var here: LeftDataUi? = LeftDataUi(byteCount = 5_000_000, lastUsedAtMillis = 1_735_819_200_000)
    private var looks = 0
    private val erases = mutableListOf<(String) -> Unit>()
    private val left = LeftData(
        look = { answer ->
            looks += 1
            answer(here)
        },
        take = { erases += it },
    )

    private fun words(id: Int) = application.getString(id)
    private fun offer() = compose.onNode(hasText(words(R.string.left_data_erase)) and hasClickAction())
    private fun question() = compose.onNodeWithText(words(R.string.left_data_title))
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction() and hasAnyAncestor(isDialog()))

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
        answer("")
        compose.onNodeWithText(words(R.string.deleted_network_erased)).assertExists()
        button(R.string.done).performClick()
        offer().assertDoesNotExist()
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
        val late = LeftData(look = { answers += it }, take = {})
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
