package com.bringyour.network.ui.wallet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.ui.components.SkeletonGroup
import com.bringyour.network.ui.components.SkeletonText
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.kit.kitIconColors

/*
 * Earnings › Convert to TAO (apple/BTEASY.md, Convert): SN25α on the payout
 * key of this device becomes TAO on the same key. One screen for every state,
 * drawn from the sdk's snapshot, with one confirm. The confirm works only
 * while the numbers are about the amount in the field.
 */

const val BITTENSOR_CONVERT_AMOUNT_TAG = "bittensor-convert-amount"
const val BITTENSOR_CONVERT_ACTION_TAG = "bittensor-convert-action"

/** What the screen can do beside showing the snapshot. */
data class BittensorConvertActions(
    val setAmount: (String) -> Unit = {},
    val useMax: () -> Unit = {},
    val confirm: () -> Unit = {},
    val startOver: () -> Unit = {},
    val retry: () -> Unit = {},
)

/** The words for one of the convert screen's text ids, null to draw nothing. */
@Composable
private fun bittensorConvertText(id: String, convert: BittensorConvertUi): String? =
    bittensorConvertWords(id, convert)?.let { snapshotText(it) }

@Composable
fun BittensorConvertScreen(
    onBack: () -> Unit,
    convertViewModel: BittensorConvertViewModel = hiltViewModel(),
) {
    val convert by convertViewModel.convert.collectAsState()

    // back from another app: a conversion on its way may have landed
    LifecycleStartEffect(convertViewModel) {
        convertViewModel.checkNow()
        onStopOrDispose {}
    }

    BittensorConvertContent(
        convert = convert,
        field = convertViewModel.amountField,
        actions = BittensorConvertActions(
            setAmount = convertViewModel::setAmount,
            useMax = convertViewModel::useMax,
            confirm = convertViewModel::confirm,
            startOver = convertViewModel::startOver,
            retry = convertViewModel::checkNow,
        ),
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BittensorConvertContent(
    convert: BittensorConvertUi,
    field: BittensorConvertField,
    actions: BittensorConvertActions,
    onBack: () -> Unit,
) {
    val onForm = convert.screen == Sdk.BittensorConvertScreenForm || convert.screen == Sdk.BittensorConvertScreenLoading

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.bittensor_convert_action),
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
                .imePadding()
                .verticalScroll(rememberScrollState())
                .tabletReadableColumn()
                .padding(KitSpace.l)
        ) {
            bittensorConvertText(convert.titleId, convert)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(modifier = Modifier.height(KitSpace.m))
            }
            bittensorConvertText(convert.bodyId, convert)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            }

            if (onForm) {
                Spacer(modifier = Modifier.height(KitSpace.l))
                BittensorConvertForm(convert = convert, field = field, actions = actions)
            } else {
                // why nothing was converted, or can't be now, in the body's place
                bittensorConvertText(convert.errorId.takeIf { it != convert.bodyId }.orEmpty(), convert)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                }
            }

            if (convert.screen == Sdk.BittensorConvertScreenSending || convert.screen == Sdk.BittensorConvertScreenWaiting) {
                Spacer(modifier = Modifier.height(KitSpace.l))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(KitSpace.track),
                    color = BlueMedium,
                    trackColor = FaintMark,
                )
            }

            BittensorConvertButton(convert = convert, field = field, actions = actions, onDone = onBack)

            Spacer(modifier = Modifier.height(KitSpace.xl))
            BittensorFundsDisclaimerText(disclaimer = convert.fundsDisclaimer, boxed = true)
            Spacer(modifier = Modifier.height(KitSpace.l))
        }
    }
}

/** What is on the key, the amount, and what it would become. */
@Composable
private fun BittensorConvertForm(
    convert: BittensorConvertUi,
    field: BittensorConvertField,
    actions: BittensorConvertActions,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MainTintedBackgroundBase, KitShape.group)
            .padding(KitSpace.l)
    ) {
        BittensorConvertRow(
            label = stringResource(id = R.string.bittensor_convert_balance),
            values = listOf(convert.balanceText, convert.taoBalanceText),
            loading = true,
        )
    }

    Spacer(modifier = Modifier.height(KitSpace.l))

    val error = bittensorConvertText(convert.errorId, convert)
    // the cursor stays where the user put it; text the sdk set ends with it
    var typed by remember { mutableStateOf(TextFieldValue()) }
    val value = if (typed.text == field.text) typed else TextFieldValue(field.text, TextRange(field.text.length))
    URTextInput(
        value = value,
        onValueChange = {
            val changed = it.text != field.text
            typed = it
            if (changed) {
                actions.setAmount(it.text)
            }
        },
        label = stringResource(id = R.string.amount),
        placeholder = "0",
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
        isValid = error == null,
        enabled = convert.canEdit,
        modifier = Modifier.testTag(BITTENSOR_CONVERT_AMOUNT_TAG),
    )
    URInlineErrorText(message = error)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        URTextButton(
            onClick = actions.useMax,
            enabled = convert.canUseMax,
            modifier = Modifier.heightIn(min = KitSpace.target),
        ) {
            Text(stringResource(id = R.string.bittensor_convert_max))
        }
        if (convert.maxText.isNotEmpty()) {
            Spacer(modifier = Modifier.width(KitSpace.xs))
            Text(convert.maxText, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
    }

    Spacer(modifier = Modifier.height(KitSpace.s))

    BittensorConvertRow(
        label = stringResource(id = R.string.bittensor_convert_receive),
        values = listOf(convert.receiveText),
        loading = convert.estimating,
    )
    BittensorConvertRow(
        label = stringResource(id = R.string.bittensor_convert_minimum),
        values = listOf(convert.minimumText),
        loading = convert.estimating,
    )
    BittensorConvertRow(
        label = stringResource(id = R.string.bittensor_convert_fee),
        values = listOf(convert.feeText),
        loading = convert.estimating,
    )
    BittensorConvertRow(
        label = stringResource(id = R.string.bittensor_convert_price),
        values = listOf(convert.priceText),
        loading = convert.estimating,
    )
    for (id in listOf(convert.feeNoteId, convert.remainderNoteId)) {
        bittensorConvertText(id, convert)?.let {
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
    }
}

/** A label and its amounts, a line each. An amount not known yet is a skeleton while [loading]; a row with none is not drawn. */
@Composable
private fun BittensorConvertRow(
    label: String,
    values: List<String>,
    loading: Boolean,
) {
    if (!loading && values.all { it.isEmpty() }) {
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = KitSpace.xs)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(KitSpace.l))
        Column(horizontalAlignment = Alignment.End) {
            for (value in values) {
                if (value.isNotEmpty()) {
                    Text(value, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                } else if (loading) {
                    SkeletonGroup {
                        SkeletonText(sample = "0.004211 TAO", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** The state's one button. */
@Composable
private fun BittensorConvertButton(
    convert: BittensorConvertUi,
    field: BittensorConvertField,
    actions: BittensorConvertActions,
    onDone: () -> Unit,
) {
    val label = bittensorConvertText(convert.actionLabelId, convert) ?: return
    val confirms = convert.action == Sdk.BittensorConvertActionConfirm
    val onAction = when (convert.action) {
        Sdk.BittensorConvertActionConfirm -> actions.confirm
        Sdk.BittensorConvertActionStartOver -> actions.startOver
        Sdk.BittensorConvertActionRetry -> actions.retry
        Sdk.BittensorConvertActionDone -> onDone
        else -> return
    }
    Spacer(modifier = Modifier.height(KitSpace.xl))
    URButton(
        onClick = onAction,
        // an estimate of an earlier amount is never confirmed
        enabled = convert.actionEnabled && (!confirms || field.matches(convert)),
        isProcessing = convert.busy,
        modifier = Modifier.testTag(BITTENSOR_CONVERT_ACTION_TAG),
    ) { buttonTextStyle ->
        Text(label, style = buttonTextStyle)
    }
}

@Preview
@Composable
private fun BittensorConvertContentPreview() {
    URNetworkTheme {
        BittensorConvertContent(
            convert = BittensorConvertUi(
                screen = Sdk.BittensorConvertScreenForm,
                amountText = "2",
                canEdit = true,
                canUseMax = true,
                balanceText = "12.5 SN25α",
                taoBalanceText = "0 TAO",
                maxText = "12.26 SN25α",
                priceText = "0.002784 TAO",
                receiveText = "0.005566 TAO",
                minimumText = "0.005454 TAO",
                feeText = "0.24 SN25α",
                feeNoteId = "bittensor_convert_fee_in_alpha",
                actionEnabled = true,
                fundsDisclaimer = Sdk.BittensorFundsDisclaimerFundsOnly,
            ),
            field = BittensorConvertField(text = "2"),
            actions = BittensorConvertActions(),
            onBack = {},
        )
    }
}
