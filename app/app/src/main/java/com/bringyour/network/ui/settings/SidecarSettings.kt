package com.bringyour.network.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.amplifiers.AmplifierPanel
import com.bringyour.network.ui.bot.amplifiers.AmplifierScope
import com.bringyour.network.ui.bot.providers.ProviderSettingsRow
import com.bringyour.network.ui.components.HelpButton
import com.bringyour.network.ui.components.HelpTopic
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSurface
import com.bringyour.network.ui.shell.ShellRow

/** The pages Settings holds of the sidecar's, each by the id its row has in the sdk's shell. */
enum class SidecarSetting(val id: String, @StringRes val nameId: Int) {
    PendingApprovals("pending_approvals", R.string.settings_pending_approvals),
    AutomaticApprovals("automatic_approvals", R.string.settings_auto_approval_title),
    Privacy("privacy", R.string.private_title),
    Disclosures("disclosures", R.string.disclosures_title),
    OtherDevices("other_devices", R.string.other_device_title),
    ConnectedServices("connected_services", R.string.settings_connected_services),
    Calendars("calendars", R.string.calendar_links_title),
    Agents("agents", R.string.bot_agents_title),
    Models("models", R.string.models_title),
    Widgets("widgets", R.string.widgets),
    Extenders("extenders", R.string.extenders),
}

/** The sidecar's rows of Settings, as the sdk's shell lists them, and what each opens. */
class SidecarSettingsLinks(val rows: List<ShellRow>, val open: (SidecarSetting) -> Unit)

/** The sidecar's part of Settings: what asks the person, what is shown to whom, what is theirs, and the agents. */
@Composable
internal fun SidecarSettings(links: SidecarSettingsLinks) {
    var amplifier by remember { mutableStateOf<AmplifierScope?>(null) }
    val groups = remember(links.rows) { links.rows.filter { it.enabled }.groupBy { it.groupId } }
    KitFrame(KitSurface.Page) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            groups.forEach { (groupId, rows) ->
                if (groupId !in groupTitles) return@forEach
                groupTitles[groupId]?.let { KitSectionTitle(stringResource(it)) }
                KitGroup { rows.forEach { SettingRow(it.id, links.open) { amplifier = it } } }
            }
        }
    }
    amplifier?.let { AmplifierPanel(it, { amplifier = null }) }
}

// the survey has no group: it stays with the app's own ways to keep in touch
private val groupTitles = mapOf(
    "approvals" to R.string.settings_group_approvals,
    "privacy" to R.string.private_title,
    "devices" to R.string.settings_group_devices,
    "agents" to R.string.bot_agents_title,
    // what Account held before the five tabs
    "more" to null,
)

@Composable
private fun SettingRow(id: String, open: (SidecarSetting) -> Unit, openAmplifier: (AmplifierScope) -> Unit) = when (id) {
    "model_providers" -> ProviderSettingsRow { onOpen -> SettingRow(R.string.overrun_title, onOpen) }
    "memory" -> SettingRow(R.string.amp_memory) { openAmplifier(AmplifierScope(memoryOnly = true)) }
    "default_mentor" -> SettingRow(R.string.amp_default) { openAmplifier(AmplifierScope()) }
    "check_ip" -> {
        val uriHandler = LocalUriHandler.current
        SettingRow(R.string.check_ip) { uriHandler.openUri("https://ur.io/ip") }
    }
    "extenders" -> Row(Modifier.padding(end = KitSpace.xs), verticalAlignment = Alignment.CenterVertically) {
        KitRow(title = stringResource(R.string.extenders), modifier = Modifier.weight(1f), onClick = { open(SidecarSetting.Extenders) })
        HelpButton(HelpTopic.Extender)
    }
    else -> SidecarSetting.entries.firstOrNull { it.id == id }?.let { setting ->
        SettingRow(setting.nameId) { open(setting) }
    } ?: Unit
}

@Composable
private fun SettingRow(@StringRes title: Int, onOpen: () -> Unit) {
    KitRow(title = stringResource(title), end = KitEnd.Go(), onClick = onOpen)
}
