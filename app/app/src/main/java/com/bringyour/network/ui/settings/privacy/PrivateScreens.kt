package com.bringyour.network.ui.settings.privacy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.PasskeyEnd
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.SidecarHumanInputViewController
import com.bringyour.sdk.SidecarPrivacyViewController
import com.bringyour.sdk.SidecarPrivateInputs
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plain values, read off the main thread. A new binding has a distinct identity even if its values are the same. */
internal class PrivateReading(
    // what the page is of: the run, "" for Settings > Privacy, and the version an act on it names
    val run: String = "",
    val version: Long = 0,
    val prompt: PrivatePrompt? = null,
    val canRegister: Boolean = false,
    // Settings > Privacy, or one run's part of it
    val page: PrivacyUi? = null,
    // what redacting the text that was selected would reach
    val preview: PrivacyPreview? = null,
)

/** One private SDK controller per visible surface. The host owns the Sidecar. */
@HiltViewModel
class PrivateScreens @Inject constructor(
    private val access: SidecarSdkAccess,
    private val gate: SidecarAppGate,
    private val host: SidecarHost,
) : ViewModel() {
    private val current = MutableStateFlow<PrivateReading?>(null)
    internal val reading = current.asStateFlow()
    private var watching: Job? = null
    private var session: Session? = null

    /** A handler must belong to the very reading and enrollment on screen. */
    private class Session(
        val valid: () -> Boolean,
        val privacy: SidecarPrivacyViewController?,
        val input: SidecarHumanInputViewController?,
        val register: (() -> PasskeyEnd)?,
    )

    private val passkeyEndFlow = MutableStateFlow<PasskeyEnd?>(null)

    /** How the last attempt to make a passkey here ended, null before one and while one runs. It outlives the platform's page over this one. */
    internal val passkeyEnd = passkeyEndFlow.asStateFlow()

    /** Replace the entire binding on sign-out or reconnection. */
    internal fun show(run: String? = null, prompts: Boolean = false) {
        hide()
        watching = viewModelScope.launch {
            combine(host.state, access.sidecar, gate.open, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _, _ -> Unit
            }.collectLatest {
                current.value = null
                if (!gate.open.value || !sidecarSurfaceRuns(host.state.value)) return@collectLatest
                val owner = access.sidecar.value ?: return@collectLatest
                val enrolled = access.memberEnrollment(owner) ?: return@collectLatest
                fun valid() = gate.open.value && sidecarSurfaceRuns(host.state.value) &&
                    access.sidecar.value === owner && enrolled.verifiedForRead()

                var acquired: Session? = null
                val changed = Channel<Unit>(Channel.CONFLATED)
                var sub: Sub? = null
                try {
                    // Retain ownership across cancellation while returning to Main.
                    withContext(Dispatchers.IO) {
                        if (!valid()) return@withContext
                        val privacy = when {
                            prompts -> null
                            run != null -> owner.openRunPrivacyViewController(run)
                            else -> owner.openPrivacyViewController()
                        }
                        val input = if (prompts) owner.openHumanInputViewController() else null
                        if (privacy != null || input != null) {
                            val register = if (privacy != null && run == null) {
                                runCatching { access.presenceRegistration(owner, enrolled) }.getOrNull()
                            } else null
                            acquired = Session(::valid, privacy, input, register)
                        }
                    }
                    val reading = acquired ?: return@collectLatest
                    session = reading
                    withContext(Dispatchers.IO) {
                        sub = reading.privacy?.addListener { changed.trySend(Unit) }
                            ?: reading.input?.addListener { changed.trySend(Unit) }
                        reading.privacy?.start()
                        reading.input?.start()
                    }
                    changed.trySend(Unit)
                    for (signal in changed) {
                        val next = withContext(Dispatchers.IO) {
                            val privacy = reading.privacy?.snapshot
                            val data = PrivateReading(
                                run = privacy?.run.orEmpty(),
                                version = privacy?.version ?: 0,
                                prompt = reading.input?.snapshot?.toUi(),
                                canRegister = reading.register != null,
                                page = privacy?.toUi(),
                                preview = privacy?.preview?.toUi(),
                            )
                            data.takeIf { valid() }
                        }
                        if (session === reading) current.value = next
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the surface unavailable until the next valid binding.
                } finally {
                    val reading = acquired
                    if (session === reading) {
                        session = null
                        current.value = null
                    }
                    changed.close()
                    withContext(NonCancellable + Dispatchers.IO) {
                        sub?.close()
                        reading?.privacy?.close()
                        reading?.input?.close()
                    }
                }
            }
        }
    }

    /** Retire all rows immediately. An unanswered prompt stays with the host. */
    internal fun hide() {
        session = null
        current.value = null
        watching?.cancel()
        watching = null
    }

    /** Release any transferred buffer even if a coroutine never reaches IO. */
    private fun act(
        displayed: PrivateReading,
        release: () -> Unit = {},
        action: suspend (Session) -> Unit,
    ) {
        val bound = session
        if (bound == null || displayed !== current.value) {
            release()
            return
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                withContext(Dispatchers.IO) {
                    if (displayed === current.value && bound.valid()) action(bound)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Native errors never enter a snackbar, log or saved application state.
                if (session === bound && displayed === current.value && displayed.prompt == null) {
                    current.value = null
                }
            } finally {
                release()
            }
        }
    }

    /** Shows the rows with [text] in a section, all with none. The controller answers with a reading of the same version. */
    internal fun narrow(displayed: PrivateReading, text: String, sectionId: String) = act(displayed) {
        it.privacy?.setSection(sectionId)
        it.privacy?.setSearch(text)
    }

    /** The explicit confirmation belongs to the exact settings reading that displayed it. */
    internal fun register(displayed: PrivateReading) = act(displayed) {
        val register = it.register ?: return@act
        passkeyEndFlow.value = null
        passkeyEndFlow.value = register()
        // the action is spent. Under the platform's page this reading went, and coming back made the next one
        if (displayed === current.value) withContext(Dispatchers.Main) { show() }
    }

    /** Read the live list, leaving a visible confirmation untouched. */
    internal fun refresh(displayed: PrivateReading) =
        act(displayed) { it.privacy?.refresh() }

    /** Submit a displayed SDK ordinal. The controller validates all choices. */
    internal fun decide(displayed: PrivateReading, index: Long, keep: Boolean, all: Boolean) =
        act(displayed) { it.privacy?.decide(displayed.version, index, keep, all) }

    /** The controller retains the exact item from confirmation. */
    internal fun erase(displayed: PrivateReading, index: Long) =
        act(displayed) { it.privacy?.erase(displayed.version, index) }

    /** Direct from the selected range. No clipboard or navigation argument. */
    internal fun preview(displayed: PrivateReading, bytes: ByteArray) =
        act(displayed, { bytes.fill(0) }) { it.privacy?.preview(displayed.version, bytes) }

    /** The displayed preview can be committed only once. */
    internal fun confirm(displayed: PrivateReading, confirmed: Boolean) =
        act(displayed) { it.privacy?.confirmPreview(displayed.version, confirmed) }

    /** The core verifies the device signature and live presence after this handoff. */
    internal fun submit(displayed: PrivateReading, fields: SidecarPrivateInputs) =
        act(displayed, fields::close) { it.input?.submit(displayed.prompt!!.version, fields) }

    /** Reject the current request only. */
    internal fun decline(displayed: PrivateReading) =
        act(displayed) { it.input?.decline(displayed.prompt!!.version) }

    /** The person read why the last request ended. */
    internal fun dismissEnded(displayed: PrivateReading) = act(displayed) { it.input?.dismissEnded() }
}
