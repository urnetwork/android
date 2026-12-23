package com.bringyour.network.ui.burner.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.MailElsewhere
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretText
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class NewCategoryViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val category = sidecarPage(host, access, { sidecar, api -> sidecar.openNewCategoryViewController(api) }, ::newCategoryController)
}

internal interface NewCategoryActions {
    fun refresh() = Unit
    fun editSite(text: String) = Unit
    fun create() = Unit
    fun addPassword() = Unit
    fun newPassword(): String = ""
    fun search(query: String) = Unit
    fun more() = Unit
}

/** New category (B8): a fresh address for a site, or one the person has. */
@Composable
internal fun NewCategoryScreen(
    viewModel: NewCategoryViewModel,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit,
    onPair: () -> Unit = {},
) {
    SecureWindow()
    val page = viewModel.category
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : NewCategoryActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun editSite(text: String) {
                page.controller?.editSite(text)
            }

            override fun create() {
                page.controller?.create()
            }

            override fun addPassword() {
                page.controller?.addPassword()
            }

            override fun newPassword(): String = page.controller?.newPassword().orEmpty()

            override fun search(query: String) {
                page.controller?.search(query)
            }

            override fun more() {
                page.controller?.loadMore()
            }
        }
    }
    NewCategoryFrame(page.shown(), host, actions, onBack, open, onPair)
}

/** New category, drawn from state alone. */
@Composable
internal fun NewCategoryFrame(
    ui: NewCategoryUi?,
    host: SidecarHostState,
    actions: NewCategoryActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
    onPair: () -> Unit = {},
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_mail_off),
        failed = stringResource(R.string.load_failed),
    )
    val receiver = ui?.receiver
    val elsewhere = receiver?.mode == Sdk.SidecarMailPlaceElsewhere
    val created = ui?.created
    val shows = ui != null && read.shown.body == KitBody.Content && !elsewhere
    KitScreen(
        title = stringResource(if (created == null) R.string.burner_new_category else R.string.burner_category_created),
        onBack = onBack,
        modifier = Modifier.imePadding(),
        foot = if (shows) ({ NewCategoryFoot(ui, actions, open) }) else null,
    ) {
        val existing = stringResource(R.string.burner_category_use_existing)
        KitColumn {
            if (elsewhere) {
                // no address that the mail's own device wouldn't take
                block("elsewhere") { MailElsewhere(receiver, onPair) { open(BurnerRoute.Indexer) } }
                return@KitColumn
            }
            read(read.shown, words, onRetry = actions::refresh) {
                if (ui == null) return@read
                if (ui.vaultErrorId.isNotEmpty()) block("vault") { KitMessage(vaultWords(ui.vaultErrorId), inCard = true) }
                if (created != null) {
                    block("created") { Created(created, actions) }
                    return@read
                }
                block("site") {
                    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                        SecretField(stringResource(R.string.burner_category_site), "", actions::editSite, !ui.task.running)
                        KitNote(stringResource(R.string.burner_coming_new_category_line))
                    }
                }
                if (ui.choices.isEmpty() && !ui.canSearch) return@read
                title(existing, key = "existing")
                if (ui.canSearch) {
                    block("search") {
                        var query by remember { mutableStateOf(TextFieldValue()) }
                        KitSearch(
                            value = query,
                            onChange = { next ->
                                query = next
                                actions.search(next.text)
                            },
                            label = stringResource(R.string.burner_search_title),
                        )
                    }
                }
                rows(ui.choices, key = { "choice:" + it.key }) { choice ->
                    KitRow(
                        title = choice.name,
                        supporting = pageAddress(choice.address),
                        end = KitEnd.Go(),
                        onClick = { open(BurnerRoute.Category(choice.key, addSite = true)) },
                    )
                }
                more(ui.moreChoices, "", key = "choices-more", onMore = actions::more)
            }
        }
    }
}

/** The address that was made and, once drawn, its login's password. */
@Composable
private fun Created(created: CreatedCategory, actions: NewCategoryActions) {
    val copy = rememberKitCopy()
    val address = stringResource(R.string.burner_address_label)
    val password = stringResource(R.string.password_label)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitGroup {
            KitRow(
                title = pageAddress(created.address),
                end = KitEnd.Act(KitAction(stringResource(R.string.copy)) { copy(address, created.address, false) }),
            )
            if (created.hasPassword) {
                val text = remember(created) { actions.newPassword() }
                if (text.isNotEmpty()) SecretText(text, password)
            } else if (created.canAddPassword) {
                KitRow(
                    title = password,
                    end = if (created.passwordTask.running) {
                        KitEnd.Busy(password)
                    } else {
                        KitEnd.Act(KitAction(stringResource(R.string.create), onClick = actions::addPassword))
                    },
                )
            }
        }
        if (created.loginMissing) KitNote(stringResource(R.string.burner_category_partial))
        Said(taskWords(created.passwordTask, R.string.burner_category_write_unknown) { R.string.burner_unavailable })
    }
}

@Composable
private fun ColumnScope.NewCategoryFoot(ui: NewCategoryUi, actions: NewCategoryActions, open: (BurnerRoute) -> Unit) {
    val created = ui.created
    Said(taskWords(ui.task, R.string.burner_category_write_unknown, ::creationRefusal))
    val again = created?.loginMissing == true || ui.task.state == Sdk.SidecarMailTaskWaiting
    if (created != null && !created.loginMissing) {
        KitButton(
            KitAction(stringResource(R.string.burner_category_open)) { open(BurnerRoute.Category(created.label)) },
            KitWeight.Primary,
            fill = true,
        )
    } else {
        KitButton(
            KitAction(stringResource(if (again) R.string.retry else R.string.create), enabled = ui.canCreate, onClick = actions::create),
            KitWeight.Primary,
            fill = true,
            busy = ui.task.running,
        )
    }
}

private fun creationRefusal(errorId: String): Int =
    if (errorId == Sdk.SidecarMailErrorNotConsented) R.string.burner_logins_not_consented else R.string.burner_unavailable
