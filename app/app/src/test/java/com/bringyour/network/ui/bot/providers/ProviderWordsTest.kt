package com.bringyour.network.ui.bot.providers

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T60's words for the controller's ids, and what a notification's tap carries. */
class ProviderWordsTest {
    @Test
    fun aRouteOpensANoticeAndNeverAnAnswer() {
        for (route in listOf(ProviderRoute("n-1", stop = false), ProviderRoute("n-1", stop = true))) {
            assertEquals(route, providerRoute(route.toString()))
        }
        assertEquals("overrun/n-1", ProviderRoute("n-1", stop = false).toString())
        for (other in listOf("connect", "overrun/", "overrun//stop", "overrun/a/b", "overrun/a/stop/stop")) assertNull(providerRoute(other))
    }

    @Test
    fun eachAnswerHasItsOwnWords() {
        val answers = listOf(Sdk.SidecarModelProviderKeep, Sdk.SidecarModelProviderStop, Sdk.SidecarModelProviderResume)
        assertEquals(3, answers.map(::providerAnswerWords).toSet().size)
        assertEquals(R.string.overrun_stop_ask, providerAskWords(Sdk.SidecarModelProviderStop))
        assertEquals(R.string.overrun_resume_ask, providerAskWords(Sdk.SidecarModelProviderResume))
    }

    @Test
    fun anAnswerThatWasNotTakenSaysWhy() {
        assertEquals(R.string.overrun_answered, providerErrorWords(Sdk.SidecarModelProviderErrorAnswered))
        assertEquals(R.string.compute_pay_offline, providerErrorWords(Sdk.SidecarComputeErrorOffline))
        assertEquals(R.string.overrun_changed, providerErrorWords(Sdk.SidecarModelProviderErrorChanged))
    }

    @Test
    fun aStateThisBuildDoesNotKnowIsInUse() {
        assertEquals(R.string.overrun_paused, providerStateWords(Sdk.SidecarModelProviderPaused))
        assertEquals(R.string.bot_run_stopped, providerStateWords(Sdk.SidecarModelProviderStopped))
        assertEquals(R.string.overrun_active, providerStateWords("a later one"))
    }

    @Test
    fun aBudgetIsNamedByWhatItLimits() {
        assertEquals(R.string.overrun_agent to R.string.overrun_daily, overrunBudgetWords("agent_day"))
        assertEquals(R.string.overrun_ceiling to R.string.overrun_monthly, overrunBudgetWords("ceiling_month"))
        assertEquals(R.string.overrun_policy to R.string.overrun_daily, overrunBudgetWords("later_day"))
        assertEquals(R.string.overrun_reservation to null, overrunBudgetWords(""))
        // an agent's call that went past its device's budget is not told as the agent's
        assertEquals("Scout", overrunBudgetName(call("agent_day", "Scout")))
        assertNull(overrunBudgetName(call("device_day", "Scout")))
        assertNull(overrunBudgetName(call("agent_day", "")))
    }

    @Test
    fun aNoticeSaysWhoDecides() {
        val notice = ProviderNoticeUi("n", "Engy", paused = false, again = false, canStop = false, canAnswer = true, overrun = call("", ""))
        assertEquals(R.string.overrun_title_admin, providerNoticeTitle(notice))
        assertEquals(R.string.overrun_title_member, providerNoticeTitle(notice.copy(canAnswer = false)))
        assertEquals(R.string.overrun_pause_title, providerNoticeTitle(notice.copy(paused = true)))
        assertEquals(R.string.overrun_again, providerNoticeTitle(notice.copy(again = true)))
    }

    private fun call(budget: String, agent: String) = OverrunUi("c", 0, 2, 1, 1, budget, agent, "m", "")
}
