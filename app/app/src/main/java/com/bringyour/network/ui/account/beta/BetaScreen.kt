package com.bringyour.network.ui.account.beta

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/*
 * Account › Beta in the Play testing build (the beta handoff's §4.6, spec §4's
 * "Beta build" column and §5's copy; the mockup's five states). The copy is
 * spec §5's: all of it but the owner-set lines (Join the beta, Request beta,
 * the channel line and the place-in-line lines) is a draft until the owner
 * approves the English (G13), marked so in localizations/keys/beta_*.yaml.
 * Runtime values come from the server, never from the copy.
 */

// what the screen tests find; never shown or read out
internal const val BETA_REQUEST_TAG = "beta.request"
internal const val BETA_LEAVE_TAG = "beta.leave"
internal const val BETA_CONFIRM_LEAVE_TAG = "beta.confirm_leave"
internal const val BETA_PLACE_TAG = "beta.place"
internal const val BETA_LINK_TAG = "beta.link"
internal const val BETA_CREATE_ACCOUNT_TAG = "beta.create_account"
internal const val BETA_FEEDBACK_TAG = "beta.feedback"

/** Account › Beta: the card for this account, with its actions. */
@Composable
fun BetaScreen(
    viewModel: BetaViewModel,
    // the account's network name, which the waiting and member lines show
    networkName: String,
    // the subscription view model's fetch: a taken call reads the plan again
    readPlan: () -> Unit,
    // Send feedback: the existing support channel (spec §6)
    openSupport: () -> Unit,
    // a guest adds a sign-in method first (Q18)
    openCreateAccount: () -> Unit,
    onBack: () -> Unit,
) {
    val card by viewModel.card.collectAsState()
    val action by viewModel.action.collectAsState()
    // a production build, or a program the server has not opened: nothing
    // about the beta, and the screen leaves (the row that opened it is gone)
    if (card == BetaCardUi.Hidden) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    // QD-2137. Every visible state counts, once per visit and sign-in.
    // A change of place, successful request or leave is still the same visit.
    val owner by viewModel.activeSignIn.collectAsState()
    LaunchedEffect(owner) { viewModel.cardShown(owner) }
    val uriHandler = LocalUriHandler.current
    BetaFrame(
        card = card,
        action = action,
        networkName = networkName,
        onRequest = { viewModel.request(readPlan) },
        onAskLeave = viewModel::askLeave,
        onCancelLeave = viewModel::cancelLeave,
        onLeave = { viewModel.leave(readPlan) },
        onOpenLink = { link ->
            if (viewModel.linkTapped(link)) {
                runCatching { uriHandler.openUri(link.url) }
            }
        },
        onOpenSupport = openSupport,
        onCreateAccount = openCreateAccount,
        onBack = onBack,
    )
}

/** Account › Beta's page for [card], drawn from plain state so a test draws every state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BetaFrame(
    card: BetaCardUi,
    action: BetaAction,
    networkName: String,
    onRequest: () -> Unit,
    onAskLeave: () -> Unit,
    onCancelLeave: () -> Unit,
    onLeave: () -> Unit,
    onOpenLink: (BetaLink) -> Unit,
    onOpenSupport: () -> Unit,
    onCreateAccount: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.beta_tag), style = TopBarTitleTextStyle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .tabletReadableColumn()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (card) {
                BetaCardUi.Hidden -> {}
                BetaCardUi.Guest -> GuestCard(onCreateAccount)
                is BetaCardUi.Request -> RequestCard(card.dailyAdmit, sending = action == BetaAction.SENDING, onRequest = onRequest)
                is BetaCardUi.Waiting -> WaitingCard(card, networkName, sending = action == BetaAction.SENDING, onAskLeave = onAskLeave)
                is BetaCardUi.Member -> MemberCard(
                    card,
                    networkName,
                    sending = action == BetaAction.SENDING,
                    onOpenLink = onOpenLink,
                    onOpenSupport = onOpenSupport,
                    onAskLeave = onAskLeave,
                )
            }
            if (action == BetaAction.FAILED) {
                Text(
                    stringResource(R.string.api_error_busy),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            // the honesty line stays on every state until the audit (Q20)
            Text(
                stringResource(R.string.beta_honesty_line),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
    if (action == BetaAction.CONFIRMING_LEAVE) {
        val member = card is BetaCardUi.Member
        FoldSafeAlertDialog(
            onDismissRequest = onCancelLeave,
            text = {
                Text(stringResource(if (member) R.string.beta_leave_beta_confirm else R.string.beta_leave_waitlist_confirm))
            },
            confirmButton = {
                TextButton(onClick = onLeave, modifier = Modifier.testTag(BETA_CONFIRM_LEAVE_TAG)) {
                    Text(stringResource(if (member) R.string.beta_leave_beta else R.string.beta_leave_waitlist))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelLeave) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun CardTitle(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall)
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
}

/** Join the beta, what Burner and Bot are, the channel line and Request beta (the mockup's "out"). */
@Composable
private fun RequestCard(dailyAdmit: Int?, sending: Boolean, onRequest: () -> Unit) {
    CardTitle(stringResource(R.string.beta_join_title))
    Body(stringResource(R.string.beta_card_lead))
    ProductLine(stringResource(R.string.tab_burner), stringResource(R.string.beta_card_burner_line))
    ProductLine(stringResource(R.string.tab_bot), stringResource(R.string.beta_card_bot_line))
    if (dailyAdmit != null && dailyAdmit > 0) {
        ProductLine(
            stringResource(R.string.beta_how_title),
            pluralStringResource(R.plurals.beta_how_people_get_in, dailyAdmit, dailyAdmit),
        )
    }
    Muted(stringResource(R.string.beta_channel_line))
    URButton(
        onClick = onRequest,
        enabled = !sending,
        isProcessing = sending,
        modifier = Modifier.fillMaxWidth().testTag(BETA_REQUEST_TAG),
    ) { style -> Text(stringResource(R.string.beta_request), style = style) }
}

@Composable
private fun ProductLine(name: String, line: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Text(line, style = MaterialTheme.typography.bodyMedium)
    }
}

/** A guest: the guest line and Create an account (Q18). */
@Composable
private fun GuestCard(onCreateAccount: () -> Unit) {
    CardTitle(stringResource(R.string.beta_join_title))
    Body(stringResource(R.string.beta_guest))
    URButton(
        onClick = onCreateAccount,
        modifier = Modifier.fillMaxWidth().testTag(BETA_CREATE_ACCOUNT_TAG),
    ) { style -> Text(stringResource(R.string.create_account), style = style) }
}

/** On the waitlist, paused or not: the place in line when the counts fit, and Leave the waitlist. */
@Composable
private fun WaitingCard(card: BetaCardUi.Waiting, networkName: String, sending: Boolean, onAskLeave: () -> Unit) {
    CardTitle(stringResource(R.string.beta_waiting_title))
    if (card.paused != null) {
        Body(stringResource(R.string.beta_paused, stringResource(pauseReasonId(card.paused))))
    } else if (!card.addingPaused && card.dailySelections) {
        Body(stringResource(R.string.beta_waiting_body))
    }
    if (networkName.isNotEmpty()) {
        Muted(stringResource(R.string.beta_waiting_account, networkName))
    }
    if (0L < card.requestTimeMillis) {
        Muted(stringResource(R.string.beta_waiting_asked_on, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(card.requestTimeMillis))))
    }
    card.place?.let { PlaceInLine(it, card.dailySelections) }
    URButton(
        onClick = onAskLeave,
        style = ButtonStyle.SECONDARY,
        enabled = !sending,
        isProcessing = sending,
        modifier = Modifier.fillMaxWidth().testTag(BETA_LEAVE_TAG),
    ) { style -> Text(stringResource(R.string.beta_leave_waitlist), style = style) }
}

/**
 * SB-3's place in line: the two figures, the bar from the front of the line
 * to the newest request with a marker at the account's place, and the note.
 * The numbers are the server's, grouped for the reader's language and nothing
 * else (G3); no countdown or date comes from them (G2).
 */
@Composable
private fun PlaceInLine(place: BetaPlace, dailySelections: Boolean) {
    val numbers = NumberFormat.getIntegerInstance()
    val position = numbers.format(place.position)
    val waiting = numbers.format(place.waiting)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp))
            .padding(16.dp)
            .testTag(BETA_PLACE_TAG),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PlaceFigure(position, stringResource(R.string.beta_place_position_label), Modifier.weight(1f))
            PlaceFigure(waiting, stringResource(R.string.beta_place_waiting_label), Modifier.weight(1f))
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                // the bar draws what the two figures say, which are read out
                .clearAndSetSemantics {},
        ) {
            val markerOffset = maxWidth * place.barFraction
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(FaintMark, RoundedCornerShape(999.dp)),
            )
            Box(
                modifier = Modifier
                    .offset(x = (markerOffset - 2.dp).coerceAtLeast(0.dp))
                    .width(4.dp)
                    .height(18.dp)
                    .background(BlueMedium, RoundedCornerShape(2.dp)),
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Muted(stringResource(R.string.beta_place_bar_front))
            Spacer(modifier = Modifier.weight(1f))
            Muted(stringResource(R.string.beta_place_bar_newest))
        }
        if (dailySelections) {
            Muted(stringResource(R.string.beta_place_note))
        }
    }
}

@Composable
private fun PlaceFigure(number: String, label: String, modifier: Modifier) {
    Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
        Text(number, style = MaterialTheme.typography.headlineMedium)
        Muted(label)
    }
}

/** A member: the rows for other devices, Send feedback and Leave the beta. */
@Composable
private fun MemberCard(
    card: BetaCardUi.Member,
    networkName: String,
    sending: Boolean,
    onOpenLink: (BetaLink) -> Unit,
    onOpenSupport: () -> Unit,
    onAskLeave: () -> Unit,
) {
    CardTitle(stringResource(R.string.beta_in_title))
    if (networkName.isNotEmpty()) {
        Body(stringResource(R.string.beta_in_body, networkName))
    }
    card.links.forEach { link -> LinkRow(link, onOpenLink) }
    URButton(
        onClick = onOpenSupport,
        style = ButtonStyle.SECONDARY,
        modifier = Modifier.fillMaxWidth().testTag(BETA_FEEDBACK_TAG),
    ) { style -> Text(stringResource(R.string.beta_send_feedback), style = style) }
    URButton(
        onClick = onAskLeave,
        style = ButtonStyle.SECONDARY,
        enabled = !sending,
        isProcessing = sending,
        modifier = Modifier.fillMaxWidth().testTag(BETA_LEAVE_TAG),
    ) { style -> Text(stringResource(R.string.beta_leave_beta), style = style) }
}

@Composable
private fun LinkRow(link: BetaLink, onOpenLink: (BetaLink) -> Unit) {
    val name: String
    val how: String
    val open: String
    when (link.platform) {
        BetaLinkPlatform.APPLE -> {
            name = stringResource(R.string.beta_in_apple_name)
            how = stringResource(R.string.beta_in_apple_how)
            open = stringResource(R.string.beta_in_apple_open)
        }
        BetaLinkPlatform.ANDROID -> {
            name = stringResource(R.string.beta_in_android_channel)
            how = stringResource(R.string.beta_in_android_how)
            open = stringResource(R.string.beta_in_android_open)
        }
        BetaLinkPlatform.WEB -> {
            name = stringResource(R.string.beta_in_web_mode)
            how = stringResource(R.string.beta_in_web_how)
            open = stringResource(R.string.beta_in_web_open)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MainBorderBase, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Muted(how)
        if (link.platform == BetaLinkPlatform.APPLE) {
            // a TestFlight purchase is a sandbox test, and Pro stays the account's
            Muted(stringResource(R.string.beta_in_pro_testflight))
        }
        URButton(
            onClick = { onOpenLink(link) },
            style = ButtonStyle.OUTLINE,
            modifier = Modifier.testTag(BETA_LINK_TAG),
        ) { style -> Text(open, style = style) }
    }
}

/** The clause beta_paused names the pause with. */
internal fun pauseReasonId(reason: BetaPauseReason): Int = when (reason) {
    BetaPauseReason.CAPACITY -> R.string.beta_pause_reason_capacity
    BetaPauseReason.FIXING -> R.string.beta_pause_reason_fixing
    BetaPauseReason.REVIEW -> R.string.beta_pause_reason_review
}
