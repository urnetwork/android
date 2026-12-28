package com.bringyour.network.ui.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.launch

/*
 * The welcome-back sheet, on the first start of the app after a long quiet
 * stretch (the sdk's ReengageWelcomeBack; ReengagePrompts shows it): what
 * changed since the last connection, Connect in one tap, and the R2 email's
 * five one-tap "why did you stop" answers. When it shows and which changes it
 * lists are the sdk's decisions; this file holds only the words and the sheet.
 * Nothing connects without the Connect tap.
 */

/** The paragraph for a change the sheet lists (Sdk.ReengageHighlight*), null for one this build has no words for. */
@StringRes
internal fun welcomeBackHighlightTextId(highlight: String): Int? = when (highlight) {
    Sdk.ReengageHighlightConnectionFixes -> R.string.email_re_highlight_connection_fixes
    Sdk.ReengageHighlightConnectionRegion -> R.string.email_re_highlight_connection_region
    Sdk.ReengageHighlightPostQuantum -> R.string.email_re_highlight_post_quantum
    else -> null
}

/** The button for a "why did you stop" answer (Sdk.ReengageReason*), null for one this build has no words for. */
@StringRes
internal fun welcomeBackReasonTextId(reason: String): Int? = when (reason) {
    Sdk.ReengageReasonStopped -> R.string.email_re_reason_stopped
    Sdk.ReengageReasonSlow -> R.string.email_re_reason_slow
    Sdk.ReengageReasonNotNeeded -> R.string.email_re_reason_not_needed
    Sdk.ReengageReasonSwitched -> R.string.email_re_reason_switched
    Sdk.ReengageReasonOther -> R.string.email_re_reason_other
    else -> null
}

/**
 * The sheet. [onShown] runs as it shows. An answer runs [onReason] at the tap
 * and the answers give way to a thank-you; Something else then closes the
 * sheet for the feedback screen ([onOther]). Connect and Not now slide the
 * sheet away first, as a swipe down does; a swipe down, Back or a tap
 * outside is Not now ([onDismiss]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WelcomeBackSheet(
    // the changes to list (Sdk.ReengageHighlight*), in order; with none the
    // sheet says the connection is ready
    highlights: List<String>,
    // the answers (Sdk.reengageReasons()), in button order
    reasons: List<String>,
    onShown: () -> Unit,
    onConnect: () -> Unit,
    onReason: (String) -> Unit,
    onOther: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberFoldSafeSheetState()
    val scope = rememberCoroutineScope()
    var answered by rememberSaveable { mutableStateOf(false) }
    // one way out: a second tap while the sheet slides away does nothing
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onShown()
    }

    // slides away as a swipe down does, then runs `then`; a slide the user
    // interrupts (a drag) leaves the sheet open, and its buttons work again
    val close: (then: () -> Unit) -> Unit = { then ->
        if (!closing) {
            closing = true
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                if (!sheetState.isVisible) {
                    then()
                } else {
                    closing = false
                }
            }
        }
    }

    FoldSafeModalBottomSheet(
        onDismissRequest = {
            if (!closing) {
                closing = true
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = SheetBackground,
    ) {
        WelcomeBackContent(
            highlights = highlights,
            reasons = reasons,
            answered = answered,
            onConnect = { close(onConnect) },
            onReason = { reason ->
                if (!answered && !closing) {
                    answered = true
                    onReason(reason)
                    if (reason == Sdk.ReengageReasonOther) {
                        close(onOther)
                    }
                }
            },
            onNotNow = { close(onDismiss) },
        )
    }
}

@Composable
private fun WelcomeBackContent(
    highlights: List<String>,
    reasons: List<String>,
    answered: Boolean,
    onConnect: () -> Unit,
    onReason: (String) -> Unit,
    onNotNow: () -> Unit,
) {
    val highlightTextIds = highlights.mapNotNull { welcomeBackHighlightTextId(it) }
    val reasonTextIds = reasons.mapNotNull { reason -> welcomeBackReasonTextId(reason)?.let { reason to it } }
    val headingStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = KitSpace.l)
            .padding(bottom = KitSpace.xxl)
    ) {
        Text(
            stringResource(id = R.string.reengage_welcome_back_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )

        Spacer(modifier = Modifier.height(KitSpace.l))

        if (highlightTextIds.isEmpty()) {
            Text(
                stringResource(id = R.string.reengage_welcome_back_ready),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
        } else {
            Text(
                stringResource(id = R.string.email_re_r1_subject),
                style = headingStyle,
                color = TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
            for (textId in highlightTextIds) {
                Spacer(modifier = Modifier.height(KitSpace.s))
                Text(
                    stringResource(id = textId),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            }
        }

        Spacer(modifier = Modifier.height(KitSpace.xl))

        URButton(onClick = onConnect) { buttonTextStyle ->
            Text(stringResource(id = R.string.connect), style = buttonTextStyle)
        }

        Spacer(modifier = Modifier.height(KitSpace.xxl))

        Text(
            stringResource(id = R.string.reengage_welcome_back_reasons_title),
            style = headingStyle,
            color = TextPrimary,
            modifier = Modifier.semantics { heading() },
        )

        Spacer(modifier = Modifier.height(KitSpace.xs))

        Text(
            stringResource(id = R.string.reengage_welcome_back_reasons_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )

        Spacer(modifier = Modifier.height(KitSpace.m))

        if (answered) {
            Text(
                stringResource(id = R.string.reengage_welcome_back_thanks),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                for ((reason, textId) in reasonTextIds) {
                    // an answer is a sentence: the body type, which wraps
                    // in any language, rather than the buttons' display face
                    URButton(
                        onClick = { onReason(reason) },
                        style = ButtonStyle.SECONDARY,
                        modifier = Modifier.fillMaxWidth(),
                    ) { _ ->
                        Text(
                            stringResource(id = textId),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(KitSpace.l))

        URTextButton(
            onClick = onNotNow,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text(stringResource(id = R.string.not_now))
        }
    }
}

@Preview
@Composable
private fun WelcomeBackContentPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(SheetBackground)) {
            WelcomeBackContent(
                highlights = listOf(Sdk.ReengageHighlightConnectionFixes, Sdk.ReengageHighlightPostQuantum),
                reasons = listOf(
                    Sdk.ReengageReasonStopped,
                    Sdk.ReengageReasonSlow,
                    Sdk.ReengageReasonNotNeeded,
                    Sdk.ReengageReasonSwitched,
                    Sdk.ReengageReasonOther,
                ),
                answered = false,
                onConnect = {},
                onReason = {},
                onNotNow = {},
            )
        }
    }
}

@Preview
@Composable
private fun WelcomeBackContentReadyAnsweredPreview() {
    URNetworkTheme {
        Column(modifier = Modifier.background(SheetBackground)) {
            WelcomeBackContent(
                highlights = listOf(),
                reasons = listOf(Sdk.ReengageReasonStopped),
                answered = true,
                onConnect = {},
                onReason = {},
                onNotNow = {},
            )
        }
    }
}
