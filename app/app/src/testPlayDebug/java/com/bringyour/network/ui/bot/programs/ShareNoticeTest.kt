package com.bringyour.network.ui.bot.programs

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T16 says who can read a program at its link before the link is made: the
 * network's members, or anyone with an account. While that isn't known it says
 * nothing of it, and makes no link.
 */
@RunWith(RobolectricTestRunner::class)
// tall enough that the lazy column composes all of the page
@Config(sdk = [36], application = Application::class, qualifiers = "w400dp-h2400dp")
class ShareNoticeTest {
    @get:Rule
    val compose = createComposeRule()

    private val members = "Only members of your network who sign in can see its agents and import it"
    private val accounts = "Anyone who signs in with a URnetwork account, in any network, can see its agents and import it"
    private val read = "They read each agent’s full instructions. The file is shared as written"
    private val history = "Anyone with a URnetwork account could then read its past sessions and their files."
    private val row = "Who can open it"

    private val reviewed = ArchiveUi(
        review = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 7, canAct = true),
        contents = ArchiveContents(
            name = "Weekly report", description = "", goal = "", agents = emptyList(), history = false, counts = emptyList(), binary = emptyList(),
            removed = emptyList(), removedCount = 0, byteCount = 0, audienceId = Sdk.SidecarShareTeam, link = "", warningId = "", untilIndexer = false,
            lines = emptyList(), servers = emptyList(),
        ),
    )

    private val shared = mutableListOf<Long>()

    private fun show(ui: ArchiveUi) = compose.setContent {
        URNetworkTheme {
            Box(Modifier.fillMaxSize()) {
                ArchiveFrame(ui, sharing = true, object : ArchiveActions {
                    override fun share(reviewVersion: Long) { shared += reviewVersion }
                }, onBack = {})
            }
        }
    }

    private fun says(text: String, times: Int) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(times)

    private val button = compose.onNode(hasText("Share") and hasClickAction())

    @Test
    fun aLinkForTheTeamSaysOnlyMembersReadIt() {
        show(reviewed)
        says(members, 1)
        says("Your network", 1)
        for (text in listOf(accounts, read, history)) says(text, 0)
        button.assertIsEnabled().performClick()
        assertEquals(listOf(7L), shared)
    }

    @Test
    fun aLinkForAnyoneSaysWhatEveryAccountReads() {
        show(reviewed.copy(contents = reviewed.contents?.copy(audienceId = Sdk.SidecarShareAnyone)))
        for (text in listOf(accounts, read, history)) says(text, 1)
        says("Anyone with a URnetwork account", 2)
        says(members, 0)
        button.assertIsEnabled().performClick()
        assertEquals(listOf(7L), shared)
    }

    @Test
    fun aWordOfALaterVersionClaimsNothingAndMakesNoLink() {
        show(reviewed.copy(contents = reviewed.contents?.copy(audienceId = "friends")))
        for (text in listOf(members, accounts, read, history, row, "Anyone", "Your network", "friends")) says(text, 0)
        button.assertIsNotEnabled().performClick()
        assertEquals(emptyList<Long>(), shared)
    }

    @Test
    fun nothingIsClaimedBeforeTheReviewHasSaidIt() {
        show(ArchiveUi(review = ReviewUi(reviewing = true)))
        for (text in listOf(members, accounts, read, history, row)) says(text, 0)
        button.assertDoesNotExist()
    }
}
