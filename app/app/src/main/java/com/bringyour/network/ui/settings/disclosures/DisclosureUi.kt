package com.bringyour.network.ui.settings.disclosures

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.SidecarDisclosureText

/** One disclosure's text as the policy says it (sdk, sidecar_disclosure_text.go). */
@Immutable
internal data class DisclosureUi(
    // which showing of its words this is
    val version: Long,
    val id: String,
    val textVersion: Long,
    val textRevision: Long,
    val locale: String,
    val labelText: String,
    val summary: String,
    val exposed: List<String>,
    val privateLines: List<String>,
    val asksText: String,
    val acknowledged: Boolean,
    // since the person last opened it whole
    val changed: Boolean = false,
)

internal fun SidecarDisclosureText.toUi() = DisclosureUi(
    version = version,
    id = id,
    textVersion = textVersion,
    textRevision = textRevision,
    locale = locale,
    labelText = labelText,
    summary = summary,
    exposed = sdkValues(exposed.len(), exposed::get) { it },
    privateLines = getPrivate().let { lines -> sdkValues(lines.len(), lines::get) { it } },
    asksText = asksText,
    acknowledged = acknowledged,
    changed = changed,
)

/** The names of a disclosure's parts, read before its column is laid out. */
@Immutable
internal data class DisclosureWords(val exposed: String, val privateTitle: String, val edition: String)

@Composable
internal fun disclosureWords(text: DisclosureUi) = DisclosureWords(
    exposed = stringResource(R.string.bot_run_exposed),
    privateTitle = stringResource(R.string.bot_run_private),
    edition = kitFacts(
        stringResource(R.string.support_notice_version, text.id, kitCount(text.textVersion)),
        stringResource(R.string.settings_auto_approval_revision, text.locale, kitCount(text.textRevision)),
    ).orEmpty(),
)

/** A disclosure whole, in the policy's own words and order, and last which edition of it this is. */
internal fun KitColumnScope.disclosure(text: DisclosureUi, words: DisclosureWords) {
    group("disclosure:summary") {
        DisclosureLine(text.summary)
        if (text.labelText.isNotEmpty()) DisclosureLine(text.labelText)
        if (text.asksText.isNotEmpty()) DisclosureLine(text.asksText)
    }
    if (text.exposed.isNotEmpty()) {
        title(words.exposed, key = "disclosure:exposed-title")
        group("disclosure:exposed") { text.exposed.forEach { DisclosureLine(it) } }
    }
    if (text.privateLines.isNotEmpty()) {
        title(words.privateTitle, key = "disclosure:private-title")
        group("disclosure:private") { text.privateLines.forEach { DisclosureLine(it) } }
    }
    note(words.edition, key = "disclosure:edition")
}

@Composable
private fun DisclosureLine(text: String) {
    Text(text, style = KitType.body, color = TextPrimary, modifier = Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m))
}
