package com.bringyour.network.sidecar

import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import java.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.encoding.encodeStructure
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * The sdk's Sidecar the host holds open, for the screens' sdk adapters (the
 * `<Screen>ViewModel`'s inner controller, ANDROID-UI.md 1.4) and nothing
 * else: a screen model and its JVM test read [SidecarHost]'s state, never
 * this, since the gomobile classes load libgojni as they initialize.
 *
 * The Sidecar is the host's: an adapter binds a surface of it (GetMail,
 * Support(), Team(), ...) while it is the one [sidecar] holds, lets go when
 * it changes, and never closes it. It changes at each open and close: a
 * background, a sign-out, another network, the gate.
 */
interface SidecarSdkAccess {
    // the open Sidecar of the signed-in network, or null while none is open
    val sidecar: StateFlow<Sidecar?>

    /** Changes to the app's network sign-in, independently of when the Sidecar closes. */
    val teamSignInChanges: Flow<Unit>

    /** The network API and sign-in that opened this exact app Sidecar. */
    fun teamSignIn(sidecar: Sidecar): SidecarSignInBinding<Api>?

    /** Changes to the current app Sidecar's observed running enrollment. */
    val memberEnrollmentChanges: Flow<Unit>

    /** The signed-in device's committed enrollment once its generation is runnable on this Sidecar. */
    fun memberEnrollment(sidecar: Sidecar): SidecarMemberEnrollment?
}

/** The app's sign-in and Sidecar enrollment, checked against the same handle while it stays open. */
class SidecarMemberEnrollment internal constructor(
    internal val expectedMemberId: String,
    private val isCurrent: () -> Boolean,
    private val sameCredentialMember: () -> Boolean,
) {
    internal val current: Boolean get() = isCurrent()

    /** Revalidates the stored sign-in on the read worker before and after native work. */
    internal fun verifiedForRead(): Boolean = current && sameCredentialMember() && current
}

@Serializable
internal data class SidecarCommittedEnrollment(
    @SerialName("v") val version: Int,
    val enrolled: Boolean,
    @SerialName("parent_client_id") val parentClientId: String,
    val generation: Long,
)

/** Rejects malformed or duplicate member claims in the same snapshot as the typed app credential. */
internal fun sidecarCredentialMatchesMember(jwt: String, memberId: String?): Boolean {
    val segments = jwt.split('.', limit = 4)
    if (segments.size != 3 || segments.any { it.isEmpty() }) return false
    return runCatching {
        val decoded = Base64.getUrlDecoder().decode(segments[1])
        try {
            val claim = SidecarJson.decodeFromString(SidecarMemberClaim, decoded.decodeToString(throwOnInvalidSequence = true))
            claim == memberId
        } finally {
            decoded.fill(0)
        }
    }.getOrDefault(false)
}

private object SidecarMemberClaim : KSerializer<String?> {
    override val descriptor = buildClassSerialDescriptor("SidecarMemberClaim") {
        element("member_id", JsonElement.serializer().descriptor, isOptional = true)
    }

    override fun deserialize(decoder: Decoder): String? = decoder.decodeStructure(descriptor) {
        var memberId: String? = null
        var seenMember = false
        var field = decodeElementIndex(descriptor)
        while (field != CompositeDecoder.DECODE_DONE) {
            if (field != 0 || seenMember) throw SerializationException("invalid member claim")
            val value = decodeSerializableElement(descriptor, field, JsonElement.serializer())
            memberId = when {
                value == JsonNull -> null
                value is JsonPrimitive && value.isString -> value.content
                else -> throw SerializationException("invalid member claim")
            }
            seenMember = true
            field = decodeElementIndex(descriptor)
        }
        memberId
    }

    override fun serialize(encoder: Encoder, value: String?) = encoder.encodeStructure(descriptor) {
        if (value != null) encodeSerializableElement(descriptor, 0, JsonElement.serializer(), JsonPrimitive(value))
    }
}

internal fun readSidecarCommittedEnrollment(json: String): SidecarCommittedEnrollment? =
    runCatching { SidecarJson.decodeFromString<SidecarCommittedEnrollment>(json) }.getOrNull()

internal data class SidecarRunningEnrollment(val generation: Long, val state: String)

internal fun sidecarRunningEnrollmentAfter(
    previous: SidecarRunningEnrollment?,
    event: SidecarHostEvent,
): SidecarRunningEnrollment? {
    if (event.kind != SidecarHostEvent.KIND_STATE) return previous
    val state = event.fields[SidecarHostEvent.FIELD_STATE] ?: return previous
    if (event.generation == 0L && state == SidecarHostState.CORE_STATE_UNENROLLED) {
        return SidecarRunningEnrollment(event.generation, state)
    }
    return if (previous == null || event.generation >= previous.generation) {
        SidecarRunningEnrollment(event.generation, state)
    } else {
        previous
    }
}

internal fun verifiedSidecarMemberGeneration(
    parentClientId: String,
    opened: SidecarCommittedEnrollment?,
    committed: SidecarCommittedEnrollment?,
    observed: SidecarRunningEnrollment?,
    currentState: String,
): Long? {
    if (parentClientId.isEmpty() || committed == null || committed.version != 1 ||
        !committed.enrolled || committed.parentClientId != parentClientId || committed.generation <= 0 ||
        !isRunnableSidecarEnrollmentState(currentState)
    ) {
        return null
    }
    val matches = if (observed == null) {
        // Before the host can request a re-pair, a new handle starts from its own committed record.
        committed == opened
    } else {
        observed.generation == committed.generation && isRunnableSidecarEnrollmentState(observed.state)
    }
    return committed.generation.takeIf { matches }
}

private fun isRunnableSidecarEnrollmentState(state: String): Boolean =
    state == SidecarHostState.CORE_STATE_ONLINE || state == SidecarHostState.CORE_STATE_OFFLINE
