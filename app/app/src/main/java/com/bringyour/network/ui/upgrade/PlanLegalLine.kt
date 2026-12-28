package com.bringyour.network.ui.upgrade

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.bringyour.network.R
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted

/**
 * The Terms and Privacy line under a plan surface's terms line (owner
 * 2026-12-21: on Android's paywalls), in the words the Apple, Windows and Linux
 * Get Pro sheets use (by_subscribing_you_agree_to_urnetwork_s_terms). Its
 * "[label](https://...)" runs are links; text outside them reads as written.
 * Shown under a subscription only: a coin's one-time year is not subscribed to.
 */
@Composable
fun PlanLegalLine() {
    val text = stringResource(id = R.string.by_subscribing_you_agree_to_urnetwork_s_terms)
    val linkStyle = SpanStyle(color = BlueMedium)
    val annotated = remember(text, linkStyle) { linkedText(markdownLinkRuns(text), linkStyle) }
    Text(
        annotated,
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("acceptance.plan_legal_line")
    )
}

/** A run of the line: its text, and the https url it links to, or null for plain text. */
data class LinkedRun(val text: String, val url: String?)

private val MARKDOWN_LINK = Regex("""\[([^\[\]]+)\]\((https://[^()\s]+)\)""")

/**
 * [text]'s "[label](https://...)" links as runs, in order, the text between
 * them plain. Only https links; anything else, a broken link included, stays
 * as written. Pure, for the unit tests.
 */
fun markdownLinkRuns(text: String): List<LinkedRun> {
    val runs = mutableListOf<LinkedRun>()
    var at = 0
    for (match in MARKDOWN_LINK.findAll(text)) {
        if (at < match.range.first) {
            runs += LinkedRun(text.substring(at, match.range.first), null)
        }
        runs += LinkedRun(match.groupValues[1], match.groupValues[2])
        at = match.range.last + 1
    }
    if (at < text.length) {
        runs += LinkedRun(text.substring(at), null)
    }
    return runs
}

private fun linkedText(runs: List<LinkedRun>, linkStyle: SpanStyle): AnnotatedString = buildAnnotatedString {
    for (run in runs) {
        val url = run.url
        if (url == null) {
            append(run.text)
        } else {
            withLink(LinkAnnotation.Url(url)) {
                withStyle(linkStyle) {
                    append(run.text)
                }
            }
        }
    }
}
