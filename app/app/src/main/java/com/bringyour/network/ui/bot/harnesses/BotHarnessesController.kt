package com.bringyour.network.ui.bot.harnesses

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarHarnessRow
import com.bringyour.sdk.SidecarHarnessesSnapshot
import com.bringyour.sdk.SidecarHarnessesViewController
import com.bringyour.sdk.Sub

/** What T2 draws: the sdk's SidecarHarnessesSnapshot. */
@Immutable
internal data class BotHarnessesUi(
    // null until it is read
    val here: BotHarnessHere? = null,
    val shown: KitShown,
    // the list's refusal, a SidecarHarnessError* id
    val errorId: String = "",
    val updatedAtMillis: Long = 0,
    val window: KitWindow<BotHarnessItem>,
    val deviceCount: Int = 0,
    val enclaveCount: Int = 0,
    val workingCount: Int = 0,
    val readyCount: Int = 0,
    val awayCount: Int = 0,
    val filter: String = "",
    val noMatch: Boolean = false,
    val key: BotHarnessKey = BotHarnessKey(),
    // why none of the person's devices can be opened from here, an Sdk.SidecarHarnessDeniedBy* value or "" for no such reason
    val devicesDeniedBy: String = "",
)

/** This device's harness: a SidecarHarness* status, and how many sessions are open in it. */
@Immutable
internal data class BotHarnessHere(val status: String, val sessionCount: Int)

/** One of the member's other devices, or an enclave this device admitted. Its name is a person's text. */
@Immutable
internal data class BotHarnessItem(
    override val key: String,
    val enclave: Boolean = false,
    val name: String = "",
    // a SidecarHarness* status
    val status: String,
    // why this one is denied, where a setting of the network is the reason
    val deniedBy: String = "",
    // its sessions, each by the agent that leads it
    val agents: List<BotHarnessAgent> = emptyList(),
    // a Sdk.SidecarModelTier* value
    val tierId: String = "",
    // that tier is switched off, so the enclave gets no new work
    val tierOff: Boolean = false,
) : KitRowValue

@Immutable
internal data class BotHarnessAgent(
    val id: String,
    val name: String,
    val model: String,
    val status: String,
    // the session it has open, "" for none
    val runId: String = "",
    // how many agents the session has there, with the one that leads it
    val agentCount: Int = 1,
)

/** The review of this device's SSH key for outgoing connections (SidecarHarnessKey). */
@Immutable
internal data class BotHarnessKey(
    // a SidecarHarnessKey* value
    val state: String = "none",
    val review: Long = 0,
    val networkId: String = "",
    val deviceId: String = "",
    val fingerprint: String = "",
)

/** The sdk's harnesses controller (SidecarHarnessesViewController), which decides everything of T2. */
internal class SdkBotHarnessesController(
    override val viewController: SidecarHarnessesViewController,
) : KitController<SidecarHarnessesSnapshot, BotHarnessesUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarHarnessesSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarHarnessesSnapshot): Long = snapshot.version

    override fun read(snapshot: SidecarHarnessesSnapshot, previous: BotHarnessesUi?): BotHarnessesUi {
        val read = snapshot.read
        val key = snapshot.key
        return BotHarnessesUi(
            here = snapshot.here?.let { BotHarnessHere(it.status, it.agentCount.toInt()) },
            shown = kitShown(read.state, read.stale, read.canRetry),
            errorId = read.errorId,
            updatedAtMillis = read.updatedAtMillis,
            window = snapshot.list.toWindow(snapshot.list.rows(previous?.window?.rows, snapshot.rows::get, ::item), KitNewest.First, snapshot.version),
            deviceCount = snapshot.deviceCount.toInt(),
            enclaveCount = snapshot.enclaveCount.toInt(),
            workingCount = snapshot.workingCount.toInt(),
            readyCount = snapshot.readyCount.toInt(),
            awayCount = snapshot.awayCount.toInt(),
            filter = snapshot.filter,
            noMatch = snapshot.noMatch,
            key = BotHarnessKey(key.state, key.review, key.networkId, key.deviceId, key.fingerprint),
            devicesDeniedBy = snapshot.devicesDeniedBy,
        )
    }

    private fun item(row: SidecarHarnessRow): BotHarnessItem {
        val agents = row.agents
        return BotHarnessItem(
            key = row.key,
            enclave = row.kind == "enclave",
            name = row.name,
            status = row.status,
            deniedBy = row.deniedBy,
            agents = sdkValues(agents.len(), agents::get) { BotHarnessAgent(it.agentId, it.name, it.modelName.ifEmpty { it.model }, it.status, it.runId, it.agentCount.toInt()) },
            tierId = row.tierId,
            tierOff = row.tierOff,
        )
    }

    override fun close() = viewController.close()
}
