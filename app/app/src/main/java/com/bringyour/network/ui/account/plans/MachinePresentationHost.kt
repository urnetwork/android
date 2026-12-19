package com.bringyour.network.ui.account.plans

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler

/** The sign-in page and any signed install command have distinct explicit actions. */
@Composable
internal fun rememberMachinePresentation(
    flow: GoogleMachineFlow,
    held: () -> Boolean,
): MachinePresentation {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    return remember(flow, context, links) {
        object : MachinePresentation {
            private fun owns(challenge: GoogleChallenge) = held() &&
                (flow.page as? GooglePage.Relay)?.challenge === challenge &&
                safeGoogleAddress(challenge.address)

            @SuppressLint("InlinedApi")
            private fun copy(value: String) {
                val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
                val clip = ClipData.newPlainText("", value)
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
                clipboard.setPrimaryClip(clip)
            }

            override fun copyAddress(challenge: GoogleChallenge) {
                if (owns(challenge)) runCatching { copy(challenge.address) }
            }

            override fun openAddress(challenge: GoogleChallenge) {
                if (owns(challenge)) runCatching { links.openUri(challenge.address) }
            }

            override fun copyCommand(machine: GoogleMachine) {
                val command = machine.approvedCommand ?: return
                val current = flow.page as? GooglePage.Current ?: return
                if (held() && current.data.matches(machine)) runCatching { copy(command) }
            }

            override fun installationPage() {
                if (held() && flow.page is GooglePage.Current) {
                    runCatching { links.openUri("https://antigravity.google/docs/install/") }
                }
            }
        }
    }
}
