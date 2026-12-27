package com.bringyour.network.ui.account.cloud

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.sdk.Sdk

/** What a part of a machine is; one of a newer sdk's kinds by its name in the cloud. */
@Composable
internal fun cloudPart(part: CloudPart): String = when (part.kindId) {
    Sdk.SidecarCloudPartVm -> stringResource(R.string.cloud_part_vm)
    Sdk.SidecarCloudPartDisk -> stringResource(R.string.cloud_part_disk)
    Sdk.SidecarCloudPartBootDisk -> stringResource(R.string.cloud_part_boot_disk)
    Sdk.SidecarCloudPartAddress -> stringResource(R.string.cloud_part_address)
    Sdk.SidecarCloudPartNetwork -> stringResource(R.string.cloud_part_network)
    Sdk.SidecarCloudPartAccess -> stringResource(R.string.cloud_part_access)
    Sdk.SidecarCloudPartStack -> stringResource(R.string.cloud_part_stack)
    else -> part.name
}

/** What a machine consists of in the person's cloud, by the names that stand there too. */
internal fun KitColumnScope.cloudPartsOf(machine: CloudMachine, title: String) {
    if (machine.parts.isEmpty()) return
    title(title, key = "parts-title")
    group("parts") {
        val links = LocalUriHandler.current
        machine.parts.forEach { part ->
            val costs = if (part.costs && part.stateId != Sdk.SidecarCloudPartGone) stringResource(R.string.cloud_part_costs) else null
            val url = part.consoleUrl
            KitRow(
                title = cloudPart(part),
                supporting = part.name,
                end = if (url.isNotEmpty()) KitEnd.Go(costs) else costs?.let { KitEnd.Value(it) } ?: KitEnd.None,
                onClick = if (url.isEmpty()) null else ({ runCatching { links.openUri(url) } }),
            )
        }
    }
}

/** What a delete left in the cloud, until the person leaves the page or does something else. */
private fun KitColumnScope.cloudLeft(left: CloudLeft, title: String, indexer: String, open: String) {
    if (left.parts.isNotEmpty()) {
        title(title, key = "left-title")
        group("left") {
            val links = LocalUriHandler.current
            left.parts.forEach { part ->
                KitRow(
                    title = cloudPart(part),
                    supporting = listOf(part.name, cloudLeftLine(part)).filter { it.isNotEmpty() }.distinct().joinToString("\n"),
                    supportingTone = if (part.costs) KitTone.Caution else KitTone.Neutral,
                    end = if (part.consoleUrl.isEmpty()) KitEnd.None else {
                        KitEnd.Act(KitAction(open) { runCatching { links.openUri(part.consoleUrl) } })
                    },
                )
            }
        }
    }
    if (left.indexerStands) note(indexer, key = "left-indexer", tone = KitTone.Caution)
}

/** [cloudLeft] with its words, for a page that lays its blocks out where no text can be read. */
@Composable
internal fun cloudLeftWords(left: CloudLeft): KitColumnScope.() -> Unit {
    val cloud = cloudName(left.cloudId)
    val title = stringResource(R.string.cloud_left_title, cloud)
    val indexer = stringResource(R.string.cloud_left_indexer)
    val open = stringResource(R.string.cloud_left_open, cloud)
    return { cloudLeft(left, title, indexer, open) }
}

@Composable
private fun cloudLeftLine(part: CloudPart): String = stringResource(
    when {
        part.costs -> R.string.cloud_left_costs
        part.stateId == Sdk.SidecarCloudPartMaybe -> R.string.cloud_left_maybe
        else -> R.string.cloud_left_free
    },
)

/**
 * AWS's console is open in the browser, and comes back by a link. A person whose browser didn't open the app with it hands it
 * in here: it lets this app into the machine for some minutes, so it is kept by nothing and no keyboard learns it.
 */
@Composable
internal fun CloudConsoleWait(canPasteLink: Boolean, linkErrorId: String, onLink: (String) -> Unit, onOpenAgain: (() -> Unit)? = null) {
    var asks by rememberSaveable { mutableStateOf(false) }
    val again = onOpenAgain?.let { KitAction(stringResource(R.string.cloud_console_open_again), onClick = it) }
    KitAttention(title = stringResource(R.string.cloud_waits_console), body = stringResource(R.string.cloud_waits_console_line), actions = listOfNotNull(again))
    if (!canPasteLink) return
    if (!asks) {
        KitButton(KitAction(stringResource(R.string.cloud_link_hand_in)) { asks = true }, KitWeight.Text)
        return
    }
    var link by remember { mutableStateOf("") }
    SecretField(stringResource(R.string.cloud_link_field), begins = link, onEdit = { link = it }, enabled = true)
    if (linkErrorId.isNotEmpty()) KitNote(cloudError(linkErrorId, "", Sdk.SidecarCloudAmazon), tone = KitTone.Danger)
    KitButton(KitAction(stringResource(R.string.continue_txt), enabled = link.isNotBlank()) { onLink(link) }, KitWeight.Secondary, fill = true)
}
