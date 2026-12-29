package com.bringyour.network.ui.bot.sessions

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
import com.bringyour.sdk.SidecarSessionRow
import com.bringyour.sdk.SidecarSessionsSnapshot
import com.bringyour.sdk.SidecarSessionsViewController
import com.bringyour.sdk.Sub

/** What T9, T10 and a joined session draw: the sdk's SidecarSessionsSnapshot, whose words say what each is. */
@Immutable
internal data class BotSessionsUi(
    val shown: KitShown,
    // the read's refusal, a SidecarSessionError* id
    val errorId: String = "",
    val updatedAtMillis: Long = 0,
    val window: KitWindow<BotSessionItem>,
    // the rows each heading stands over in the whole list, by its period
    val groupCounts: Map<String, Int> = emptyMap(),
    val sessionCount: Int = 0,
    val devices: List<BotSessionDevice> = emptyList(),
    val deviceId: String = "",
    // there are enough sessions, on more than one device, to choose one
    val canFilter: Boolean = false,
    val query: String = "",
    // a SidecarSessionSearch* value
    val search: String = SEARCH_NONE,
    val canRetrySearch: Boolean = false,
    val switching: BotSessionSwitch? = null,
    val joined: BotSessionJoined? = null,
    // why no session of another device can be joined from here, an Sdk.SidecarHarnessDeniedBy* value or "" for no such reason
    val joinDeniedBy: String = "",
    // the agent the bot is to show now, "" for none
    val openAgentId: String = "",
) {
    companion object {
        const val SEARCH_NONE = "none"
        const val SEARCH_PARTIAL = "partial"
        const val SEARCH_UNAVAILABLE = "unavailable"
        const val SEARCH_FAILED = "failed"
    }
}

/** One session (SidecarSessionRow). Its label and its files' paths are a person's or a model's text. */
@Immutable
internal data class BotSessionItem(
    override val key: String,
    val version: Long = 0,
    val label: String = "",
    val lastMillis: Long = 0,
    override val group: String = "",
    val deviceName: String = "",
    val here: Boolean = false,
    val inUseHere: Boolean = false,
    // the app closed while its agent was at work, and nothing went on since
    val cutOff: Boolean = false,
    val current: Boolean = false,
    // a part of it was written by a device that was removed before any other had checked it
    val notChecked: Boolean = false,
    // of what its model can hold
    val contextPercent: Long = 0,
    val contextNearFull: Boolean = false,
    val holderName: String = "",
    val held: Boolean = false,
    // the other harness that has it open, and its agent there, "" for none
    val harnessId: String = "",
    val harnessAgentId: String = "",
    // a SidecarSessionAction* value
    val action: String = "",
    val files: List<BotSessionFile> = emptyList(),
) : KitRowValue

@Immutable
internal data class BotSessionFile(val path: String, val agentId: String)

@Immutable
internal data class BotSessionDevice(val id: String, val name: String, val here: Boolean, val count: Int)

/** Going on here with a session no one runs now (SidecarSessionSwitch). */
@Immutable
internal data class BotSessionSwitch(
    val key: String,
    val label: String = "",
    // a SidecarSessionSwitch* value
    val state: String,
    val errorId: String = "",
    val plan: Long = 0,
    val canSwitch: Boolean = false,
    val deviceName: String = "",
    val here: Boolean = false,
    val model: String = "",
    val oldModel: String = "",
    val oldModelHere: Boolean = true,
    val tainted: Boolean = false,
    val private: Boolean = false,
    val limitedUse: Boolean = false,
    val cut: Boolean = false,
    // with a refusal of "not checked": the device that wrote what nobody had checked
    val notCheckedDeviceName: String = "",
    // when the last checked part was written, which a new session can start from; null where none was
    val lastCheckedMillis: Long? = null,
    // the plan is of a new session that starts there
    val fromLastChecked: Boolean = false,
)

/** A run that was opened by its id and that another harness runs (SidecarSessionJoin): its page is BotRemoteSessionScreen's. */
@Immutable
internal data class BotSessionJoined(val key: String, val label: String = "", val holderName: String = "", val harnessId: String = "")

/** The sdk's sessions controller (SidecarSessionsViewController), which decides everything of T9 and T10. */
internal class SdkBotSessionsController(
    override val viewController: SidecarSessionsViewController,
) : KitController<SidecarSessionsSnapshot, BotSessionsUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarSessionsSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarSessionsSnapshot): Long = snapshot.version

    override fun read(snapshot: SidecarSessionsSnapshot, previous: BotSessionsUi?): BotSessionsUi {
        val read = snapshot.read
        val groups = snapshot.groups
        val devices = snapshot.devices
        return BotSessionsUi(
            shown = kitShown(read.state, read.stale, read.canRetry),
            errorId = read.errorId,
            updatedAtMillis = read.updatedAtMillis,
            window = snapshot.list.toWindow(snapshot.list.rows(previous?.window?.rows, snapshot.rows::get, ::item), KitNewest.First, snapshot.version),
            groupCounts = sdkValues(groups.len(), groups::get) { it.period to it.count.toInt() }.toMap(),
            sessionCount = snapshot.sessionCount.toInt(),
            devices = sdkValues(devices.len(), devices::get) { BotSessionDevice(it.deviceId, it.name, it.here, it.count.toInt()) },
            deviceId = snapshot.deviceId,
            canFilter = snapshot.canFilter,
            query = snapshot.query,
            search = snapshot.search,
            canRetrySearch = snapshot.canRetrySearch,
            switching = snapshot.switching?.let {
                BotSessionSwitch(
                    key = it.key,
                    label = it.label,
                    state = it.state,
                    errorId = it.errorId,
                    plan = it.plan,
                    canSwitch = it.canSwitch,
                    deviceName = it.deviceName,
                    here = it.here,
                    model = it.model,
                    oldModel = it.oldModel,
                    oldModelHere = it.oldModelHere,
                    tainted = it.tainted,
                    private = it.private,
                    limitedUse = it.limitedUse,
                    cut = it.cut,
                    notCheckedDeviceName = it.notCheckedDeviceName,
                    lastCheckedMillis = it.lastChecked?.timeMillis,
                    fromLastChecked = it.fromLastChecked,
                )
            },
            joinDeniedBy = snapshot.joinDeniedBy,
            joined = snapshot.join?.let { BotSessionJoined(it.key, it.label, it.deviceName, it.harnessId) },
            openAgentId = snapshot.openAgentId,
        )
    }

    private fun item(row: SidecarSessionRow): BotSessionItem {
        val files = row.files
        return BotSessionItem(
            key = row.key,
            version = row.version,
            label = row.label,
            lastMillis = row.lastMillis,
            group = row.period,
            deviceName = row.deviceName,
            here = row.here,
            inUseHere = row.inUseHere,
            cutOff = row.cutOff,
            current = row.current,
            notChecked = row.notChecked,
            contextPercent = row.contextPercent,
            contextNearFull = row.contextNearFull,
            holderName = row.holderName,
            held = row.holderDeviceId.isNotEmpty(),
            harnessId = row.harnessId,
            harnessAgentId = row.harnessAgentId,
            action = row.action,
            files = sdkValues(files.len(), files::get) { BotSessionFile(it.path, it.agentId) },
        )
    }

    override fun close() = viewController.close()
}
