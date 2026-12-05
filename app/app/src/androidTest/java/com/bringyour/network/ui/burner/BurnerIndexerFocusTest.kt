package com.bringyour.network.ui.burner

import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BurnerIndexerFocusTest {
    @get:Rule val compose = createComposeRule()

    private val startingControl = "Fixture keyboard start"
    private val ui = mutableStateOf(
        BurnerHomeUi(
            open = true,
            body = BurnerBody.Loading,
            indexerWhileLoading = BurnerIndexerLine.Standing,
        ),
    )
    private val opened = mutableListOf<BurnerRoute>()

    @Test
    fun indexerKeepsTabFocusWhenTheBookArrivesAndEnterOpensItOnce() {
        showHome()
        val keyboard = focusBeforeHome()
        val indexer = indexer()

        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_TAB))
        indexer.assertIsFocused()
        finishBook()
        indexer.assertIsFocused()

        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_ENTER))
        compose.runOnIdle { assertEquals(listOf(BurnerRoute.Indexer), opened) }
    }

    @Test
    fun anArrivingBookDoesNotMoveFocusFromAnotherControl() {
        showHome()
        focusBeforeHome()
        val start = compose.onNodeWithText(startingControl)
        val indexer = indexer()
        indexer.assertIsNotFocused()

        finishBook()
        start.assertIsFocused()
        indexer.assertIsNotFocused()
        compose.runOnIdle { assertTrue(opened.isEmpty()) }
    }

    private fun showHome() {
        compose.setContent {
            URNetworkTheme {
                Column(Modifier.fillMaxSize()) {
                    Button(onClick = {}) { Text(startingControl) }
                    Box(Modifier.weight(1f)) {
                        BurnerHomeContent(
                            ui = ui.value,
                            settings = BurnerHomeSettings.default(),
                            actions = PreviewBurnerHomeActions,
                            open = { opened.add(it) },
                        )
                    }
                }
            }
        }
    }

    private fun focusBeforeHome(): UiDevice {
        val keyboard = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        // A hardware key switches Compose out of touch mode before requesting a known start.
        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_TAB))
        val start = compose.onNodeWithText(startingControl)
        start.performSemanticsAction(SemanticsActions.RequestFocus)
        start.assertIsFocused()
        return keyboard
    }

    private fun indexer() = compose.onNodeWithText(
        InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.burner_indexer_standing),
    )

    private fun finishBook() {
        compose.runOnIdle {
            ui.value = BurnerHomeUi(
                open = true,
                body = BurnerBody.Home(
                    BurnerHome(
                        indexer = BurnerIndexerLine.Standing,
                        storageFull = false,
                        inboxes = BurnerSection.Rows(emptyList()),
                        create = null,
                        canAddInbox = false,
                        groups = BurnerSection.Rows(emptyList()),
                        categories = BurnerSection.Rows(emptyList()),
                        burned = emptyList(),
                        logins = null,
                    ),
                ),
            )
        }
    }
}
