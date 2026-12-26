package com.bringyour.network.ui.burner.mail

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Mail that has arrived and that the mailbox can't take in: shown over a list, and opening nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class MailWaitingTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val opened = mutableListOf<BurnerRoute>()

    private val waiting = listOf(
        MailRow("w1", senderName = "Corner Shop", subject = "Your order is ready", attachmentCount = 1, inboxName = "sam"),
        MailRow("w2", senderAddress = "lee@post.example", subject = "Saturday"),
    )
    private val list = MailListUi(
        PageRead(KitShown(KitBody.Content)), Sdk.SidecarMailListAll,
        window = KitWindow(listOf(MailRow("a", Sdk.SidecarDayToday, "Marta", subject = "The lease")), KitNewest.First),
    )
    private var ui by mutableStateOf(list)

    private fun words(id: Int) = application.getString(id)
    private fun line(id: Int) = compose.onNodeWithText(words(id))
    private fun show(shown: MailListUi) {
        ui = shown
        compose.setContent {
            URNetworkTheme {
                MailListFrame(ui, MailPlace.AllInboxes, SidecarHostState.Online, object : MailListActions {}, onBack = {}, open = { opened += it })
            }
        }
    }

    @Test
    fun aMessageThatWaitsIsSeenAndOpensNothing() {
        show(list.copy(waiting = waiting))
        line(R.string.burner_mail_waits).assertExists()
        line(R.string.burner_mail_waits_note).assertExists()
        line(R.string.burner_mail_waits_more).assertDoesNotExist()
        for (subject in listOf("Your order is ready", "Saturday")) compose.onNodeWithText(subject, substring = true).assertHasNoClickAction().performClick()
        assertEquals(emptyList<BurnerRoute>(), opened)
        compose.onNodeWithText("The lease", substring = true).performClick()
        assertEquals(listOf<BurnerRoute>(BurnerRoute.Message("a")), opened)
    }

    @Test
    fun nothingIsDrawnWhereNoneWaits() {
        show(list)
        for (id in listOf(R.string.burner_mail_waits, R.string.burner_mail_waits_note, R.string.burner_mail_waits_more)) line(id).assertDoesNotExist()
    }

    @Test
    fun moreThanAreNamedAreSaidWithoutANumber() {
        show(list.copy(waitingMore = true))
        line(R.string.burner_mail_waits).assertExists()
        line(R.string.burner_mail_waits_more).assertExists().assertHasNoClickAction()
    }

    @Test
    fun anEmptyFolderKeepsItsOwnWordsUnderWhatWaits() {
        show(MailListUi(PageRead(KitShown(KitBody.Empty)), Sdk.SidecarMailListAll, waiting = waiting))
        line(R.string.burner_mail_waits).assertExists()
        line(R.string.burner_no_mail).assertExists()
    }
}
