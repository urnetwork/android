package com.bringyour.network.ui.bot.programs

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.kit.KitProgress
import com.bringyour.network.ui.kit.kitSaid
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a run without a plan says in place of its plan's words (T1, T13, T14 and T25), read and heard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h800dp")
class NoPlanWordsTest {
    @get:Rule
    val compose = createComposeRule()

    private val counts = WorkCounts(
        hasFiles = true, filesRead = 12, filesWritten = 3, filesOpen = 1, toolCalls = 41, approvalsWaiting = 1, approvalsGiven = 2, approvalsRefused = 1,
    )
    private val run = WorkStatus(
        stateId = Sdk.SidecarWorkRun, kindId = Sdk.SidecarWorkKindNoGoal, progress = KitProgress.Indefinite, agentsRunning = 2, counts = counts,
        activityId = Sdk.SidecarWorkActivityWorking,
    )

    private fun words(content: @Composable () -> String): String {
        var said = ""
        compose.setContent { URNetworkTheme { said = content() } }
        compose.waitForIdle()
        return said
    }

    private fun drawn(width: Dp, content: @Composable () -> Unit) = compose.setContent { URNetworkTheme { Box(Modifier.width(width)) { content() } } }

    private fun said(text: String, count: Int = 1) = compose.onAllNodes(kitSaid(text)).assertCountEquals(count)

    @Test
    fun itSaysWhatItDid() =
        assertEquals("12 files read · 3 written · 1 open now · 41 tool calls · 1 approval waiting · 2 agents running", words { workProgressWords(run) })

    @Test
    fun itsPageSaysTheAnswersToo() = assertEquals(
        "12 files read · 3 written · 1 open now · 41 tool calls · 1 approval waiting · 2 approvals given · 1 approval refused · 2 agents running",
        words { workProgressWords(run, page = true) },
    )

    @Test
    fun itsOutcomeComesFirst() = assertEquals(
        "Done · 1 file read · 1 tool call",
        words { workProgressWords(run.copy(outcomeId = Sdk.SidecarWorkOutcomeDone, counts = WorkCounts(hasFiles = true, filesRead = 1, toolCalls = 1))) },
    )

    @Test
    fun withoutCountsItSaysOnlyItsAgents() = assertEquals("2 agents running", words { workProgressWords(run.copy(counts = null)) })

    @Test
    fun withNothingToSayItSaysNothing() = assertEquals("", words { workProgressWords(run.copy(counts = WorkCounts(), agentsRunning = 0)) })

    @Test
    fun theLineOverTheRunIsHeardWholeAlsoWhereItIsCut() {
        drawn(200.dp) { WorkNoPlanLine(run) }
        said("Working · 12 files read · 3 written · 1 open now · 41 tool calls · 1 approval waiting · 2 agents running")
    }

    @Test
    fun aBarWithoutWordsIsCalledWhatItStandsFor() {
        drawn(360.dp) { WorkStatusLines(run.copy(counts = null, agentsRunning = null)) }
        said("This run reported no plan")
    }

    @Test
    fun itsPageHasTheCountsBesideAPlan() {
        drawn(360.dp) { WorkStatusLines(run.copy(kindId = Sdk.SidecarWorkKindSteps, finished = 4, total = 9), page = true) }
        said("12 files read · 3 written · 1 open now · 41 tool calls · 1 approval waiting · 2 approvals given · 1 approval refused")
    }

    @Test
    fun theLineShowsWhereItSaysSomething() {
        assertTrue(workNoPlanShows(run.copy(counts = null)))
        assertTrue(workNoPlanShows(run.copy(activityId = Sdk.SidecarWorkActivityIdle)))
        assertFalse(workNoPlanShows(run.copy(activityId = Sdk.SidecarWorkActivityIdle, counts = null)))
        assertFalse(workNoPlanShows(run.copy(activityId = Sdk.SidecarWorkActivityIdle, counts = WorkCounts(hasFiles = true))))
    }
}
