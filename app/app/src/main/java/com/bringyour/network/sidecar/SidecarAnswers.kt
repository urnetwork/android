package com.bringyour.network.sidecar

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * How a sidecar action ended, whichever of the sdk's shapes it answered in
 * (ANDROID-UI.md section 5's answers and refusals): done; refused, with a code
 * where the sdk gives one and its message for a person as the sdk wrote it;
 * or waiting on people: a person's approval (§18.5's gate), or other AdminSet
 * devices' cosigns. A waiting action has not happened.
 */
sealed interface SidecarAnswer {
    // the action happened: what it names (a repo id, a send id, a state), or
    // the whole JSON answer for a surface that answers JSON
    data class Done(val value: String) : SidecarAnswer

    // the action did not happen. code is "" where the sdk gave none;
    // retryAfterMillis is 0 where it asked for no wait
    data class Refused(
        val code: String,
        val message: String,
        val retryAfterMillis: Long = 0,
    ) : SidecarAnswer

    // the core's gate holds the action for a person's decision, which
    // Settings › Approvals shows where this device may decide it
    data class ApprovalPending(val approvalId: String) : SidecarAnswer

    // the act waits for other AdminSet devices' cosigns (`ur approve <proposal_id>`)
    data class CosignsPending(val proposalId: String) : SidecarAnswer
}

/** Reads the three answer shapes (done, refused with a code, waiting) into a [SidecarAnswer]. */
object SidecarAnswers {
    // a SidecarResult's Value while an outward action waits for a decision
    // (the sdk's sidecarApprovalPendingPrefix), then the approval's id
    const val APPROVAL_PENDING_PREFIX = "approval_pending:"

    // a SidecarResult's Value while other AdminSet devices' cosigns are due
    // (the sdk's sidecarAuthorityPendingPrefix), then the proposal's id in hex
    const val AUTHORITY_PENDING_PREFIX = "authority_pending:"

    // the code of a JSON answer the app cannot read: never taken for done
    const val CODE_MALFORMED_ANSWER = "malformed_answer"

    // the code of a call that answered an error in place of a result
    const val CODE_ERROR = "error"

    // the JSON names of the answers' fields
    private const val FIELD_OK = "ok"
    private const val FIELD_CODE = "code"
    private const val FIELD_MESSAGE = "message"
    private const val FIELD_REFUSAL = "refusal"
    private const val FIELD_APPROVAL_ID = "approval_id"
    private const val FIELD_RETRY_AFTER_MS = "retry_after_ms"

    /**
     * A SidecarResult (sdk sidecar_types.go), its fields copied off the
     * gomobile value: approval_pending:<id> and authority_pending:<id> wait
     * whatever Ok says, Ok is done with its Value, and anything else is
     * refused with its Code and Message.
     */
    fun ofResult(ok: Boolean, value: String?, code: String?, message: String?): SidecarAnswer {
        val text = value.orEmpty()
        return when {
            text.startsWith(APPROVAL_PENDING_PREFIX) && APPROVAL_PENDING_PREFIX.length < text.length ->
                SidecarAnswer.ApprovalPending(text.removePrefix(APPROVAL_PENDING_PREFIX))
            text.startsWith(AUTHORITY_PENDING_PREFIX) && AUTHORITY_PENDING_PREFIX.length < text.length ->
                SidecarAnswer.CosignsPending(text.removePrefix(AUTHORITY_PENDING_PREFIX))
            ok -> SidecarAnswer.Done(text)
            else -> SidecarAnswer.Refused(code = code.orEmpty(), message = message.orEmpty())
        }
    }

    /** A callback that answered an error, or no result at all. */
    fun ofError(message: String?): SidecarAnswer =
        SidecarAnswer.Refused(code = CODE_ERROR, message = message.orEmpty())

    /**
     * A JSON answer: {"refusal": {"code", "retry_after_ms"}} (Compute's),
     * {"ok": false, "approval_id"} (Mail's book) and {"ok": false, "code",
     * "message", "retry_after_ms"} (Team's, Mail's), else done, with the whole
     * answer as its value for the caller to decode. Text that is not a JSON
     * object is refused as malformed, never done.
     */
    fun ofJson(json: String?): SidecarAnswer {
        val answer = runCatching { SidecarJson.parseToJsonElement(json.orEmpty()) }.getOrNull()
            as? JsonObject
            ?: return SidecarAnswer.Refused(code = CODE_MALFORMED_ANSWER, message = "")
        val refusal = answer[FIELD_REFUSAL]
        if (refusal != null && refusal !is JsonNull) {
            val refusalObject = refusal as? JsonObject
                ?: return SidecarAnswer.Refused(code = CODE_MALFORMED_ANSWER, message = "")
            return SidecarAnswer.Refused(
                code = refusalObject.text(FIELD_CODE),
                message = refusalObject.text(FIELD_MESSAGE),
                retryAfterMillis = refusalObject.millis(FIELD_RETRY_AFTER_MS),
            )
        }
        val approvalId = answer.text(FIELD_APPROVAL_ID)
        if (approvalId.isNotEmpty()) {
            return SidecarAnswer.ApprovalPending(approvalId)
        }
        val ok = answer[FIELD_OK]
        if (ok != null && ok !is JsonNull) {
            val okValue = (ok as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
                ?: return SidecarAnswer.Refused(code = CODE_MALFORMED_ANSWER, message = "")
            if (!okValue) {
                return SidecarAnswer.Refused(
                    code = answer.text(FIELD_CODE),
                    message = answer.text(FIELD_MESSAGE),
                    retryAfterMillis = answer.millis(FIELD_RETRY_AFTER_MS),
                )
            }
        }
        return SidecarAnswer.Done(json.orEmpty())
    }

    // a string field's value, "" where it is absent or not a string
    private fun JsonObject.text(name: String): String =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    // a non-negative millisecond count, 0 where it is absent or not one
    private fun JsonObject.millis(name: String): Long {
        val element: JsonElement = this[name] ?: return 0
        val value = (element as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull ?: return 0
        return value.coerceAtLeast(0)
    }
}
