package com.bringyour.network.ui.login

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/**
 * "Your account was deleted", in place of the sign-in screen on a phone that
 * still has its data and keys (owner decisions 1170, 1172, 1181). It offers
 * one thing, to erase them here, and says first what goes that is saved
 * nowhere else. No copy is offered: none could be opened any more. Nothing is
 * erased without the button, and "Not now" leads on to the sign-in screen.
 */
@Composable
internal fun DeletedNetworkScreen(ui: DeletedNetworkUi, onErase: (key: String) -> Unit, onDismiss: (key: String) -> Unit) {
    val lines = deletedNetworkLines(ui).joinToString("\n\n")
    val erases = ui.stateId != Sdk.SidecarDeletedNetworkErasing && ui.stateId != Sdk.SidecarDeletedNetworkWaits &&
        ui.stateId != Sdk.SidecarDeletedNetworkErased
    val asked = rememberKitAskedPage(lines)
    KitScreen(
        // whose it is, where the sign-in named it
        title = if (ui.networkName.isEmpty()) stringResource(R.string.app_name) else pageName(ui.networkName),
        onBack = null,
        // nothing to press while it is being erased
        foot = if (ui.stateId == Sdk.SidecarDeletedNetworkErasing) null else ({ DeletedNetworkFoot(ui, asked.read, onErase, onDismiss) }),
    ) {
        // what goes is read to its end before it can go
        KitAskedPage(asked, asks = erases) {
            block("title") { KitText(deletedNetworkTitle(ui.kindId), KitType.heading, TextPrimary, Modifier.semantics { heading() }) }
            // each line comes in place of the last one, and is read out as it does
            block("lines") {
                KitText(
                    lines,
                    KitType.body,
                    TextPrimary,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun deletedNetworkTitle(kindId: String): String = stringResource(
    when (kindId) {
        Sdk.SidecarDeletedNetworkAccount -> R.string.deleted_network_account
        Sdk.SidecarDeletedNetworkTeam -> R.string.deleted_network_team
        else -> R.string.deleted_network_either
    },
)

@Composable
private fun deletedNetworkLines(ui: DeletedNetworkUi): List<String> = when (ui.stateId) {
    Sdk.SidecarDeletedNetworkErasing -> listOf(stringResource(R.string.deleted_network_erasing))
    Sdk.SidecarDeletedNetworkFailed -> listOf(stringResource(R.string.deleted_network_failed))
    Sdk.SidecarDeletedNetworkWaits -> listOf(stringResource(R.string.deleted_network_waits))
    Sdk.SidecarDeletedNetworkErased -> listOf(stringResource(R.string.deleted_network_erased))
    else -> listOf(stringResource(R.string.deleted_network_body)) + unsavedLines(ui)
}

/** What goes that is saved nowhere else. Where nobody could tell, it says that, never that there is nothing. */
@Composable
private fun unsavedLines(ui: DeletedNetworkUi): List<String> = sessionLines(ui) + listOfNotNull(
    sessionsLine(R.plurals.deleted_network_unsaved_changes, ui.unsavedChanges),
    if (ui.changesUnread) stringResource(R.string.deleted_network_unsaved_changes_unknown) else null,
)

@Composable
private fun sessionLines(ui: DeletedNetworkUi): List<String> = when (ui.unsavedId) {
    Sdk.SidecarDeletedNetworkUnsavedReading -> listOf(stringResource(R.string.deleted_network_checking))
    Sdk.SidecarDeletedNetworkUnsavedKnown -> listOfNotNull(
        sessionsLine(R.plurals.deleted_network_unsaved, ui.unsavedSessions),
        sessionsLine(R.plurals.deleted_network_unread, ui.unreadSessions),
    )
    else -> listOf(stringResource(R.string.deleted_network_unchecked))
}

@Composable
private fun sessionsLine(id: Int, count: Int): String? = if (count == 0) null else pluralStringResource(id, count, count)

@Composable
private fun DeletedNetworkFoot(ui: DeletedNetworkUi, read: Boolean, onErase: (key: String) -> Unit, onDismiss: (key: String) -> Unit) {
    val dismiss = { onDismiss(ui.key) }
    when (ui.stateId) {
        Sdk.SidecarDeletedNetworkErased ->
            KitButton(KitAction(stringResource(R.string.done), onClick = dismiss), KitWeight.Primary, fill = true)
        Sdk.SidecarDeletedNetworkWaits ->
            KitButton(KitAction(stringResource(R.string.not_now), onClick = dismiss), KitWeight.Secondary, fill = true)
        else -> {
            val erase = if (ui.stateId == Sdk.SidecarDeletedNetworkFailed) R.string.try_again else R.string.deleted_network_erase
            KitButtonPair(
                secondary = { KitButton(KitAction(stringResource(R.string.not_now), onClick = dismiss), KitWeight.Secondary, fill = true) },
                primary = {
                    KitButton(
                        KitAction(stringResource(erase), danger = true, enabled = ui.canErase && read) { onErase(ui.key) },
                        KitWeight.Primary,
                        fill = true,
                    )
                },
            )
        }
    }
}
