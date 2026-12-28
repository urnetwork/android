package com.bringyour.network.ui.settings.approvals

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApprovalWordsTest {
    @Test
    fun anActWithNoWordsShowsItsOwnName() {
        assertEquals("teleport", unnamedApprovalAct(Sdk.SidecarApprovalKindRequest, "teleport"))
        assertNull(unnamedApprovalAct(Sdk.SidecarApprovalKindRequest, "publish"))
        assertNull(unnamedApprovalAct(Sdk.SidecarApprovalKindAdmission, "teleport"))
    }

    @Test
    fun noTwoActsShareTheirWords() {
        assertEquals(approvalActs.size, approvalActs.values.toSet().size)
    }

    @Test
    fun aLineThisBuildDoesNotKnowHasNoLabel() {
        assertNull(approvalFieldLabel("weather"))
    }
}
