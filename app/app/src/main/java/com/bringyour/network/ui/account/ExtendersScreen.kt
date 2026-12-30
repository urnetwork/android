package com.bringyour.network.ui.account

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.expandableRow
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.components.LocalWindowLayout

/**
 * The Extenders section of the account screen (EXTENDER.md K6): the three
 * settings of this network space, its bootstrap DNS-over-HTTPS servers, the
 * legacy private extender behind the advanced expander, the share and import
 * actions of K7, and the reset of E7 behind a confirmation.
 *
 * An empty field means the derived default, which the box shows as its
 * placeholder — clearing a box is how a user goes back to the default.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtendersScreen(
    navController: NavController,
    viewModel: ExtendersViewModel = hiltViewModel(),
    controlDohViewModel: ControlDohSettingsViewModel = hiltViewModel(),
) {

    val context = LocalContext.current
    val settings = viewModel.settings
    val privateExtender = viewModel.privateExtender
    val changing = viewModel.changing
    // one change of the space at a time: an extender change or a save of the
    // bootstrap DoH servers holds the other's buttons
    val changeOffered = changing == null && !controlDohViewModel.saving

    // the outcome of a change, which the user hears of also when it ends after
    // the screen has gone
    val tell = { made: Boolean, done: Int ->
        Toast.makeText(
            context.applicationContext,
            if (made) done else R.string.something_went_wrong,
            Toast.LENGTH_SHORT
        ).show()
    }

    // each time the screen shows: an import with settings, on the import
    // screen, may have replaced the space's bootstrap DoH servers. One that
    // still runs then replaces them at its end.
    val importing = changing == ExtenderChange.IMPORT
    LaunchedEffect(importing) {
        if (!importing) {
            controlDohViewModel.load()
        }
    }

    var dnsName by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var gossipUrl by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var hosts by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var privateIp by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var privateSecret by remember { mutableStateOf(TextFieldValue()) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }

    // the boxes as the space holds them
    val fillSettings = { next: ExtenderSettingsUi ->
        dnsName = TextFieldValue(next.dnsNameField)
        gossipUrl = TextFieldValue(next.gossipUrlField)
        hosts = TextFieldValue(extenderHostsText(next.hosts))
    }
    val fillPrivateExtender = { next: ExtenderPrivateUi ->
        privateIp = TextFieldValue(next.ip)
        privateSecret = TextFieldValue(next.secret)
    }

    // the form follows the sdk's settings as they load and as an import
    // replaces them
    LaunchedEffect(settings) {
        settings?.let(fillSettings)
    }

    LaunchedEffect(privateExtender) {
        fillPrivateExtender(privateExtender)
    }

    // each time the screen shows: an import on the import screen goes through
    // that screen's own view model, so every field is read again rather than
    // kept from when this screen opened, and again when a change ends
    LaunchedEffect(changing) {
        if (changing == null) {
            viewModel.reload()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.extenders),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }, colors = kitIconColors()) {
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

        Column(
            modifier = Modifier
                .padding(innerPadding)
                .tabletReadableColumn()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(PaddingValues(horizontal = KitSpace.l)),
        ) {

            Text(
                stringResource(id = R.string.extender_settings),
                style = KitType.body,
            )

            Spacer(modifier = Modifier.height(KitSpace.l))

            ExtenderSettingField(
                label = stringResource(id = R.string.extender_dns_name),
                value = dnsName,
                onValueChange = { dnsName = it },
                defaultValue = settings?.dnsNamePlaceholder ?: "",
                enabled = viewModel.editable && changing == null,
            )

            Spacer(modifier = Modifier.height(KitSpace.l))

            ExtenderSettingField(
                label = stringResource(id = R.string.gossip_url),
                value = gossipUrl,
                onValueChange = { gossipUrl = it },
                defaultValue = settings?.gossipUrlPlaceholder ?: "",
                enabled = viewModel.editable && changing == null,
            )

            Spacer(modifier = Modifier.height(KitSpace.l))

            ExtenderSettingField(
                label = stringResource(id = R.string.extender_hosts),
                value = hosts,
                onValueChange = { hosts = it },
                defaultValue = "",
                supportingText = stringResource(id = R.string.extender_hosts_hint),
                enabled = viewModel.editable && changing == null,
                maxLines = 5,
            )

            Spacer(modifier = Modifier.height(KitSpace.xl))

            URButton(
                onClick = {
                    viewModel.saveSettings(
                        dnsName = dnsName.text,
                        gossipUrl = gossipUrl.text,
                        hosts = extenderHostsFromText(hosts.text),
                    ) { saved ->
                        tell(saved, R.string.extender_settings_saved)
                    }
                },
                enabled = viewModel.editable && changeOffered,
                isProcessing = changing == ExtenderChange.SETTINGS,
            ) { style ->
                Text(stringResource(id = R.string.save), style = style)
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            /**
             * The servers the space resolves its own names through ahead of
             * the default DoH servers. They save on their own, and are off
             * whenever the settings above are (no device to edit).
             */
            ControlDohSettingsBlock(
                viewModel = controlDohViewModel,
                enabled = viewModel.editable && controlDohViewModel.editable && changing == null,
            )

            Spacer(modifier = Modifier.height(KitSpace.xl))

            /**
             * Advanced: the legacy single private extender with its secret,
             * which overrides every discovered extender while it is set.
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { advancedExpanded = !advancedExpanded }
                    .expandableRow(expanded = advancedExpanded) { advancedExpanded = !advancedExpanded }
                    .padding(vertical = KitSpace.m),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(id = R.string.advanced))
                Icon(
                    if (advancedExpanded) {
                        Icons.Filled.KeyboardArrowUp
                    } else {
                        Icons.Filled.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = TextFaint,
                )
            }

            if (advancedExpanded) {

                Text(
                    stringResource(id = R.string.private_extender),
                    style = KitType.detail,
                )

                Spacer(modifier = Modifier.height(KitSpace.xs))

                Text(
                    stringResource(id = R.string.private_extender_hint),
                    style = KitType.caption,
                    color = TextFaint,
                )

                Spacer(modifier = Modifier.height(KitSpace.l))

                ExtenderSettingField(
                    label = stringResource(id = R.string.private_extender_ip),
                    value = privateIp,
                    onValueChange = { privateIp = it },
                    defaultValue = "",
                    enabled = changing == null,
                )

                Spacer(modifier = Modifier.height(KitSpace.l))

                ExtenderSettingField(
                    label = stringResource(id = R.string.private_extender_secret),
                    value = privateSecret,
                    onValueChange = { privateSecret = it },
                    defaultValue = "",
                    enabled = changing == null,
                )

                Spacer(modifier = Modifier.height(KitSpace.xl))

                URButton(
                    onClick = {
                        viewModel.savePrivateExtender(
                            ip = privateIp.text,
                            secret = privateSecret.text,
                        ) { saved ->
                            tell(saved, R.string.extender_settings_saved)
                        }
                    },
                    enabled = changeOffered,
                    isProcessing = changing == ExtenderChange.PRIVATE_EXTENDER,
                ) { style ->
                    Text(stringResource(id = R.string.save), style = style)
                }

                Spacer(modifier = Modifier.height(KitSpace.xl))
            }

            HorizontalDivider()

            ExtenderActionRow(
                text = stringResource(id = R.string.share_extenders),
                onClick = { navController.navigate(Route.ShareExtenders) },
            )

            HorizontalDivider()

            ExtenderActionRow(
                text = stringResource(id = R.string.import_extenders),
                onClick = { navController.navigate(Route.ImportExtenders) },
                enabled = changeOffered,
                processing = changing == ExtenderChange.IMPORT,
            )

            HorizontalDivider()

            /**
             * Back to a fresh install's extenders (E7): what a user added is
             * removed and what was learned is cleared, so it asks first.
             */
            ExtenderActionRow(
                text = stringResource(id = R.string.reset_extenders),
                onClick = { showResetDialog = true },
                enabled = viewModel.editable && changeOffered,
                processing = changing == ExtenderChange.RESET,
            )

            HorizontalDivider()

            Spacer(modifier = Modifier.height(KitSpace.xl))
        }
    }

    if (showResetDialog) {
        ResetExtendersDialog(
            onDismiss = { showResetDialog = false },
            onConfirm = {
                showResetDialog = false
                viewModel.resetExtenders { reset ->
                    if (reset) {
                        // every box shows what the reset left, an unsaved edit
                        // too, even when the settings read the same as before
                        viewModel.settings?.let(fillSettings)
                        fillPrivateExtender(viewModel.privateExtender)
                    }
                    tell(reset, R.string.extenders_reset_done)
                }
            },
        )
    }
}

/**
 * The confirmation of the reset (E7): it says what goes, and the reset runs
 * only from its warning button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResetExtendersDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    FoldSafeBasicAlertDialog(
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.padding(KitSpace.dialog(LocalWindowLayout.current.widthDp))) {

            Text(
                stringResource(id = R.string.reset_extenders),
                style = MaterialTheme.typography.headlineSmall
            )

            Spacer(modifier = Modifier.height(KitSpace.s))

            Text(
                stringResource(id = R.string.reset_extenders_confirm),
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
                    modifier = Modifier.weight(1f)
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
                        stringResource(id = R.string.reset_extenders),
                        style = buttonTextStyle
                    )
                }
            }
        }
    }
}

/**
 * One settings field. The derived default is the placeholder, so an empty box
 * reads as "the default is in force" rather than as a missing value.
 */
@Composable
private fun ExtenderSettingField(
    label: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    defaultValue: String,
    supportingText: String? = null,
    enabled: Boolean = true,
    maxLines: Int = 1,
) {
    URTextInput(
        value = value,
        onValueChange = onValueChange,
        label = label,
        placeholder = if (defaultValue.isNotEmpty()) {
            stringResource(id = R.string.extender_default_value, defaultValue)
        } else {
            ""
        },
        supportingText = supportingText,
        enabled = enabled,
        maxLines = maxLines,
    )
}

/**
 * One action of the section. While it is processing the row takes no taps and
 * shows the progress in place of its arrow.
 */
@Composable
private fun ExtenderActionRow(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    processing: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled && !processing, onClick = onClick)
            .padding(vertical = KitSpace.l),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = if (enabled && !processing) Color.Unspecified else FaintMark,
        )
        Spacer(modifier = Modifier.width(KitSpace.l))
        if (processing) {
            CircularProgressIndicator(
                // the arrow's size, so the row keeps its height
                modifier = Modifier.size(24.dp),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = TextMuted,
            )
        } else {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TextFaint,
            )
        }
    }
}
