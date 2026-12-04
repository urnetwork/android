package com.bringyour.network.ui.burner.tools

import com.bringyour.network.sidecar.SidecarCredentialScope
import com.bringyour.network.sidecar.sidecarCredentialMatchesScope
import java.util.Base64
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarLinksCredentialTest {
    @Test
    fun anAbsentOrNullMemberClaimAllowsTheEstablishedPersonalOwnerFallback() {
        assertTrue(sidecarCredentialMatchesScope(scopedToken(), personal))
        assertTrue(sidecarCredentialMatchesScope(scopedToken("\"member_id\":null"), personal))
        assertTrue(sidecarCredentialMatchesScope(scopedToken("\"exp\":123"), personal))
    }

    @Test
    fun anInvalidMemberClaimDoesNotLookLikeAnAbsentPersonalClaim() {
        val bad = listOf(
            idClaim("member_id", ""),
            idClaim("member_id", "not-a-member-id"),
            idClaim("member_id", teamMember),
            "\"member_id\":false",
            "\"member_id\":{}",
            "\"member_id\":[null]",
            "\"member_id\":null,\"member_id\":null",
            "\"member_id\":\"invalid\",\"member_id\":null",
        )
        bad.forEach { assertFalse(sidecarCredentialMatchesScope(scopedToken(it), personal)) }
        assertFalse(sidecarCredentialMatchesScope(rawToken("""{"member_id":"""), personal))
        assertFalse(sidecarCredentialMatchesScope(rawToken("[]"), personal))
        assertFalse(sidecarCredentialMatchesScope("e30.@.c2ln", personal))
        assertFalse(sidecarCredentialMatchesScope("e30.e30.c2ln.", personal))
    }

    @Test
    fun aTeamClaimMustAppearExactlyOnceAndMatchTheTypedMember() {
        val team = personal.copy(memberId = teamMember)
        val expected = idClaim("member_id", teamMember)
        val former = idClaim("member_id", otherMember)
        assertTrue(sidecarCredentialMatchesScope(scopedToken(expected), team))
        assertFalse(sidecarCredentialMatchesScope(scopedToken(former), team))
        assertFalse(sidecarCredentialMatchesScope(scopedToken("\"member_id\":null", expected), team))
        assertFalse(sidecarCredentialMatchesScope(scopedToken(former, expected), team))
        assertFalse(sidecarCredentialMatchesScope(scopedToken(), team))
    }

    @Test
    fun aPersonalUserAndSelectedNetworkMustAppearExactlyOnceAndMatchTheTypedScope() {
        val duplicateUser = """{"network_id":"$network","user_id":"$otherMember","user_id":"$user"}"""
        val duplicateNetwork = """{"network_id":"$otherNetwork","network_id":"$network","user_id":"$user"}"""
        assertFalse(sidecarCredentialMatchesScope(rawToken(duplicateUser), personal))
        assertFalse(sidecarCredentialMatchesScope(rawToken(duplicateNetwork), personal))
        assertFalse(sidecarCredentialMatchesScope(rawToken("""{"network_id":"$otherNetwork","user_id":"$user"}"""), personal))
        assertFalse(sidecarCredentialMatchesScope(rawToken("""{"network_id":"$network","user_id":"$otherMember"}"""), personal))
        assertFalse(sidecarCredentialMatchesScope(rawToken("""{"network_id":"$network"}"""), personal))
        assertFalse(sidecarCredentialMatchesScope(rawToken("""{"network_id":null,"user_id":"$user"}"""), personal))

        val badNetworkId = network.replace('-', '_')
        val badUserId = user.replace('-', '_')
        assertFalse(sidecarCredentialMatchesScope(rawToken("""{"network_id":"$badNetworkId","user_id":"$user"}"""), personal))
        assertFalse(sidecarCredentialMatchesScope(rawToken("""{"network_id":"$network","user_id":"$badUserId"}"""), personal))
    }

    private fun scopedToken(vararg extra: String): String {
        val claims = listOf(idClaim("network_id", network), idClaim("user_id", user)) + extra
        return rawToken(claims.joinToString(separator = ",", prefix = "{", postfix = "}"))
    }

    private fun idClaim(name: String, value: String): String = "\"$name\":\"$value\""

    private fun rawToken(payload: String): String {
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())
        return "e30.$encoded.c2ln"
    }

    private companion object {
        const val network = "10000000-0000-4000-8001-000000000001"
        const val otherNetwork = "10000000-0000-4000-8001-000000000002"
        const val user = "10000000-0000-4000-8002-000000000001"
        const val teamMember = "10000000-0000-4000-8003-000000000001"
        const val otherMember = "10000000-0000-4000-8003-000000000002"
        val personal = SidecarCredentialScope(network, user, memberId = null)
    }
}
