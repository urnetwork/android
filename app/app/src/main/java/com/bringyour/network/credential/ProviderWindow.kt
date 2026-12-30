package com.bringyour.network.credential

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bringyour.network.R
import com.bringyour.network.autofill.AutofillAppLink
import com.bringyour.network.autofill.AutofillAppLinksFetcher
import com.bringyour.network.autofill.AutofillFill
import com.bringyour.network.autofill.AutofillList
import com.bringyour.network.autofill.AutofillListWords
import com.bringyour.network.autofill.AutofillPager
import com.bringyour.network.autofill.AutofillRequester
import com.bringyour.network.autofill.AutofillSettings
import com.bringyour.network.autofill.AutofillWait
import com.bringyour.network.autofill.autofillHostOf
import com.bringyour.network.autofill.autofillList
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarFillWindow
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSubs
import com.bringyour.network.ui.burner.burnerSchedule
import com.bringyour.network.ui.burner.tools.BurnerSetupActivity
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFieldColors
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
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
        val pager: AutofillPager<ProviderChoice>,
        val choose: (ProviderChoice) -> Unit,
    ) : ProviderPage
    class Elsewhere(val receiver: String) : ProviderPage

    /** An approval key of ur.io's, which the service doesn't offer Burner for. */
    class ApprovalKey(val site: String) : ProviderPage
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
            if (passkey != null && Sdk.sidecarPasskeyApproves(passkey.rp)) {
                page = ProviderPage.ApprovalKey(passkey.rp)
                return@LaunchedEffect
            }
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
                val choices = withContext(Dispatchers.IO) { account.choices() }
                if (choices is ProviderChoices.Elsewhere) {
                    page = ProviderPage.Elsewhere(choices.receiver)
                    return@LaunchedEffect
                }
                check(choices is ProviderChoices.ListOf)
                val chosen = CompletableDeferred<ProviderChoice>()
                val pager = AutofillPager<ProviderChoice>(
                    idOf = { it.key },
                    read = { query, cursor, answer ->
                        launch {
                            val read = try {
                                withContext(Dispatchers.IO) { account.choices(query, cursor) }
                            } catch (_: TimeoutCancellationException) {
                                null
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                // its words can quote what was read
                                null
                            }
                            // the receiver went away while the person looked: nothing here can be chosen
                            if (read is ProviderChoices.Elsewhere && !chosen.isCompleted) page = ProviderPage.Elsewhere(read.receiver)
                            answer((read as? ProviderChoices.ListOf)?.page)
                        }
                    },
                    schedule = burnerSchedule(this),
                    settings = settings,
                )
                pager.start(choices.page, search = choices.page.cursor.isNotEmpty())
                page = ProviderPage.Choices(site, passkey, pager) { chosen.complete(it) }
                val choice = chosen.await()
                pager.close()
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

/**
 * The provider's page: what is asked, what to choose from and one button at
 * the foot. That button alone makes an address or goes on to the person's
 * unlock, so a tap on a row writes nothing. Back cancels.
 */
@Composable
private fun ProviderSheet(page: ProviderPage, onCancel: () -> Unit, onSetup: (Boolean) -> Unit) {
    when (page) {
        ProviderPage.Opening -> ProviderNotice(onCancel) { AutofillWait(stringResource(R.string.burner_autofill_opening)) }
        ProviderPage.Failed -> ProviderNotice(onCancel) { KitMessage(stringResource(R.string.burner_provider_failed)) }
        is ProviderPage.ApprovalKey -> ProviderNotice(onCancel) { KitMessage(stringResource(R.string.fill_passkey_approval, page.site)) }
        is ProviderPage.NativeSite -> {
            var site by rememberSaveable { mutableStateOf("") }
            val host = autofillHostOf(site)
            ProviderNotice(onCancel, KitAction(stringResource(R.string.next), enabled = host != null) { host?.let(page.choose) }) {
                Text(stringResource(R.string.burner_provider_native_site, page.caller), style = KitType.body)
                OutlinedTextField(
                    shape = KitShape.small,
                    colors = kitFieldColors(),
                    value = site,
                    onValueChange = { site = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        is ProviderPage.Choices -> ProviderChooser(
            site = page.site,
            making = page.passkey?.create,
            account = page.passkey?.username,
            list = page.pager.list,
            onSearch = page.pager::search,
            onMore = page.pager::more,
            onRetry = page.pager::retry,
            onChoose = page.choose,
            onCancel = onCancel,
        )
        is ProviderPage.Elsewhere -> ProviderNotice(
            onCancel,
            KitAction(stringResource(R.string.burner_provider_pair)) { onSetup(true) },
        ) {
            val name = page.receiver.ifBlank { stringResource(R.string.burner_provider_other_device) }
            Text(stringResource(R.string.burner_provider_elsewhere, name), style = KitType.body)
            Text(stringResource(R.string.burner_provider_pair_or_store), style = KitType.body, color = TextMuted)
            KitButton(KitAction(stringResource(R.string.burner_provider_store)) { onSetup(false) }, KitWeight.Text)
        }
    }
}

@Composable
private fun ProviderNotice(onCancel: () -> Unit, primary: KitAction? = null, content: @Composable () -> Unit) {
    KitScreen(title = stringResource(R.string.tab_burner), onBack = onCancel, primary = primary) {
        KitColumn(Modifier.imePadding()) {
            block("notice") { Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) { content() } }
        }
    }
}

/** An address for a new login, a login for a new passkey, or a passkey: one row chosen, and the button that goes on with it. */
@Composable
internal fun ProviderChooser(
    site: String,
    // a passkey to make or to use; null for a sign-up
    making: Boolean?,
    account: String?,
    list: AutofillList<ProviderChoice>,
    onSearch: (String) -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    onChoose: (ProviderChoice) -> Unit,
    onCancel: () -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    // a new address, or the only one there is, needs no tap; one that the search took away is not chosen
    val chosen = list.rows.firstOrNull { it.key == picked }
        ?: list.rows.firstOrNull().takeIf { it != null && (it.key.isEmpty() || list.rows.size == 1 && !list.more && !list.busy) }
    val action = stringResource(if (making == null) R.string.burner_provider_fill_save else R.string.burner_provider_confirm)
    val words = AutofillListWords(
        search = stringResource(R.string.burner_search_title),
        none = stringResource(R.string.burner_provider_no_passkey),
        failed = stringResource(R.string.burner_provider_failed),
    )
    KitScreen(
        title = stringResource(R.string.tab_burner),
        onBack = onCancel,
        primary = KitAction(action, enabled = chosen != null) { chosen?.let(onChoose) },
    ) {
        KitColumn(Modifier.imePadding()) {
            block("asks") {
                Text(
                    stringResource(
                        when (making) {
                            null -> R.string.burner_provider_signup
                            true -> R.string.burner_provider_create_passkey
                            false -> R.string.burner_provider_get_passkey
                        },
                        site,
                    ),
                    style = KitType.body,
                )
            }
            account?.let { note(it, key = "account") }
            autofillList(list, words, onSearch, onMore, onRetry, key = { "choice:${it.key}" }) { choice ->
                KitRow(
                    title = choice.label.ifEmpty { stringResource(R.string.burner_provider_new_address) },
                    titleLines = KIT_WHOLE,
                    end = KitEnd.Choice(choice === chosen),
                    onClick = { picked = choice.key },
                )
            }
        }
    }
}
