package com.bringyour.network.ui.account.plans

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T61's words for the controller's states of a machine. */
class PersonalPlansWordsTest {
    @Test
    fun eachStateOfAMachineSaysWhatItNeeds() {
        val states = listOf(
            Sdk.SidecarPlanMachineNotFound, Sdk.SidecarPlanMachineTooOld, Sdk.SidecarPlanMachineSignedOut, Sdk.SidecarPlanMachineRestarted,
            Sdk.SidecarPlanMachineStopped, Sdk.SidecarPlanMachineUnavailable,
        )
        assertEquals(states.size, states.map(::planMachineWords).toSet().size)
        assertTrue(states.none { planMachineWords(it) == 0 })
        // one that is signed in shows its account and nothing to do
        assertEquals(0, planMachineWords(Sdk.SidecarPlanMachineSignedIn))
        assertEquals(R.string.sidecar_state_unavailable, planMachineWords("a later one"))
    }
}
