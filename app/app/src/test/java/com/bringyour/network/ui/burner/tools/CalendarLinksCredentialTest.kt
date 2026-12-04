package com.bringyour.network.ui.burner.tools

import com.bringyour.network.sidecar.sidecarPersonalMemberClaim
import java.util.Base64
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarLinksCredentialTest {
    @Test
    fun anAbsentOrNullMemberClaimAllowsTheEstablishedPersonalOwnerFallback() {
        assertTrue(sidecarPersonalMemberClaim(token("""{"network_id":"fixture"}""")))
        assertTrue(sidecarPersonalMemberClaim(token("""{"member_id":null}""")))
    }

    @Test
    fun aMemberClaimThatCannotBeParsedDoesNotLookLikeAnAbsentPersonalClaim() {
        val bad = listOf(
            """{"member_id":""}""",
            """{"member_id":"not-a-member-id"}""",
            """{"member_id":"10000000-0000-4000-8000-000000000001"}""",
            """{"member_id":false}""",
            """{"member_id":{}}""",
            """{"member_id":[null]}""",
            """{"member_id":null,"member_id":null}""",
            """{"member_id":"invalid","member_id":null}""",
            """{"member_id":""",
            "[]",
        )
        bad.forEach { assertFalse(sidecarPersonalMemberClaim(token(it))) }
        assertFalse(sidecarPersonalMemberClaim("e30.@.c2ln"))
        assertFalse(sidecarPersonalMemberClaim("e30.e30.c2ln."))
    }

    private fun token(payload: String): String {
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())
        return "e30.$encoded.c2ln"
    }
}
