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
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.longOrNull

/** One read-only visit. Its owner retires it permanently on a change of device,
 * member, network or capability and hides the page on the main thread. */
internal interface CloudSetupController {
    fun current(): Boolean

    fun clouds(answer: (String?) -> Unit)
}

internal enum class CloudEntry { INDEXER, STORE, AGENTS }
internal enum class CloudProvider { GOOGLE, AWS }
internal enum class CloudKind { INDEXER, INDEXER_ENCLAVE, AGENTS_ENCLAVE }
internal enum class CloudChip { NONE, TDX, SEV_SNP }

internal data class CloudMachine(
    val kind: CloudKind,
    val region: String,
    val size: String,
    val chip: CloudChip,
    val defaultDiskByteCount: Long,
    val canStore: Boolean,
)

// Account and access belong only to the device that answered this listing.
internal class CloudRow(
    val provider: CloudProvider,
    val account: String?,
    val signedIn: Boolean,
    val hasCredential: Boolean,
    val machines: List<CloudMachine>,
)

internal sealed interface CloudSetupUi {
    data object Coming : CloudSetupUi
    data object Loading : CloudSetupUi
    data object Unavailable : CloudSetupUi
    data object Empty : CloudSetupUi
    class Refused(val answer: SidecarAnswer.Refused) : CloudSetupUi
    class Pending(val approvalId: String) : CloudSetupUi
    class Choices(val rows: List<CloudRow>) : CloudSetupUi
}

internal enum class CloudNext { GOOGLE_DISCLOSURE, MACHINE_CHOICES }

/** CL1. Only the callback runs off the main thread. The production routes
 * stay on Coming until a member-bound mobile Clouds read is available. */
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

    // A choice of next page only. A retained key cannot sign in to create a
    // machine. AWS waits for explicit quick-create much later in setup.
    fun next(row: CloudRow): CloudNext? {
        val choices = ui as? CloudSetupUi.Choices ?: return null
        if (choices.rows.none { it === row }) return null
        return if (row.provider == CloudProvider.GOOGLE && !row.signedIn) {
            CloudNext.GOOGLE_DISCLOSURE
        } else {
            CloudNext.MACHINE_CHOICES
        }
    }
}

private fun cloudChoices(entry: CloudEntry, text: String?): CloudSetupUi {
    if (text == null) return CloudSetupUi.Unavailable
    return when (val answer = SidecarAnswers.ofJson(text)) {
        is SidecarAnswer.ApprovalPending -> CloudSetupUi.Pending(answer.approvalId)
        is SidecarAnswer.Refused -> if (answer.code == SidecarAnswers.CODE_MALFORMED_ANSWER) {
            CloudSetupUi.Unavailable
        } else {
            CloudSetupUi.Refused(answer)
        }
        is SidecarAnswer.CosignsPending -> CloudSetupUi.Unavailable
        is SidecarAnswer.Done -> try {
            val reply = SidecarJson.decodeFromString<CloudReply>(answer.value)
            val seen = mutableSetOf<CloudProvider>()
            val rows = reply.clouds.mapNotNull {
                val provider = when (it.cloud) {
                    "gcp" -> CloudProvider.GOOGLE
                    "aws" -> CloudProvider.AWS
                    else -> return CloudSetupUi.Unavailable
                }
                require(seen.add(provider))
                it.row(provider, entry)
            }
            if (rows.isEmpty()) CloudSetupUi.Empty else CloudSetupUi.Choices(Collections.unmodifiableList(rows))
        } catch (_: IllegalArgumentException) {
            CloudSetupUi.Unavailable
        }
    }
}

// The public fields of TestSidecarCloudsSyntheticNativeReply. No plan,
// credential, session or price is part of the listing.
@Serializable
private class CloudReply(val clouds: List<CloudListing>)

@Serializable
private class CloudListing(
    val cloud: String,
    val account: String,
    @SerialName("signed_in") val signedIn: JsonPrimitive,
    @SerialName("has_credential") val hasCredential: JsonPrimitive,
    val choices: List<CloudChoice>,
) {
    fun row(provider: CloudProvider, entry: CloudEntry): CloudRow? {
        val live = signedIn.flag()
        val kept = hasCredential.flag()
        require(!live || provider == CloudProvider.GOOGLE)
        require(account.isNotEmpty() == (live || kept))
        if (account.isNotEmpty()) require(account.validLabel())
        require(choices.isNotEmpty())
        val keys = mutableSetOf<Triple<CloudKind, String, String>>()
        val machines = choices.map { choice ->
            val machine = choice.machine(provider)
            require(keys.add(Triple(machine.kind, machine.region, machine.size)))
            machine
        }.filter { machine ->
            when (entry) {
                CloudEntry.INDEXER -> machine.kind != CloudKind.AGENTS_ENCLAVE
                CloudEntry.STORE -> machine.canStore
                CloudEntry.AGENTS -> machine.kind == CloudKind.AGENTS_ENCLAVE
            }
        }.sortedByDescending { it.chip == CloudChip.TDX }
        if (machines.isEmpty()) return null
        return CloudRow(provider, account.ifEmpty { null }, live, kept, Collections.unmodifiableList(machines))
    }
}

@Serializable
private class CloudChoice(
    val kind: String,
    val region: String,
    val size: String,
    val confidential: String,
    @SerialName("default_disk_byte_count") val disk: JsonPrimitive,
    @SerialName("can_store") val canStore: JsonPrimitive,
) {
    fun machine(provider: CloudProvider): CloudMachine {
        require(region.validLabel() && size.validLabel())
        val bytes = requireNotNull(disk.longOrNull)
        require(!disk.isString && bytes > 0 && disk.content == bytes.toString())
        val store = canStore.flag()
        val type = when (kind) {
            "indexer" -> CloudKind.INDEXER
            "indexer_enclave" -> CloudKind.INDEXER_ENCLAVE
            "agents_enclave" -> CloudKind.AGENTS_ENCLAVE
            else -> throw IllegalArgumentException()
        }
        val chip = when (confidential) {
            "" -> CloudChip.NONE
            "tdx" -> CloudChip.TDX
            "sev-snp" -> CloudChip.SEV_SNP
            else -> throw IllegalArgumentException()
        }
        require(!store || type != CloudKind.AGENTS_ENCLAVE)
        require((type == CloudKind.INDEXER) == (chip == CloudChip.NONE))
        if (provider == CloudProvider.AWS && chip != CloudChip.NONE) {
            require(chip == CloudChip.SEV_SNP && (region == "us-east-2" || region == "eu-west-1"))
        }
        return CloudMachine(type, region, size, chip, bytes, store)
    }
}

private fun String.validLabel() = isNotEmpty() && trim() == this && none { it.isISOControl() }

private fun JsonPrimitive.flag(): Boolean {
    require(!isString && (content == "true" || content == "false"))
    return boolean
}
