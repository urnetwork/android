package com.bringyour.network.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sign-ins at other companies in the question before the account is deleted, over made-up state: each state has its own words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1200dp")
class DeleteAccountConnectionsFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val signIns = listOf(
        DeletionSignIn("google", "dana@oauth.example", ""),
        DeletionSignIn("outlook", "", "https://login.example/consent/manage"),
    )
    private var connections by mutableStateOf(DeleteAccountConnections.Reading)

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)
    private fun text(words: String) = compose.onNodeWithText(words)
    private fun show(next: DeleteAccountConnections) {
        compose.runOnIdle { connections = next }
        compose.waitForIdle()
    }

    @Test
    fun eachStateHasItsWords() {
        compose.setContent { URNetworkTheme { Column { DeleteAccountConnectionsList(connections) } } }
        text(words(R.string.delete_account_connections_checking)).assertExists()
        assertFalse(connections.canDelete)

        show(DeleteAccountConnections(Sdk.SidecarAccountSignInsListed, signIns, canDelete = true))
        text(words(R.string.delete_account_connections)).assertExists()
        text(words(R.string.delete_account_connections_row, "google", "dana@oauth.example")).assertExists()
        text("outlook").assertExists()
        text(words(R.string.delete_account_connections_page, "outlook")).assertExists()
        text(words(R.string.delete_account_connections_page, "google")).assertDoesNotExist()

        show(DeleteAccountConnections(Sdk.SidecarAccountSignInsNotEnded, signIns.take(1), canDelete = true, canDeleteAnyway = true))
        text(words(R.string.delete_account_connections_not_ended)).assertExists()
        show(DeleteAccountConnections(Sdk.SidecarAccountSignInsUnread, canDelete = true, canDeleteAnyway = true))
        text(words(R.string.delete_account_connections_check_failed)).assertExists()

        // with none there is nothing to say, and the account can be deleted
        show(DeleteAccountConnections.None)
        text(words(R.string.delete_account_connections)).assertDoesNotExist()
        assertTrue(connections.canDelete)
    }
}
