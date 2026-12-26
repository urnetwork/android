package com.bringyour.network.ui.settings.toconfirm

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.run.values
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarSettingToConfirm
import com.bringyour.sdk.SidecarSettingToConfirmList
import com.bringyour.sdk.SidecarSettingValue
import com.bringyour.sdk.SidecarSettingsToConfirmSnapshot
import com.bringyour.sdk.SidecarSettingsToConfirmViewController

/** The settings that wait for the person since a device was removed (sdk, sidecar_settings_to_confirm_view_controller.go). */
@Immutable
internal data class SettingsToConfirmUi(
    val read: PageRead,
    val settings: List<SettingToConfirmRow> = emptyList(),
    val notUsed: List<SettingNotUsed> = emptyList(),
    // the person's agents call no model until they answered: none at all, or none but those on their devices
    val modelsWait: Boolean = false,
    val remoteModelsWait: Boolean = false,
    // names what is shown and chosen: what Confirm takes
    val revision: String = "",
    val chosenCount: Long = 0,
    val canConfirm: Boolean = false,
    val saving: Boolean = false,
    val failedReason: String = "",
)

/** One of them on the page. [choice] is an Sdk.SidecarSettingChoice* value, "" where the person has yet to choose. */
@Immutable
internal data class SettingToConfirmRow(val setting: SettingToConfirm, val choice: String, val canChooseTheirs: Boolean = false)

@Immutable
internal data class SettingToConfirm(
    // an Sdk.SidecarSetting* name
    val key: String,
    // what holds until the person answers
    val value: SettingValue,
    // what the removed device set, where that is told
    val theirs: SettingValue? = null,
    // why it waits, an Sdk.SidecarSettingWritten and its like
    val reason: String = "",
    // "" for a device whose name isn't known
    val deviceName: String = "",
)

/** What a setting is set to. [kind] is an Sdk.SidecarSettingValue* value. */
@Immutable
internal data class SettingValue(
    val kind: String,
    val text: String = "",
    val items: List<String> = emptyList(),
    val fields: List<Pair<String, String>> = emptyList(),
)

/** What the removed device had chosen that limits nothing, so nothing waits for it. */
@Immutable
internal data class SettingNotUsed(val key: String, val value: SettingValue)

internal fun settingsToConfirmController(controller: SidecarSettingsToConfirmViewController) =
    object : KitController<SidecarSettingsToConfirmSnapshot, SettingsToConfirmUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarSettingsToConfirmSnapshot? = controller.snapshot.takeIf { it.version != version }
        override fun version(snapshot: SidecarSettingsToConfirmSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarSettingsToConfirmSnapshot, previous: SettingsToConfirmUi?): SettingsToConfirmUi {
            val settings = snapshot.settings
            val notUsed = snapshot.notUsed
            return SettingsToConfirmUi(
                read = snapshot.read.toPage(),
                settings = sdkValues(settings.len(), settings::get) { SettingToConfirmRow(it.setting.toUi(), it.choice, it.canChooseTheirs) },
                notUsed = sdkValues(notUsed.len(), notUsed::get) { SettingNotUsed(it.key, it.value.toUi()) },
                modelsWait = snapshot.modelsWait,
                remoteModelsWait = snapshot.remoteModelsWait,
                revision = snapshot.revision,
                chosenCount = snapshot.chosenCount,
                canConfirm = snapshot.canConfirm,
                saving = snapshot.isSaving,
                failedReason = snapshot.failedReason,
            )
        }
    }

/** Those that a run waits for (SidecarRunRequest.Settings). */
internal fun SidecarSettingToConfirmList.toUi(): List<SettingToConfirm> = sdkValues(len(), ::get) { it.toUi() }

private fun SidecarSettingToConfirm.toUi() = SettingToConfirm(key, value.toUi(), theirs?.toUi(), reason, deviceName)

private fun SidecarSettingValue.toUi() =
    SettingValue(kind, text, items.values(), fields.let { list -> sdkValues(list.len(), list::get) { it.name to it.value } })
