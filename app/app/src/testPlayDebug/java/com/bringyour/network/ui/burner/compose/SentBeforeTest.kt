package com.bringyour.network.ui.burner.compose

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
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

/** A message that was sent before is not sent again by Send, and the person can send it all the same. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class SentBeforeTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var anyway = 0

    @Test
    fun itSaysSoAndOffersToSendItAllTheSame() {
        val ui = ComposeUi(
            kind = Sdk.SidecarMailComposeNew,
            state = Sdk.SidecarMailComposeStateForm,
            read = PageRead(KitShown(KitBody.Content)),
            from = "sam@net.example",
            refused = true,
            errorId = "MAIL_SENT_BEFORE",
            sentBeforeMillis = 1_800_000_000_000,
            canSend = true,
        )
        compose.setContent {
            URNetworkTheme {
                ComposeFrame(ui, ComposeTexts(), SidecarHostState.Online, object : ComposeActions {
                    override fun sendAnyway() {
                        anyway += 1
                    }
                }, onBack = {})
            }
        }
        compose.onNodeWithText("This same message was sent on", substring = true).assertExists()
        compose.onNodeWithText(application.getString(R.string.burner_unavailable)).assertDoesNotExist()
        compose.onNodeWithText(application.getString(R.string.mail_send_again_anyway)).performClick()
        compose.runOnIdle { assertEquals(1, anyway) }
    }
}
