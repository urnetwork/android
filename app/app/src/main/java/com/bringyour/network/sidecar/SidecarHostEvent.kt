package com.bringyour.network.sidecar

import com.bringyour.sdk.Id
import com.bringyour.sdk.SidecarEvent
import java.util.Base64

/**
 * One of the core's events (§5.4's SidecarEvent, the sdk's AddEventListener):
 * its kind as the core names it (state, approval_pending, refused, mail_send,
 * ...), the client generation it comes from, and the fields its kind sets as
 * text under the sdk's JSON names (sidecar_events.go), ids as the sdk prints
 * them and times in unix milliseconds. A field the event leaves unset is not
 * in [fields]. The screens that act on a kind read the fields they need; a
 * kind the app does not know is passed along, never dropped.
 *
 * Path names a file local to this device: never log it (I-13).
 */
data class SidecarHostEvent(
    val kind: String,
    val fields: Map<String, String>,
    val generation: Long = 0,
) {
    companion object {
        // the kinds the host itself reads (the core's SidecarEventKind)
        const val KIND_STATE = "state"
        const val KIND_APPROVAL_PENDING = "approval_pending"
        const val KIND_REFUSED = "refused"

        // the field names, as the sdk's SidecarEvent marshals them
        const val FIELD_STATE = "state"
        const val FIELD_REASON = "reason"
        const val FIELD_GROUP_ID = "group_id"
        const val FIELD_SIDECAR_ID = "sidecar_id"
        const val FIELD_REPO_ID = "repo_id"
        const val FIELD_REF_ID = "ref_id"
        const val FIELD_PATH = "path"
        const val FIELD_DROP_ID = "drop_id"
        const val FIELD_DROP_STATE = "drop_state"
        const val FIELD_NOT_BEFORE_MILLIS = "not_before_millis"
        const val FIELD_SEARCH_ALARM = "search_alarm"
        const val FIELD_REQUEST_ID = "request_id"
        const val FIELD_OUTCOME = "outcome"
        const val FIELD_SEND_ID = "send_id"
        const val FIELD_APPROVAL_ID = "approval_id"
        const val FIELD_HEAD_ALARM = "head_alarm"
        const val FIELD_FIRST_EVIDENCE = "first_evidence"
        const val FIELD_SECOND_EVIDENCE = "second_evidence"
        const val FIELD_EVS_ALARM = "evs_alarm"
        const val FIELD_EVS_ALARM_DETAIL = "evs_alarm_detail"
        const val FIELD_VERSION = "version"
        const val FIELD_PUSH_ID = "push_id"
        const val FIELD_COUNT = "count"
        const val FIELD_VERIFIED_SINCE_MILLIS = "verified_since_millis"
        const val FIELD_RECORD_ALARM = "record_alarm"
        const val FIELD_BRIDGE_ALARM = "bridge_alarm"
        const val FIELD_DNS_ALARM = "dns_alarm"
        const val FIELD_CT_ALARM = "ct_alarm"
        const val FIELD_MAIL_RECEIVER_ALARM = "mail_receiver_alarm"
        const val FIELD_AUTH_FEATURES = "auth_features"
        const val FIELD_DISCLOSURE_ID = "disclosure_id"
        // an erasure's (SidecarErasure), flattened
        const val FIELD_ERASURE_ID = "erasure_id"
        const val FIELD_ERASURE_STATE = "erasure_state"
        const val FIELD_OBJECTS_LEFT = "objects_left"
        const val FIELD_BYTES_LEFT = "bytes_left"
        const val FIELD_NEXT_TRY_MILLIS = "next_try_millis"
        const val FIELD_FINISH_MILLIS = "finish_millis"
    }
}

/**
 * The event of [kind] from [generation] with the fields [values] sets: a null
 * or empty value is a field the event leaves unset and is left out, and the
 * first value of a name wins.
 */
fun sidecarHostEventOf(
    kind: String,
    generation: Long,
    values: List<Pair<String, String?>>,
): SidecarHostEvent {
    val fields = linkedMapOf<String, String>()
    for ((name, value) in values) {
        if (value.isNullOrEmpty() || fields.containsKey(name)) {
            continue
        }
        fields[name] = value
    }
    return SidecarHostEvent(kind = kind, fields = fields, generation = generation)
}

/** A count or a time the sdk leaves at zero when unset, as text; null for zero. */
fun sidecarEventNumber(value: Long): String? = if (value == 0L) null else value.toString()

/**
 * The host's copy of the sdk's events. Its own object, apart from the pure
 * functions above, so a JVM test that reads those never loads a gomobile
 * class: the sdk's classes load libgojni as they initialize.
 */
internal object SdkSidecarHostEvents {
    /** The event's kind and every field it sets, copied off the gomobile event. */
    fun of(event: SidecarEvent): SidecarHostEvent {
        val id = { value: Id? -> value?.idStr }
        val bytes = { value: ByteArray? ->
            value?.takeIf { it.isNotEmpty() }?.let { Base64.getEncoder().encodeToString(it) }
        }
        val erasure = event.erasure
        return sidecarHostEventOf(
            kind = event.kind.orEmpty(),
            generation = event.generation,
            values = listOf(
                SidecarHostEvent.FIELD_STATE to event.state,
                SidecarHostEvent.FIELD_REASON to event.reason,
                SidecarHostEvent.FIELD_GROUP_ID to id(event.groupId),
                SidecarHostEvent.FIELD_SIDECAR_ID to id(event.sidecarId),
                SidecarHostEvent.FIELD_REPO_ID to id(event.repoId),
                SidecarHostEvent.FIELD_REF_ID to id(event.refId),
                SidecarHostEvent.FIELD_PATH to event.path,
                SidecarHostEvent.FIELD_DROP_ID to id(event.dropId),
                SidecarHostEvent.FIELD_DROP_STATE to event.dropState,
                SidecarHostEvent.FIELD_NOT_BEFORE_MILLIS to sidecarEventNumber(event.notBeforeMillis),
                SidecarHostEvent.FIELD_SEARCH_ALARM to event.searchAlarm,
                SidecarHostEvent.FIELD_REQUEST_ID to id(event.requestId),
                SidecarHostEvent.FIELD_OUTCOME to event.outcome,
                SidecarHostEvent.FIELD_SEND_ID to id(event.sendId),
                SidecarHostEvent.FIELD_APPROVAL_ID to id(event.approvalId),
                SidecarHostEvent.FIELD_HEAD_ALARM to event.headAlarm,
                SidecarHostEvent.FIELD_FIRST_EVIDENCE to bytes(event.firstEvidence),
                SidecarHostEvent.FIELD_SECOND_EVIDENCE to bytes(event.secondEvidence),
                SidecarHostEvent.FIELD_EVS_ALARM to event.evsAlarm,
                SidecarHostEvent.FIELD_EVS_ALARM_DETAIL to event.evsAlarmDetail,
                SidecarHostEvent.FIELD_VERSION to sidecarEventNumber(event.version),
                SidecarHostEvent.FIELD_PUSH_ID to id(event.pushId),
                SidecarHostEvent.FIELD_COUNT to sidecarEventNumber(event.count),
                SidecarHostEvent.FIELD_VERIFIED_SINCE_MILLIS to sidecarEventNumber(event.verifiedSinceMillis),
                SidecarHostEvent.FIELD_RECORD_ALARM to event.recordAlarm,
                SidecarHostEvent.FIELD_BRIDGE_ALARM to event.bridgeAlarm,
                SidecarHostEvent.FIELD_DNS_ALARM to event.dnsAlarm,
                SidecarHostEvent.FIELD_CT_ALARM to event.ctAlarm,
                SidecarHostEvent.FIELD_MAIL_RECEIVER_ALARM to event.mailReceiverAlarm,
                SidecarHostEvent.FIELD_AUTH_FEATURES to event.authFeatures,
                SidecarHostEvent.FIELD_DISCLOSURE_ID to event.disclosureId,
                SidecarHostEvent.FIELD_ERASURE_ID to id(erasure?.erasureId),
                SidecarHostEvent.FIELD_ERASURE_STATE to erasure?.state,
                SidecarHostEvent.FIELD_OBJECTS_LEFT to erasure?.objectsLeft?.let(::sidecarEventNumber),
                SidecarHostEvent.FIELD_BYTES_LEFT to erasure?.bytesLeft?.let(::sidecarEventNumber),
                SidecarHostEvent.FIELD_NEXT_TRY_MILLIS to erasure?.nextTryMillis?.let(::sidecarEventNumber),
                SidecarHostEvent.FIELD_FINISH_MILLIS to erasure?.finishMillis?.let(::sidecarEventNumber),
            ),
        )
    }
}
