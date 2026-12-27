package com.bringyour.network.ui.burner.indexer

import android.app.Application
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerFillState
import com.bringyour.network.ui.burner.BurnerHomeActions
import com.bringyour.network.ui.burner.BurnerHomeFrame
import com.bringyour.network.ui.burner.BurnerHomeUi
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.FillRow
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val SET_UP = 1_735_819_200_000L

/** What every member is told of the cloud computer that receives the network's mail, on Burner's home and on the indexer's page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class IndexerNoticeTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val content = PageRead(KitShown(KitBody.Content))
    private val notice = IndexerNotice("n1", Sdk.SidecarMailReadersCathedral, setUpBy = "noor@example.org", setUpAtMillis = SET_UP, receiving = true)
    private val asked = mutableListOf<String>()

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun openMenu() = compose.onNodeWithContentDescription("mail").performClick()

    private fun has(name: String) = assertNotEquals(name, 0, compose.onAllNodesWithText(name, substring = true).fetchSemanticsNodes().size)

    private fun hasNot(name: String) = compose.onAllNodesWithText(name, substring = true).assertCountEquals(0)

    private fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked) }

    private var home by mutableStateOf(BurnerHomeUi(content, Sdk.SidecarBurnerHomeMail, canAddInbox = true, indexerNotice = notice))

    private fun home() = compose.setContent {
        val actions = object : BurnerHomeActions {
            override fun gotIndexerNotice(key: String) {
                asked += "got $key"
            }
        }
        URNetworkTheme {
            BurnerHomeFrame(home, SidecarHostState.Online, null, null, FillRow(BurnerFillState.OFF) {}, actions, open = { asked += if (it == BurnerRoute.Indexer) "indexer" else "other" })
        }
    }

    private var page by mutableStateOf(IndexerUi(content, Sdk.SidecarMailIndexerStanding, searchRead = content, notice = notice))

    private fun page() = compose.setContent {
        val actions = object : IndexerActions {
            override fun reviewMailbox(on: Boolean) {
                asked += "mailbox $on"
            }

            override fun confirm(number: Long) {
                asked += "confirm $number"
            }
        }
        URNetworkTheme { IndexerFrame(page, SidecarHostState.Online, actions, IndexerPlaces(), onBack = {}) }
    }

    private fun showPage(next: IndexerUi) {
        compose.runOnIdle { page = next }
        compose.waitForIdle()
    }

    /** Whoever set it up, the warning is on the home without a press, until this very notice was read. */
    @Test
    fun theHomeSaysWhoCanReadTheMail() {
        home()
        has(words(R.string.burner_indexer_readers_cathedral))
        has("noor@example.org")
        button(words(R.string.got_it)).performClick()
        assertAsked("got n1")
        compose.runOnIdle { home = home.copy(indexerNotice = null) }
        compose.waitForIdle()
        hasNot(words(R.string.burner_indexer_notice))
        // a new computer is told again
        compose.runOnIdle { home = home.copy(indexerNotice = notice.copy(key = "n2", restarted = true, startedByDevice = "studio")) }
        compose.waitForIdle()
        has(words(R.string.burner_indexer_restarted, "studio"))
        has(words(R.string.burner_indexer_restarted_unknown))
        compose.runOnIdle { home = home.copy(indexerNotice = home.indexerNotice?.copy(startedByDevice = "")) }
        compose.waitForIdle()
        has(words(R.string.burner_indexer_restarted_unnamed))
        button(words(R.string.got_it)).performClick()
        button(words(R.string.burner_indexer_notice)).performClick()
        assertAsked("got n1", "got n2", "indexer")
    }

    @Test
    fun itIsToldWhereMailIsOffOrElsewhereToo() {
        home = home.copy(body = Sdk.SidecarBurnerHomeOff)
        home()
        has(words(R.string.burner_indexer_readers_cathedral))
        compose.runOnIdle { home = home.copy(body = Sdk.SidecarBurnerHomeElsewhere) }
        compose.waitForIdle()
        has(words(R.string.burner_indexer_readers_cathedral))
    }

    /** On its own page it always stands, also for the one who set it up, and says when that computer answered. */
    @Test
    fun thePageKeepsIt() {
        page()
        has(words(R.string.burner_indexer_receives_now))
        has(words(R.string.burner_indexer_not_answered))
        has(words(R.string.burner_indexer_saved_mail))
        button(words(R.string.got_it)).assertDoesNotExist()
        showPage(page.copy(savedMail = true, notice = notice.copy(setUpByMe = true, answeredAtMillis = System.currentTimeMillis() - 60_000)))
        hasNot(words(R.string.burner_indexer_not_answered))
        hasNot("noor@example.org")
        hasNot(words(R.string.burner_indexer_saved_mail))
        // nobody is known to read it: no warning, and the rest stays
        showPage(page.copy(notice = notice.copy(readers = "")))
        hasNot(words(R.string.burner_indexer_readers_cathedral))
        has(words(R.string.burner_indexer_notice))
    }

    @Test
    fun whenItReceivesIsNotGuessed() {
        assertEquals(NoticeReceives.Now, noticeReceives(notice.copy(receivesFromMillis = SET_UP + 1), SET_UP))
        val later = notice.copy(receiving = false, receivesFromMillis = SET_UP + 1)
        assertEquals(NoticeReceives.Later, noticeReceives(later, SET_UP))
        assertEquals(NoticeReceives.Unsaid, noticeReceives(later, SET_UP + 1))
    }

    /** Every member lets it search their own saved mail or not, also one who sees no machine, and is told who reads it before the yes. */
    @Test
    fun aMembersOwnSwitch() {
        page()
        compose.onNode(isToggleable()).assertDoesNotExist()
        showPage(page.copy(savedMail = false))
        compose.onNode(isToggleable()).assertIsOff().assertIsNotEnabled()
        showPage(page.copy(canShareMail = true))
        compose.onNode(isToggleable()).assertIsEnabled().performClick()
        // the switch shows what is, not the press
        compose.onNode(isToggleable()).assertIsOff()
        showPage(page.copy(savedMail = true))
        compose.onNode(isToggleable()).assertIsOn()
        has(words(R.string.burner_indexer_mail_shared))
        assertAsked("mailbox true")
        assertNull(savedMail(""))
        assertNull(savedMail("made_up"))
        assertEquals(true, savedMail(Sdk.SidecarMailSavedShared))
        assertEquals(false, savedMail(Sdk.SidecarMailSavedNotShared))
    }

    /** What was shared is taken back also while nobody can say who reads it there. */
    @Test
    fun endingItNeedsNoNotice() {
        page = page.copy(savedMail = true, canShareMail = false, canChange = true)
        page()
        compose.onNode(isToggleable()).assertIsEnabled().performClick()
        showPage(page.copy(savedMail = false))
        compose.onNode(isToggleable()).assertIsNotEnabled()
        assertAsked("mailbox false")
    }

    /** With no notice there is no switch, and the machine's own menu has both, each by its own right. */
    @Test
    fun withoutANoticeTheMachinesMenuHasIt() {
        page = page.copy(notice = null, canChange = true, machines = listOf(IndexerMachine("e1", "mail", state = "running")))
        page()
        compose.onNode(isToggleable()).assertDoesNotExist()
        openMenu()
        button(words(R.string.burner_indexer_mail_allow)).assertIsNotEnabled()
        button(words(R.string.burner_indexer_mail_stop)).assertIsEnabled().performClick()
        // in a cloud of the network's own nobody else reads it
        showPage(page.copy(canShareMail = true))
        openMenu()
        button(words(R.string.burner_indexer_mail_allow)).assertIsEnabled().performClick()
        assertAsked("mailbox false", "mailbox true")
        // the switch says it once it is known, and the menu no longer does
        showPage(page.copy(notice = notice, savedMail = false))
        openMenu()
        compose.onNodeWithText(words(R.string.burner_indexer_delete)).assertExists()
        compose.onNodeWithText(words(R.string.burner_indexer_mail_stop)).assertDoesNotExist()
    }

    @Test
    fun theQuestionBeforeItReadsTheMailHasTheWarning() {
        page = page.copy(review = IndexerReview(5, Sdk.SidecarMailIndexerMailbox, readers = Sdk.SidecarMailReadersCathedral, on = true, canConfirm = true))
        page()
        // on the page's own card, and in the question
        compose.onAllNodesWithText(words(R.string.burner_indexer_readers_cathedral)).assertCountEquals(2)
        // the question says it by itself, also where the notice couldn't be read
        showPage(page.copy(notice = null))
        compose.onAllNodesWithText(words(R.string.burner_indexer_readers_cathedral)).assertCountEquals(1)
        showPage(page.copy(review = page.review?.copy(on = false)))
        compose.onAllNodesWithText(words(R.string.burner_indexer_readers_cathedral)).assertCountEquals(0)
    }

    @Test
    fun aKeeperIsSaidInTheAppsOwnWords() {
        page = page.copy(
            search = listOf(SearchDevice("d1", "studio")),
            review = IndexerReview(6, Sdk.SidecarMailIndexerKeeper, on = true, keeperId = "d1", terms = "the core's own words", canConfirm = true),
        )
        page()
        compose.onNodeWithText(words(R.string.burner_indexer_keeper_terms, "studio")).assertExists()
        hasNot("the core's own words")
    }

    /** A network that keeps its own storage is told what its mail needs, and nobody is sent to an Admin, who can't set that up. */
    @Test
    fun aNetworkWithItsOwnStorage() {
        page = IndexerUi(content, Sdk.SidecarMailIndexerNone, ask = Sdk.SidecarBurnerAskAdmin, computerAsk = Sdk.SidecarBurnerAskOwner, optionsRead = content)
        page()
        has(words(R.string.burner_indexer_own_computer))
        has(words(R.string.burner_indexer_own_computer_owner))
        hasNot(words(R.string.burner_indexer_ask))
        hasNot(words(R.string.cloud_setup_entry))
        // an Owner does it themselves
        showPage(page.copy(ask = Sdk.SidecarBurnerAskSetUp, computerAsk = Sdk.SidecarBurnerAskSetUp))
        has(words(R.string.burner_indexer_own_computer))
        hasNot(words(R.string.burner_indexer_own_computer_owner))
        showPage(page.copy(ask = Sdk.SidecarBurnerAskAdmin, computerAsk = Sdk.SidecarBurnerAskNone))
        hasNot(words(R.string.burner_indexer_own_computer))
        has(words(R.string.burner_indexer_ask))
    }

    /** Nobody proves anything of that computer to this phone, so no text says so. */
    @Test
    fun noWordCallsItCheckedOrSafe() {
        val texts = listOf(
            R.string.burner_indexer_notice, R.string.burner_indexer_readers_cathedral, R.string.burner_indexer_set_up_by_me, R.string.burner_indexer_set_up_by,
            R.string.burner_indexer_set_up_on, R.string.burner_indexer_receives_now, R.string.burner_indexer_receives_from, R.string.burner_indexer_saved_mail,
            R.string.burner_indexer_answered, R.string.burner_indexer_not_answered, R.string.burner_indexer_restarted, R.string.burner_indexer_restarted_unknown,
            R.string.burner_indexer_mail_shared, R.string.burner_indexer_keeper_terms, R.string.burner_indexer_own_computer, R.string.burner_indexer_restarted_unnamed,
        ).map { application.getString(it) }
        for (text in texts) assertFalse(text, Regex("genuine|check|verif|secur|safe|protect|trust", RegexOption.IGNORE_CASE).containsMatchIn(text))
    }
}
