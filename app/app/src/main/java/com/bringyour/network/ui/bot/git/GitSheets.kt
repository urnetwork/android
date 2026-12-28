package com.bringyour.network.ui.bot.git

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.sdk.Sdk

/** What is over the page: a question of the sdk's first, then the key that goes to a host, then what the person opened. */
@Composable
internal fun GitSheets(ui: GitUi, actions: GitActions, sheet: GitSheet, about: String, open: (GitSheet, String) -> Unit) {
    val ask = ui.ask
    val newKey = ui.newKey
    val close = { open(GitSheet.None, "") }
    if (ask != null) {
        GitAskSheet(ask, ui, actions)
        return
    }
    if (newKey != null) {
        KitSheet(
            stringResource(R.string.git_key_steps),
            onDismiss = actions::dismissNotice,
            foot = { KitButton(KitAction(stringResource(R.string.done), onClick = actions::dismissNotice), KitWeight.Primary, fill = true) },
        ) { GitKeySteps(newKey, ui.hosts, ui.notice) }
        return
    }
    // one that is gone meanwhile has nothing to show
    val key = ui.keys.firstOrNull { it.key == about }
    val repository = ui.repositories.firstOrNull { it.name == about }
    val host = ui.hosts.firstOrNull { it.name == about }
    when (sheet) {
        GitSheet.None -> Unit
        GitSheet.Person -> GitPersonSheet(ui, actions, close)
        GitSheet.AddKey -> GitKeySheet(stringResource(R.string.git_key_add), ui, actions, close)
        GitSheet.ReplaceKey -> if (key != null) GitKeySheet(stringResource(R.string.git_key_replace), ui, actions, close, replaced = key)
        GitSheet.Key -> if (key != null) {
            KitSheet(gitKeyName(key), close, foot = if (ui.canChange) ({ GitKeyActions(key, open) }) else null) { GitKeyDetail(key, ui.hosts) }
        }
        GitSheet.RemoveKey -> if (key != null) {
            GitRemove(R.string.git_key_remove_ask, R.string.git_key_remove_note, key.repositoryNames, ui, close) { actions.removeKey(key.key) }
        }
        GitSheet.AddRepository -> GitAddSheet(ui, actions, close, repository = true)
        GitSheet.Repository -> if (repository != null) {
            KitSheet(
                stringResource(R.string.programs_repository), close,
                foot = if (!ui.canChange) null else ({ GitRemoveButton { open(GitSheet.RemoveRepository, about) } }),
            ) {
                GitRepositoryDetail(
                    repository,
                    canChooseKey = ui.canChange && ui.keys.any { !it.unread },
                    cloudBusy = ui.actId == Sdk.SidecarGitActSetRepositoryCloud && ui.actKey == repository.name,
                    // letting them in asks first, ending it doesn't
                    onCloud = if (!ui.canChange) null else ({
                        if (it) open(GitSheet.RepositoryCloud, about) else actions.setRepositoryCloudComputers(repository.name, false)
                    }),
                ) { open(GitSheet.RepositoryKey, about) }
                GitFormNotice(ui)
            }
        }
        GitSheet.RepositoryCloud -> if (repository != null) {
            KitConfirm(
                title = stringResource(R.string.approval_act_git_repository_use),
                body = stringResource(R.string.approval_note_does_git_cloud),
                confirm = KitAction(stringResource(R.string.turn_on)) {
                    open(GitSheet.Repository, about)
                    actions.setRepositoryCloudComputers(repository.name, true)
                },
                onDismiss = { open(GitSheet.Repository, about) },
                extra = { KitCode(repository.name) },
            )
        }
        GitSheet.RepositoryKey -> if (repository != null) {
            GitKeyChoice(ui, chosen = repository.keyKey, body = null, onDismiss = close) { actions.setRepositoryKey(repository.name, it) }
        }
        GitSheet.RemoveRepository -> if (repository != null) {
            GitRemove(
                R.string.git_repository_remove_ask, R.string.git_repository_remove_note, listOf(repository.name), ui, close, named = true,
                after = R.string.git_repository_remove_copies,
            ) { actions.removeRepository(repository.name) }
        }
        GitSheet.AddHost -> GitAddSheet(ui, actions, close, repository = false)
        GitSheet.Host -> if (host != null) {
            KitSheet(
                pageAddress(host.name), close,
                foot = if (!ui.canChange || host.known) null else ({ GitRemoveButton { open(GitSheet.RemoveHost, about) } }),
            ) { GitHostDetail(host) }
        }
        GitSheet.RemoveHost -> if (host != null) {
            GitRemove(R.string.git_host_remove_ask, R.string.git_host_remove_note, host.repositoryNames, ui, close) { actions.removeHost(host.name) }
        }
    }
}

/** What adding a repository or a host asks on its way. */
@Composable
internal fun GitAskSheet(ask: GitAsk, ui: GitUi, actions: GitActions) {
    when (ask.id) {
        Sdk.SidecarGitAskOwnConnection -> KitConfirm(
            title = stringResource(R.string.git_own_ask),
            body = stringResource(R.string.git_own_note, pageAddress(ask.hostName)),
            confirm = KitAction(stringResource(R.string.hotspot_proxy_allow), onClick = { actions.allowOwnConnection(ask.hostName) }),
            onDismiss = actions::cancelAsk,
            busy = ui.actId.isNotEmpty(),
        )
        Sdk.SidecarGitAskHostKey -> {
            val shown = ask.fingerprint ?: return
            val asked = rememberKitAsked(ask.hostName + "\n" + shown.typeName + "\n" + shown.text)
            KitSheet(stringResource(R.string.git_host_key_ask), actions::cancelAsk, foot = { GitHostKeyFoot(shown, ui, actions, asked.read) }, asked = asked) {
                GitHostKey(ask, shown)
            }
        }
        Sdk.SidecarGitAskNoKey -> GitKeySheet(
            stringResource(R.string.git_key_first), ui, actions, onDismiss = actions::cancelAsk,
            before = stringResource(R.string.git_key_first_note, pageAddress(ask.repositoryName)),
        )
        Sdk.SidecarGitAskKey -> GitKeyChoice(ui, chosen = "", body = pageAddress(ask.repositoryName), onDismiss = actions::cancelAsk, onChoose = actions::chooseKey)
        // a question of a newer sdk can only be left
        else -> KitConfirm(
            title = stringResource(R.string.git_title),
            body = stringResource(R.string.git_refused_cant_read),
            confirm = KitAction(stringResource(R.string.got_it), onClick = actions::cancelAsk),
            onDismiss = actions::cancelAsk,
        )
    }
}

/** The key a host shows for the first time, whole: comparing it is what makes the host the right one. */
@Composable
internal fun GitHostKey(ask: GitAsk, shown: GitFingerprint) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitNote(stringResource(R.string.git_host_key_note, pageAddress(ask.hostName)))
        KitSectionTitle(stringResource(R.string.git_host_key_of, shown.typeName))
        KitCode(shown.text)
    }
}

@Composable
internal fun GitHostKeyFoot(shown: GitFingerprint, ui: GitUi, actions: GitActions, read: Boolean = true) {
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::cancelAsk), KitWeight.Secondary, fill = true) },
        primary = {
            // the yes names the key that was read, so one that changed meanwhile isn't agreed to
            KitButton(
                KitAction(stringResource(R.string.git_host_key_yes), enabled = read) { actions.confirmHost(shown.text) },
                KitWeight.Primary,
                fill = true,
                busy = ui.actId.isNotEmpty(),
            )
        },
    )
}

/** The person's keys to choose one of. */
@Composable
private fun GitKeyChoice(ui: GitUi, chosen: String, body: String?, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    KitSheet(stringResource(R.string.git_key_choose), onDismiss) {
        if (body != null) KitNote(body)
        KitGroup {
            ui.keys.filter { !it.unread }.forEach { key ->
                KitRow(
                    title = gitKeyName(key),
                    supporting = key.fingerprint?.let { gitFingerprintText(it) },
                    end = KitEnd.Choice(key.key == chosen),
                    enabled = ui.actId.isEmpty(),
                    onClick = { onChoose(key.key) },
                )
            }
        }
        GitFormNotice(ui)
    }
}

/** The name and address on commits, with what the person has or what the sdk offers filled in. */
@Composable
private fun GitPersonSheet(ui: GitUi, actions: GitActions, onDismiss: () -> Unit) {
    val offered = ui.person ?: ui.suggested
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(offered?.name.orEmpty())) }
    var email by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(offered?.email.orEmpty())) }
    var makes by rememberSaveable { mutableStateOf(true) }
    KitSheet(stringResource(R.string.git_person), onDismiss, foot = {
        GitFormFoot(
            stringResource(R.string.save), enabled = name.text.isNotBlank() && email.text.isNotBlank() && ui.actId.isEmpty(),
            busy = ui.actId == Sdk.SidecarGitActSetPerson, onDismiss = onDismiss,
        ) { actions.setPerson(name.text, email.text, makes) }
    }) { GitPersonFields(ui, name, email, makes, { name = it }, { email = it }, { makes = it }) }
}

@Composable
internal fun GitPersonFields(
    ui: GitUi,
    name: TextFieldValue,
    email: TextFieldValue,
    makes: Boolean,
    onName: (TextFieldValue) -> Unit,
    onEmail: (TextFieldValue) -> Unit,
    onMakes: (Boolean) -> Unit,
) {
    // what is known is of the offered address alone
    val addressId = if (email.text.trim().equals(ui.suggested?.email, ignoreCase = true)) ui.addressId else Sdk.SidecarGitAddressUnknown
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitNote(stringResource(R.string.git_person_note))
        URTextInput(value = name, onValueChange = onName, label = stringResource(R.string.name_label))
        URTextInput(
            value = email,
            onValueChange = onEmail,
            label = stringResource(R.string.site_app_email),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
            isValid = addressId != Sdk.SidecarGitAddressNotReady,
            supportingText = stringResource(if (addressId == Sdk.SidecarGitAddressNotReady) R.string.git_address_not_ready else R.string.git_person_mail),
        )
        if (addressId == Sdk.SidecarGitAddressFree) KitGroup { KitRow(stringResource(R.string.git_make_address), titleLines = KIT_WHOLE, end = KitEnd.Switch(makes, onMakes)) }
        GitFormNotice(ui)
    }
}

/** A repository's address, or a host alone. The sdk asks for the rest. */
@Composable
private fun GitAddSheet(ui: GitUi, actions: GitActions, onDismiss: () -> Unit, repository: Boolean) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    KitSheet(stringResource(if (repository) R.string.git_repository_add else R.string.git_host_add), onDismiss, foot = {
        GitFormFoot(
            stringResource(R.string.add), enabled = text.text.isNotBlank() && ui.actId.isEmpty(), busy = ui.actId.isNotEmpty(), onDismiss = onDismiss,
        ) { if (repository) actions.addRepository(text.text) else actions.addHost(text.text) }
    }) { GitAddFields(ui, text, repository) { text = it } }
}

@Composable
internal fun GitAddFields(ui: GitUi, text: TextFieldValue, repository: Boolean, onText: (TextFieldValue) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitNote(stringResource(if (repository) R.string.git_repositories_note else R.string.git_hosts_note))
        URTextInput(
            value = text,
            onValueChange = onText,
            label = stringResource(if (repository) R.string.git_address else R.string.git_host),
            placeholder = if (repository) "git@git.example:owner/name" else "git.example",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        )
        GitFormNotice(ui)
    }
}

@Composable
private fun GitFormFoot(label: String, enabled: Boolean, busy: Boolean, onDismiss: () -> Unit, onDone: () -> Unit) {
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = onDismiss), KitWeight.Secondary, fill = true) },
        primary = { KitButton(KitAction(label, enabled = enabled, onClick = onDone), KitWeight.Primary, fill = true, busy = busy) },
    )
}

/** How a key gets to its host: the public half to copy, and where it goes, in plain steps. */
@Composable
internal fun GitKeySteps(key: GitKey, hosts: List<GitHost>, notice: GitNotice) {
    val copy = rememberKitCopy()
    val links = LocalUriHandler.current
    val label = stringResource(R.string.vless_public_key)
    val hostName = notice.hostName
    val pages = hosts.filter { it.keysPageUrl.isNotEmpty() && (hostName.isEmpty() || it.name == hostName) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitNote(stringResource(R.string.git_key_step_copy))
        KitCode(key.publicLine)
        KitButton(KitAction(stringResource(R.string.copy), onClick = { copy(label, key.publicLine, false) }), KitWeight.Secondary, fill = true)
        KitNote(if (hostName.isEmpty()) stringResource(R.string.git_key_step_open) else stringResource(R.string.git_key_step_open_at, pageAddress(hostName)))
        if (pages.isNotEmpty()) {
            KitGroup {
                pages.forEach { page -> KitRow(pageAddress(page.name), end = KitEnd.Go(), onClick = { runCatching { links.openUri(page.keysPageUrl) } }) }
            }
        }
        KitNote(stringResource(R.string.git_key_step_paste))
        // the old one opens everything still
        if (notice.id == Sdk.SidecarGitNoticeKeyReplaced) KitNote(stringResource(R.string.git_key_step_old))
    }
}

@Composable
internal fun GitKeyDetail(key: GitKey, hosts: List<GitHost>) {
    val line = gitKeyLine(key)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        if (line != null) KitNote(line)
        if (key.unread) return@Column
        val facts = listOfNotNull(
            key.fingerprint?.let { KitFact(stringResource(R.string.git_fingerprint), gitFingerprintText(it)) },
            if (key.savedAtMillis <= 0) null else KitFact(stringResource(R.string.git_added_at), pageTime(key.savedAtMillis)),
            if (key.repositoryNames.isEmpty()) null else KitFact(stringResource(R.string.git_opens), key.repositoryNames.joinToString("\n") { pageAddress(it) }),
        )
        KitGroup { KitFacts(facts) }
        if (key.brought) KitNote(stringResource(R.string.git_key_brought))
        KitSectionTitle(stringResource(R.string.git_key_steps))
        GitKeySteps(key, hosts, GitNotice())
    }
}

@Composable
internal fun GitKeyActions(key: GitKey, open: (GitSheet, String) -> Unit) {
    val remove = KitAction(stringResource(R.string.remove), danger = true, onClick = { open(GitSheet.RemoveKey, key.key) })
    if (key.unread) {
        KitButton(remove, KitWeight.Secondary, fill = true)
        return
    }
    KitButtonPair(
        secondary = { KitButton(remove, KitWeight.Secondary, fill = true) },
        primary = { KitButton(KitAction(stringResource(R.string.git_key_replace), onClick = { open(GitSheet.ReplaceKey, key.key) }), KitWeight.Secondary, fill = true) },
    )
}

@Composable
internal fun GitRepositoryDetail(
    repository: GitRepository,
    canChooseKey: Boolean,
    cloudBusy: Boolean = false,
    // null where it can't be changed here
    onCloud: ((Boolean) -> Unit)? = null,
    onChooseKey: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        if (repository.blockedId.isNotEmpty()) KitNote(gitRefusalText(GitNotice(refusalId = repository.blockedId, hostName = repository.hostName)))
        KitCode(repository.address)
        KitGroup {
            KitRow(
                stringResource(R.string.git_key),
                supporting = repository.keyName.ifEmpty { null },
                end = if (canChooseKey) KitEnd.Go() else KitEnd.None,
                onClick = if (canChooseKey) onChooseKey else null,
            )
            val cloud = stringResource(R.string.git_repository_cloud)
            KitRow(
                cloud,
                titleLines = KIT_WHOLE,
                enabled = cloudBusy || onCloud != null,
                end = if (cloudBusy) KitEnd.Busy(cloud) else KitEnd.Switch(repository.cloudComputers) { onCloud?.invoke(it) },
            )
            if (0 < repository.allowedAtMillis) KitFacts(listOf(KitFact(stringResource(R.string.git_added_at), pageTime(repository.allowedAtMillis))))
        }
        KitNote(stringResource(R.string.git_repository_cloud_note))
        KitNote(stringResource(R.string.git_repositories_note))
    }
}

@Composable
internal fun GitHostDetail(host: GitHost) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitNote(
            when {
                host.known -> stringResource(R.string.git_host_known)
                0 < host.confirmedAtMillis -> stringResource(R.string.git_host_confirmed, pageTime(host.confirmedAtMillis))
                else -> stringResource(R.string.git_refused_host_unknown)
            },
        )
        val facts = listOfNotNull(
            if (host.fingerprints.isEmpty()) null else KitFact(stringResource(R.string.git_fingerprint), host.fingerprints.joinToString("\n") { gitFingerprintText(it) }),
            if (host.repositoryNames.isEmpty()) null else KitFact(stringResource(R.string.git_repositories), host.repositoryNames.joinToString("\n") { pageAddress(it) }),
        )
        if (facts.isNotEmpty()) KitGroup { KitFacts(facts) }
        when {
            host.ownConnection -> KitNote(stringResource(R.string.git_own_used))
            host.needsOwnConnection -> KitNote(stringResource(R.string.git_refused_own_connection))
        }
    }
}

@Composable
private fun GitRemoveButton(onClick: () -> Unit) =
    KitButton(KitAction(stringResource(R.string.remove), danger = true, onClick = onClick), KitWeight.Secondary, fill = true)

/** Asks before a thing goes, with what stops opening without it; [named] says that the names are of the thing itself. [after] says what stays. */
@Composable
private fun GitRemove(ask: Int, note: Int, names: List<String>, ui: GitUi, onDismiss: () -> Unit, named: Boolean = false, after: Int? = null, onRemove: () -> Unit) {
    KitConfirm(
        title = stringResource(ask),
        body = stringResource(note),
        confirm = KitAction(stringResource(R.string.remove), danger = true, onClick = onRemove),
        onDismiss = onDismiss,
        busy = ui.actId.isNotEmpty(),
        extra = {
            if (names.isNotEmpty()) {
                if (!named) KitNote(stringResource(R.string.git_stops_opening))
                KitCode(names.joinToString("\n"))
            }
            if (after != null) KitNote(stringResource(after))
            GitFormNotice(ui)
        },
    )
}
