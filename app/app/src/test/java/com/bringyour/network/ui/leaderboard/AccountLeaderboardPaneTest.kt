package com.bringyour.network.ui.leaderboard

import com.bringyour.network.ui.components.WindowFold
import com.bringyour.network.ui.components.isMediumWidthOrWider
import com.bringyour.network.ui.components.mainPaneWidth
import com.bringyour.network.ui.components.navigationLayoutFor
import com.bringyour.network.ui.components.NavigationLayout
import com.bringyour.network.ui.components.paneListDetail
import com.bringyour.network.ui.components.sideBySideSplit
import com.bringyour.network.ui.components.sidePaneWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Account › Leaderboard in the five-tab shell: from medium width it opens in
 * the pane beside Account's list (Q-UI-17), and the board's own list-detail
 * layout goes by that pane's width (paneListDetail), not the window's. Each
 * case lays the window out as the app does: the rail from medium width in a
 * window not short, Account's list split off beside its detail pane by
 * sideBySideSplit with the divider between them, then the board in the pane.
 */
class AccountLeaderboardPaneTest {

    // Material's navigation rail, which takes the window's start edge from medium width
    private val railWidth = 80f

    // the line between Account's list and its detail pane
    private val dividerWidth = 1f

    /** The detail pane beside Account's list in a [width] by [height] window, or the whole window when compact. */
    private fun accountDetailPane(width: Float, height: Float, fold: WindowFold? = null): Float {
        if (!isMediumWidthOrWider(width)) {
            return width
        }
        val rail = if (navigationLayoutFor(width, height, tabletop = false) == NavigationLayout.Rail) railWidth else 0f
        val container = width - rail
        val split = sideBySideSplit(containerStart = rail, width = container, fold = fold, sidePaneOnLeft = true)
        val list = sidePaneWidth(split, container, sidePaneOnLeft = true)
        return container - list - dividerWidth
    }

    /** The board's ranking pane in a list-detail layout [pane] dp wide, as LeaderboardScreen splits it. */
    private fun rankingWidth(pane: Float): Float =
        sidePaneWidth(sideBySideSplit(containerStart = 0f, width = pane, fold = null, sidePaneOnLeft = true), pane, sidePaneOnLeft = true)

    @Test
    fun aPhoneKeepsThePhoneLayout() {
        assertFalse(paneListDetail(accountDetailPane(412f, 915f)))
        assertFalse(paneListDetail(accountDetailPane(400f, 400f)))
    }

    @Test
    fun aMediumWindowsNarrowPaneKeepsThePhoneLayout() {
        // where the window's rule split the pane, the ranking got the pane
        // less the 240dp "Your network" keeps: 83dp of a 323dp pane
        val fold8Inner = accountDetailPane(704f, 933f)
        assertEquals(323f, fold8Inner, 0.5f)
        assertEquals(83f, rankingWidth(fold8Inner), 0.5f)
        assertFalse(paneListDetail(fold8Inner))
        assertFalse(paneListDetail(accountDetailPane(791f, 820f)))
        assertFalse(paneListDetail(accountDetailPane(600f, 900f)))
        // a tablet held upright, a landscape phone (the bar, no rail) and an
        // inner foldable screen turned on its side
        assertFalse(paneListDetail(accountDetailPane(800f, 1280f)))
        assertFalse(paneListDetail(accountDetailPane(915f, 412f)))
        assertFalse(paneListDetail(accountDetailPane(933f, 704f)))
    }

    @Test
    fun aBookPostureSplitsAccountAtTheFoldAndTheBoardKeepsThePhoneLayout() {
        val pane = accountDetailPane(704f, 933f, WindowFold(vertical = true, start = 352f, end = 352f))
        assertEquals(351f, pane, 0.5f)
        assertFalse(paneListDetail(pane))
    }

    @Test
    fun aPaneOfMediumWidthSplitsTheBoardAgain() {
        // a tablet in landscape and a large desktop window
        val tablet = accountDetailPane(1280f, 800f)
        assertEquals(799f, tablet, 0.5f)
        assertTrue(paneListDetail(tablet))
        // both of the board's panes keep their minimums
        assertTrue(300f <= rankingWidth(tablet))
        assertTrue(240f <= mainPaneWidth(sideBySideSplit(0f, tablet, null, true), tablet, true))
        assertTrue(paneListDetail(accountDetailPane(1600f, 1000f)))
    }

    @Test
    fun thePanesRuleIsTheWindowsAtTheMediumBound() {
        assertFalse(paneListDetail(599.9f))
        assertTrue(paneListDetail(600f))
        // at the bound the board's ranking still gets its 300dp
        assertEquals(300f, rankingWidth(600f), 0.01f)
    }
}
