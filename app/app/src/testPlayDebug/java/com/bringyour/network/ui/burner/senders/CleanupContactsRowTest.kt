package com.bringyour.network.ui.burner.senders

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.mailtools.MailToolsActions
import com.bringyour.network.ui.burner.mailtools.MailToolsFrame
import com.bringyour.network.ui.burner.mailtools.MailToolsUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Beside Block Wizard, the phone's contacts are asked for by a tap, and by nothing else (D-BW-12). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class CleanupContactsRowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theContactsAreAskedForByATapAndOnlyWhileTheyAreNotRead() {
        val read = PageRead(KitShown(KitBody.Content))
        val offers = mutableStateOf(true)
        var asked = 0
        val actions = object : MailToolsActions {
            override fun askContacts() {
                asked += 1
            }
        }
        compose.setContent {
            URNetworkTheme {
                MailToolsFrame(
                    MailToolsUi(
                        read = read, target = Sdk.SidecarMailToolsAvailable, address = "sam@net.example", canClean = true,
                        cleanupRead = read, cleanupCount = 12, calendarRead = read,
                    ),
                    chosen = true, SidecarHostState.Online, actions, onBack = {}, offersContacts = offers.value,
                )
            }
        }
        compose.onNodeWithText("never leave it", substring = true).assertExists()
        compose.runOnIdle { assertEquals(0, asked) }
        compose.onNodeWithText(CONTACTS).performClick()
        compose.runOnIdle {
            assertEquals(1, asked)
            offers.value = false
        }
        compose.onNodeWithText(CONTACTS).assertDoesNotExist()
    }

    private companion object {
        const val CONTACTS = "Leave out people in my contacts"
    }
}
