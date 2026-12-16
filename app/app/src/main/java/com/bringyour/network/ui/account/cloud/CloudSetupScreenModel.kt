package com.bringyour.network.ui.account.cloud

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarJson
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean

/** One read-only visit. Its owner retires it permanently on a change of device,
 * member, network or capability and hides the page on the main thread. */
internal interface CloudSetupController {
    fun current(): Boolean

    fun clouds(answer: (String?) -> Unit)
}

/** Where CL1 was opened from (D-UI-10): B10's indexer setup, ST6's store indexer, T3's remote harness. */
internal enum class CloudEntry { INDEXER, STORE, AGENTS }
internal enum class CloudProvider { GOOGLE, AWS }
internal enum class CloudKind { INDEXER, INDEXER_ENCLAVE, AGENTS_ENCLAVE }

/** A kind a cloud makes here, with the regions it runs in, in the sdk's order. */
internal data class CloudKindOffer(val kind: CloudKind, val regions: List<String>)

/** What one cloud offers this entry (CL1). No account, credential, plan or price is part of the listing. */
internal class CloudRow(
    val provider: CloudProvider,
    val kinds: List<CloudKindOffer>,
    val shapes: List<String>,
)

internal sealed interface CloudSetupUi {
    data object Coming : CloudSetupUi
    data object Loading : CloudSetupUi
    data object Unavailable : CloudSetupUi
    data object Empty : CloudSetupUi
    class Refused(val answer: SidecarAnswer.Refused) : CloudSetupUi
    class Choices(val rows: List<CloudRow>) : CloudSetupUi
}

/** The page a row leads to: Google's sign-in disclosure (CL2), or on AWS, which signs in only at Create, the machine (CL4). */
internal enum class CloudNext { GOOGLE_DISCLOSURE, MACHINE_CHOICES }

/** CL1. Only the callback runs off the main thread. A route without a
 * member-bound CloudSetup().Clouds read stays on Coming. */
internal class CloudSetupScreenModel(private val post: (() -> Unit) -> Unit) {
    private class Visit(val controller: CloudSetupController)

    private var visit: Visit? = null
    private var state by mutableStateOf<CloudSetupUi>(CloudSetupUi.Coming)

    val ui: CloudSetupUi
        get() {
            val displayed = state
            return if (visit?.controller?.current() == true) displayed else CloudSetupUi.Coming
        }

    fun hide() {
        visit = null
        state = CloudSetupUi.Coming
    }

    fun show(entry: CloudEntry, controller: CloudSetupController?) {
        hide()
        if (controller == null || !controller.current()) return
        val reading = Visit(controller)
        visit = reading
        state = CloudSetupUi.Loading
        val answered = AtomicBoolean()
        controller.clouds { text ->
            if (answered.compareAndSet(false, true)) {
                post {
                    if (visit === reading && controller.current()) {
                        state = cloudChoices(entry, text)
                    }
                }
            }
        }
    }

    // A choice of next page only: Google always signs in on this device first
    // (no kept key makes anything new); AWS waits for its quick-create at Create.
    fun next(row: CloudRow): CloudNext? {
        val choices = ui as? CloudSetupUi.Choices ?: return null
        if (choices.rows.none { it === row }) return null
        return when (row.provider) {
            CloudProvider.GOOGLE -> CloudNext.GOOGLE_DISCLOSURE
            CloudProvider.AWS -> CloudNext.MACHINE_CHOICES
        }
    }
}

// AWS's enclaves run in US East (Ohio) and Europe (Ireland) alone (DESIGN-COMPUTE §11.3), as CL1 says.
private val awsEnclaveRegions = setOf("us-east-2", "eu-west-1")

/**
 * The sdk's answer as cloudListingText copied it: Clouds' Data, a JSON array
 * of the wizard's offers (sdk testdata/app/cloud), or the refusal's
 * {"ok": false, "code", "message"}. Anything else, or an offer out of shape,
 * is Unavailable, never an empty or partial list.
 */
internal fun cloudChoices(entry: CloudEntry, text: String?): CloudSetupUi {
    if (text == null) return CloudSetupUi.Unavailable
    val parsed = runCatching { SidecarJson.parseToJsonElement(text) }.getOrNull() ?: return CloudSetupUi.Unavailable
    if (parsed is JsonObject) {
        val answer = SidecarAnswers.ofJson(text)
        return if (answer is SidecarAnswer.Refused && answer.code != SidecarAnswers.CODE_MALFORMED_ANSWER) {
            CloudSetupUi.Refused(answer)
        } else {
            // a read waits on no approval, and answers its offers only as an array
            CloudSetupUi.Unavailable
        }
    }
    if (parsed !is JsonArray) return CloudSetupUi.Unavailable
    return try {
        val offers = SidecarJson.decodeFromJsonElement(ListSerializer(CloudOfferWire.serializer()), parsed)
        val seen = mutableSetOf<CloudProvider>()
        val rows = offers.mapNotNull { offer ->
            val provider = when (offer.cloud) {
                "gcp" -> CloudProvider.GOOGLE
                "aws" -> CloudProvider.AWS
                else -> throw IllegalArgumentException()
            }
            require(seen.add(provider))
            offer.row(provider, entry)
        }.sortedBy { it.provider.ordinal }
        if (rows.isEmpty()) CloudSetupUi.Empty else CloudSetupUi.Choices(Collections.unmodifiableList(rows))
    } catch (_: IllegalArgumentException) {
        // kotlinx's SerializationException is one too
        CloudSetupUi.Unavailable
    }
}

// The sdk's sidecar.CloudOffer, as Clouds marshals it.
@Serializable
private class CloudOfferWire(
    val cloud: String,
    val kinds: List<String>,
    @SerialName("kind_regions") val kindRegions: Map<String, List<String>>,
    val shapes: List<String>,
    @SerialName("sign_in") val signIn: JsonPrimitive,
) {
    // The offer is checked whole before the entry's filter, so a malformed
    // kind the entry does not show still refuses the listing.
    fun row(provider: CloudProvider, entry: CloudEntry): CloudRow? {
        val signsIn = signIn.flag()
        val offered = kinds.map(::cloudKindOf)
        require(offered.toSet().size == offered.size)
        val regions = kindRegions.entries.associate { (name, list) ->
            require(list.all { it.validLabel() } && list.toSet().size == list.size)
            cloudKindOf(name) to list
        }
        require(shapes.all { it.validLabel() } && shapes.toSet().size == shapes.size)
        if (provider == CloudProvider.AWS) {
            for (kind in listOf(CloudKind.INDEXER_ENCLAVE, CloudKind.AGENTS_ENCLAVE)) {
                require(awsEnclaveRegions.containsAll(regions[kind].orEmpty()))
            }
        }
        // no Google path starts without this device's own sign-in (CL2)
        if (provider == CloudProvider.GOOGLE && !signsIn) return null
        if (shapes.isEmpty()) return null
        val shown = offered.filter { kind ->
            when (entry) {
                CloudEntry.INDEXER, CloudEntry.STORE -> kind != CloudKind.AGENTS_ENCLAVE
                CloudEntry.AGENTS -> kind == CloudKind.AGENTS_ENCLAVE
            }
        }.sortedBy { it.ordinal }.mapNotNull { kind ->
            // a kind with no region runs nowhere
            regions[kind]?.takeIf { it.isNotEmpty() }?.let { CloudKindOffer(kind, Collections.unmodifiableList(it)) }
        }
        if (shown.isEmpty()) return null
        return CloudRow(provider, Collections.unmodifiableList(shown), Collections.unmodifiableList(shapes))
    }
}

private fun cloudKindOf(name: String): CloudKind = when (name) {
    "indexer" -> CloudKind.INDEXER
    "indexer_enclave" -> CloudKind.INDEXER_ENCLAVE
    "agents_enclave" -> CloudKind.AGENTS_ENCLAVE
    else -> throw IllegalArgumentException()
}

private fun String.validLabel() = isNotEmpty() && trim() == this && none { it.isISOControl() }

private fun JsonPrimitive.flag(): Boolean {
    require(!isString && (content == "true" || content == "false"))
    return boolean
}
