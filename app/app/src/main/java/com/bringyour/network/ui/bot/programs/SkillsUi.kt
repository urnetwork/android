package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.toUi
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarSkill
import com.bringyour.sdk.SidecarSkillFact
import com.bringyour.sdk.SidecarSkillFactList
import com.bringyour.sdk.SidecarSkillFile
import com.bringyour.sdk.SidecarSkillGetSnapshot
import com.bringyour.sdk.SidecarSkillGetViewController
import com.bringyour.sdk.SidecarSkillImport
import com.bringyour.sdk.SidecarSkillImportSnapshot
import com.bringyour.sdk.SidecarSkillImportViewController
import com.bringyour.sdk.SidecarSkillItem
import com.bringyour.sdk.SidecarSkillLicence
import com.bringyour.sdk.SidecarSkillLicenceList
import com.bringyour.sdk.SidecarSkillOffer
import com.bringyour.sdk.SidecarSkillPreview
import com.bringyour.sdk.SidecarSkillPull
import com.bringyour.sdk.SidecarSkillUpdate
import com.bringyour.sdk.SidecarSkillValues
import com.bringyour.sdk.SidecarSkillWarning
import com.bringyour.sdk.SidecarSkillsSnapshot
import com.bringyour.sdk.SidecarSkillsViewController

/** T54: the release's skills, and the person's imports (sdk, sidecar_skills_view_controller.go). */
@Immutable
internal data class SkillsUi(
    val read: PageRead,
    val search: String = "",
    // by the release's category
    val categories: List<Pair<String, List<Skill>>> = emptyList(),
    val skillCount: Int = 0,
    val matchCount: Int = 0,
    val importsRead: PageRead,
    // those with a warning first
    val imports: List<SkillImport> = emptyList(),
    // nothing can be imported yet: the skills are read, and no more
    val notYet: Boolean = false,
    // what the search finds in SkillHub's library on this device, null for no search
    val libraryRead: PageRead? = null,
    val library: List<LibrarySkill> = emptyList(),
)

/** One of SkillHub's skills, in its author's own words: all of them are untrusted, the repository too, which is no link. */
@Immutable
internal data class LibrarySkill(
    val key: String,
    val name: String,
    val description: String,
    val repository: String,
    val licence: String,
    // the person has one of this name
    val owned: Boolean = false,
    val getting: Boolean = false,
    // why the last try to get it copied nothing, as BotAgentLibrary's
    val errorId: String = "",
    val errorText: String = "",
)

@Immutable
internal data class Skill(
    val key: String,
    val name: String,
    val summary: String,
    val detail: String,
    val repository: String,
    val commit: String,
    val date: String,
    val harness: String,
    val commands: List<SkillFact>,
    val sites: List<String>,
    val setupHosts: List<String>,
    val licences: List<SkillLicence>,
    val pricePerHourNanoUsd: Long,
    val imported: Boolean,
    val hasUpdate: Boolean,
)

/** A name with a text, both untrusted. */
@Immutable
internal data class SkillFact(val name: String, val text: String)

@Immutable
internal data class SkillLicence(val folder: String, val licence: String, val attribution: String, val notice: String, val before: String)

/** What an import runs with. */
@Immutable
internal data class SkillValues(
    val name: String,
    val source: String,
    val ref: String,
    val commit: String,
    val harness: String,
    val model: String,
    val size: String,
    val setupHosts: List<String>,
    val egress: String,
    val runtimeHosts: List<String>,
    val env: List<SkillFact>,
    val repository: String,
    val onCount: Int,
    val offCount: Int,
    val idleStopMinutes: Int,
    // the most that its setup may take
    val setupMinutes: Int,
    val budgetMonthNanoUsd: Long,
    val licences: List<SkillLicence>,
    val featured: Boolean,
) {
    /** Which version of which source a yes is to, whatever the person sets on it. */
    val asked get() = source + "\n" + ref + "\n" + commit
}

/** Who runs its machine, what that provider could see, and what machine and model cost. */
@Immutable
internal data class SkillOffer(
    val provider: String,
    val label: String,
    val pricePerHourNanoUsd: Long,
    val model: String,
    val inputNanoUsd: Long,
    val outputNanoUsd: Long,
    val cachedNanoUsd: Long,
)

@Immutable
internal data class SkillItem(
    val key: String,
    val name: String,
    val folder: String,
    val enabled: Boolean,
    val blocked: Boolean,
    val reason: String,
    val swaps: Boolean,
)

/** What an import would be. */
@Immutable
internal data class SkillPreview(
    val values: SkillValues,
    val offer: SkillOffer,
    // by the source's word for their kind, what runs by itself first
    val groups: List<Pair<String, List<SkillItem>>>,
    val itemCount: Int,
    val setupSites: List<SkillFact>,
    val notices: List<String>,
    val reach: DisclosureUi?,
)

/** T55 and T56: a skill of the release, or one from a link or a file, until it is imported. */
@Immutable
internal data class SkillGetUi(
    val read: PageRead,
    val skill: Skill? = null,
    val link: String = "",
    val canLink: Boolean = false,
    val linkFits: Boolean = false,
    val copyOf: String = "",
    val preview: SkillPreview? = null,
    val fields: List<SkillField> = emptyList(),
    val changed: Boolean = false,
    val review: ReviewUi = ReviewUi(),
    val receiptName: String = "",
    // an Sdk.SidecarSkillPhase* value
    val receiptPhaseId: String = "",
    // as of [SkillsUi]
    val notYet: Boolean = false,
)

/** A value as it is typed; [key] is an Sdk.SidecarSkillField* value. */
@Immutable
internal data class SkillField(val key: String, val text: String, val fits: Boolean)

@Immutable
internal data class SkillWarning(val code: String, val reason: String, val advice: String, val date: String, val commit: String)

@Immutable
internal data class SkillPull(
    val repository: String,
    val target: String,
    val branch: String,
    val base: String,
    val head: String,
    val title: String,
    val body: String,
    val commits: List<SkillFact>,
    val files: List<String>,
)

/** One import, as the list and its own page have it. */
@Immutable
internal data class SkillImport(
    val key: String,
    val name: String,
    // an Sdk.SidecarSkillPhase* value
    val phaseId: String,
    val values: SkillValues?,
    val spentNanoUsd: Long,
    val limitNanoUsd: Long,
    // "2026-12" in UTC, "" where the core does not say
    val period: String,
    val pricePerHourNanoUsd: Long,
    val commands: List<SkillFact>,
    val branches: List<Pair<String, SkillPull>>,
    val usage: List<SkillUse>,
    val setupStep: String,
    val log: String,
    val warning: SkillWarning?,
    val hasUpdate: Boolean,
    val canTalk: Boolean,
    val canStop: Boolean,
    val canRetry: Boolean,
    val canRaise: Boolean,
)

@Immutable
internal data class SkillUse(val host: String, val byteCount: Long, val denied: Boolean)

/** T57 and T58: one import, and the act on it that is open (sdk, sidecar_skill_import_view_controller.go). */
@Immutable
internal data class SkillImportUi(
    val read: PageRead,
    val item: SkillImport? = null,
    val reach: DisclosureUi? = null,
    val removed: Boolean = false,
    // an Sdk.SidecarSkillAct* value, "" for none
    val actId: String = "",
    val limitText: String = "",
    val limitFits: Boolean = false,
    val terms: SkillTerms? = null,
    val review: ReviewUi = ReviewUi(),
    val file: SkillFileText? = null,
    // the act that was made, and whether it still waits for an approval
    val resultId: String = "",
    val resultPending: Boolean = false,
    val talking: Boolean = false,
    val talkFailed: Boolean = false,
    val talkAgentId: String = "",
)

@Immutable
internal data class SkillTerms(
    val actId: String,
    val name: String,
    val commit: String,
    val pull: SkillPull?,
    val period: String,
    val spentNanoUsd: Long,
    val limitNanoUsd: Long,
    val newLimitNanoUsd: Long,
    val warning: SkillWarning?,
    val update: SkillUpdate?,
)

@Immutable
internal data class SkillUpdate(
    val after: SkillPreview,
    val changes: List<SkillChange>,
    val itemsOn: List<String>,
    val itemsOff: List<String>,
    val licences: List<SkillLicence>,
    val commits: List<SkillCommit>,
    // by area, those that can run by themselves first
    val files: List<Pair<String, List<SkillFile>>>,
)

/** [key] is an Sdk.SidecarSkillField* or SidecarSkillChange* value. */
@Immutable
internal data class SkillChange(val key: String, val before: String, val after: String)

@Immutable
internal data class SkillCommit(val commit: String, val date: String, val author: String, val message: String)

@Immutable
internal data class SkillFile(val key: String, val added: Boolean, val removed: Boolean)

@Immutable
internal data class SkillFileText(
    val file: SkillFile,
    val loading: Boolean,
    val failed: Boolean,
    val binary: Boolean,
    val lines: List<DiffLine>,
    val addedCount: Int,
    val removedCount: Int,
)

internal fun skillsController(controller: SidecarSkillsViewController) = object : KitController<SidecarSkillsSnapshot, SkillsUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarSkillsSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarSkillsSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarSkillsSnapshot, previous: SkillsUi?) = SkillsUi(
        read = snapshot.read.toPage(),
        search = snapshot.search,
        categories = sdkValues(snapshot.categories.len(), snapshot.categories::get) { category ->
            category.name to sdkValues(category.skills.len(), category.skills::get, SidecarSkill::toUi)
        },
        skillCount = snapshot.skillCount.toInt(),
        matchCount = snapshot.matchCount.toInt(),
        importsRead = snapshot.importsRead.toPage(),
        imports = sdkValues(snapshot.imports.len(), snapshot.imports::get, SidecarSkillImport::toUi),
        notYet = snapshot.installState == Sdk.SidecarInstallNotYet,
        libraryRead = snapshot.libraryRead?.toPage(),
        library = sdkValues(snapshot.librarySkills.len(), snapshot.librarySkills::get) {
            LibrarySkill(it.key, it.name, it.description, it.repository, it.license, it.isOwned, it.getting, it.errorId, it.errorText)
        },
    )
}

internal fun skillGetController(controller: SidecarSkillGetViewController) = object : KitController<SidecarSkillGetSnapshot, SkillGetUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarSkillGetSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarSkillGetSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarSkillGetSnapshot, previous: SkillGetUi?) = SkillGetUi(
        read = snapshot.read.toPage(),
        skill = snapshot.skill?.toUi(),
        link = snapshot.link,
        canLink = snapshot.canLink,
        linkFits = snapshot.linkFits,
        copyOf = snapshot.copyOf,
        preview = snapshot.preview?.toUi(),
        fields = sdkValues(snapshot.fields.len(), snapshot.fields::get) { SkillField(it.key, it.text, it.fits) },
        changed = snapshot.changed,
        review = snapshot.review.toUi(),
        receiptName = snapshot.receipt?.name.orEmpty(),
        receiptPhaseId = snapshot.receipt?.phase.orEmpty(),
        notYet = snapshot.installState == Sdk.SidecarInstallNotYet,
    )
}

internal fun skillImportController(controller: SidecarSkillImportViewController) =
    object : KitController<SidecarSkillImportSnapshot, SkillImportUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarSkillImportSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarSkillImportSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarSkillImportSnapshot, previous: SkillImportUi?) = SkillImportUi(
            read = snapshot.read.toPage(),
            item = snapshot.getImport()?.toUi(),
            reach = snapshot.reach?.toUi(),
            removed = snapshot.isRemoved,
            actId = snapshot.act,
            limitText = snapshot.limitText,
            limitFits = snapshot.limitFits,
            terms = snapshot.terms?.let {
                SkillTerms(
                    actId = it.act,
                    name = it.name,
                    commit = it.commit,
                    pull = it.pull?.toUi(),
                    period = it.period,
                    spentNanoUsd = it.spentNanoUsd,
                    limitNanoUsd = it.limitNanoUsd,
                    newLimitNanoUsd = it.newLimitNanoUsd,
                    warning = it.warning?.toUi(),
                    update = it.update?.toUi(),
                )
            },
            review = snapshot.review.toUi(),
            file = snapshot.file?.let {
                SkillFileText(
                    file = it.file.toUi(),
                    loading = it.loading,
                    failed = it.failed,
                    binary = it.binary,
                    lines = it.lines?.toUi().orEmpty(),
                    addedCount = it.addedCount.toInt(),
                    removedCount = it.removedCount.toInt(),
                )
            },
            resultId = snapshot.result?.act.orEmpty(),
            resultPending = snapshot.result?.isPending == true,
            talking = snapshot.talking,
            talkFailed = snapshot.talkFailed,
            talkAgentId = snapshot.talkAgentId,
        )
    }

private fun SidecarSkillFactList.facts(): List<SkillFact> = sdkValues(len(), this::get) { it: SidecarSkillFact -> SkillFact(it.name, it.text) }

private fun SidecarSkillLicenceList.licences(): List<SkillLicence> = sdkValues(len(), this::get) { it: SidecarSkillLicence ->
    SkillLicence(it.folder, it.licence, it.attribution, it.notice, it.before)
}

private fun SidecarSkill.toUi() = Skill(
    key = key,
    name = name,
    summary = summary,
    detail = detail,
    repository = repository,
    commit = commit,
    date = date,
    harness = harness,
    commands = commands.facts(),
    sites = sites.strings(),
    setupHosts = setupHosts.strings(),
    licences = licences.licences(),
    pricePerHourNanoUsd = pricePerHourNanoUsd,
    imported = isImported,
    hasUpdate = hasUpdate,
)

private fun SidecarSkillValues.toUi() = SkillValues(
    name = name,
    source = source,
    ref = ref,
    commit = commit,
    harness = harness,
    model = model,
    size = size,
    setupHosts = setupHosts.strings(),
    egress = egress,
    runtimeHosts = runtimeHosts.strings(),
    env = env.facts(),
    repository = repository,
    onCount = onCount.toInt(),
    offCount = offCount.toInt(),
    idleStopMinutes = idleStopMinutes.toInt(),
    setupMinutes = setupMinutes.toInt(),
    budgetMonthNanoUsd = budgetMonthNanoUsd,
    licences = licences.licences(),
    featured = isFeatured,
)

private fun SidecarSkillOffer.toUi() = SkillOffer(
    provider = provider,
    label = label,
    pricePerHourNanoUsd = pricePerHourNanoUsd,
    model = model,
    inputNanoUsd = inputNanoUsdPerMillion,
    outputNanoUsd = outputNanoUsdPerMillion,
    cachedNanoUsd = cachedInputNanoUsdPerMillion,
)

private fun SidecarSkillItem.toUi() = SkillItem(key, name, folder, enabled, blocked, reason, swapKey.isNotEmpty())

private fun SidecarSkillPreview.toUi() = SkillPreview(
    values = values.toUi(),
    offer = offer.toUi(),
    groups = sdkValues(groups.len(), groups::get) { group -> group.kind to sdkValues(group.items.len(), group.items::get, SidecarSkillItem::toUi) },
    itemCount = itemCount.toInt(),
    setupSites = setupSites.facts(),
    notices = notices.strings(),
    reach = reach?.toUi(),
)

private fun SidecarSkillWarning.toUi() = SkillWarning(code, reason, advice, date, commit)

private fun SidecarSkillPull.toUi() =
    SkillPull(repository, target, branch, base, head, title, body, commits.facts(), files.strings())

private fun SidecarSkillImport.toUi() = SkillImport(
    key = key,
    name = name,
    phaseId = phase,
    values = values?.toUi(),
    spentNanoUsd = spentNanoUsd,
    limitNanoUsd = limitNanoUsd,
    period = period,
    pricePerHourNanoUsd = pricePerHourNanoUsd,
    commands = commands.facts(),
    branches = sdkValues(branches.len(), branches::get) { it.key to it.pull.toUi() },
    usage = sdkValues(usage.len(), usage::get) { SkillUse(it.host, it.byteCount, it.denied) },
    setupStep = setupStep,
    log = log,
    warning = warning?.toUi(),
    hasUpdate = hasUpdate,
    canTalk = canTalk,
    canStop = canStop,
    canRetry = canRetry,
    canRaise = canRaise,
)

private fun SidecarSkillFile.toUi() = SkillFile(key, isNew, isRemoved)

private fun SidecarSkillUpdate.toUi() = SkillUpdate(
    after = after.toUi(),
    changes = sdkValues(changes.len(), changes::get) { SkillChange(it.key, it.before, it.after) },
    itemsOn = itemsOn.strings(),
    itemsOff = itemsOff.strings(),
    licences = licences.licences(),
    commits = sdkValues(commits.len(), commits::get) { SkillCommit(it.commit, it.date, it.author, it.message) },
    files = sdkValues(files.len(), files::get) { group -> group.area to sdkValues(group.files.len(), group.files::get, SidecarSkillFile::toUi) },
)
