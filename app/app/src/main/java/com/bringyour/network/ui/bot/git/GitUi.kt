package com.bringyour.network.ui.bot.git

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarGitFingerprint
import com.bringyour.sdk.SidecarGitHost
import com.bringyour.sdk.SidecarGitKey
import com.bringyour.sdk.SidecarGitPerson
import com.bringyour.sdk.SidecarGitRepository
import com.bringyour.sdk.SidecarGitSnapshot
import com.bringyour.sdk.SidecarGitViewController
import com.bringyour.sdk.StringList
import com.bringyour.sdk.Sub

/** What Settings > Agents > Git and sign-ins draws: the sdk's SidecarGitSnapshot. It never holds a private key. */
@Immutable
internal data class GitUi(
    val read: PageRead,
    // a SidecarGitRefused* value, "" where hosts outside URnetwork can be used
    val offId: String = "",
    val canChange: Boolean = false,
    val person: GitPerson? = null,
    val suggested: GitPerson? = null,
    // a SidecarGitAddress* value: whether the suggested address receives mail
    val addressId: String = "",
    // a SidecarGitAskPerson* value
    val askPersonId: String = "",
    val keys: List<GitKey> = emptyList(),
    val hosts: List<GitHost> = emptyList(),
    val repositories: List<GitRepository> = emptyList(),
    val unreadCount: Int = 0,
    // a SidecarGitAct* value, "" while nothing is on its way
    val actId: String = "",
    val actKey: String = "",
    val ask: GitAsk? = null,
    val notice: GitNotice = GitNotice(),
    // the key that goes to a host now
    val newKey: GitKey? = null,
)

/** The name and address on the person's commits. */
@Immutable
internal data class GitPerson(val name: String, val email: String)

@Immutable
internal data class GitFingerprint(val typeName: String, val text: String)

/** One of the person's SSH keys, by its public half. */
@Immutable
internal data class GitKey(
    val key: String,
    val name: String = "",
    val unread: Boolean = false,
    val publicLine: String = "",
    val fingerprint: GitFingerprint? = null,
    val brought: Boolean = false,
    val savedAtMillis: Long = 0,
    val here: Boolean = true,
    // the devices that had it and are the person's no more, "" for one of no known name
    val formerDeviceNames: List<String> = emptyList(),
    val repositoryNames: List<String> = emptyList(),
    val hostNames: List<String> = emptyList(),
)

@Immutable
internal data class GitHost(
    val name: String,
    val known: Boolean = false,
    val keysPageUrl: String = "",
    val fingerprints: List<GitFingerprint> = emptyList(),
    val confirmedAtMillis: Long = 0,
    val needsOwnConnection: Boolean = false,
    val ownConnection: Boolean = false,
    val repositoryNames: List<String> = emptyList(),
)

@Immutable
internal data class GitRepository(
    val name: String,
    val address: String = "",
    val hostName: String = "",
    val keyKey: String = "",
    val keyName: String = "",
    val allowedAtMillis: Long = 0,
    // a SidecarGitRefused* value, "" for nothing known against it
    val blockedId: String = "",
    // agents on the person's cloud computers may use it too
    val cloudComputers: Boolean = false,
)

/** A question on the way of what is added: a SidecarGitAsk* value and what it is about. */
@Immutable
internal data class GitAsk(val id: String, val hostName: String, val repositoryName: String = "", val fingerprint: GitFingerprint? = null)

/** How the last act went: a SidecarGitNotice* value, and why it was refused. */
@Immutable
internal data class GitNotice(
    val id: String = "",
    val name: String = "",
    val hostName: String = "",
    val refusalId: String = "",
    val fingerprint: GitFingerprint? = null,
)

/** The sdk's git controller (SidecarGitViewController), which decides everything of the page. */
internal class SdkGitController(override val viewController: SidecarGitViewController) : KitController<SidecarGitSnapshot, GitUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarGitSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarGitSnapshot): Long = snapshot.version

    // its lists are short, so each snapshot has them whole
    override fun read(snapshot: SidecarGitSnapshot, previous: GitUi?): GitUi {
        val keys = snapshot.keys
        val hosts = snapshot.hosts
        val repositories = snapshot.repositories
        return GitUi(
            read = snapshot.read.toPage(),
            offId = snapshot.offId,
            canChange = snapshot.canChange,
            person = snapshot.person?.let(::person),
            suggested = snapshot.suggested?.let(::person),
            addressId = snapshot.addressId,
            askPersonId = snapshot.askPersonId,
            keys = sdkValues(keys.len(), keys::get, ::key),
            hosts = sdkValues(hosts.len(), hosts::get, ::host),
            repositories = sdkValues(repositories.len(), repositories::get, ::repository),
            unreadCount = snapshot.unreadCount.toInt(),
            actId = snapshot.actId,
            actKey = snapshot.actKey,
            ask = snapshot.ask?.let { GitAsk(it.id, it.hostName, it.repositoryName, it.fingerprint?.let(::fingerprint)) },
            notice = GitNotice(
                snapshot.noticeId, snapshot.noticeName, snapshot.noticeHostName, snapshot.refusalId,
                snapshot.noticeFingerprint?.let(::fingerprint),
            ),
            newKey = snapshot.newKey?.let(::key),
        )
    }

    private fun person(person: SidecarGitPerson) = GitPerson(person.name, person.email)

    private fun fingerprint(fingerprint: SidecarGitFingerprint) = GitFingerprint(fingerprint.typeName, fingerprint.text)

    private fun names(list: StringList?): List<String> = if (list == null) emptyList() else sdkValues(list.len(), list::get) { it }

    private fun key(key: SidecarGitKey) = GitKey(
        key = key.key,
        name = key.name,
        unread = key.unread,
        publicLine = key.publicLine,
        fingerprint = key.fingerprint?.let(::fingerprint),
        brought = key.brought,
        savedAtMillis = key.savedAtMillis,
        here = key.here,
        formerDeviceNames = names(key.formerDeviceNames),
        repositoryNames = names(key.repositoryNames),
        hostNames = names(key.hostNames),
    )

    private fun host(host: SidecarGitHost): GitHost {
        val fingerprints = host.fingerprints
        return GitHost(
            name = host.name,
            known = host.known,
            keysPageUrl = host.keysPageUrl,
            fingerprints = if (fingerprints == null) emptyList() else sdkValues(fingerprints.len(), fingerprints::get, ::fingerprint),
            confirmedAtMillis = host.confirmedAtMillis,
            needsOwnConnection = host.needsOwnConnection,
            ownConnection = host.ownConnection,
            repositoryNames = names(host.repositoryNames),
        )
    }

    private fun repository(repository: SidecarGitRepository) = GitRepository(
        name = repository.name,
        address = repository.address,
        hostName = repository.hostName,
        keyKey = repository.keyKey,
        keyName = repository.keyName,
        allowedAtMillis = repository.allowedAtMillis,
        blockedId = repository.blockedId,
        cloudComputers = repository.cloudComputers,
    )

    override fun close() = viewController.close()
}
