package com.bringyour.network.ui.settings

import com.bringyour.network.R
import com.bringyour.network.ui.settings.disclosures.disclosureSubject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A notice's title is what it is about (decision 1156), by the families that the policy's ids have (DESIGN-COMPUTE.md section 2.8). */
class DisclosureSubjectTest {
    @Test
    fun everyFamilyHasASubject() {
        val ids = listOf(
            "search:brave", "search:parallel", "inference:local", "import:enclave", "enclave:phala", "connect:custom",
            "listeners:publish", "approvals:auto", "support:urnetwork", "harness:claude", "plan:chatgpt",
        )
        assertEquals(emptyList<String>(), ids.filter { disclosureSubject(it) == null })
        assertEquals(R.string.compute_service_web_search, disclosureSubject("search:brave"))
        assertEquals(R.string.compute_service_web_search, disclosureSubject("search:parallel"))
    }

    @Test
    fun oneThatThisVersionDoesNotKnowHasNone() {
        assertNull(disclosureSubject("mail:one"))
        assertNull(disclosureSubject(""))
    }
}
