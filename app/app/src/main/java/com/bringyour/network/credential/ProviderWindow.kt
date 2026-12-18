package com.bringyour.network.credential

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.autofill.AutofillAppLink
import com.bringyour.network.autofill.AutofillAppLinksFetcher
import com.bringyour.network.autofill.AutofillFill
import com.bringyour.network.autofill.AutofillRequester
import com.bringyour.network.autofill.AutofillSettings
import com.bringyour.network.autofill.autofillHostOf
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarFillWindow
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.ui.burner.tools.BurnerSetupActivity
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarComponentsListener
import com.bringyour.sdk.SidecarMailBook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** No SDK call can be dispatched on a retired handle or deliver after retirement. */
private class SdkProviderBook(
    private val book: SidecarMailBook,
    private val window: SidecarFillWindow,
) : ProviderBook {
    private inline fun read(block: () -> String): String {
        check(window.isCurrent())
        return block().also { check(window.isCurrent()) }
    }

    override fun answer(create: Boolean, request: String): String = read {
        if (create) book.createPasskey(request) else book.getPasskeyAssertion(request)
    }

    override fun fillLogins(request: String) = read { book.fillLogins(request) }
    override fun fillCredential(request: String) = read { book.fillCredential(request) }
    override fun categories(request: String) = read { book.fillCategories(request) }
    override fun createCategory(request: String) = read { book.createCategory(request) }
    override fun generatePassword(request: String) = read { book.generatePassword(request) }
    override fun putEntry(request: String) = read { book.putEntry(request) }
}

/** Watch attachment only while the cold window is waiting for its scoped book. */
private suspend fun attachedBook(sidecar: Sidecar): SidecarMailBook = callbackFlow<SidecarMailBook> {
    val subscriptions = SidecarSubs()
    fun changed() {
        runCatching { sidecar.mail?.book() }.getOrNull()?.let { trySend(it) }
    }
    subscriptions.add { sidecar.addComponentsListener(SidecarComponentsListener { changed() }) }
    changed()
    awaitClose { subscriptions.close() }
}.first()

/** Busy, choosing and explicit confirmation are separate so a tap never writes an address by accident. */
private sealed interface ProviderPage {
    data object Opening : ProviderPage
    class NativeSite(val caller: String, val choose: (String) -> Unit) : ProviderPage
    class Choices(
        val site: String,
        val passkey: PasskeyRequest?,
        val rows: List<ProviderChoice>,
        val choose: (ProviderChoice) -> Unit,
    ) : ProviderPage
    class Elsewhere(val receiver: String) : ProviderPage
    data object Failed : ProviderPage
}

/**
 * Used after the private authentication activity has independently verified
 * the request. A native sign-up asks for the site's host and verifies the
 * app's Digital Asset Links before reading anything from the book.
 */
internal fun ComponentActivity.showProvider(
    host: SdkSidecarHost,
    generation: String,
    settings: AutofillSettings,
    browserSite: String?,
    requester: AutofillRequester?,
    passkey: PasskeyRequest?,
    verifyPerson: suspend () -> Boolean = { false },
    onPassword: (AutofillFill) -> Unit = {},
    onPasskey: (String) -> Unit = {},
) {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    setContent {
        var page by remember { mutableStateOf<ProviderPage>(ProviderPage.Opening) }
        var active by remember { mutableStateOf<SidecarFillWindow?>(null) }
        DisposableEffect(Unit) {
            onDispose { active?.close() }
        }
        URNetworkTheme {
            ProviderSheet(
                page = page,
                onCancel = {
                    active?.close()
                    finish()
                },
                onSetup = { pair ->
                    active?.close()
                    if (pair) BurnerSetupActivity.openPair(this) else BurnerSetupActivity.openIndexer(this)
                    finish()
                },
            )
        }
        LaunchedEffect(Unit) {
            val grant = host.beginFill(settings.fillWindowMillis, generation) ?: run {
                page = ProviderPage.Failed
                return@LaunchedEffect
            }
            active = grant
            val expiry = launch {
                grant.state.first { it == SidecarFillWindow.State.Ended }
                finish()
            }
            try {
                val site = browserSite ?: run {
                    val chosen = CompletableDeferred<String>()
                    page = ProviderPage.NativeSite(requireNotNull(requester).packageName) { chosen.complete(it) }
                    chosen.await()
                }
                page = ProviderPage.Opening
                val linked = if (requester == null) {
                    false
                } else {
                    withTimeout(settings.appCheckWaitMillis) {
                        val answer = CompletableDeferred<AutofillAppLink>()
                        val links = AutofillAppLinksFetcher(settings, runFetch = { block -> launch(Dispatchers.IO) { block() } })
                        links.check(site, requester) { answer.complete(it) }
                        check(answer.await() == AutofillAppLink.LINKED)
                        true
                    }
                }
                val account = withTimeout(settings.sidecarWaitMillis) {
                    val state = grant.state.first { it != SidecarFillWindow.State.Waiting }
                    check(state is SidecarFillWindow.State.Ready)
                    if (!state.cold) {
                        host.state.first { it == SidecarHostState.Online || it is SidecarHostState.Offline }
                    }
                    val book = withContext(Dispatchers.IO) { attachedBook(state.sidecar) }
                    ProviderAccount(site, passkey, settings, SdkProviderBook(book, grant))
                }
                val choices = withTimeout(settings.readWaitMillis) { withContext(Dispatchers.IO) { account.choices() } }
                if (choices is ProviderChoices.Elsewhere) {
                    page = ProviderPage.Elsewhere(choices.receiver)
                    return@LaunchedEffect
                }
                check(choices is ProviderChoices.ListOf)
                val chosen = CompletableDeferred<ProviderChoice>()
                page = ProviderPage.Choices(site, passkey, choices.choices) { chosen.complete(it) }
                val choice = chosen.await()
                page = ProviderPage.Opening
                check(grant.isCurrent() && !isFinishing && !isDestroyed)
                if (passkey != null) {
                    val verified = verifyPerson()
                    check(verified && grant.isCurrent() && !isFinishing && !isDestroyed)
                    val result = withTimeout(settings.readWaitMillis) {
                        withContext(Dispatchers.IO) { account.passkey(choice, verified, linked) }
                    }
                    check(grant.isCurrent() && !isFinishing && !isDestroyed)
                    onPasskey(result)
                } else {
                    val fill = withTimeout(settings.readWaitMillis) {
                        withContext(Dispatchers.IO) { account.password(choice) }
                    }
                    check(grant.isCurrent() && !isFinishing && !isDestroyed)
                    onPassword(fill)
                }
                finish()
            } catch (_: TimeoutCancellationException) {
                page = ProviderPage.Failed
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A malformed request, a revoked grant and an SDK failure
                // can all contain private data in their exception text.
                page = ProviderPage.Failed
            } finally {
                expiry.cancel()
                grant.close()
                active = null
            }
        }
    }
}

@Composable
private fun ProviderSheet(page: ProviderPage, onCancel: () -> Unit, onSetup: (Boolean) -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.tab_burner), style = MaterialTheme.typography.titleLarge)
            when (page) {
                ProviderPage.Opening -> Text(stringResource(R.string.burner_autofill_opening))
                ProviderPage.Failed -> Text(stringResource(R.string.burner_provider_failed))
                is ProviderPage.NativeSite -> {
                    var site by remember { mutableStateOf("") }
                    Text(stringResource(R.string.burner_provider_native_site, page.caller))
                    OutlinedTextField(value = site, onValueChange = { site = it }, singleLine = true)
                    val host = autofillHostOf(site)
                    Button(onClick = { host?.let(page.choose) }, enabled = host != null) {
                        Text(stringResource(R.string.next))
                    }
                }
                is ProviderPage.Choices -> {
                    val title = when {
                        page.passkey == null -> R.string.burner_provider_signup
                        page.passkey.create -> R.string.burner_provider_create_passkey
                        else -> R.string.burner_provider_get_passkey
                    }
                    Text(stringResource(title, page.site))
                    page.passkey?.username?.let { Text(it) }
                    var selected by remember(page) { mutableStateOf<ProviderChoice?>(null) }
                    if (page.rows.isEmpty()) Text(stringResource(R.string.burner_provider_no_passkey))
                    page.rows.forEach { choice ->
                        TextButton(onClick = { selected = choice }, modifier = Modifier.fillMaxWidth()) {
                            Text(choice.label.ifEmpty { stringResource(R.string.burner_provider_new_address) })
                        }
                    }
                    selected?.let { choice ->
                        Text(choice.label.ifEmpty { stringResource(R.string.burner_provider_new_address) })
                        Button(onClick = { page.choose(choice) }) {
                            val action = if (page.passkey == null) R.string.burner_provider_fill_save else R.string.burner_provider_confirm
                            Text(stringResource(action))
                        }
                    }
                }
                is ProviderPage.Elsewhere -> {
                    val name = page.receiver.ifBlank { stringResource(R.string.burner_provider_other_device) }
                    Text(stringResource(R.string.burner_provider_elsewhere, name))
                    Text(stringResource(R.string.burner_provider_pair_or_store))
                    Button(onClick = { onSetup(true) }) { Text(stringResource(R.string.burner_provider_pair)) }
                    TextButton(onClick = { onSetup(false) }) { Text(stringResource(R.string.burner_provider_store)) }
                }
            }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}
