package com.bringyour.network.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.git.GitActions
import com.bringyour.network.ui.bot.git.GitAddFields
import com.bringyour.network.ui.bot.git.GitAsk
import com.bringyour.network.ui.bot.git.GitFingerprint
import com.bringyour.network.ui.bot.git.GitFrame
import com.bringyour.network.ui.bot.git.GitHost
import com.bringyour.network.ui.bot.git.GitHostDetail
import com.bringyour.network.ui.bot.git.GitHostKey
import com.bringyour.network.ui.bot.git.GitHostKeyFoot
import com.bringyour.network.ui.bot.git.GitKey
import com.bringyour.network.ui.bot.git.GitKeyActions
import com.bringyour.network.ui.bot.git.GitKeyDetail
import com.bringyour.network.ui.bot.git.GitKeyFields
import com.bringyour.network.ui.bot.git.GitKeyFoot
import com.bringyour.network.ui.bot.git.GitKeyForm
import com.bringyour.network.ui.bot.git.GitKeySteps
import com.bringyour.network.ui.bot.git.GitNotice
import com.bringyour.network.ui.bot.git.GitPages
import com.bringyour.network.ui.bot.git.GitPerson
import com.bringyour.network.ui.bot.git.GitPersonFields
import com.bringyour.network.ui.bot.git.GitPersonWait
import com.bringyour.network.ui.bot.git.GitPrivateKey
import com.bringyour.network.ui.bot.git.GitRepository
import com.bringyour.network.ui.bot.git.GitRepositoryDetail
import com.bringyour.network.ui.bot.git.GitUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Settings > Agents > Git and sign-ins, and its sheets, over sample values: no host, key or address here is anybody's. */
class BotGitScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun page() = page("bot-git-compact", sample)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun pageExpanded() = page("bot-git-expanded", sample)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun pageRightToLeft() = page("bot-git-rtl", sample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nothingYet() = page("bot-git-first", GitUi(shown, canChange = true, hosts = listOf(known)))

    // the team turned it off, a commit wants the name, and a host shows another key
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun refused() = page("bot-git-refused", sample.copy(
        person = null, askPersonId = Sdk.SidecarGitAskPersonCommit, offId = Sdk.SidecarGitRefusedOff, unreadCount = 2,
        notice = GitNotice(Sdk.SidecarGitNoticeRefused, "git.example", "git.example", Sdk.SidecarGitRefusedHostChanged, fingerprint),
    ))

    // the other sign-ins stay, whatever becomes of git
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unavailable() = page("bot-git-unavailable", GitUi(PageRead(KitShown(KitBody.Unavailable), errorId = Sdk.SidecarGitRefusedNotEnrolled)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun name() = sheet("bot-git-name", R.string.git_person) {
        GitPersonFields(
            sample.copy(addressId = Sdk.SidecarGitAddressFree), TextFieldValue("Dana"), TextFieldValue("git@dana.example"), true, {}, {}, {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun bringAKey() {
        val form = GitKeyForm().apply {
            brings = true
            take(GitPrivateKey("id_ed25519", ByteArray(1)))
        }
        val ui = sample.copy(notice = GitNotice(Sdk.SidecarGitNoticeRefused, refusalId = Sdk.SidecarGitRefusedWrongPassphrase))
        sheet("bot-git-key-bring", R.string.git_key_add, foot = { GitKeyFoot(form, ui, null, NoGitActions, onDismiss = {}) }) {
            GitKeyFields(form, ui, before = null, onChoose = {}, onPaste = {})
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun keyAtItsHost() = sheet("bot-git-key-steps", R.string.git_key_steps) {
        GitKeySteps(key, sample.hosts, GitNotice(Sdk.SidecarGitNoticeKeyReplaced, hostName = "known.example"))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun keyOfALostDevice() = sheet("bot-git-key", R.string.git_key, foot = { GitKeyActions(key) { _, _ -> } }) {
        GitKeyDetail(key.copy(formerDeviceNames = listOf("Old phone")), sample.hosts)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun addARepository() = sheet("bot-git-repository-add", R.string.git_repository_add) {
        GitAddFields(
            sample.copy(notice = GitNotice(Sdk.SidecarGitNoticeRefused, refusalId = Sdk.SidecarGitRefusedAddressNotSsh)),
            TextFieldValue("https://git.example/dana/notes"), repository = true,
        ) {}
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun hostKey() = sheet("bot-git-host-key", R.string.git_host_key_ask, foot = { GitHostKeyFoot(fingerprint, sample, NoGitActions) }) {
        GitHostKey(GitAsk(Sdk.SidecarGitAskHostKey, "git.example", "git.example/dana/notes", fingerprint), fingerprint)
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun repository() = sheet("bot-git-repository", R.string.programs_repository) {
        GitRepositoryDetail(sample.repositories[1].copy(cloudComputers = true), canChooseKey = true, onCloud = {}) {}
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun host() = sheet("bot-git-host", R.string.git_host) { GitHostDetail(sample.hosts[1]) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nameInBot() = window("bot-git-wait") {
        Box(Modifier.fillMaxSize().background(PageBackground).padding(KitSpace.edge)) { GitPersonWait {} }
    }

    private fun page(name: String, ui: GitUi) = window(name) { GitFrame(ui, NoGitActions, onBack = {}, pages = GitPages({}, {}, {})) }

    private fun window(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }

    // a sheet's own window is in no picture, so its inside is drawn
    private fun sheet(name: String, title: Int, foot: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable () -> Unit) = window(name) {
        Box(Modifier.fillMaxSize().background(PageBackground)) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(SheetBackground).padding(vertical = KitSpace.l)) {
                KitSheetContent(stringResource(title), foot) { content() }
            }
        }
    }

    private companion object {
        val shown = PageRead(kitShown("content", "", false))
        val fingerprint = GitFingerprint("Ed25519", "SHA256:0000000000000000000000000000000000000000000")
        val key = GitKey(
            "k1", "Dana's key", publicLine = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA Dana's key",
            fingerprint = fingerprint, savedAtMillis = System.currentTimeMillis() - 7_200_000,
            repositoryNames = listOf("known.example/dana/site", "git.example/dana/notes"), hostNames = listOf("known.example", "git.example"),
        )
        val known = GitHost("known.example", known = true, keysPageUrl = "https://known.example/settings/keys", fingerprints = listOf(fingerprint))
        val sample = GitUi(
            read = shown, canChange = true,
            person = GitPerson("Dana", "git@dana.example"), suggested = GitPerson("Dana", "git@dana.example"), addressId = Sdk.SidecarGitAddressThere,
            keys = listOf(key, GitKey("k2", "Laptop", here = false, fingerprint = GitFingerprint("RSA", fingerprint.text)), GitKey("k3", unread = true)),
            hosts = listOf(known, GitHost(
                "git.example", fingerprints = listOf(fingerprint), confirmedAtMillis = System.currentTimeMillis() - 7_200_000,
                needsOwnConnection = true, ownConnection = true, repositoryNames = listOf("git.example/dana/notes"),
            )),
            repositories = listOf(
                GitRepository("known.example/dana/site", "git@known.example:dana/site.git", "known.example", "k1", "Dana's key", System.currentTimeMillis() - 7_200_000),
                GitRepository(
                    "git.example/dana/notes", "git@git.example:dana/notes.git", "git.example", "k2", "Laptop", System.currentTimeMillis() - 7_200_000,
                    blockedId = Sdk.SidecarGitRefusedKeyWaiting,
                ),
            ),
        )
    }
}

private object NoGitActions : GitActions
