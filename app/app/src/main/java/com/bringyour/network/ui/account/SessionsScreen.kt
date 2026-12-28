package com.bringyour.network.ui.account

import android.content.ClipData
import android.content.Context
import android.os.Build
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.CircleImage
import com.bringyour.network.ui.components.ContextMenuItem
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.SwipeToRevealRow
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.expandableRow
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.OnAccent
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.themedDataColor
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.wallet.BittensorKeySignOut
import com.bringyour.network.utils.relativeTime
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import kotlinx.coroutines.launch
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.components.LocalWindowLayout

/**
 * Account -> Sessions (server/session/REVOKE-UI-FINAL.md): the account's
 * device sign-ins, current first, each with its device, place, last use,
 * sign-in date, method and short id, a page at a time with Show more; then
 * the sessions clients own (hosted proxies, API clients, paired devices,
 * other clients), each kind a collapsible group with its count whose rows
 * show the same way. Swipe a row left to reveal Sign out (assistive tech gets
 * "Sign out {device}" as the row's action), long-press a row to copy its full
 * session id, and pull to refresh. Every sign out asks first.
 *
 * The sdk's snapshot carries only the rows on screen, and the list is lazy,
 * so a long list composes only what scrolls into view.
 *
 * Visible while started: LifecycleStartEffect drives the controller's
 * SetVisible, so it polls only while the screen shows.
 */
@Composable
fun SessionsScreen(
    navController: NavController,
    viewModel: SessionsViewModel = hiltViewModel(),
) {
    LifecycleStartEffect(viewModel) {
        viewModel.setVisible(true)
        onStopOrDispose {
            viewModel.setVisible(false)
        }
    }

    // this app's own sign out asks a guest that would lose what they paid for,
    // after its confirmation and in its place
    val guestPaidGate = rememberGuestPaidSignOutGate()
    GuestPaidSignOutAlert(guestPaidGate, onStay = viewModel::dismissConfirmation)

    SessionsContent(
        ui = viewModel.ui,
        confirmation = viewModel.confirmation.takeIf { guestPaidGate.pending == null },
        text = rememberSessionsText(),
        onBack = { navController.popBackStack() },
        onRefresh = viewModel::refresh,
        onSetGroupExpanded = viewModel::setGroupExpanded,
        onShowMore = viewModel::showMoreSessions,
        onSignOut = viewModel::requestSignOut,
        onSignOutOthers = viewModel::requestSignOutOthers,
        onDismissConfirmation = viewModel::dismissConfirmation,
        onConfirm = {
            val target = viewModel.confirmation
            if (target is SessionsConfirmation.SignOut && target.row.current) {
                guestPaidGate.signOut(viewModel::confirm)
            } else {
                viewModel.confirm()
            }
        },
    )
}

/** The platform text of the screen; recreated when the configuration (the locale) changes. */
@Composable
private fun rememberSessionsText(): SessionsText {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { ContextSessionsText(context) }
}

private class ContextSessionsText(private val context: Context) : SessionsText {
    override fun string(id: Int, vararg args: Any): String = context.getString(id, *args)

    // past 7 days the same abbreviated date as the sign-in date
    override fun lastUsed(timeMillis: Long, nowMillis: Long): String =
        relativeTime(timeMillis, nowMillis, DateUtils.FORMAT_ABBREV_MONTH)

    override fun signedIn(timeMillis: Long): String = DateUtils.formatDateTime(
        context,
        timeMillis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH,
    )

    override fun dateTime(timeMillis: Long): String = DateUtils.formatDateTime(
        context,
        timeMillis,
        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or
            DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME,
    )

    // in the locale of the catalog strings it goes into
    override fun count(value: Long): String =
        NumberFormat.getIntegerInstance(context.resources.configuration.locales[0]).format(value)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionsContent(
    ui: SessionsUi,
    confirmation: SessionsConfirmation?,
    text: SessionsText,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    // a group header's tap: the group's kind and whether it opens
    onSetGroupExpanded: (String, Boolean) -> Unit,
    // Show more under a section: Sdk.ClientSessionGroupSignIns or the group's kind
    onShowMore: (String) -> Unit,
    onSignOut: (String) -> Unit,
    onSignOutOthers: () -> Unit,
    onDismissConfirmation: () -> Unit,
    onConfirm: () -> Unit,
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.sessions_title),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, colors = kitIconColors()) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
            )
        },
        containerColor = PageBackground
    ) { innerPadding ->

        PullToRefreshBox(
            isRefreshing = ui.refreshing,
            onRefresh = onRefresh,
            state = rememberPullToRefreshState(),
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier
                    .tabletReadableColumn()
                    .fillMaxSize(),
                contentPadding = PaddingValues(bottom = KitSpace.xl)
            ) {
                if (ui.refreshFailed) {
                    item(key = "refresh-failed") {
                        SessionsNote(
                            stringResource(id = R.string.sessions_refresh_failed),
                            color = Red
                        )
                    }
                }

                when (ui.body) {
                    SessionsBody.Progress -> item(key = "progress") {
                        val loadingLabel = stringResource(id = R.string.loading)
                        Box(
                            modifier = Modifier
                                .fillParentMaxSize()
                                .semantics { contentDescription = loadingLabel },
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = TextMuted,
                                trackColor = FaintMark,
                            )
                        }
                    }

                    SessionsBody.LoadFailed -> item(key = "load-failed") {
                        SessionsBodyMessage(ui.body) {
                            URTextButton(onClick = onRefresh) {
                                Text(stringResource(id = R.string.try_again))
                            }
                        }
                    }

                    // no Try again: the sdk reports this until the user signs
                    // in again, which the app's logout flow leads to
                    SessionsBody.SignInRequired,
                    SessionsBody.SignedOutRemotely -> item(key = "sign-in-required") {
                        SessionsBodyMessage(ui.body)
                    }

                    SessionsBody.Unsupported -> item(key = "unsupported") {
                        SessionsBodyMessage(ui.body)
                    }

                    SessionsBody.Empty -> item(key = "empty") {
                        SessionsBodyMessage(ui.body)
                    }

                    SessionsBody.Rows -> {
                        // the device sign-ins, a page at a time
                        sessionRows(ui.rows, ui.nowMillis, text, onSignOut)
                        if (ui.rowsHaveMore) {
                            item(key = "sign-ins-more") {
                                SessionsShowMore(onClick = { onShowMore(Sdk.ClientSessionGroupSignIns) })
                            }
                        }

                        // then each kind of client's sessions: the header, and
                        // while open its rows a page at a time
                        for (group in ui.groups) {
                            item(key = group.key) {
                                SessionGroupHeader(
                                    group = group,
                                    text = text,
                                    onToggle = { onSetGroupExpanded(group.kind, !group.expanded) },
                                )
                            }
                            sessionRows(group.rows, ui.nowMillis, text, onSignOut)
                            if (group.hasMore) {
                                item(key = group.showMoreKey) {
                                    SessionsShowMore(onClick = { onShowMore(group.kind) })
                                }
                            }
                        }
                    }
                }

                ui.signOutOthers?.let { others ->
                    item(key = "sign-out-others") {
                        Column(
                            modifier = Modifier.padding(horizontal = KitSpace.l, vertical = KitSpace.l)
                        ) {
                            URButton(
                                onClick = onSignOutOthers,
                                style = ButtonStyle.WARNING,
                                isProcessing = others.signingOut,
                            ) { buttonTextStyle ->
                                Text(
                                    stringResource(
                                        id = if (others.signingOut) {
                                            R.string.sessions_signing_out
                                        } else {
                                            R.string.sessions_sign_out_all_others
                                        }
                                    ),
                                    style = buttonTextStyle
                                )
                            }
                            // the button above stays enabled for the retry
                            others.errorRes?.let { errorRes ->
                                Spacer(modifier = Modifier.height(KitSpace.s))
                                URInlineErrorText(message = stringResource(id = errorRes))
                            }
                        }
                    }
                }

                if (ui.body == SessionsBody.Rows) {
                    item(key = "last-used-help") {
                        SessionsNote(stringResource(id = R.string.sessions_last_used_help))
                    }
                }
                if (ui.legacyNote) {
                    item(key = "legacy-note") {
                        SessionsNote(stringResource(id = R.string.sessions_legacy_note))
                    }
                }
            }
        }
    }

    when (confirmation) {
        is SessionsConfirmation.SignOut -> {
            // this app's own sign out warns while the network's payout key isn't saved
            val context = LocalContext.current
            val keyNeedsBackup = remember(confirmation) {
                confirmation.row.current && BittensorKeySignOut.needsBackup(context)
            }
            val keyWarning = stringResource(id = R.string.bittensor_key_sign_out_message)
            SessionsConfirmDialog(
                title = stringResource(id = R.string.sessions_confirm_title),
                body = sessionConfirmBody(confirmation.row, text).let { body ->
                    if (keyNeedsBackup) body + "\n\n" + keyWarning else body
                },
                onDismiss = onDismissConfirmation,
                onConfirm = onConfirm,
            )
        }

        SessionsConfirmation.SignOutOthers -> SessionsConfirmDialog(
            title = stringResource(id = R.string.sessions_confirm_others_title),
            // says that hosted proxies stay signed in when the list has them
            body = stringResource(id = ui.signOutOthers?.confirmBodyRes ?: R.string.sessions_confirm_others_body),
            onDismiss = onDismissConfirmation,
            onConfirm = onConfirm,
        )

        null -> {}
    }
}

/**
 * The rows of one section, a device sign-in or a group's, each keyed by its
 * session so its swipe state stays with it. Sign out goes by session id.
 */
private fun LazyListScope.sessionRows(
    rows: List<SessionRowUi>,
    nowMillis: Long,
    text: SessionsText,
    onSignOut: (String) -> Unit,
) {
    items(rows, key = { it.key }) { row ->
        Column(modifier = Modifier.animateItem()) {
            SessionRow(
                row = row,
                nowMillis = nowMillis,
                text = text,
                onSignOut = { onSignOut(row.sessionId) },
            )
            HorizontalDivider()
        }
    }
}

/**
 * A client group's header (§5 C): its label with the count, and a chevron. A
 * tap or click, Enter, or the screen reader's expand or collapse action opens
 * or closes it (SetGroupExpanded); assistive tech reads whether it is expanded.
 */
@Composable
private fun SessionGroupHeader(
    group: SessionGroupUi,
    text: SessionsText,
    onToggle: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusRing()
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onToggle)
                .expandableRow(expanded = group.expanded, onToggle = onToggle)
                .padding(horizontal = KitSpace.l, vertical = KitSpace.l),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                sessionGroupHeader(group, text),
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (group.expanded) {
                    Icons.Filled.KeyboardArrowUp
                } else {
                    Icons.Filled.KeyboardArrowDown
                },
                contentDescription = null,
                tint = TextFaint,
            )
        }
        HorizontalDivider()
    }
}

/** Show more: the next rows of the section above it. */
@Composable
private fun SessionsShowMore(onClick: () -> Unit) {
    URTextButton(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = KitSpace.s, vertical = KitSpace.xs),
    ) {
        Text(stringResource(id = R.string.sessions_show_more))
    }
}

/**
 * One session (§3): the country circle with the device logo, then the device
 * (or, in a group, the group's row label) and version, the place and last use,
 * and the sign-in date, method and id. Assistive tech reads the row as one
 * node, with full dates and times, and offers "Sign out {device}" and the copy
 * of the session id as its actions.
 */
@Composable
private fun SessionRow(
    row: SessionRowUi,
    nowMillis: Long,
    text: SessionsText,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val rowText = sessionRowText(row, nowMillis, text)
    val copyLabel = stringResource(id = R.string.sessions_copy_id)
    val thisSessionLabel = stringResource(id = R.string.sessions_this_session)
    val signingOutLabel = stringResource(id = R.string.sessions_signing_out)
    val actionFailedLabel = stringResource(id = R.string.sessions_action_failed)
    val spokenRow = listOfNotNull(
        rowText.device,
        thisSessionLabel.takeIf { row.current },
        rowText.spokenUse,
        rowText.spokenSignIn,
        signingOutLabel.takeIf { row.signingOut },
        actionFailedLabel.takeIf { row.actionFailed },
    ).joinToString(", ")
    // the full id, though the row shows only its first characters
    val copySessionId = {
        scope.launch {
            clipboard.setClipEntry(ClipData.newPlainText(row.sessionId, row.sessionId).toClipEntry())
        }
        // from android 13 the system confirms a copy itself
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }
    // the sdk's color, as the theme draws it (themedDataColor), read where it draws
    val circleColor = themedDataColor(
        remember(row.countryCode) {
            Color(sessionCountryArgb(row.countryCode) { Sdk.getColorHex(it) })
        }
    )

    SwipeToRevealRow(
        onAction = onSignOut,
        actionLabel = stringResource(id = R.string.sign_out),
        actionIcon = Icons.AutoMirrored.Filled.Logout,
        accessibilityLabel = rowText.signOutAction,
        enabled = !row.signingOut,
        mergeDescendants = true,
        // a right click offers the touch and hold's copy beside the sign out
        contextMenuItems = listOf(ContextMenuItem(label = copyLabel, onClick = copySessionId)),
        openMenuOnEnter = true,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // the keyboard reaches a session too: Enter or the context menu
                // key opens its menu, and Ctrl+C copies its id (Keyboard_Shortcuts)
                .focusRing()
                .focusTarget()
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.C) {
                        copySessionId()
                        true
                    } else {
                        false
                    }
                }
                .clearAndSetSemantics {
                    contentDescription = spokenRow
                    onLongClick(label = copyLabel) {
                        copySessionId()
                        true
                    }
                }
                .pointerInput(row.sessionId) {
                    detectTapGestures(onLongPress = { copySessionId() })
                }
                .padding(horizontal = KitSpace.l, vertical = KitSpace.m),
            verticalAlignment = Alignment.Top
        ) {
            CircleImage(
                size = KitSpace.avatar,
                backgroundColor = circleColor,
            ) {
                Icon(
                    painterResource(id = row.device.iconRes),
                    contentDescription = null,
                    tint = OnAccent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(KitSpace.l))

            Column(modifier = Modifier.weight(1f)) {
                SessionDeviceLine(rowText.device, current = row.current)
                Spacer(modifier = Modifier.height(KitSpace.xs))
                Text(
                    rowText.use,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
                Spacer(modifier = Modifier.height(KitSpace.xs))
                Text(
                    rowText.signIn,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
                if (row.signingOut) {
                    Spacer(modifier = Modifier.height(KitSpace.s))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            color = TextMuted,
                            trackColor = FaintMark,
                            strokeWidth = KitSpace.segment
                        )
                        Spacer(modifier = Modifier.width(KitSpace.s))
                        Text(
                            signingOutLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
                if (row.actionFailed) {
                    Spacer(modifier = Modifier.height(KitSpace.s))
                    Text(
                        actionFailedLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Red
                    )
                }
            }
        }
    }
}

/** The device and version, and the This session tag on the current session's row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionDeviceLine(device: String, current: Boolean) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            device,
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary
        )
        if (current) {
            Text(
                stringResource(id = R.string.sessions_this_session),
                style = KitType.caption,
                color = BlueMedium,
                modifier = Modifier
                    .border(KitSpace.hairline, BlueMedium, KitShape.small)
                    .padding(horizontal = KitSpace.s, vertical = KitSpace.xs)
            )
        }
    }
}

/** The body's message (SessionsBody.messageRes) in place of the rows. */
@Composable
private fun SessionsBodyMessage(
    body: SessionsBody,
    action: @Composable () -> Unit = {},
) {
    body.messageRes?.let { messageRes ->
        SessionsMessage(stringResource(id = messageRes), action)
    }
}

/**
 * A state of the list in place of the rows: empty, unsupported, failed to
 * load, or a sign-in required.
 */
@Composable
private fun SessionsMessage(
    message: String,
    action: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.xxl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            color = TextMuted
        )
        action()
    }
}

@Composable
private fun SessionsNote(
    note: String,
    color: Color = TextMuted,
) {
    Text(
        note,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpace.l, vertical = KitSpace.m)
    )
}

/**
 * The confirmation before a sign out (§4). Cancel is the default: it comes
 * first, takes the focus, and so do back and a tap outside.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionsConfirmDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }

    FoldSafeBasicAlertDialog(
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.padding(KitSpace.dialog(LocalWindowLayout.current.widthDp))) {

            Text(
                title,
                style = MaterialTheme.typography.headlineSmall
            )

            Spacer(modifier = Modifier.height(KitSpace.s))

            Text(
                body,
                style = MaterialTheme.typography.bodyLarge
            )

            Spacer(modifier = Modifier.height(KitSpace.l))

            Row(
                horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                modifier = Modifier.fillMaxWidth()
            ) {
                URButton(
                    onClick = onDismiss,
                    style = ButtonStyle.SECONDARY,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(cancelFocus)
                ) { buttonTextStyle ->
                    Text(
                        stringResource(id = R.string.cancel),
                        style = buttonTextStyle
                    )
                }

                URButton(
                    onClick = onConfirm,
                    style = ButtonStyle.WARNING,
                    modifier = Modifier.weight(1f)
                ) { buttonTextStyle ->
                    Text(
                        stringResource(id = R.string.sign_out),
                        style = buttonTextStyle
                    )
                }
            }

            // in the dialog's own composition, once Cancel is attached
            LaunchedEffect(Unit) {
                cancelFocus.requestFocus()
            }
        }
    }
}
