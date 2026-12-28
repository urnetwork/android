package com.bringyour.network.screenshots

import com.bringyour.network.ui.bot.goapps.GoAppAct
import com.bringyour.network.ui.bot.goapps.GoAppAddress
import com.bringyour.network.ui.bot.goapps.GoAppArea
import com.bringyour.network.ui.bot.goapps.GoAppBuild
import com.bringyour.network.ui.bot.goapps.GoAppChange
import com.bringyour.network.ui.bot.goapps.GoAppFault
import com.bringyour.network.ui.bot.goapps.GoAppFaultGroup
import com.bringyour.network.ui.bot.goapps.GoAppFaults
import com.bringyour.network.ui.bot.goapps.GoAppFile
import com.bringyour.network.ui.bot.goapps.GoAppGroup
import com.bringyour.network.ui.bot.goapps.GoAppItem
import com.bringyour.network.ui.bot.goapps.GoAppLogLine
import com.bringyour.network.ui.bot.goapps.GoAppLogUi
import com.bringyour.network.ui.bot.goapps.GoAppPermission
import com.bringyour.network.ui.bot.goapps.GoAppPlace
import com.bringyour.network.ui.bot.goapps.GoAppPlaces
import com.bringyour.network.ui.bot.goapps.GoAppQuestion
import com.bringyour.network.ui.bot.goapps.GoAppReview
import com.bringyour.network.ui.bot.goapps.GoAppRun
import com.bringyour.network.ui.bot.goapps.GoAppSource
import com.bringyour.network.ui.bot.goapps.GoAppUi
import com.bringyour.network.ui.bot.goapps.GoAppsUi
import com.bringyour.network.ui.bot.programs.DiffLine
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.sdk.Sdk
import java.time.Instant

/** Go apps as the sdk's controllers would give them, for the pictures and the tests of T13 and T73 to T77. */
internal object BotGoAppsSample {
    private val now = System.currentTimeMillis()

    // a day and a time of day are the same at every run; an age counts back from now by whole days
    private val later = Instant.parse("2031-01-05T02:00:00Z").toEpochMilli()
    private const val DAY = 86_400_000L
    private const val HOST = "api.home.ur.network"
    private val read = PageRead(KitShown(KitBody.Content), updatedAtMillis = now)
    private val evs = GoAppArea(Sdk.SidecarGoAppAreaEvs)
    private val tls = GoAppArea(Sdk.SidecarGoAppAreaTls)
    private val mail = GoAppArea(Sdk.SidecarGoAppAreaMail)

    val list = GoAppsUi(
        read = read,
        count = 4,
        needsYou = 1,
        found = 4,
        rows = KitWindow(
            listOf(
                GoAppItem("repo:notes-api", name = "notes-api", stateId = Sdk.SidecarGoAppStateWaiting, questionCount = 1, onThisDevice = true),
                GoAppItem("repo:status", name = "status-page", stateId = Sdk.SidecarGoAppStateRunning, onThisDevice = true, deviceNames = listOf("nas"), host = "status.home.ur.network"),
                GoAppItem("repo:digest", name = "digest", stateId = Sdk.SidecarGoAppStateFailed, agentName = "build-helper"),
                GoAppItem("repo:probe", name = "probe", stateId = Sdk.SidecarGoAppStateFinished, hasHole = true),
            ),
            KitNewest.First,
        ),
    )

    /** Twenty of them, by what they do. */
    val medium: GoAppsUi = List(20) { index ->
        val running = index < 6
        GoAppItem(
            "repo:app-$index",
            group = if (running) Sdk.SidecarGoAppGroupRunning else Sdk.SidecarGoAppGroupNotRunning,
            name = "app-$index",
            stateId = if (running) Sdk.SidecarGoAppStateRunning else Sdk.SidecarGoAppStateStopped,
            onThisDevice = running,
        )
    }.let { rows ->
        list.copy(
            count = 20, needsYou = 0, found = 20, rows = KitWindow(rows, KitNewest.First),
            groups = listOf(GoAppGroup(Sdk.SidecarGoAppGroupRunning, 6, urgent = false), GoAppGroup(Sdk.SidecarGoAppGroupNotRunning, 14, urgent = false)),
        )
    }

    private val file = GoAppFile(byteCount = 6_400_000, goVersion = "go1.27.5", builtAtMillis = now - 2 * DAY)

    val running = GoAppUi(
        read = read,
        key = "repo:notes-api",
        name = "notes-api",
        folder = "home/notes-api",
        stateId = Sdk.SidecarGoAppStateRunning,
        runs = listOf(GoAppRun("", thisDevice = true, stateId = Sdk.SidecarGoAppStateRunning, sinceMillis = now - DAY, canStop = true)),
        addresses = listOf(GoAppAddress(HOST, "https://$HOST", Sdk.SidecarBridgeAudienceMembers, expiresAtMillis = later)),
        primaryId = Sdk.SidecarGoAppDoStop,
        buildPrimaryId = Sdk.SidecarGoAppDoRun,
        canBuild = true, canRun = true, canStop = true, canRunOn = true, runsHere = true,
        file = file,
        sources = listOf(GoAppSource("go.mod", "home/notes-api/go.mod", 48), GoAppSource("main.go", "home/notes-api/main.go", 1_900)),
        sourceCount = 2,
        permissions = listOf(
            GoAppPermission("p1", tls, HOST, Sdk.SidecarGoAppAccessAllow, expiresAtMillis = later),
            GoAppPermission("p2", evs, "notes", Sdk.SidecarGoAppAccessReadWrite),
        ),
        withdrawStops = true,
        acts = listOf(
            GoAppAct("a2", now - DAY, evs, "ur.WriteFile", "notes/today.md", Sdk.SidecarGoAppActDone),
            GoAppAct("a1", now - DAY, evs, "ur.ReadFile", "mail/keys.txt", Sdk.SidecarGoAppActRefused),
            GoAppAct("a0", now - DAY, mail, "mail.send", "sam@example.com", Sdk.SidecarGoAppActUncertain),
        ),
    )

    val log = GoAppLogUi(
        read = read, tailCount = 12, hasMore = true,
        rows = KitWindow(
            listOf(GoAppLogLine("started", "started", app = true)) +
                listOf("notes-api listening", "GET /notes/today 200 3ms", "GET /notes/today 200 2ms", "PUT /notes/today 204 11ms").mapIndexed { index, line -> GoAppLogLine("l$index", line) },
            KitNewest.Last,
        ),
    )

    private val asksFolder = GoAppQuestion(
        "q1", digest = "d1", area = evs, thing = "notes",
        accessIds = listOf(Sdk.SidecarGoAppAccessReadWrite, Sdk.SidecarGoAppAccessRead, Sdk.SidecarGoAppAccessDeny),
    )

    val publishes = GoAppQuestion(
        "q2", digest = "d2", publish = true, area = tls, host = HOST,
        accessIds = listOf(Sdk.SidecarGoAppAccessAllow, Sdk.SidecarGoAppAccessDeny),
        audienceIds = listOf(
            Sdk.SidecarBridgeAudienceMembers, Sdk.SidecarBridgeAudienceDevices, Sdk.SidecarBridgeAudienceAccounts, Sdk.SidecarBridgeAudienceInvited,
            Sdk.SidecarBridgeAudienceLink, Sdk.SidecarBridgeAudiencePublic,
        ),
        audienceId = Sdk.SidecarBridgeAudiencePublic,
        durationsMillis = listOf(DAY / 24, DAY, 7 * DAY),
        durationMillis = DAY,
        strangers = true, endsWithApp = true, canRunOn = true,
    )

    val asking = running.copy(
        stateId = Sdk.SidecarGoAppStateWaiting, primaryId = "", addresses = emptyList(), permissions = emptyList(), acts = emptyList(),
        questions = listOf(asksFolder, publishes),
    )

    /** It goes on on the person's NAS, asks whether it is still needed, and was built with a Go that isn't safe any more. */
    val elsewhere = running.copy(
        runs = running.runs + GoAppRun("nas", "nas", stateId = Sdk.SidecarGoAppStateRunning, sinceMillis = now - DAY, idle = true, canStop = true),
        goesOnWithout = true, otherNames = listOf("nas"), dataHere = true, file = file.copy(hasHole = true), spends = true,
        dayBudgetNanoUsd = 2_500_000_000, dayBudgetUsd = "2.50", spentTodayNanoUsd = 310_000_000,
    )

    /** It also runs on a computer whose ur interprets Go apps. */
    val slow = running.copy(
        runs = running.runs + GoAppRun("studio", "studio", stateId = Sdk.SidecarGoAppStateRunning, sinceMillis = now - DAY, slow = true, canStop = true),
        goesOnWithout = true, otherNames = listOf("studio"), dataHere = true,
    )

    private val faults = listOf(
        GoAppFault("f1", "main.go", "home/notes-api/main.go", 14, "undefined: ur.ListenTSL"),
        GoAppFault("f2", "main.go", "home/notes-api/main.go", 22, "no required module provides package mod.example/router", missingImport = "mod.example/router"),
        GoAppFault("f3", "store/store.go", "home/notes-api/store/store.go", 7, "\"os\" imported and not used"),
    )

    val faulty = running.copy(
        stateId = Sdk.SidecarGoAppStateStopped, buildPrimaryId = Sdk.SidecarGoAppDoBuild, build = GoAppBuild(faulty = true, missingImports = listOf("mod.example/router")), file = file.copy(sourceMoved = true),
        faults = GoAppFaults(count = 3, found = 3, rows = KitWindow(faults, KitNewest.First)),
    )

    /** A hundred and forty errors in three files, which have a search and a filter by file. */
    val manyFaults = List(140) { index ->
        val path = listOf("main.go", "store/store.go", "store/index.go")[index % 3]
        GoAppFault("f$index", path, "home/notes-api/$path", index + 1L, "undefined: value$index")
    }.sortedBy { it.path }.let { all ->
        faulty.copy(
            faults = GoAppFaults(
                count = 140, found = 140, canSearch = true, rows = KitWindow(all, KitNewest.First),
                groups = all.groupBy { it.path }.map { (path, found) -> GoAppFaultGroup(path, found.size.toLong()) },
            ),
        )
    }

    val building = running.copy(
        stateId = Sdk.SidecarGoAppStateNotBuilt, runs = emptyList(), file = null, buildPrimaryId = "",
        build = GoAppBuild(Sdk.SidecarGoAppPhaseModules, doneCount = 1, totalCount = 3), canBuild = false, canCancelBuild = true,
    )

    val rebuilt = GoAppReview(
        digest = "r1", areas = listOf(tls, evs, GoAppArea(Sdk.SidecarGoAppAreaModels)), needsBudget = true, agentName = "build-helper", rebuilt = true,
        changes = listOf(
            GoAppChange(
                "main.go", Sdk.SidecarGoAppChangeChanged, addedCount = 1, removedCount = 1,
                lines = listOf(
                    DiffLine(Sdk.SidecarDiffSame, "\tmux := http.NewServeMux()", 0),
                    DiffLine(Sdk.SidecarDiffRemoved, "\tln, err := ur.Listen(\"tcp/8080/api\")", 0),
                    DiffLine(Sdk.SidecarDiffAdded, "\tln, err := ur.ListenTls(\"tls/443/api\")", 0),
                ),
            ),
            GoAppChange("store/index.go", Sdk.SidecarGoAppChangeAdded, addedCount = 40),
        ),
        permissions = listOf(GoAppPermission("p2", evs, "notes", Sdk.SidecarGoAppAccessReadWrite, kept = true)),
    )

    val places = GoAppPlaces(
        read = read, digest = "l1",
        places = listOf(
            GoAppPlace("nas", "nas", picked = true),
            GoAppPlace("laptop", "dana-laptop", online = false, canPick = false),
            GoAppPlace("box", "indexer", enclave = true, running = true, canPick = false),
        ),
        hosts = listOf(HOST), canRunOn = true, dataHere = true, runsHere = true,
    )

    /** The log of a device that is off now, as this phone last read it. */
    val oldLog = log.copy(asOfMillis = later - 30 * DAY)

    /** It doesn't run on this phone, and nobody has said what its file may do: the one card asks both. */
    val notHere = running.copy(
        stateId = Sdk.SidecarGoAppStateNotRun, runs = emptyList(), addresses = emptyList(), permissions = emptyList(), acts = emptyList(),
        primaryId = Sdk.SidecarGoAppDoRun, canStop = false, runsHere = false,
    )
    val placesElsewhere = places.copy(
        places = listOf(GoAppPlace("nas", "nas", picked = true), GoAppPlace("laptop", "dana-laptop")), hosts = emptyList(), dataHere = false, runsHere = false,
        review = GoAppReview(digest = "r2", areas = listOf(tls, evs)),
    )

    /** An app that came without the compiler: its build waits for a yes to the download. */
    const val TOOLS_BYTES = 48_000_000L
    val asksTools = building.copy(
        canBuild = true, canCancelBuild = false,
        build = GoAppBuild(toolsByteCount = TOOLS_BYTES, toolsOutsideStore = true, asksTools = true),
    )
    val gettingTools = building.copy(
        build = GoAppBuild(Sdk.SidecarGoAppPhaseTools, doneCount = 12_000_000, totalCount = TOOLS_BYTES, toolsByteCount = TOOLS_BYTES, toolsOutsideStore = true),
    )
}
