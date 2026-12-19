package com.bringyour.network.ui.account.bridge

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog

@Composable
internal fun BridgeSignInDialog(page: BridgeSignInPage, close: () -> Unit) {
    val shown = page.shown
    val review = page.review
    FoldSafeBasicAlertDialog(onDismissRequest = { if (review != null) page.cancel() else close() }) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
            key(page, shown, review) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(16.dp).semantics { isSensitiveData = true },
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.bridge_visitor_sign_in), style = MaterialTheme.typography.titleLarge)
                    val row = page.target.entry
                    val name = row.address.ifBlank { row.name + ":" + row.port }
                    Text(name, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr))
                    when {
                        page.saving -> CircularProgressIndicator()
                        review != null -> BridgeSignInReview(review, page)
                        else -> {
                            page.result?.let { result ->
                                Text(stringResource(when (result) {
                                    BridgeSignInResult.Failed, BridgeSignInResult.Lost -> R.string.connected_apps_unconfirmed
                                    BridgeSignInResult.NotPublisher -> R.string.bridge_visitor_publisher
                                    BridgeSignInResult.NotWriter -> R.string.bridge_visitor_writer
                                    BridgeSignInResult.GrantNeeded -> R.string.bridge_visitor_grant
                                    BridgeSignInResult.ChargesPending -> R.string.bridge_visitor_pending
                                    is BridgeSignInResult.Pending -> R.string.waiting_for_approval
                                    BridgeSignInResult.Saved -> R.string.bridge_visitor_saved
                                }))
                                if (result is BridgeSignInResult.Pending) {
                                    Text(stringResource(R.string.bridge_visitor_approval_command, result.approvalId))
                                }
                            }
                            if (shown != null) BridgeSignInForm(shown, page)
                            else if (page.result == null) CircularProgressIndicator()
                        }
                    }
                    if (review == null) {
                        TextButton(onClick = close) { Text(stringResource(R.string.close)) }
                    }
                }
            }
        }
    }
}

private fun optionText(mode: String): Int = when (mode) {
    "members" -> R.string.bridge_visitor_members
    "members-device" -> R.string.bridge_visitor_device
    "accounts" -> R.string.bridge_visitor_accounts
    "invited" -> R.string.bridge_visitor_invited
    "link" -> R.string.bridge_visitor_link
    "public" -> R.string.bridge_visitor_public
    "off" -> R.string.off
    "ask" -> R.string.bridge_visitor_ask
    "required" -> R.string.bridge_visitor_required
    "optional" -> R.string.bridge_visitor_optional
    else -> error("Unknown sign-in setting")
}

@Composable
private fun SignInOptions(options: Set<String>, chosen: String, choose: (String) -> Unit) {
    options.forEach { mode ->
        Row(
            Modifier.fillMaxWidth().selectable(chosen == mode, role = Role.RadioButton) { choose(mode) }.padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RadioButton(selected = mode == chosen, onClick = null)
            Text(stringResource(optionText(mode)))
        }
    }
}

@Composable
private fun BridgeSignInForm(shown: BridgeSignInState, page: BridgeSignInPage) {
    val endpoint = shown.endpoint
    if (endpoint.mayPublish(System.currentTimeMillis())) {
        var enabled by remember { mutableStateOf(endpoint.audience in bridgeSignInAudiences) }
        var audience by remember { mutableStateOf(endpoint.audience) }
        var pays by remember { mutableStateOf(endpoint.pays) }
        Row(
            Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) { on ->
                enabled = on
                // Turning off requires a fresh choice between a signed link and public access.
                audience = if (on) endpoint.audience.takeIf { it in bridgeSignInAudiences } ?: "members" else ""
                pays = "off"
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.bridge_visitor_sign_in), Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = null)
        }
        SignInOptions(if (enabled) bridgeSignInAudiences else bridgeAnonymousAudiences, audience) { audience = it }
        if (enabled) {
            Text(stringResource(R.string.bridge_visitor_pays))
            SignInOptions(bridgeVisitPayments, pays) { pays = it }
        }
        Button(onClick = { page.preview(BridgeSignInRequest.signIn(shown, audience, pays)) }, enabled = audience.isNotBlank()) {
            Text(stringResource(R.string.other_device_review))
        }
    } else {
        Text(stringResource(if (endpoint.published) R.string.bridge_publish_unavailable else R.string.bridge_visitor_publisher))
        if (endpoint.granted && endpoint.agreed && endpoint.audience in bridgeSignInAudiences + bridgeAnonymousAudiences) {
            Text(stringResource(optionText(endpoint.audience)))
            Text(stringResource(R.string.bridge_visitor_pays) + " · " + stringResource(optionText(endpoint.pays)))
        }
    }

    HorizontalDivider()
    if (!shown.writer) Text(stringResource(R.string.bridge_visitor_writer))
    Text(stringResource(R.string.bridge_visitor_routes), style = MaterialTheme.typography.titleMedium)
    var routes by remember { mutableStateOf(endpoint.routes) }
    routes.forEachIndexed { index, item ->
        Text(item.prefix)
        if (shown.writer) {
            SignInOptions(bridgeSignInModes, item.mode) { mode ->
                routes = routes.toMutableList().apply { set(index, item.copy(mode = mode)) }
            }
            if (item.prefix != "/") {
                TextButton(onClick = { routes = routes - item }) { Text(stringResource(R.string.remove)) }
            }
        } else {
            Text(stringResource(optionText(item.mode)))
        }
    }
    if (shown.writer) {
        var path by remember { mutableStateOf("") }
        OutlinedTextField(value = path, onValueChange = { path = it }, singleLine = true, label = { Text("/…") })
        Button(enabled = path.startsWith("/") && routes.none { it.prefix == path }, onClick = {
            routes = routes + BridgeSignInRoute(path, "required")
            path = ""
        }) { Text(stringResource(R.string.add)) }
        Button(enabled = routes != endpoint.routes && path.isEmpty(), onClick = { page.preview(BridgeSignInRequest.routes(shown, routes)) }) {
            Text(stringResource(R.string.other_device_review))
        }
    }

    HorizontalDivider()
    Text(stringResource(R.string.bridge_visitor_invitations), style = MaterialTheme.typography.titleMedium)
    if (shown.writer) {
        var emails by remember { mutableStateOf(endpoint.invites.joinToString("\n")) }
        OutlinedTextField(value = emails, onValueChange = { emails = it }, label = { Text(stringResource(R.string.bridge_visitor_invitations)) })
        val list = emails.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val request = BridgeSignInRequest.invites(shown, list)
        Button(enabled = list != endpoint.invites && request.allowed(System.currentTimeMillis()), onClick = { page.preview(request) }) {
            Text(stringResource(R.string.other_device_review))
        }
    } else {
        endpoint.invites.forEach { Text(it) }
    }
    HorizontalDivider()
    Text(stringResource(R.string.bridge_visitor_token))
    val context = LocalContext.current
    var unavailable by remember { mutableStateOf(false) }
    if (unavailable) Text(stringResource(R.string.something_went_wrong))
    TextButton(onClick = {
        unavailable = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(VISITOR_CLAIMS))) }.isFailure
    }) { Text(stringResource(R.string.learn_more)) }
}

@Composable
private fun BridgeSignInReview(review: BridgeSignInRequest, page: BridgeSignInPage) {
    Text(stringResource(R.string.other_device_review), style = MaterialTheme.typography.titleMedium)
    when (review.part) {
        BridgeSignInPart.SIGN_IN -> {
            Text(stringResource(optionText(review.audience)))
            Text(stringResource(R.string.bridge_visitor_pays) + " · " + stringResource(optionText(review.pays)))
            if (review.cutover) Text(stringResource(R.string.bridge_visitor_cutover))
            if (review.audience in bridgeSignInAudiences) {
                review.shown.endpoint.routes.forEach { Text(it.prefix + " · " + stringResource(optionText(it.mode))) }
            }
            if (review.audience == "invited") review.shown.endpoint.invites.forEach { Text(it) }
        }
        BridgeSignInPart.ROUTES -> {
            Text(stringResource(R.string.bridge_visitor_routes))
            review.routes.forEach { Text(it.prefix + " · " + stringResource(optionText(it.mode))) }
        }
        BridgeSignInPart.INVITES -> {
            Text(stringResource(R.string.bridge_visitor_invitations) + " · " + review.invites.size)
            review.invites.forEach { Text(it) }
        }
    }
    Button(onClick = { page.confirm(review) }) { Text(stringResource(R.string.save)) }
    TextButton(onClick = page::cancel) { Text(stringResource(R.string.cancel)) }
}
