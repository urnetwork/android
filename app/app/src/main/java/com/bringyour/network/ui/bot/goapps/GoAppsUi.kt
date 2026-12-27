package com.bringyour.network.ui.bot.goapps

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.programs.DiffLine
import com.bringyour.network.ui.bot.programs.toUi
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarGoAppArea
import com.bringyour.sdk.SidecarGoAppFault
import com.bringyour.sdk.SidecarGoAppFaults
import com.bringyour.sdk.SidecarGoAppLogRow
import com.bringyour.sdk.SidecarGoAppLogSnapshot
import com.bringyour.sdk.SidecarGoAppLogViewController
import com.bringyour.sdk.SidecarGoAppPermissionList
import com.bringyour.sdk.SidecarGoAppPlaces
import com.bringyour.sdk.SidecarGoAppQuestion
import com.bringyour.sdk.SidecarGoAppReview
import com.bringyour.sdk.SidecarGoAppRow
import com.bringyour.sdk.SidecarGoAppSnapshot
import com.bringyour.sdk.SidecarGoAppViewController
import com.bringyour.sdk.SidecarGoAppsSnapshot
import com.bringyour.sdk.SidecarGoAppsViewController
import com.bringyour.sdk.StringList

/** The person's Go apps, on the Programs page (T13; sdk, sidecar_go_apps_view_controller.go). */
@Immutable
internal data class GoAppsUi(
    val read: PageRead,
    val count: Long = 0,
    // how many wait for the person
    val needsYou: Long = 0,
    val groups: List<GoAppGroup> = emptyList(),
    val canSearch: Boolean = false,
    val search: String = "",
    val found: Long = 0,
    val rows: KitWindow<GoAppItem> = KitWindow(emptyList(), KitNewest.First),
    // New Go app can be offered, also to a person who has none
    val canMake: Boolean = false,
    val make: GoAppMake? = null,
)

/** How the last New Go app went. The key is the new Go app's, "" until it is made. */
@Immutable
internal data class GoAppMake(
    val name: String,
    val making: Boolean = false,
    // an Sdk.SidecarGoAppError* value, with the core's own words
    val errorId: String = "",
    val errorText: String = "",
    val key: String = "",
)

/** Go apps under one heading, in a list of more than twelve: an Sdk.SidecarGoAppGroup* value. */
@Immutable
internal data class GoAppGroup(val id: String, val count: Long, val urgent: Boolean)

@Immutable
internal data class GoAppItem(
    override val key: String,
    override val group: String = "",
    // untrusted, as are the devices and the agent
    val name: String,
    // an Sdk.SidecarGoAppState* value
    val stateId: String,
    val sinceMillis: Long = 0,
    // of one that runs on a device that is off, when that device said so
    val seenAtMillis: Long = 0,
    val questionCount: Long = 0,
    val idle: Boolean = false,
    val building: Boolean = false,
    val onThisDevice: Boolean = false,
    val deviceNames: List<String> = emptyList(),
    val host: String = "",
    val moreHostCount: Long = 0,
    val agentName: String = "",
    val hasHole: Boolean = false,
) : KitRowValue

/** One Go app: T73 to T77 (sdk, sidecar_go_app_view_controller.go). A text of a person, a model or the Go app itself is untrusted. */
@Immutable
internal data class GoAppUi(
    val read: PageRead,
    val key: String = "",
    val name: String = "",
    val folder: String = "",
    val agentName: String = "",
    // an Sdk.SidecarGoAppState* value
    val stateId: String = "",
    val sinceMillis: Long = 0,
    val runs: List<GoAppRun> = emptyList(),
    val addresses: List<GoAppAddress> = emptyList(),
    // this app can close, and it goes on on the devices of these names
    val goesOnWithout: Boolean = false,
    val otherNames: List<String> = emptyList(),
    // but its data stays on this one
    val dataHere: Boolean = false,
    val logDeviceId: String = "",
    val logDeviceName: String = "",
    // Sdk.SidecarGoAppDo* values, "" for no primary button
    val primaryId: String = "",
    val buildPrimaryId: String = "",
    val canBuild: Boolean = false,
    val canCancelBuild: Boolean = false,
    val canRun: Boolean = false,
    val canStop: Boolean = false,
    val canRunOn: Boolean = false,
    // on this phone. It goes on here too when it is run on another device
    val runsHere: Boolean = false,
    val build: GoAppBuild = GoAppBuild(),
    val file: GoAppFile? = null,
    val sources: List<GoAppSource> = emptyList(),
    val sourceCount: Long = 0,
    val noSource: Boolean = false,
    val faults: GoAppFaults = GoAppFaults(),
    val questions: List<GoAppQuestion> = emptyList(),
    val review: GoAppReview? = null,
    val places: GoAppPlaces? = null,
    val permissions: List<GoAppPermission> = emptyList(),
    val withdrawStops: Boolean = false,
    val spends: Boolean = false,
    val dayBudgetNanoUsd: Long = 0,
    val dayBudgetUsd: String = "",
    val spentTodayNanoUsd: Long = 0,
    val acts: List<GoAppAct> = emptyList(),
    // what is being done, an Sdk.SidecarGoAppDo* value, and to which question, permission or device
    val makingId: String = "",
    val makingKey: String = "",
    val stopping: Boolean = false,
    val startingDeviceId: String = "",
    // what was not done, and why: an Sdk.SidecarGoAppError* value, with the core's own words
    val failedId: String = "",
    val errorId: String = "",
    val errorText: String = "",
)

@Immutable
internal data class GoAppRun(
    val deviceId: String,
    val deviceName: String = "",
    val enclave: Boolean = false,
    val thisDevice: Boolean = false,
    val stateId: String,
    val sinceMillis: Long = 0,
    val seenAtMillis: Long = 0,
    val errorText: String = "",
    val idle: Boolean = false,
    val canStop: Boolean = false,
    // that device interprets Go apps and compiles none
    val slow: Boolean = false,
)

@Immutable
internal data class GoAppAddress(
    val host: String,
    val url: String,
    // an Sdk.SidecarBridgeAudience* value
    val audienceId: String,
    val strangers: Boolean = false,
    val expiresAtMillis: Long = 0,
)

/** A part of what a Go app is able to use: an Sdk.SidecarGoAppArea* value, with its own name where this app knows no words for it. */
@Immutable
internal data class GoAppArea(val id: String, val name: String = "")

@Immutable
internal data class GoAppPermission(
    val key: String,
    val area: GoAppArea,
    val thing: String = "",
    // an Sdk.SidecarGoAppAccess* value
    val accessId: String,
    val deviceName: String = "",
    val expiresAtMillis: Long = 0,
    // on the card before a run: the person turned it on, and it stays
    val kept: Boolean = false,
)

@Immutable
internal data class GoAppAct(
    val key: String,
    val atMillis: Long,
    val area: GoAppArea,
    val call: String,
    val thing: String = "",
    // an Sdk.SidecarGoAppAct* value
    val outcomeId: String,
)

@Immutable
internal data class GoAppSource(val path: String, val address: String, val byteCount: Long)

@Immutable
internal data class GoAppBuild(
    // an Sdk.SidecarGoAppPhase* value, "" for none
    val phaseId: String = "",
    // of the tools in bytes, of the modules and the packages by number; a total of 0 isn't known
    val doneCount: Long = 0,
    val totalCount: Long = 0,
    val toolsByteCount: Long = 0,
    // it comes from URnetwork, past the store that this app came from
    val toolsOutsideStore: Boolean = false,
    // a build waits for the person's yes to that download
    val asksTools: Boolean = false,
    // an Sdk.SidecarGoAppCannotBuild* value, "" while this phone can build or doesn't know
    val cannotBuildId: String = "",
    val faulty: Boolean = false,
    // packages that no module of the go.mod has: Add module adds one for each
    val missingImports: List<String> = emptyList(),
    val missingModules: List<String> = emptyList(),
    val errorText: String = "",
    // an Sdk.SidecarGoAppToolsError* value, whose sentence stands in that text's place
    val toolsErrorId: String = "",
)

@Immutable
internal data class GoAppFile(
    val byteCount: Long,
    val goVersion: String,
    val builtAtMillis: Long,
    val sourceMoved: Boolean = false,
    val hasHole: Boolean = false,
    val isOlderGo: Boolean = false,
)

@Immutable
internal data class GoAppFaults(
    val count: Long = 0,
    // more than twelve stand by their file, and more than a hundred have a search and filters too
    val groups: List<GoAppFaultGroup> = emptyList(),
    val canSearch: Boolean = false,
    val search: String = "",
    val path: String = "",
    val filtered: Boolean = false,
    val found: Long = 0,
    val rows: KitWindow<GoAppFault> = KitWindow(emptyList(), KitNewest.First),
)

@Immutable
internal data class GoAppFaultGroup(val path: String, val count: Long)

@Immutable
internal data class GoAppFault(
    override val key: String,
    val path: String = "",
    // what the editor opens, "" for a file that isn't the person's
    val address: String = "",
    val line: Long = 0,
    val message: String,
    val missingImport: String = "",
) : KitRowValue {
    override val group: String get() = path
}

@Immutable
internal data class GoAppQuestion(
    val key: String,
    // what the answer names: this question, as it was shown
    val digest: String,
    val publish: Boolean = false,
    // where it runs that asks, "" for this device
    val deviceName: String = "",
    val area: GoAppArea,
    val thing: String = "",
    // the answers, Sdk.SidecarGoAppAccess* values. The last one refuses
    val accessIds: List<String> = emptyList(),
    val canAnswer: Boolean = true,
    val approvalId: String = "",
    val host: String = "",
    val audienceIds: List<String> = emptyList(),
    val audienceId: String = "",
    val durationsMillis: List<Long> = emptyList(),
    val durationMillis: Long = 0,
    val strangers: Boolean = false,
    val endsWithApp: Boolean = false,
    val canRunOn: Boolean = false,
)

@Immutable
internal data class GoAppReview(
    val digest: String,
    val areas: List<GoAppArea>,
    val needsBudget: Boolean = false,
    val agentName: String = "",
    val rebuilt: Boolean = false,
    val changes: List<GoAppChange> = emptyList(),
    val permissions: List<GoAppPermission> = emptyList(),
)

@Immutable
internal data class GoAppChange(
    val path: String,
    // an Sdk.SidecarGoAppChange* value
    val kindId: String,
    val addedCount: Long = 0,
    val removedCount: Long = 0,
    // null while it is closed
    val lines: List<DiffLine>? = null,
)

@Immutable
internal data class GoAppPlaces(
    val read: PageRead,
    val digest: String = "",
    val places: List<GoAppPlace> = emptyList(),
    val hosts: List<String> = emptyList(),
    // of a file that has never run: the yes to run it there is the yes to this too
    val review: GoAppReview? = null,
    val canRunOn: Boolean = false,
    val runsHere: Boolean = false,
    val dataHere: Boolean = false,
    val canMoveData: Boolean = false,
)

@Immutable
internal data class GoAppPlace(
    val deviceId: String,
    val deviceName: String,
    val enclave: Boolean = false,
    val online: Boolean = true,
    val running: Boolean = false,
    val canPick: Boolean = true,
    val picked: Boolean = false,
)

/** What a Go app printed, the newest line last (sdk, sidecar_go_app_log_view_controller.go). */
@Immutable
internal data class GoAppLogUi(
    val read: PageRead,
    // how many of the last lines the Go app's own page shows
    val tailCount: Int = 0,
    // that device is off, and this is its log as it was then; 0 for the log as it is
    val asOfMillis: Long = 0,
    val hasMore: Boolean = false,
    val canSearch: Boolean = false,
    val search: String = "",
    val rows: KitWindow<GoAppLogLine> = KitWindow(emptyList(), KitNewest.Last),
)

@Immutable
internal data class GoAppLogLine(
    override val key: String,
    val text: String,
    // this app said it, about the Go app
    val app: Boolean = false,
) : KitRowValue

internal fun goAppsController(controller: SidecarGoAppsViewController) = object : KitController<SidecarGoAppsSnapshot, GoAppsUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarGoAppsSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarGoAppsSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarGoAppsSnapshot, previous: GoAppsUi?): GoAppsUi {
        val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, SidecarGoAppRow::toItem)
        return GoAppsUi(
            read = snapshot.read.toPage(),
            count = snapshot.count,
            needsYou = snapshot.needsYouCount,
            groups = sdkValues(snapshot.groups.len(), snapshot.groups::get) { GoAppGroup(it.id, it.count, it.urgent) },
            canSearch = snapshot.canSearch,
            search = snapshot.search,
            found = snapshot.found,
            rows = snapshot.list.toWindow(rows, KitNewest.First, snapshot.version),
            canMake = snapshot.canMake,
            make = snapshot.make?.let { GoAppMake(it.name, it.making, it.errorId, it.errorText, it.key) },
        )
    }
}

internal fun SidecarGoAppRow.toItem() = GoAppItem(
    key = key,
    group = groupId,
    name = name,
    stateId = stateId,
    sinceMillis = sinceMillis,
    seenAtMillis = seenAtMillis,
    questionCount = questionCount,
    idle = idle,
    building = building,
    onThisDevice = onThisDevice,
    deviceNames = deviceNames.values(),
    host = host,
    moreHostCount = moreHostCount,
    agentName = agentName,
    hasHole = hasHole,
)

internal fun goAppController(controller: SidecarGoAppViewController) = object : KitController<SidecarGoAppSnapshot, GoAppUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarGoAppSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarGoAppSnapshot) = snapshot.version
    override fun close() = controller.close()
    override fun read(snapshot: SidecarGoAppSnapshot, previous: GoAppUi?) = snapshot.toUi(previous)
}

private fun SidecarGoAppSnapshot.toUi(previous: GoAppUi?) = GoAppUi(
    read = read.toPage(),
    key = key,
    name = name,
    folder = folder,
    agentName = agentName,
    stateId = stateId,
    sinceMillis = sinceMillis,
    runs = sdkValues(runs.len(), runs::get) {
        GoAppRun(
            deviceId = it.deviceId,
            deviceName = it.deviceName,
            enclave = it.placeId == Sdk.SidecarGoAppPlaceEnclave,
            thisDevice = it.thisDevice,
            stateId = it.stateId,
            sinceMillis = it.sinceMillis,
            seenAtMillis = it.seenAtMillis,
            errorText = it.errorText,
            idle = it.idle,
            canStop = it.canStop,
            slow = it.slow,
        )
    },
    addresses = sdkValues(addresses.len(), addresses::get) { GoAppAddress(it.host, it.url, it.audienceId, it.strangers, it.expiresAtMillis) },
    goesOnWithout = goesOnWithout,
    otherNames = otherNames.values(),
    dataHere = dataHere,
    logDeviceId = logDeviceId,
    logDeviceName = logDeviceName,
    primaryId = primaryId,
    buildPrimaryId = buildPrimaryId,
    canBuild = canBuild,
    canCancelBuild = canCancelBuild,
    canRun = canRun,
    canStop = canStop,
    canRunOn = canRunOn,
    runsHere = runsHere,
    build = GoAppBuild(
        // that it gets ready is told to nobody: only a build shows what it does
        phaseId = if (build.preparing) "" else build.phaseId,
        doneCount = build.doneCount,
        totalCount = build.totalCount,
        toolsByteCount = build.toolsByteCount,
        toolsOutsideStore = build.toolsOutsideStore,
        asksTools = build.asksTools,
        cannotBuildId = build.cannotBuildId,
        faulty = build.faulty,
        missingImports = build.missingImports.values(),
        missingModules = build.missingModules.values(),
        errorText = build.errorText,
        toolsErrorId = build.toolsErrorId,
    ),
    file = file?.let { GoAppFile(it.byteCount, it.goVersion, it.builtAtMillis, it.sourceMoved, it.hasHole, it.isOlderGo) },
    sources = sdkValues(sources.len(), sources::get) { GoAppSource(it.path, it.address, it.byteCount) },
    sourceCount = sourceCount,
    noSource = noSource,
    faults = faults.toUi(previous?.faults, version),
    questions = sdkValues(questions.len(), questions::get, SidecarGoAppQuestion::toUi),
    review = review?.toUi(),
    places = places?.toUi(),
    permissions = permissions.values(),
    withdrawStops = withdrawStops,
    spends = spends,
    dayBudgetNanoUsd = dayBudgetNanoUsd,
    dayBudgetUsd = dayBudgetUsd,
    spentTodayNanoUsd = spentTodayNanoUsd,
    acts = sdkValues(acts.len(), acts::get) { GoAppAct(it.key, it.atMillis, it.area.toUi(), it.call, it.thing, it.outcomeId) },
    makingId = makingId,
    makingKey = makingKey,
    stopping = stopping,
    startingDeviceId = startingDeviceId,
    failedId = failedId,
    errorId = errorId,
    errorText = errorText,
)

private fun SidecarGoAppFaults.toUi(previous: GoAppFaults?, version: Long): GoAppFaults {
    val shown = list.rows(previous?.rows?.rows, rows::get, SidecarGoAppFault::toUi)
    return GoAppFaults(
        count = count,
        groups = sdkValues(groups.len(), groups::get) { GoAppFaultGroup(it.path, it.count) },
        canSearch = canSearch,
        search = search,
        path = path,
        filtered = filtered,
        found = found,
        rows = list.toWindow(shown, KitNewest.First, version),
    )
}

private fun SidecarGoAppFault.toUi() = GoAppFault(key, path, address, line, message, missingImport)

private fun SidecarGoAppQuestion.toUi() = GoAppQuestion(
    key = key,
    digest = digest,
    publish = kindId == Sdk.SidecarGoAppAskPublish,
    deviceName = deviceName,
    area = area.toUi(),
    thing = thing,
    accessIds = accessIds.values(),
    canAnswer = canAnswer,
    approvalId = approvalId,
    host = host,
    audienceIds = audienceIds.values(),
    audienceId = audienceId,
    durationsMillis = List(durationsMillis.len().toInt()) { durationsMillis.get(it.toLong()) },
    durationMillis = durationMillis,
    strangers = strangers,
    endsWithApp = endsWithApp,
    canRunOn = canRunOn,
)

private fun SidecarGoAppReview.toUi() = GoAppReview(
    digest = digest,
    areas = sdkValues(areas.len(), areas::get, SidecarGoAppArea::toUi),
    needsBudget = needsBudget,
    agentName = agentName,
    rebuilt = rebuilt,
    changes = sdkValues(changes.len(), changes::get) { GoAppChange(it.path, it.kindId, it.addedCount, it.removedCount, it.lines?.toUi()) },
    permissions = permissions.values(),
)

private fun SidecarGoAppPlaces.toUi() = GoAppPlaces(
    read = read.toPage(),
    digest = digest,
    places = sdkValues(places.len(), places::get) {
        GoAppPlace(it.deviceId, it.deviceName, it.placeId == Sdk.SidecarGoAppPlaceEnclave, it.online, it.running, it.canPick, it.picked)
    },
    hosts = hosts.values(),
    review = review?.toUi(),
    canRunOn = canRunOn,
    runsHere = runsHere,
    dataHere = dataHere,
    canMoveData = canMoveData,
)

private fun SidecarGoAppArea.toUi() = GoAppArea(id, name)

private fun SidecarGoAppPermissionList.values() = sdkValues(len(), this::get) {
    GoAppPermission(it.key, it.area.toUi(), it.thing, it.accessId, it.deviceName, it.expiresAtMillis, it.kept)
}

private fun StringList.values() = sdkValues(len(), this::get) { it }

internal fun goAppLogController(controller: SidecarGoAppLogViewController) = object : KitController<SidecarGoAppLogSnapshot, GoAppLogUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarGoAppLogSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarGoAppLogSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarGoAppLogSnapshot, previous: GoAppLogUi?): GoAppLogUi {
        val rows = snapshot.list.rows(previous?.rows?.rows, snapshot.rows::get, SidecarGoAppLogRow::toLine)
        return GoAppLogUi(
            read = snapshot.read.toPage(),
            tailCount = snapshot.tailCount.toInt(),
            asOfMillis = snapshot.asOfMillis,
            hasMore = snapshot.hasMore,
            canSearch = snapshot.canSearch,
            search = snapshot.search,
            rows = snapshot.list.toWindow(rows, KitNewest.Last, snapshot.version),
        )
    }
}

private fun SidecarGoAppLogRow.toLine() = GoAppLogLine(key, text, app = streamId == Sdk.SidecarGoAppLogApp)
