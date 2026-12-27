package com.bringyour.network.ui.account.storage

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageRepositories
import com.bringyour.sdk.SidecarStorageRepository

/** The git repositories on Storage, with a read of their own (sdk, sidecar_storage_repositories.go). */
@Immutable
internal data class RepositoriesUi(
    val read: PageRead,
    val rows: List<Repository> = emptyList(),
    val canMake: Boolean = false,
    val hasTeam: Boolean = false,
    val making: Boolean = false,
    // how the last one went, until it was seen
    val answer: RepositoryAnswer? = null,
)

/** One git repository. [address] is what git clones, "" where it isn't known here; [accessId] is an Sdk.SidecarStorageRepository*. */
@Immutable
internal data class Repository(
    val key: String,
    val name: String,
    val address: String = "",
    val forTeam: Boolean = false,
    val accessId: String = Sdk.SidecarStorageRepositoryWrites,
    // making it was cut short, on the device of that name or, where there is none, on this one
    val unfinished: Boolean = false,
    val deviceName: String = "",
    // "Keep offline" is offered, and is on
    val canKeepOffline: Boolean = false,
    val keepsOffline: Boolean = false,
    // the row to who can change files in which folders is there
    val canOpenFolders: Boolean = false,
) {
    val title: String get() = name.ifEmpty { key }

    // another device goes on with its own
    val canFinish: Boolean get() = unfinished && deviceName.isEmpty() && name.isNotEmpty()
}

/** How making one named [name] went. [refusalId] is an Sdk.SidecarRepositoryRefused*, "" when it was made. */
@Immutable
internal data class RepositoryAnswer(val name: String, val refusalId: String = "", val repository: Repository? = null)

internal fun repositoriesUi(repositories: SidecarStorageRepositories) = RepositoriesUi(
    read = repositories.read.toPage(),
    rows = repositories.rows.let { rows -> sdkValues(rows.len(), rows::get, ::repository) },
    canMake = repositories.canMake,
    hasTeam = repositories.hasTeam,
    making = repositories.making,
    answer = repositories.answer?.let { RepositoryAnswer(it.name, it.refusalId, it.repository?.let(::repository)) },
)

private fun repository(row: SidecarStorageRepository) =
    Repository(
        row.key, row.name, row.address, row.forTeam, row.accessId, row.unfinished, row.deviceName, row.canKeepOffline, row.keepsOffline, row.canOpenFolders,
    )

/** The words of the part, read where the page is composed. */
internal class RepositoriesWords(val title: String, val new: String, val making: String, val read: KitReadWords)

@Composable
internal fun repositoriesWords(ui: RepositoriesUi, host: SidecarHostState): RepositoriesWords {
    val none = stringResource(R.string.storage_repositories_none)
    val failed = stringResource(R.string.storage_repositories_failed)
    return RepositoriesWords(
        title = stringResource(R.string.storage_repositories),
        new = stringResource(R.string.storage_repository_new),
        making = stringResource(R.string.storage_repository_making),
        read = pageWords(ui.read, host, empty = none, failed = failed),
    )
}

/**
 * The part of the page: every repository, how the last one went, and the
 * button for a new one. [formOpen] while the form says how it goes. [onForm]
 * opens it with a name, "" for a new one. [onOpen] opens the page of the one
 * with that key.
 */
internal fun KitColumnScope.repositories(
    ui: RepositoriesUi,
    words: RepositoriesWords,
    formOpen: Boolean,
    actions: StorageActions,
    onForm: (String) -> Unit,
    openKey: String,
    onOpen: (String) -> Unit,
) {
    val new = if (ui.canMake) KitAction(words.new, enabled = !ui.making) { onForm("") } else null
    // where a Team could see it the person chooses that again: nothing here holds what they chose
    val finish = { name: String -> if (ui.hasTeam) onForm(name) else actions.makeRepository(name, forTeam = false) }
    title(words.title, key = "repositories-title", action = new.takeIf { ui.read.shown.body == KitBody.Content })
    if (ui.making && !formOpen) {
        group("repositories-making") { KitRow(words.making, end = KitEnd.Busy(words.making)) }
    } else if (ui.answer != null && !formOpen) {
        block("repositories-answer") { RepositoryAnswerLine(ui.answer, finish, actions::dismissRepositoryAnswer) }
    }
    read(ui.read.shown, words.read.copy(emptyAction = new), actions::refresh, key = "repositories", skeletonRows = 1, inCard = true) {
        rows(ui.rows, { "repository:" + it.key }) { row ->
            if (row.unfinished) RepositoryRow(row, finish.takeIf { ui.canMake && !ui.making }) else RepositoryListRow(row, row.key == openKey) { onOpen(row.key) }
        }
    }
}

@Composable
private fun RepositoryAnswerLine(answer: RepositoryAnswer, onFinish: (String) -> Unit, onDismiss: () -> Unit) {
    KitMessage(
        repositoryAnswerWords(answer),
        action = if (answer.refusalId == Sdk.SidecarRepositoryRefusedUnfinished) {
            KitAction(stringResource(R.string.bot_thr_finish)) { onFinish(answer.name) }
        } else {
            KitAction(stringResource(R.string.dismiss), onClick = onDismiss)
        },
        inCard = true,
    )
}

/** A finished repository of the list, which leads to its page. */
@Composable
private fun RepositoryListRow(row: Repository, selected: Boolean, onOpen: () -> Unit) =
    KitRow(title = row.title, supporting = repositoryLine(row), end = KitEnd.Go(), selected = selected, onClick = onOpen)

/** A repository, with its address under it. Copy takes the address itself: git refuses one with a direction mark in it. */
@Composable
internal fun RepositoryRow(row: Repository, onFinish: ((String) -> Unit)? = null) {
    val copy = rememberKitCopy()
    // there is nothing to clone before it is finished
    val address = if (row.unfinished) "" else row.address
    val label = stringResource(R.string.storage_repository_address, pageName(row.title))
    Column {
        KitRow(
            title = row.title,
            supporting = repositoryLine(row),
            end = when {
                row.canFinish && onFinish != null -> KitEnd.Act(KitAction(stringResource(R.string.bot_thr_finish)) { onFinish(row.name) })
                address.isNotEmpty() -> KitEnd.Act(KitAction(stringResource(R.string.copy)) { copy(label, address, false) })
                else -> KitEnd.None
            },
        )
        if (address.isNotEmpty()) KitCode(address, Modifier.padding(start = KitSpace.edge, end = KitSpace.edge, bottom = KitSpace.m))
    }
}

@Composable
private fun repositoryLine(row: Repository): String? = when {
    row.unfinished && row.deviceName.isEmpty() -> stringResource(R.string.storage_repository_unfinished)
    row.unfinished -> stringResource(R.string.storage_repository_unfinished_device, pageName(row.deviceName))
    else -> kitFacts(
        when (row.accessId) {
            Sdk.SidecarStorageRepositoryWrites -> null
            Sdk.SidecarStorageRepositoryReads -> stringResource(R.string.storage_repository_reads)
            else -> stringResource(R.string.storage_repository_closed)
        },
        if (row.forTeam) stringResource(R.string.storage_repository_shown) else null,
    )
}

/** What the person typed and chose in the form, which [begins] with the name of one to finish or with "", and the name that it sent, "" before. */
internal class RepositoryForm(val begins: String, name: String = begins, forTeam: Boolean = false, sent: String = "") {
    var name by mutableStateOf(TextFieldValue(name))
    var forTeam by mutableStateOf(forTeam)
    var sent by mutableStateOf(sent)

    /** How what this form sent went, null while it isn't known. */
    fun answer(ui: RepositoriesUi): RepositoryAnswer? = ui.answer?.takeIf { !ui.making && sent.isNotEmpty() && it.name == sent }

    /** What it sends goes on with one that is begun. */
    fun finishes(ui: RepositoriesUi): Boolean {
        val name = name.text.trim()
        return name.isNotEmpty() && (name == begins || name == sent && answer(ui)?.refusalId == Sdk.SidecarRepositoryRefusedUnfinished)
    }

    fun canSend(ui: RepositoriesUi): Boolean = !ui.making && name.text.isNotBlank()

    fun send(ui: RepositoriesUi, actions: StorageActions) {
        if (!canSend(ui)) return
        sent = name.text.trim()
        actions.makeRepository(sent, ui.hasTeam && forTeam)
    }
}

@Composable
internal fun rememberRepositoryForm(begins: String): RepositoryForm = rememberSaveable(saver = repositoryFormSaver) { RepositoryForm(begins) }

private val repositoryFormSaver = listSaver<RepositoryForm, Any>(
    save = { listOf(it.begins, it.name.text, it.forTeam, it.sent) },
    restore = { (begins, name, forTeam, sent) -> RepositoryForm(begins as String, name as String, forTeam as Boolean, sent as String) },
)

/** Makes a repository, or finishes the one the form [begins] with. It closes by itself once that is made, and what it sent goes on without it. */
@Composable
internal fun RepositorySheet(ui: RepositoriesUi, begins: String, actions: StorageActions, onClose: () -> Unit) {
    val form = rememberRepositoryForm(begins)
    val answer = form.answer(ui)
    val close = {
        // a refusal that was read here isn't said again on the page
        if (answer != null) actions.dismissRepositoryAnswer()
        onClose()
    }
    // the page says that it is ready
    LaunchedEffect(answer) { if (answer?.refusalId == Sdk.SidecarRepositoryRefusedNone) onClose() }
    KitSheet(
        title = stringResource(R.string.storage_repository_new),
        onDismiss = close,
        foot = { RepositoryFormFoot(ui, form, actions, close) },
    ) { RepositoryFormContent(ui, form, actions) }
}

@Composable
internal fun RepositoryFormContent(ui: RepositoriesUi, form: RepositoryForm, actions: StorageActions) {
    val refused = form.answer(ui)?.takeIf { it.refusalId != Sdk.SidecarRepositoryRefusedNone }
    if (refused != null) {
        KitMessage(repositoryAnswerWords(refused), Modifier.padding(bottom = KitSpace.m), inCard = true)
        // the one that has the name
        if (refused.repository != null) KitGroup(Modifier.padding(bottom = KitSpace.m)) { RepositoryRow(refused.repository) }
    }
    URTextInput(
        value = form.name,
        onValueChange = { form.name = it },
        onDone = { form.send(ui, actions) },
        label = stringResource(R.string.name_label),
        supportingText = stringResource(R.string.storage_repository_name_note),
        enabled = !ui.making,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
    )
    if (ui.hasTeam) {
        KitGroup(Modifier.fillMaxWidth().padding(top = KitSpace.m)) {
            KitRow(
                title = stringResource(R.string.storage_repository_for_team),
                supporting = stringResource(R.string.storage_repository_for_team_note),
                end = KitEnd.Switch(form.forTeam) { form.forTeam = it },
                enabled = !ui.making,
            )
        }
    }
}

@Composable
internal fun RepositoryFormFoot(ui: RepositoriesUi, form: RepositoryForm, actions: StorageActions, onClose: () -> Unit) {
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onClose), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(stringResource(if (form.finishes(ui)) R.string.bot_thr_finish else R.string.create), enabled = form.canSend(ui)) { form.send(ui, actions) },
                KitWeight.Primary,
                fill = true,
                busy = ui.making,
            )
        },
    )
}

/** What came of making one: its own sentence for each reason, and the general one for a reason this app doesn't know. */
@Composable
internal fun repositoryAnswerWords(answer: RepositoryAnswer): String =
    if (answer.refusalId == Sdk.SidecarRepositoryRefusedNone) stringResource(R.string.storage_repository_made, pageName(answer.name))
    else stringResource(repositoryRefusal(answer.refusalId))

internal fun repositoryRefusal(refusalId: String): Int = when (refusalId) {
    Sdk.SidecarRepositoryRefusedTaken -> R.string.storage_repository_error_taken
    Sdk.SidecarRepositoryRefusedElsewhere -> R.string.storage_repository_error_elsewhere
    Sdk.SidecarRepositoryRefusedUnfinished -> R.string.storage_repository_error_unfinished
    Sdk.SidecarRepositoryRefusedName -> R.string.storage_repository_error_name
    Sdk.SidecarRepositoryRefusedNoTeam -> R.string.storage_repository_error_no_team
    Sdk.SidecarRepositoryRefusedDirectory -> R.string.storage_repository_error_directory
    Sdk.SidecarRepositoryRefusedFull -> R.string.storage_repository_error_full
    Sdk.SidecarRepositoryRefusedHolderOffline -> R.string.storage_repository_error_holder_offline
    Sdk.SidecarRepositoryRefusedUnreachable -> R.string.storage_repository_error_unreachable
    Sdk.SidecarRepositoryRefusedMaxCount -> R.string.storage_repository_error_max_count
    Sdk.SidecarRepositoryRefusedDevice -> R.string.storage_repository_error_device
    Sdk.SidecarRepositoryRefusedCantRead -> R.string.storage_repository_error_cant_read
    Sdk.SidecarRepositoryRefusedNotEnrolled -> R.string.storage_repository_error_not_enrolled
    Sdk.SidecarRepositoryRefusedUnavailable -> R.string.storage_repository_error_unavailable
    else -> R.string.storage_repository_error_failed
}
