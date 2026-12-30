package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.settings.skills.SkillLibraryProblem
import com.bringyour.sdk.Sdk

/** What the skills' page asks its controller for, and where it leads. */
internal interface SkillsActions {
    fun refresh() = Unit
    fun search(text: String) = Unit
    fun open(key: String) = Unit
    fun openImport(key: String) = Unit
    fun link() = Unit

    /** Copies one of the library's skills into the person's own. */
    fun getLibrary(key: String) = Unit
}

/** T54 in its frame, drawn from state alone: the person's imports, the release's skills by category, then what a search finds in SkillHub's library. */
@Composable
internal fun SkillsFrame(ui: SkillsUi?, host: SidecarHostState, actions: SkillsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val search = ui?.search.orEmpty().trim()
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read = read, host = host, empty = stringResource(R.string.skills_none), failed = failed)
    val importsRead = ui?.importsRead ?: pageReadOf(host)
    val importWords = pageWords(read = importsRead, host = host, empty = "", failed = stringResource(R.string.skills_imports_failed))
    val mine = stringResource(R.string.skills_mine)
    val notYet = ui?.notYet == true
    val intro = stringResource(if (notYet) R.string.not_available_yet else R.string.skills_intro)
    val release = stringResource(R.string.skills_folder)
    // no answer yet for the search as it stands: that the one before found nothing says nothing of it
    val libraryRead = ui?.libraryRead?.let { if (it.refreshing && it.shown.body == KitBody.Empty) PageRead(KitShown(KitBody.Skeleton)) else it }
        // the library isn't on this device
        ?.takeIf { it.shown.body != KitBody.Unavailable }
    val libraryWords = libraryRead?.let {
        pageWords(it, host, empty = stringResource(R.string.search_none_found, search), failed = stringResource(R.string.skill_library_alone_unread))
    }
    val outside = stringResource(R.string.skill_library_from)
    // where SkillHub's stand under it, it speaks for the release alone
    val none = stringResource(if (libraryRead == null) R.string.search_none_found else R.string.skills_none_found, search)
    val categories = ui?.categories.orEmpty().associate { (name, _) -> name to categoryWord(name) }
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.search.orEmpty())) }
    KitSearchAgain(ui?.search, { typed.text }, actions::search)
    KitScreen(
        title = stringResource(R.string.skills_featured),
        onBack = onBack,
        action = if (read.isLoading || notYet) null else KitAction(stringResource(R.string.skills_link), onClick = actions::link),
    ) {
        KitColumn {
            // the person's own stand first, whatever the release's own read says
            if (ui != null && (ui.imports.isNotEmpty() || importsRead.shown.retry)) {
                title(mine)
                read(importsRead.shown, importWords, onRetry = actions::refresh, key = "imports", inCard = true) {
                    rows(ui.imports, key = { "import:" + it.key }) { ImportRow(it) { actions.openImport(it.key) } }
                }
            }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null) return@read
                // who has some already knows what they are
                if (notYet || ui.imports.isEmpty()) note(intro, key = "intro")
                block("search") {
                    KitSearch(
                        value = typed,
                        onChange = {
                            val changed = it.text != typed.text
                            typed = it
                            if (changed) actions.search(it.text)
                        },
                        label = stringResource(R.string.skills_search),
                    )
                }
                if (ui.matchCount == 0) note(none, key = "none")
                for ((name, skills) in ui.categories) {
                    title(categories.getValue(name), key = "category:$name")
                    rows(skills, key = { "skill:" + it.key }) { SkillRow(it, notYet) { actions.open(it.key) } }
                }
                note(release, key = "release")
            }
            if (libraryRead != null && libraryWords != null) {
                title(outside)
                read(libraryRead.shown, libraryWords, onRetry = actions::refresh, key = "library", inCard = true) {
                    rows(ui?.library.orEmpty(), { "library:" + it.key }) { LibrarySkillRow(it) { actions.getLibrary(it.key) } }
                }
            }
        }
    }
}

@Composable
private fun SkillRow(skill: Skill, notYet: Boolean, onOpen: () -> Unit) {
    KitRow(
        title = skill.name,
        supporting = skill.summary,
        end = when {
            skill.hasUpdate -> KitEnd.Chip(stringResource(R.string.skills_update_available), KitTone.Info)
            skill.imported -> KitEnd.Go(stringResource(R.string.programs_imported))
            // 0 is no price to tell, not one of nothing
            notYet || skill.pricePerHourNanoUsd == 0L -> KitEnd.Go()
            else -> KitEnd.Go(perHour(skill.pricePerHourNanoUsd))
        },
        onClick = onOpen,
    )
}

/** One of SkillHub's skills. Nobody at URnetwork read it, so whose it is and its licence stand with what it says of itself. */
@Composable
private fun LibrarySkillRow(skill: LibrarySkill, onGet: () -> Unit) {
    val get = stringResource(R.string.skills_get)
    KitRow(
        title = untrusted(skill.name),
        supporting = listOfNotNull(untrusted(skill.description), kitFacts(untrusted(skill.repository), untrusted(skill.licence)))
            .filter { it.isNotEmpty() }.joinToString("\n"),
        end = when {
            skill.owned -> KitEnd.Value(stringResource(R.string.skill_library_owned))
            skill.getting -> KitEnd.Busy(get)
            else -> KitEnd.Act(KitAction(get, onClick = onGet))
        },
    )
    SkillLibraryProblem(skill.errorId, skill.errorText)
}

/** "$0.12 an hour", a price and not a balance. */
@Composable
internal fun perHour(nanoUsd: Long): String =
    stringResource(R.string.skills_an_hour, kitMoney(nanoUsd, KitMoney.Price, LocalConfiguration.current.locales[0]))

@Composable
private fun ImportRow(item: SkillImport, onOpen: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val dot = phaseDot(item.phaseId)
    val word = phaseWord(item.phaseId)
    KitRow(
        title = untrusted(item.name),
        supporting = kitFacts(
            if (item.warning == null) null else stringResource(R.string.skills_withdrawn),
            if (item.hasUpdate) stringResource(R.string.skills_update_available) else null,
            stringResource(R.string.skills_spent) + " " + kitMoney(item.spentNanoUsd, KitMoney.Balance, locale),
        ),
        end = when {
            item.warning != null -> KitEnd.Chip(word, KitTone.Danger)
            dot != null -> KitEnd.Status(dot, word)
            else -> KitEnd.Go(word)
        },
        onClick = onOpen,
    )
}

/** Where an import stands, in the person's words. */
@Composable
internal fun phaseWord(phaseId: String): String = stringResource(
    when (phaseId) {
        Sdk.SidecarSkillPhaseApproval -> R.string.bot_run_approval_title
        Sdk.SidecarSkillPhaseFetch -> R.string.skills_phase_fetch
        Sdk.SidecarSkillPhaseSetup, Sdk.SidecarSkillPhaseInstall -> R.string.skills_phase_setup
        Sdk.SidecarSkillPhaseSnapshot -> R.string.skills_phase_snapshot
        Sdk.SidecarSkillPhaseReady -> R.string.bot_harnesses_ready
        Sdk.SidecarSkillPhaseRunning -> R.string.programs_section_running
        Sdk.SidecarSkillPhaseWaking -> R.string.skills_phase_waking
        Sdk.SidecarSkillPhaseStopping -> R.string.skills_phase_stopping
        Sdk.SidecarSkillPhaseStopped -> R.string.program_status_stopped
        Sdk.SidecarSkillPhaseFailed -> R.string.program_status_failed
        else -> R.string.templates_unavailable
    },
)

private fun phaseDot(phaseId: String): KitDot? = when (phaseId) {
    Sdk.SidecarSkillPhaseRunning -> KitDot.Working
    Sdk.SidecarSkillPhaseReady -> KitDot.Good
    Sdk.SidecarSkillPhaseApproval, Sdk.SidecarSkillPhaseFetch, Sdk.SidecarSkillPhaseSetup, Sdk.SidecarSkillPhaseInstall,
    Sdk.SidecarSkillPhaseSnapshot, Sdk.SidecarSkillPhaseWaking, Sdk.SidecarSkillPhaseStopping,
    -> KitDot.Waiting
    Sdk.SidecarSkillPhaseFailed -> KitDot.Failed
    Sdk.SidecarSkillPhaseStopped -> KitDot.Idle
    else -> null
}

/** One of the release's five categories; another keeps the release's own word. */
@Composable
private fun categoryWord(name: String): String = when (name) {
    "Engineering" -> stringResource(R.string.skills_category_engineering)
    "Apps and media" -> stringResource(R.string.skills_category_media)
    "Documents and data" -> stringResource(R.string.skills_category_data)
    "Business and writing" -> stringResource(R.string.skills_category_writing)
    "Infrastructure and security" -> stringResource(R.string.skills_category_security)
    else -> name
}

/** The person's imports on another page (T2), each with where it stands. */
@Composable
internal fun InstalledSkills(ui: SkillsUi, onOpen: (String) -> Unit) {
    if (ui.imports.isEmpty()) return
    KitGroup { ui.imports.forEach { item -> ImportRow(item) { onOpen(item.key) } } }
}

/** A name on each row with its text, for the commands and the values of a source: all of it untrusted. */
internal fun KitColumnScope.facts(title: String, facts: List<SkillFact>, key: String) {
    if (facts.isEmpty()) return
    title(title, key = "$key-title")
    rows(facts, key = { key + ":" + it.name + ":" + it.text }) { KitRow(title = untrusted(it.name), supporting = untrusted(it.text).ifEmpty { null }) }
}
