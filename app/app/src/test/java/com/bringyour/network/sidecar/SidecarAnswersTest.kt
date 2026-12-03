package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The three answer shapes of the sidecar's actions, read into one answer:
 * done, refused with a code and the sdk's message, or waiting on people. The
 * fixtures are the sdk's own (named per case) until it publishes contract
 * goldens (AN-4).
 */
class SidecarAnswersTest {

    private val approvalId = "8c9d0e1f-2a3b-4c5d-8e6f-7a8b9c0d1e2f"

    // sdk sidecar_test.go TestSidecarResultCarriesTheGate
    @Test
    fun aSidecarResultIsDoneRefusedOrWaiting() {
        assertEquals(
            SidecarAnswer.Done("repo-id"),
            SidecarAnswers.ofResult(ok = true, value = "repo-id", code = "", message = ""),
        )
        // an outward action the core's gate holds: not Ok, and not refused
        assertEquals(
            SidecarAnswer.ApprovalPending(approvalId),
            SidecarAnswers.ofResult(
                ok = false,
                value = "approval_pending:$approvalId",
                code = "",
                message = "approval $approvalId is pending",
            ),
        )
        // a revocation's refusal keeps its code
        assertEquals(
            SidecarAnswer.Refused(code = "REVOKE_NOT_CAPABLE", message = "not capable"),
            SidecarAnswers.ofResult(ok = false, value = "", code = "REVOKE_NOT_CAPABLE", message = "not capable"),
        )
        // anything else carries its message, as the sdk wrote it
        assertEquals(
            SidecarAnswer.Refused(code = "", message = "synthetic failure"),
            SidecarAnswers.ofResult(ok = false, value = "", code = "", message = "synthetic failure"),
        )
    }

    // sdk sidecar_approvals.go RevokeDevice: authority_pending:<proposal_id in hex>
    @Test
    fun cosignsDueWaitWhateverOkSays() {
        val proposalId = "9f86d081884c7d659a2feaa0c55ad015"
        for (ok in listOf(true, false)) {
            assertEquals(
                SidecarAnswer.CosignsPending(proposalId),
                SidecarAnswers.ofResult(ok = ok, value = "authority_pending:$proposalId", code = "", message = ""),
            )
        }
    }

    @Test
    fun aPrefixWithNoIdIsNotWaiting() {
        assertEquals(
            SidecarAnswer.Refused(code = "", message = "m"),
            SidecarAnswers.ofResult(ok = false, value = "approval_pending:", code = "", message = "m"),
        )
        assertEquals(
            SidecarAnswer.Done("authority_pending:"),
            SidecarAnswers.ofResult(ok = true, value = "authority_pending:", code = null, message = null),
        )
    }

    @Test
    fun anErrorInPlaceOfAResultIsRefused() {
        assertEquals(
            SidecarAnswer.Refused(code = SidecarAnswers.CODE_ERROR, message = "closed"),
            SidecarAnswers.ofError("closed"),
        )
        assertEquals(SidecarAnswer.Refused(code = SidecarAnswers.CODE_ERROR, message = ""), SidecarAnswers.ofError(null))
    }

    // sdk sidecar_compute_test.go: the daemon's refusal reply
    @Test
    fun computesRefusalIsRefusedWithItsCodeAndWait() {
        assertEquals(
            SidecarAnswer.Refused(code = "may_not_buy", message = "", retryAfterMillis = 1500),
            SidecarAnswers.ofJson("""{"refusal":{"code":"may_not_buy","retry_after_ms":1500}}"""),
        )
        assertEquals(
            SidecarAnswer.Refused(code = "not_built", message = ""),
            SidecarAnswers.ofJson("""{"refusal":{"code":"not_built"}}"""),
        )
        assertEquals(
            SidecarAnswer.Refused(code = "code_unknown", message = ""),
            SidecarAnswers.ofJson("""{"refusal":{"code":"code_unknown"}}"""),
        )
    }

    // sdk sidecar_mail_send_test.go, and the team actions' {"ok": false, "code", "message"}
    @Test
    fun anOkFalseAnswerIsRefusedWithItsCodeAndMessage() {
        assertEquals(
            SidecarAnswer.Refused(code = "MAIL_UNAVAILABLE", message = "m"),
            SidecarAnswers.ofJson("""{"ok":false,"code":"MAIL_UNAVAILABLE","message":"m"}"""),
        )
        // sdk sidecar_team.go sidecarTeamRefusal: a 429's wait
        assertEquals(
            SidecarAnswer.Refused(code = "rate_limited", message = "", retryAfterMillis = 30000),
            SidecarAnswers.ofJson("""{"ok":false,"code":"rate_limited","limit_key":"invites","retry_after_ms":30000}"""),
        )
    }

    // sdk sidecar_mail_book.go sidecarMailBookAnswer: a held action's approval_id
    @Test
    fun anApprovalIdWaitsEvenBesideOkFalse() {
        assertEquals(
            SidecarAnswer.ApprovalPending(approvalId),
            SidecarAnswers.ofJson("""{"ok":false,"approval_id":"$approvalId"}"""),
        )
    }

    @Test
    fun anyOtherObjectIsDoneWithTheWholeAnswer() {
        val team = """{"ok":true,"member_id":"0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d"}"""
        assertEquals(SidecarAnswer.Done(team), SidecarAnswers.ofJson(team))
        // a surface that answers its data alone, as Compute's balance does
        val balance = """{"balance_nano_usd":0,"pending":[]}"""
        assertEquals(SidecarAnswer.Done(balance), SidecarAnswers.ofJson(balance))
        // fields the app does not read are skipped, never refused
        val newer = """{"ok":true,"a_field_from_a_newer_sdk":{"x":1}}"""
        assertEquals(SidecarAnswer.Done(newer), SidecarAnswers.ofJson(newer))
    }

    @Test
    fun textThatIsNotAnAnswerIsRefusedNeverDone() {
        for (text in listOf(
            null,
            "",
            "not json",
            "[]",
            "\"ok\"",
            """{"ok":"false"}""",
            """{"ok":0}""",
            """{"refusal":"not_built"}""",
        )) {
            assertEquals(
                text.toString(),
                SidecarAnswer.Refused(code = SidecarAnswers.CODE_MALFORMED_ANSWER, message = ""),
                SidecarAnswers.ofJson(text),
            )
        }
    }

    @Test
    fun aNegativeOrMistypedWaitIsNone() {
        assertEquals(
            SidecarAnswer.Refused(code = "c", message = ""),
            SidecarAnswers.ofJson("""{"refusal":{"code":"c","retry_after_ms":-5}}"""),
        )
        assertEquals(
            SidecarAnswer.Refused(code = "c", message = ""),
            SidecarAnswers.ofJson("""{"refusal":{"code":"c","retry_after_ms":"1500"}}"""),
        )
        // a null refusal or approval id is no refusal and no wait
        assertEquals(
            SidecarAnswer.Done("""{"refusal":null,"approval_id":null}"""),
            SidecarAnswers.ofJson("""{"refusal":null,"approval_id":null}"""),
        )
    }
}
