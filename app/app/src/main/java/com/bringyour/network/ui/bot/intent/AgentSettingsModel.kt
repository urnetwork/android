package com.bringyour.network.ui.bot.intent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface SettingsChange {
    data class Personal(val value: PreferenceChange) : SettingsChange
    data class Open(val value: OpenWorkChange) : SettingsChange
}

internal sealed interface SettingsPage {
    data object Loading : SettingsPage
    data object Unavailable : SettingsPage
    class Ready(
        val personal: AgentPreferences?,
        val open: OpenWorkPreferences?,
        val candidates: List<String>,
        val current: () -> Boolean,
    ) : SettingsPage
}

/**
 * Every displayed page belongs to one observed enrollment. Neither a restored route nor
 * returning to the same account after a switch restores the rights of an earlier page.
 */
@HiltViewModel
internal class AgentSettingsModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val folders: WorkspaceFolders,
) : ViewModel() {
    internal var page: SettingsPage by mutableStateOf(SettingsPage.Loading)
        private set
    private var visible = false
    private var job: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { refresh() }
        }
    }

    internal fun visible(value: Boolean) {
        visible = value
        refresh()
    }

    internal fun refresh() {
        job?.cancel()
        page = SettingsPage.Loading
        if (!visible) return
        val sidecar = access.sidecar.value
        val signIn = sidecar?.let { access.teamSignIn(it) }
        if (sidecar == null || signIn == null || !signIn.current || !sidecarSurfaceRuns(host.state.value)) {
            page = SettingsPage.Unavailable
            return
        }
        fun current() = access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value)
        job = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val operation = this
                runCatching {
                    check(operation.isActive && current())
                    val member = checkNotNull(access.memberEnrollment(sidecar))
                    val same = { current() && member.observationCurrent }
                    val source = SettingsSource(sidecar, folders) {
                        check(operation.isActive && same() && member.verifiedForRead() && same() && operation.isActive)
                    }
                    source.page(same)
                }.getOrNull()
            }
            if (isActive && visible) page = result?.takeIf { it.current() } ?: SettingsPage.Unavailable
        }
    }

    /** No automatic resubmission on a refusal, cancellation, changed vault or lost response. */
    internal fun confirm(shown: SettingsPage.Ready, change: SettingsChange) {
        if (page !== shown || !visible) return
        job?.cancel()
        val sidecar = access.sidecar.value
        if (sidecar == null || !shown.current()) {
            page = SettingsPage.Unavailable
            return
        }
        page = SettingsPage.Loading
        job = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val operation = this
                runCatching {
                    check(operation.isActive && shown.current())
                    val member = checkNotNull(access.memberEnrollment(sidecar))
                    val source = SettingsSource(sidecar, folders) {
                        check(operation.isActive && shown.current() && member.verifiedForRead())
                        check(member.observationCurrent && shown.current() && operation.isActive)
                    }
                    source.confirm(shown, change)
                }
            }
            if (isActive && visible) {
                if (result.isSuccess && shown.current()) refresh() else page = SettingsPage.Unavailable
            }
        }
    }
}

/** Settings reads use the member config, never a new foreground Harness. */
private class SettingsSource(
    private val sidecar: Sidecar,
    private val folders: WorkspaceFolders,
    private val verify: () -> Unit,
) : PreferenceWriter, OpenWorkWriter {
    private val preferences by lazy { checked { checkNotNull(sidecar.harnessPreferences()) } }
    private val threads by lazy { checked { checkNotNull(sidecar.threads()) } }

    private fun <T> checked(action: () -> T): T {
        verify()
        return action().also { verify() }
    }

    private fun personal() = checked { AgentPreferences.read(preferences.instructions()) }

    private fun openWork(): OpenWorkPreferences {
        val digest = runCatching { checked { OpenWorkPreferences.readDigest(threads.list()) } }.getOrNull()
        val policies = runCatching { checked { OpenWorkPreferences.readPolicies(threads.policies()) } }.getOrNull()
        val registered = runCatching {
            RegisteredFolders.load(
                registrations = { checked { threads.folders() } },
                snapshot = { checked { threads.folderCoverage() } },
            )
        }.getOrNull()
        return OpenWorkPreferences(digest, policies, registered?.paths, registered?.coverage.orEmpty())
    }

    fun page(current: () -> Boolean): SettingsPage.Ready = checked {
        val personal = runCatching { personal() }.getOrNull()
        val open = openWork().takeIf { it.digest != null || it.policies != null || it.folders != null }
        check(personal != null || open != null)
        val candidates = open?.folders?.let { selected ->
            checked { folders.available(sidecar) - selected.toSet() }
        }.orEmpty()
        SettingsPage.Ready(personal, open, candidates, current)
    }

    fun confirm(shown: SettingsPage.Ready, change: SettingsChange) = checked {
        when (change) {
            is SettingsChange.Personal ->
                checkNotNull(shown.personal).applyConfirmed(personal(), change.value, this)
            is SettingsChange.Open -> {
                val allowed = { path: String -> path in shown.candidates && path in folders.available(sidecar) }
                checkNotNull(shown.open).applyConfirmed(openWork(), change.value, allowed, this)
            }
        }
    }

    override fun edit(vault: String, before: String, text: String) =
        checked { preferences.setInstructions(vault, before, text, true) }

    override fun timing(vault: String, beforeJson: String, nextJson: String) =
        checked { preferences.setParallelDefaults(vault, beforeJson, nextJson, true) }

    override fun limit(vault: String, beforeJson: String, nextJson: String) =
        checked { preferences.setDeadlineDefaults(vault, beforeJson, nextJson, true) }

    override fun weekly(scheduleJson: String) = checked { threads.setWeekly(scheduleJson) }
    override fun revoke(policyJson: String) = checked { threads.revoke(policyJson) }
    override fun add(path: String) = checked { threads.addFolder(path) }
    override fun remove(path: String) = checked { threads.removeFolder(path) }
}
