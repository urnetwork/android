package com.bringyour.network.ui.burner.tools

import com.bringyour.network.sidecar.sidecarCredentialMatchesMember
import java.util.Base64
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarLinksCredentialTest {
    @Test
    fun anAbsentOrNullMemberClaimAllowsTheEstablishedPersonalOwnerFallback() {
        assertTrue(sidecarCredentialMatchesMember(token("""{"network_id":"fixture"}"""), null))
        assertTrue(sidecarCredentialMatchesMember(token("""{"member_id":null}"""), null))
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
        bad.forEach { assertFalse(sidecarCredentialMatchesMember(token(it), null)) }
        assertFalse(sidecarCredentialMatchesMember("e30.@.c2ln", null))
        assertFalse(sidecarCredentialMatchesMember("e30.e30.c2ln.", null))
    }

    @Test
    fun aTeamClaimMustAppearExactlyOnceAndMatchTheTypedMember() {
        val expected = "10000000-0000-4000-8000-000000000001"
        val former = "10000000-0000-4000-8000-000000000002"
        assertTrue(sidecarCredentialMatchesMember(token("""{"member_id":"$expected"}"""), expected))
        assertFalse(sidecarCredentialMatchesMember(token("""{"member_id":"$former"}"""), expected))
        assertFalse(sidecarCredentialMatchesMember(token("""{"member_id":null,"member_id":"$expected"}"""), expected))
        assertFalse(sidecarCredentialMatchesMember(token("""{"member_id":"$former","member_id":"$expected"}"""), expected))
        assertFalse(sidecarCredentialMatchesMember(token("""{}"""), expected))
    }

    private fun token(payload: String): String {
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())
        return "e30.$encoded.c2ln"
    }
}
