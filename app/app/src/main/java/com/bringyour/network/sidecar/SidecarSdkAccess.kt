package com.bringyour.network.sidecar

import com.bringyour.sdk.Api
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarDeletedNetworkViewController
import com.bringyour.sdk.SidecarLeftData
import com.bringyour.sdk.SidecarNoticeSettingsViewController
import java.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.ExperimentalSerializationApi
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
    val sidecar: SessionHandles<Sidecar>

    /** Whether the phone is without any network of its own, for a page that waits for one. */
    val phoneOffline: StateFlow<Boolean>

    /** Changes to the app's network sign-in, independently of when the Sidecar closes. */
    val teamSignInChanges: Flow<Unit>

    /** The network API and sign-in that opened this exact app Sidecar. */
    fun teamSignIn(sidecar: Sidecar): SidecarSignInBinding<Api>?

    /** The network this exact app Sidecar was opened for. */
    fun teamNetworkId(sidecar: Sidecar): String?

    /** Changes to the current app Sidecar's observed running enrollment. */
    val memberEnrollmentChanges: Flow<Unit>

    /** The signed-in device's committed enrollment once its generation is runnable on this Sidecar. */
    fun memberEnrollment(sidecar: Sidecar): SidecarMemberEnrollment?

    /**
     * One confirmed enrollment of a passkey on this app session, once. Null
     * where this phone can make none now. Neither on the main thread.
     */
    fun presenceRegistration(sidecar: Sidecar, enrollment: SidecarMemberEnrollment): (() -> PasskeyEnd)? = null

    /** Whether this build's first way to an approval key is a passkey, whatever this phone can do. */
    val asksPasskeyFirst: Boolean get() = false

    /**
     * Whether this phone can have an approval key, an
     * Sdk.SidecarPresenceKey*: in its own key store, or as a passkey. Null
     * before that can be said. Not on the main thread.
     */
    fun ownPresenceKey(): String? = null

    /**
     * The sdk's page of an account or a team that was deleted while this
     * phone keeps its data (owner decisions 1170, 1181), for whoever shows
     * the sign-in screen, and closes it. It needs no sign-in. Null on a host
     * that runs no Sidecar.
     */
    fun openDeletedNetwork(): SidecarDeletedNetworkViewController? = null

    /**
     * The sdk's page of what this phone tells its person while the app is
     * closed, for whoever shows it, and closes it. Null on a host that runs no
     * Sidecar.
     */
    fun openNoticeSettings(): SidecarNoticeSettingsViewController? = null

    /**
     * What earlier sign-ins left on this phone, for the screen where nobody
     * is signed in (owner decision 1471): null for nothing, where it can't be
     * read and on a host that runs no Sidecar. It needs no sign-in.
     * [networkSpace] is the app's own, which says whether anybody is signed
     * in. It answers on a thread of its own.
     */
    fun leftData(networkSpace: NetworkSpace, answer: (SidecarLeftData?) -> Unit) = answer(null)

    /**
     * Erases what is left of the networks of [ids], the rows of [leftData] that
     * the person left chosen, and of no other. Only for the person's yes to the
     * question that names them and says what is lost: never by itself, for an
     * agent, or as the end of a sign-out. It is refused while anybody is signed
     * in, and without an id. As [leftData].
     */
    fun eraseLeftData(networkSpace: NetworkSpace, ids: List<String>, answer: (SidecarAnswer) -> Unit) = answer(SidecarAnswers.ofError(null))
}

/** The app's sign-in and Sidecar enrollment, checked against the same handle while it stays open. */
class SidecarMemberEnrollment internal constructor(
    internal val expectedMemberId: String,
    internal val generation: Long,
    private val isCurrent: () -> Boolean,
    private val sameCredentialMember: () -> Boolean,
    private val isObservationCurrent: () -> Boolean = { false },
    /** True only when this enrollment is bound directly to a user without a Team member claim. */
    internal val personal: Boolean = false,
) {
    internal val current: Boolean get() = isCurrent()

    /** Whether the host still holds the observed enrollment and sign-in, without a native read. */
    internal val observationCurrent: Boolean get() = isObservationCurrent()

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

internal data class SidecarCredentialScope(val networkId: String, val userId: String, val memberId: String?)

/** Rejects malformed or duplicate scope claims in the same snapshot as the typed app credential. */
internal fun sidecarCredentialMatchesScope(jwt: String, expected: SidecarCredentialScope): Boolean {
    val segments = jwt.split('.', limit = 4)
    if (segments.size != 3 || segments.any { it.isEmpty() }) return false
    return runCatching {
        val decoded = Base64.getUrlDecoder().decode(segments[1])
        try {
            val scope = SidecarJson.decodeFromString(SidecarScopeClaims, decoded.decodeToString(throwOnInvalidSequence = true))
            scope == expected
        } finally {
            decoded.fill(0)
        }
    }.getOrDefault(false)
}

@OptIn(ExperimentalSerializationApi::class)
private object SidecarScopeClaims : KSerializer<SidecarCredentialScope> {
    override val descriptor = buildClassSerialDescriptor("SidecarScopeClaims") {
        element("network_id", JsonElement.serializer().descriptor)
        element("user_id", JsonElement.serializer().descriptor)
        element("member_id", JsonElement.serializer().descriptor, isOptional = true)
    }

    override fun deserialize(decoder: Decoder): SidecarCredentialScope = decoder.decodeStructure(descriptor) {
        val claims = mutableMapOf<String, String?>()
        var field = decodeElementIndex(descriptor)
        while (field != CompositeDecoder.DECODE_DONE) {
            val name = descriptor.getElementName(field)
            if (claims.containsKey(name)) throw SerializationException("duplicate scope claim")
            val value = decodeSerializableElement(descriptor, field, JsonElement.serializer())
            claims[name] = when {
                value == JsonNull && name == "member_id" -> null
                value is JsonPrimitive && value.isString -> value.content
                else -> throw SerializationException("invalid scope claim")
            }
            field = decodeElementIndex(descriptor)
        }
        SidecarCredentialScope(
            networkId = claims["network_id"] ?: throw SerializationException("missing network claim"),
            userId = claims["user_id"] ?: throw SerializationException("missing user claim"),
            memberId = claims["member_id"],
        )
    }

    override fun serialize(encoder: Encoder, value: SidecarCredentialScope) = encoder.encodeStructure(descriptor) {
        encodeSerializableElement(descriptor, 0, JsonElement.serializer(), JsonPrimitive(value.networkId))
        encodeSerializableElement(descriptor, 1, JsonElement.serializer(), JsonPrimitive(value.userId))
        value.memberId?.let { encodeSerializableElement(descriptor, 2, JsonElement.serializer(), JsonPrimitive(it)) }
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
