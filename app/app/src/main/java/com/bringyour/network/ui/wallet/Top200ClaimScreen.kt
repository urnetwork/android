package com.bringyour.network.ui.wallet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonLine
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URDialog
import com.bringyour.network.ui.components.URLinkText
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.login.launchBittensorBridge
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.time.ZoneId
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.kit.KitType

/*
 * Earnings › Top 200: the network's spot (apple/BTEASY.md, Claiming a Top 200
 * spot). One screen for every state, drawn from the sdk's snapshot: a title,
 * its texts, the one button, this device's own row, and the funds disclaimer
 * once at the foot.
 */

const val TOP200_CLAIM_ACTION_TAG = "top200-claim-action"
const val TOP200_CLAIM_DEVICE_ACTION_TAG = "top200-claim-device-action"
const val TOP200_CLAIM_LEAVE_CONFIRM_TAG = "top200-claim-leave-confirm"

/** What the screen can do beside showing the snapshot. */
data class Top200ClaimActions(
    val tap: () -> Unit = {},
    val setUpPayouts: () -> Unit = {},
    val seeBoard: () -> Unit = {},
    val signInWallet: () -> Unit = {},
    val copyCommand: () -> Unit = {},
    val copyAddress: () -> Unit = {},
    val leave: () -> Unit = {},
    val rejoin: () -> Unit = {},
)

/** Unix milliseconds as the claim's texts write them: a date and a time, in the user's own form. */
@Composable
private fun rememberTop200DateText(): (Long) -> String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) {
        { millis: Long -> formatSnPayoutTime(millis, ZoneId.systemDefault(), locale) }
    }
}

/** The words for one of the claim's text ids, null to draw nothing. */
@Composable
internal fun top200ClaimText(id: String, claim: Top200ClaimUi): String? =
    top200ClaimWords(id, claim, rememberTop200DateText())?.let { snapshotText(it) }

@Composable
fun Top200ClaimScreen(
    onBack: () -> Unit,
    // the payout card on Earnings
    onSetUpPayouts: () -> Unit,
    // the leaderboard's Protocol tab
    onSeeProtocolBoard: () -> Unit,
    claimViewModel: Top200ClaimViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val claim by claimViewModel.claim.collectAsState()
    val walletFlow = claimViewModel.walletFlow
    val refusal by walletFlow.refusal.collectAsState()

    LifecycleStartEffect(claimViewModel) {
        claimViewModel.setShown(Top200Surface.SCREEN, true)
        onStopOrDispose {
            claimViewModel.setShown(Top200Surface.SCREEN, false)
        }
    }
    LifecycleResumeEffect(claimViewModel) {
        walletFlow.onResumed()
        onPauseOrDispose {}
    }

    // the wallet page's return, handed over by the LoginActivity
    val walletReturn by Top200WalletReturns.pending.collectAsState()
    LaunchedEffect(walletReturn) {
        Top200WalletReturns.take()?.let { walletFlow.handleReturn(it) }
    }

    val commandLabel = stringResource(id = R.string.bittensor_manual_copy_command)
    val addressLabel = stringResource(id = R.string.top200_copy_address)
    Top200ClaimContent(
        claim = claim,
        // about the wallet step alone
        walletRefusal = refusal?.takeIf { claim.action == Sdk.SnFleetClaimActionSignInWallet }?.let {
            top200WalletRefusalText(it, bittensorWalletDisplayName(it.walletId)) { res, walletName ->
                if (walletName == null) context.getString(res) else context.getString(res, walletName)
            }
        },
        actions = Top200ClaimActions(
            tap = claimViewModel::tap,
            setUpPayouts = onSetUpPayouts,
            seeBoard = onSeeProtocolBoard,
            signInWallet = walletFlow::start,
            copyCommand = { copyText(context, commandLabel, claim.walletCommand) },
            copyAddress = { copyText(context, addressLabel, claim.addressText) },
            leave = claimViewModel::leave,
            rejoin = claimViewModel::rejoin,
        ),
        onBack = onBack,
    )

    BittensorProofSheets(
        flow = walletFlow.proofFlow,
        onChoose = { walletId ->
            walletFlow.choose(walletId) { url -> launchBittensorBridge(context, url) }
        },
        onSubmit = walletFlow::submit,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Top200ClaimContent(
    claim: Top200ClaimUi,
    actions: Top200ClaimActions,
    onBack: () -> Unit,
    // why the wallet gave no signature, null for none
    walletRefusal: String? = null,
) {
    var confirmingLeave by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.top200),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, colors = kitIconColors()) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .tabletReadableColumn()
                .padding(KitSpace.l)
        ) {
            if (!claim.loaded) {
                Top200ClaimSkeleton()
            } else {
                Top200ClaimState(claim = claim, actions = actions)

                walletRefusal?.let {
                    Spacer(modifier = Modifier.height(KitSpace.s))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Red)
                }

                top200ClaimText(claim.deviceTextId, claim)?.let {
                    Spacer(modifier = Modifier.height(KitSpace.xl))
                    Top200DeviceRow(
                        text = it,
                        claim = claim,
                        onLeave = { confirmingLeave = true },
                        onRejoin = actions.rejoin,
                    )
                }

                Spacer(modifier = Modifier.height(KitSpace.xl))
                BittensorFundsDisclaimerText(disclaimer = claim.fundsDisclaimer, boxed = true)
                Spacer(modifier = Modifier.height(KitSpace.l))
            }
        }
    }

    Top200LeaveDialog(
        // gone with the action it confirms
        visible = confirmingLeave && claim.deviceAction == Sdk.SnFleetClaimDeviceActionLeave,
        dateMillis = claim.deviceDateMillis,
        onConfirm = {
            confirmingLeave = false
            actions.leave()
        },
        onDismiss = { confirmingLeave = false },
    )
}

/** The state's texts and what belongs to them, then its one button. */
@Composable
private fun Top200ClaimState(
    claim: Top200ClaimUi,
    actions: Top200ClaimActions,
) {
    top200ClaimText(claim.titleId, claim)?.let {
        Text(
            it,
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(KitSpace.m))
    }
    top200ClaimText(claim.bodyId, claim)?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
    }
    if (claim.showsProgress && 0 < claim.chosen) {
        Spacer(modifier = Modifier.height(KitSpace.m))
        LinearProgressIndicator(
            progress = { claim.ready.toFloat() / claim.chosen },
            modifier = Modifier.fillMaxWidth().height(KitSpace.track),
            color = BlueMedium,
            trackColor = FaintMark,
        )
    }
    top200ClaimText(claim.detailId, claim)?.let {
        Spacer(modifier = Modifier.height(KitSpace.m))
        Text(it, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
    }
    if (claim.walletCommand.isNotEmpty()) {
        Spacer(modifier = Modifier.height(KitSpace.l))
        Top200CodeText(claim.walletCommand)
    }
    if (claim.addressText.isNotEmpty()) {
        Spacer(modifier = Modifier.height(KitSpace.l))
        Top200CodeText(claim.addressText)
        Spacer(modifier = Modifier.height(KitSpace.s))
        URButton(
            onClick = actions.copyAddress,
            style = ButtonStyle.SECONDARY,
        ) { buttonTextStyle ->
            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(KitSpace.s))
            Text(stringResource(id = R.string.top200_copy_address), style = buttonTextStyle)
        }
    }
    if (claim.guideUrl.isNotEmpty()) {
        Spacer(modifier = Modifier.height(KitSpace.m))
        URLinkText(text = stringResource(id = R.string.learn_more), url = claim.guideUrl)
    }
    if (0 < claim.stillToUpdate) {
        Spacer(modifier = Modifier.height(KitSpace.m))
        Text(
            snapshotText(SnapshotWords.Counted(R.plurals.top200_claim_still_to_update, claim.stillToUpdate)),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
    }
    top200ClaimText(claim.warningId, claim)?.let {
        Spacer(modifier = Modifier.height(KitSpace.l))
        BittensorKeyNotice(icon = Icons.Filled.Warning, tint = Amber) {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
    }

    val label = top200ClaimText(claim.actionLabelId, claim) ?: return
    val onAction = when (claim.action) {
        Sdk.SnFleetClaimActionTap -> actions.tap
        Sdk.SnFleetClaimActionSetUpPayouts -> actions.setUpPayouts
        Sdk.SnFleetClaimActionSeeBoard -> actions.seeBoard
        Sdk.SnFleetClaimActionSignInWallet -> actions.signInWallet
        Sdk.SnFleetClaimActionCopyCommand -> actions.copyCommand
        else -> return
    }
    Spacer(modifier = Modifier.height(KitSpace.xl))
    URButton(
        onClick = onAction,
        enabled = claim.actionEnabled,
        isProcessing = claim.busy,
        modifier = Modifier.testTag(TOP200_CLAIM_ACTION_TAG),
    ) { buttonTextStyle ->
        if (claim.action == Sdk.SnFleetClaimActionCopyCommand) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(KitSpace.s))
        }
        Text(label, style = buttonTextStyle)
    }
}

/** An address or a command: monospace, whole, and selectable. */
@Composable
private fun Top200CodeText(text: String) {
    SelectionContainer {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = KitType.code.fontFamily),
            color = TextPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .background(MainTintedBackgroundBase, KitShape.small)
                .padding(KitSpace.m)
        )
    }
}

/** This device's own place in the spot, and its way out or back in. */
@Composable
private fun Top200DeviceRow(
    text: String,
    claim: Top200ClaimUi,
    onLeave: () -> Unit,
    onRejoin: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MainTintedBackgroundBase, KitShape.group)
            .padding(start = KitSpace.l, top = KitSpace.l, end = KitSpace.l, bottom = KitSpace.s)
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Spacer(modifier = Modifier.height(KitSpace.s))
        val label = top200ClaimText(claim.deviceActionLabelId, claim)
        val onAction = when (claim.deviceAction) {
            Sdk.SnFleetClaimDeviceActionLeave -> onLeave
            Sdk.SnFleetClaimDeviceActionRejoin -> onRejoin
            else -> null
        }
        if (label != null && onAction != null) {
            URTextButton(
                onClick = onAction,
                enabled = !claim.deviceBusy,
                modifier = Modifier
                    .heightIn(min = KitSpace.target)
                    .testTag(TOP200_CLAIM_DEVICE_ACTION_TAG),
            ) {
                Text(label)
            }
        }
    }
}

/** Taking this device out is asked first: what it does, and from when. */
@Composable
private fun Top200LeaveDialog(
    visible: Boolean,
    dateMillis: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dateText = rememberTop200DateText()
    URDialog(
        visible = visible,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(id = R.string.top200_claim_leave_title),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                stringResource(id = R.string.top200_claim_leave_body, dateText(dateMillis)),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(KitSpace.l))
            URButton(
                onClick = onConfirm,
                style = ButtonStyle.DESTRUCTIVE,
                modifier = Modifier.testTag(TOP200_CLAIM_LEAVE_CONFIRM_TAG),
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.top200_claim_leave_confirm), style = buttonTextStyle)
            }
            Spacer(modifier = Modifier.height(KitSpace.s))
            URButton(
                onClick = onDismiss,
                style = ButtonStyle.SECONDARY,
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.cancel), style = buttonTextStyle)
            }
        }
    }
}

/** A title, a paragraph and the button, until the first answer. */
@Composable
private fun Top200ClaimSkeleton() {
    val body = MaterialTheme.typography.bodyMedium
    SkeletonGroup(modifier = Modifier.fillMaxWidth()) {
        SkeletonText(sample = "Claim your spot", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(KitSpace.m))
        repeat(3) {
            SkeletonLine(height = 12.dp)
            Spacer(modifier = Modifier.height(KitSpace.s))
        }
        SkeletonText(sample = "The rest keep earning there.", style = body)
        Spacer(modifier = Modifier.height(KitSpace.xl))
        SkeletonLine(height = 48.dp, cornerRadius = 12.dp)
    }
}

@Preview
@Composable
private fun Top200ClaimContentPreview() {
    URNetworkTheme {
        Top200ClaimContent(
            claim = Top200ClaimUi(
                loaded = true,
                titleId = "claim_your_spot",
                bodyId = "top200_claim_ready_body",
                detailId = "top200_claim_ready_cost",
                warningId = "leaderboard_protocol_claim_warning",
                action = Sdk.SnFleetClaimActionTap,
                actionLabelId = "claim_your_spot",
                actionEnabled = true,
                deviceTextId = "top200_claim_device_in",
                deviceAction = Sdk.SnFleetClaimDeviceActionLeave,
                deviceActionLabelId = "top200_claim_leave",
                fundsDisclaimer = Sdk.BittensorFundsDisclaimerFundsOnly,
            ),
            actions = Top200ClaimActions(),
            onBack = {},
        )
    }
}
