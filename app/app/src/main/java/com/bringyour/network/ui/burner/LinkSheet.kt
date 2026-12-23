package com.bringyour.network.ui.burner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextPrimary

/** A link a sender wrote, whole, before it opens: nothing in a message opens at one tap. */
@Composable
internal fun LinkSheet(url: String, host: String, otherHost: String = "", onClose: () -> Unit) {
    val uris = LocalUriHandler.current
    val copy = rememberKitCopy()
    KitSheet(
        title = stringResource(R.string.burner_link_title),
        onDismiss = onClose,
        foot = {
            KitButtonPair(
                secondary = {
                    KitButton(KitAction(stringResource(R.string.copy)) { copy("", url, false) }, KitWeight.Secondary)
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.burner_link_open)) {
                            onClose()
                            // a device with nothing to open it keeps the app as it is
                            runCatching { uris.openUri(url) }
                        },
                        KitWeight.Primary,
                    )
                },
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            if (host.isNotEmpty()) Text(pageAddress(host), style = KitType.body.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
            // the words said another place than the one that opens
            if (otherHost.isNotEmpty()) {
                Text(stringResource(R.string.burner_link_other, pageAddress(otherHost), pageAddress(host)), style = KitType.body, color = TextDanger)
            }
            KitCode(url)
            KitNote(stringResource(R.string.burner_link_line))
        }
    }
}
