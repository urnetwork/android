package com.bringyour.network.ui.bot.programs

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanUnavailableTest {
    @Test
    fun `a run elsewhere says what brings its plan and any other failure only that it isn't there now`() {
        assertEquals(R.string.bot_work_not_here, planUnavailable(Sdk.SidecarPlanRunNotHere))
        assertEquals(R.string.bot_work_not_known, planUnavailable(Sdk.SidecarPlanNotKnown))
        for (errorId in listOf("", "forbidden")) assertEquals(R.string.bot_work_unavailable, planUnavailable(errorId))
    }
}
