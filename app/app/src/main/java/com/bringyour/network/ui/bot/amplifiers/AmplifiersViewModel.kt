package com.bringyour.network.ui.bot.amplifiers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.bot.BotDeadlineCard
import com.bringyour.network.ui.bot.BotDeadlineJson
import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.bot.agents.BotHarnessHolder
import com.bringyour.network.ui.bot.models.ModelTask
import com.bringyour.network.ui.bot.models.PickerListing
import com.bringyour.network.ui.bot.models.PickerRow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class AmplifierScope(
    val agent: String = "",
    val worker: String = "",
    val task: String = "",
    val memoryOnly: Boolean = false,
) {
    override fun toString() = "AmplifierScope"
}

internal class AmplifierPage(
    val scope: AmplifierScope,
    val memory: MemoryPage?,
    val mentors: MentorChoices?,
    val listing: PickerListing?,
    val deadline: BotDeadlineCard?,
    val current: () -> Boolean,
) {
    val worker = listing?.singleModels()?.rows?.singleOrNull { it.id == scope.worker && it.enabled && it.signed }
    val configured = mentors?.choice(scope.agent)?.takeUnless { it.isBlank() || it == "none" }
    val recommended = worker?.let { it.pair(requireNotNull(listing)) }

    fun candidate(name: String): PickerRow? = listing?.singleModels()?.rows?.singleOrNull {
        it.id == name && it.signed && it.enabled && it.worker?.name != worker?.worker?.name
    }

    fun check(choice: MentorChoice) {
        require(scope.agent == choice.agent && mentors != null)
        if (choice.model == "none") {
            require(!choice.acknowledge)
            return
        }
        val selected = requireNotNull(candidate(choice.model))
        val target = requireNotNull(selected.worker)
        if (scope.agent.isEmpty()) {
            require(!choice.acknowledge)
        } else {
            val label = requireNotNull(worker?.worker).label
            require(label.isNotBlank() && target.label.isNotBlank())
            require(choice.acknowledge == (label != target.label))
        }
    }
}

/** Settings reads memory without starting an agent. Mentors use the run's existing harness. */
@HiltViewModel
internal class AmplifiersViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val harnesses: BotHarnessHolder,
) : ViewModel() {
    var page by mutableStateOf<AmplifierPage?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    private var scope: AmplifierScope? = null
    private var job: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { show(scope) }
        }
    }

    fun show(target: AmplifierScope?) {
        scope = target
        reload()
    }

    fun memory(shown: AmplifierPage, change: MemoryChange) {
        if (!saving && page === shown && shown.current()) reload(shown, memoryChange = change)
    }

    fun mentor(shown: AmplifierPage, choice: MentorChoice) {
        if (!saving && page === shown && shown.current()) reload(shown, choice = choice)
    }

    private fun reload(
        shown: AmplifierPage? = null,
        memoryChange: MemoryChange? = null,
        choice: MentorChoice? = null,
    ) {
        job?.cancel()
        page = null
        saving = shown != null
        failed = false
        val target = scope ?: return
        val sidecar = access.sidecar.value
        val signIn = sidecar?.let { access.teamSignIn(it) }
        if (sidecar == null || signIn == null || !signIn.current || !sidecarSurfaceRuns(host.state.value)) {
            failed = true
            saving = false
            return
        }
        fun same() = access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value)
        job = viewModelScope.launch {
            val operation = this
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    check(operation.isActive && same())
                    val member = checkNotNull(access.memberEnrollment(sidecar))
                    fun current() = same() && member.observationCurrent
                    fun guard() = check(operation.isActive && current() && member.verifiedForRead() && current())
                    guard()
                    val prefs = sidecar.harnessPreferences()
                    val harness = if (target.memoryOnly) null else harnesses.harnessOf(sidecar)
                    fun memory(): MemoryPage {
                        guard()
                        return MemoryPage.read(prefs.memory())
                    }
                    fun mentors(): MentorChoices? {
                        if (harness == null) return null
                        guard()
                        check(harnesses.harnessOf(sidecar) === harness)
                        return SidecarJson.decodeFromString(harness.mentors())
                    }
                    fun picker(): PickerListing? {
                        if (target.memoryOnly) return null
                        val task = ModelTask.entries.firstOrNull { it.id == target.task } ?: ModelTask.CHAT
                        guard()
                        return PickerListing.read(sidecar.models().picker(task.id, true), task)
                    }
                    if (shown != null) {
                        check(shown.scope == target && shown.current())
                        if (memoryChange != null) {
                            val snapshot = requireNotNull(shown.memory)
                            check(memory() == snapshot)
                            val payload = snapshot.request(memoryChange)
                            guard()
                            check(shown.current())
                            prefs.editMemory(payload, true)
                        } else if (choice != null) {
                            shown.check(choice)
                            check(mentors() == shown.mentors && picker() == shown.listing)
                            guard()
                            check(shown.current() && harnesses.harnessOf(sidecar) === harness)
                            requireNotNull(harness).setMentor(choice.agent, choice.model, choice.acknowledge, true)
                        }
                    }
                    val deadline = runCatching {
                        if (target.agent.isBlank() || harness == null) return@runCatching null
                        guard()
                        val agent = BotRunJson.harnessAgents(harness.agents()).single { it.name == target.agent }
                        guard()
                        BotDeadlineJson.decode(agent.agent, harness.runCard(agent.agent)).takeIf {
                            it.pair.agent == agent.agent && it.pair.run == agent.run && it.pair.valid()
                        }
                    }.getOrNull()
                    val memory = runCatching { memory() }.getOrNull()
                    val mentors = runCatching { mentors() }.getOrNull()
                    val listing = runCatching { picker() }.getOrNull()
                    guard()
                    check(memory != null || mentors != null || deadline != null)
                    AmplifierPage(target, memory, mentors, listing, deadline, ::current)
                }
            }
            if (isActive) {
                page = result.getOrNull()?.takeIf { it.current() }
                failed = page == null
                saving = false
            }
        }
    }
}
