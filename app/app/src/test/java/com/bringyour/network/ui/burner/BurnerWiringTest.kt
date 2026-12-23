package com.bringyour.network.ui.burner

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Burner tab as wired into the app, read from the sources where it calls
 * the sdk or draws, which a JVM test cannot run: what each call is and where
 * it runs, that the sdk is read only while the home shows, that a code is
 * never logged, saved or copied in the open, where each row leads, and that
 * what the sdk does not offer has nothing to press. The rules are
 * BurnerHomeScreenModelTest's, BurnerAddressFormTest's and
 * BurnerPresentationTest's.
 */
class BurnerWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.exists() }
            assertNotNull("$path not found", file)
            return file!!
        }

        private const val SOURCE_DIR = "src/main/java/com/bringyour/network"

        private fun source(path: String) = moduleFile("$SOURCE_DIR/$path").readText()

        private val burnerFiles: List<File>
            get() = moduleFile("$SOURCE_DIR/ui/burner").listFiles()!!.filter { it.extension == "kt" }.sortedBy { it.name }

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }

    @Test
    fun onlyTheViewModelReachesTheSdk() {
        val reaching = burnerFiles
            .filter { Regex("""com\.bringyour\.sdk\.\w""").containsMatchIn(it.readText()) }
            .map { it.name }
        assertEquals(listOf("BurnerHomeViewModel.kt", "BurnerMailViewModels.kt", "BurnerSdk.kt"), reaching)
    }

    @Test
    fun theSdkIsReadAndCodesAreHeldOnlyWhileTheHomeShows() {
        val screen = source("ui/burner/BurnerHomeScreen.kt")
        val effect = between(screen, "LifecycleStartEffect(viewModel) {", "\n    }\n")
        assertTrue(effect.contains("viewModel.setVisible(true)"))
        assertTrue(effect.contains("onStopOrDispose { viewModel.setVisible(false) }"))
    }

    @Test
    fun eachCallIsTheSdksOnAWorkerThread() {
        val viewModel = source("ui/burner/BurnerHomeViewModel.kt")
        val adapter = viewModel.substring(viewModel.indexOf("private class SdkBurnerHomeController("))
        for (call in listOf(
            "sdk.read(answer) { mail -> BurnerJson.book(mail.book().state()) }",
            "sdk.read(answer) { mail -> BurnerJson.unread(mail.inbox().state()) }",
            "sdk.read(answer) { mail -> BurnerJson.status(mail.inbox().status()) }",
            "sdk.read(answer) { mail -> BurnerJson.codes(mail.book().codes(sinceMillis)) }",
            "sdk.read(answer) { mail -> BurnerJson.check(mail.book().checkAddress(localPart)) }",
            "sdk.act(answer) { mail -> mail.book().createAddress(BurnerJson.createAddressRequest(localPart)) }",
            "mail.createAddressOnApproval(localPart, mail.approvalListener(pending)) { result, error ->",
            "override fun close() = sdk.close()",
        )) {
            assertTrue(call, adapter.contains(call))
        }
        // every call through the adapter's base runs on the worker too
        val sdk = source("ui/burner/BurnerSdk.kt")
        for (helper in listOf("fun <T> read(", "fun act(", "fun ask(", "fun close(")) {
            assertTrue(helper, between(sdk, helper, "\n    }\n").contains("worker.executeOrDrop {"))
        }
        // a listener of the sdk's never throws back across the binding
        assertTrue(sdk.contains("SidecarMailBookListener { runCatching { told.onBookChanged() } },"))
        assertTrue(sdk.contains("SidecarMailInboxListener { runCatching { told.onInboxChanged() } },"))
        // the one act is the person's
        for (act in listOf("deleteAddress", "createGroup", "createCategory", "burnCategory", "pauseCategory", "putEntry", "deleteEntry", "removeGroupMember", ".flag(")) {
            assertFalse(act, adapter.contains(act))
        }
        // no login's password is read here
        assertFalse(adapter.contains(".entry("))
    }

    @Test
    fun noScreenLetsAnApprovalSendOrMakeAnythingByItself() {
        // QD-2011: only where the person asked for that, and no screen asks them yet
        val asking = moduleFile("$SOURCE_DIR/ui/burner").walk().filter { it.extension == "kt" }
            .filter { Regex("""finishOnApproval\s*=\s*[^f]""").containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertEquals(listOf<String>(), asking)
    }

    @Test
    fun theIndexerCardKeepsItsDestinationAndUsesOneNamedLoadingSlot() {
        val adapter = source("ui/burner/BurnerHomeViewModel.kt")
        assertFalse(adapter.contains("sidecar.search"))
        val screen = source("ui/burner/BurnerHomeScreen.kt")
        assertTrue(screen.contains("BurnerBody.Loading, is BurnerBody.Home -> BurnerHomeList("))
        val list = between(screen, "private fun BurnerHomeList(", "\n}\n")
        val indexer = between(list, "item(key = \"indexer\") {", "\n        }\n")
        assertTrue(indexer.contains("BurnerIndexerCard(line = home?.indexer ?: indexerWhileLoading, open = open)"))
        val card = between(screen, "private fun BurnerIndexerCard(", "\n}\n")
        assertTrue(card.contains("contentDescription = label"))
        assertTrue(card.contains("progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate"))
        assertTrue(card.contains(".focusRing(shape = BurnerIndexerShape)"))
        assertTrue(card.contains(".clickable(role = Role.Button) { open(BurnerRoute.Indexer) }"))
        val graph = source("ui/burner/BurnerNavGraph.kt")
        val route = between(graph, "burnerScreen<BurnerRoute.Indexer> { entry ->", "\n    }\n")
        assertTrue(route.contains("BurnerIndexerStatusScreen("))
        assertTrue(route.contains("viewModel = hiltViewModel()"))
        assertTrue(route.contains("navController.currentBackStackEntry === entry"))
        assertTrue(route.contains("navController.popBackStack<BurnerRoute.Indexer>(inclusive = true)"))
        val status = source("ui/burner/tools/BurnerIndexerStatusScreen.kt")
        val lifecycle = between(status, "LifecycleResumeEffect(viewModel) {", "\n    }\n")
        assertTrue(lifecycle.contains("viewModel.show()"))
        assertTrue(lifecycle.contains("onPauseOrDispose { viewModel.hide() }"))
        val setup = between(status, "if (current == BurnerIndexerStatus.Setup) {", "\n    }\n")
        assertTrue(setup.contains("if (burnerStoreAction() != null)"))
        assertTrue(setup.contains("StoreSetupScreen(onBack = onBack)"))
        assertTrue(setup.contains("BurnerComingScreen(route = BurnerRoute.Indexer, onBack = onBack)"))
    }

    @Test
    fun mailThatIsNotThereIsNoMailAndItsListenersStartOnce() {
        val sdk = source("ui/burner/BurnerSdk.kt")
        val read = between(sdk, "fun <T> read(", "\n    }\n")
        assertTrue(read.contains("BurnerRead.Failed(BurnerFailure(BurnerFailure.CODE_NO_MAIL, \"\"))"))
        val mail = between(sdk, "private fun mail(): SidecarMail? {", "\n    }\n")
        assertTrue(mail.contains("val mail = sidecar.mail ?: return null"))
        assertTrue(mail.contains("if (listening.compareAndSet(false, true)) {"))
        // something the person does with no mail there is refused, never taken for done
        val act = between(sdk, "fun act(", "\n    }\n")
        assertTrue(act.contains("SidecarAnswer.Refused(code = BurnerFailure.CODE_UNAVAILABLE, message = \"\")"))
        assertTrue(act.contains("BurnerJson.action(call(mail))"))
    }

    @Test
    fun theSdksAttachmentsAreHeardBeforeTheFirstReadThroughEveryController() {
        val sdk = source("ui/burner/BurnerSdk.kt")
        val watch = between(sdk, "fun watchComponents(", "\n    }\n")
        // listened to on the caller's thread, so a read asked after it cannot
        // miss an attachment: adding a listener reads nothing, and a worker
        // pool may run the reads in any order
        assertFalse(watch.contains("executeOrDrop"))
        // the listener never throws back across the binding, and ends with the rest
        assertTrue(watch.contains("subs.add { sidecar.addComponentsListener(SidecarComponentsListener { runCatching { changed() } }) }"))
        // every controller over the sdk's mail passes it on, so no screen waits out its time instead
        val controllers = Regex("""\) : Burner\w*Controller \{""")
        val forwards = Regex("""override fun watchComponents\(changed: \(\) -> Unit\) = \w+\.watchComponents\(changed\)""")
        val adapters = moduleFile("$SOURCE_DIR/ui/burner").walk()
            .filter { it.extension == "kt" && it.name != "BurnerSdk.kt" && it.readText().contains("SdkBurnerMail(") }
            .toList()
        assertTrue(adapters.map { it.name }.toString(), 6 <= adapters.size)
        for (file in adapters) {
            val text = file.readText()
            assertEquals(file.name, controllers.findAll(text).count(), forwards.findAll(text).count())
        }
        // and the session listens before its first read
        val open = between(source("ui/burner/BurnerSession.kt"), "private fun open(next: S) {", "\n    }\n")
        val listens = open.indexOf("nextController.watchComponents {")
        assertTrue(0 <= listens && listens < open.indexOf("screen.refresh()"))
    }

    @Test
    fun anAddressIsMadeByThePersonsTwoButtonsAlone() {
        val callers = burnerFiles.filter { it.readText().contains(".createAddress(") }.map { it.name }
        // the adapter's call of the sdk, the model's of the controller, and
        // the actions' of the model
        assertEquals(listOf("BurnerHomeScreenModel.kt", "BurnerHomeViewModel.kt"), callers)
        val fields = source("ui/burner/BurnerAddressFields.kt")
        assertEquals(1, Regex("""actions::createAddress""").findAll(fields).count())
        assertEquals(1, Regex("""actions::createInbox""").findAll(fields).count())
        // the button, and the keyboard's Done, both only where it may be made
        val drawn = between(fields, "private fun BurnerAddressFields(", "\n}\n")
        assertTrue(drawn.contains("enabled = form.canCreate && open,"))
        assertTrue(drawn.contains("onDone = { if (form.canCreate && open) create() },"))
        assertEquals(3, Regex("""\bcreate\b(?!\w)""").findAll(drawn.replace("onCreate", "")).count())
    }

    @Test
    fun nothingOfTheMailIsLoggedOrSaved() {
        for (file in burnerFiles) {
            val text = file.readText()
            assertEquals(file.name, listOf<String>(), Regex("""Log\.\w+\(|println\(|Timber""").findAll(text).map { it.value }.toList())
            for (store in listOf("SavedStateHandle", "getSharedPreferences", "openFileOutput", "DataStore")) {
                assertFalse("${file.name} $store", text.contains(store))
            }
        }
        // what a screen keeps through a rotation is whether a part of it is open
        val saved = burnerFiles.flatMap { Regex("""rememberSaveable[^\n]*""").findAll(it.readText()).map { match -> match.value } }
            .filter { it != "rememberSaveable" }
        assertEquals(listOf("rememberSaveable { mutableStateOf(false) }"), saved.distinct())
    }

    @Test
    fun aCodeIsCopiedMarkedSensitiveAndNeverDrawnPastItsEnd() {
        val copier = source("ui/burner/BurnerCopyChip.kt")
        val signature = "internal fun sensitiveCodeClip(label: String, code: String): ClipData ="
        val clip = between(copier, signature, "\n    }\n")
        assertEquals(
            "sensitive clip",
            listOf(
                signature,
                "ClipData.newPlainText(label, code).apply {",
                "description.extras = PersistableBundle().apply {",
                "putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)",
                "}",
            ),
            clip.lines().map { it.trim() }.filter { it.isNotEmpty() },
        )
        assertEquals(1, Regex("""newPlainText""").findAll(copier).count())
        val copy = between(copier, "internal fun rememberBurnerCopier(", "\n}\n")
        assertTrue("code copy", copy.contains("clipboard.setClipEntry(sensitiveCodeClip(clipLabel, code).toClipEntry())"))

        // Only a requested link uses a plain clip. A guided record shares the sensitive helper
        // and must still be selected and current when the copy completes.
        val records = source("ui/burner/actions/BurnerRecordsScreen.kt")
        val guided = between(records, "private fun GuidedStep(", "\n}\n")
        val record = between(guided, "guided.copy(shown) { record ->", "clipboard.setClipEntry(entry)")
        assertEquals(
            "guided copy",
            listOf(
                "guided.copy(shown) { record ->",
                "val entry = sensitiveCodeClip(label, record).toClipEntry()",
                "if (!isActive || !selected() || !guided.current(shown)) return@copy false",
            ),
            record.lines().map { it.trim() }.filter { it.isNotEmpty() },
        )
        val burner = moduleFile("$SOURCE_DIR/ui/burner")
        val writes = Regex("""setClipEntry|setPrimaryClip""")
        assertEquals(
            listOf("BurnerCopyChip.kt", "BurnerMessageScreen.kt", "actions/BurnerRecordsScreen.kt"),
            burner.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
                writes.findAll(file.readText()).map { file.relativeTo(burner).invariantSeparatorsPath }
            }.sorted().toList(),
        )
        val message = source("ui/burner/BurnerMessageScreen.kt")
        assertTrue("link copy", message.contains("""clipboard.setClipEntry(android.content.ClipData.newPlainText("", link.url).toClipEntry())"""))
        val screen = source("ui/burner/BurnerHomeScreen.kt")
        val chip = between(screen, "private fun BurnerCodeChipItem(", "\n}\n")
        val beforeDraw = between(chip, "private fun BurnerCodeChipItem(", "BurnerCopyChip(")
        assertTrue("code expiry", beforeDraw.contains("if (0 < chip.endMillis && chip.endMillis <= now) {\n        return\n    }"))
    }

    @Test
    fun eachRowOpensItsScreen() {
        val screen = source("ui/burner/BurnerHomeScreen.kt")
        for (way in listOf(
            "val route = if (row.kind == BurnerInboxKind.ALL) BurnerRoute.AllInboxes else BurnerRoute.Inbox(row.address)",
            "open(route)",
            "open(BurnerRoute.Group(row.address))",
            "open(BurnerRoute.Category(row.label))",
            "open(BurnerRoute.Search())",
            "open(BurnerRoute.NewGroup)",
            "open(BurnerRoute.NewCategory)",
            "open(BurnerRoute.Indexer)",
            "open(BurnerRoute.Compose())",
        )) {
            assertTrue(way, screen.contains(way))
        }
        // and every screen is in the graph, the ones not built yet as coming
        val graph = source("ui/burner/BurnerNavGraph.kt")
        assertTrue(graph.contains("composable<Route.BurnerHome> {"))
        val built = listOf(
            "AllInboxes", "Inbox", "CategoryInbox", "Message", "Search", "Compose", "Reply", "Forward",
            "Outbox", "Kept", "MailTools", "MailToolsCalendars", "Indexer",
        )
        val categories = listOf("Category", "NewCategory", "CategoryLogin")
        val groups = listOf("Group", "NewGroup", "GroupPeople")
        for (route in BurnerRoute::class.sealedSubclasses.mapNotNull { it.simpleName }) {
            val screen = when (route) {
                in built -> "burnerScreen<BurnerRoute.$route> {"
                in categories -> "burnerCategoryScreen<BurnerRoute.$route>(navController) {"
                in groups -> "burnerGroupScreen<BurnerRoute.$route>(navController) {"
                else -> "burnerComingScreen<BurnerRoute.$route>(navController)"
            }
            assertTrue(route, graph.contains(screen))
        }
        val host = source("ui/MainNavHost.kt")
        val burner = between(host, "navigation<Route.BurnerContainer>(", "navigation<Route.BotContainer>(")
        assertTrue(burner.contains("burnerScreens("))
        assertTrue(burner.contains("profileName = networkUser?.userName.orEmpty(),"))
    }

    @Test
    fun whatTheSdkDoesNotOfferYetIsARowWithNothingToPress() {
        val fields = source("ui/burner/BurnerAddressFields.kt")
        val row = between(fields, "internal fun BurnerComingRow(", "\n}\n")
        assertTrue(row.contains("R.string.coming_soon"))
        for (control in listOf("clickable", "onClick", "Switch", "Checkbox", "toggleable", "enabled = false", "TextField")) {
            assertFalse(control, row.contains(control))
        }
        // B9's name, All inboxes and notifications (AN-11)
        for (id in listOf("burner_inbox_name", "burner_inbox_in_all", "burner_inbox_notify")) {
            assertTrue(id, fields.contains("BurnerComingRow(titleId = R.string.$id)"))
        }
        // another device's mail and the sync status (AN-16)
        val screen = source("ui/burner/BurnerHomeScreen.kt")
        for (id in listOf("burner_other_devices", "burner_sync_status")) {
            assertTrue(id, screen.contains("BurnerComingRow(titleId = R.string.$id)"))
        }
        assertFalse(screen.contains("BurnerComingRow(titleId = R.string.burner_fill_passwords)"))
        val coming = between(source("ui/burner/BurnerComingScreen.kt"), "internal fun BurnerComingScreen(", "\n}\n")
        assertEquals(1, Regex("""onClick""").findAll(coming).count())
        assertTrue(coming.contains("IconButton(onClick = onBack)"))
    }

    @Test
    fun whetherBurnerFillsPasswordsIsAndroidsSelectionReadAgainAtEachReturn() {
        val screen = source("ui/burner/BurnerHomeScreen.kt")
        assertTrue(screen.contains("BurnerFillPasswordsRow()"))
        val row = source("ui/burner/BurnerFillRow.kt")
        val state = between(row, "internal fun burnerFillStateOf(", "\n}\n")
        assertTrue(state.contains("manager.isAutofillSupported, manager.hasEnabledAutofillServices()"))
        val composable = between(row, "internal fun BurnerFillPasswordsRow(", "\n}\n")
        // read on each resume and on the selection's result
        assertTrue(composable.contains("LifecycleResumeEffect(context) {\n        state = burnerFillStateOf(context)"))
        assertTrue(composable.contains("rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {\n        state = burnerFillStateOf(context)"))
        // Android's own selection, for this package, started for a result
        assertTrue(composable.contains("Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse(\"package:${'$'}{context.packageName}\"))"))
        assertTrue(composable.contains("request.launch(intent)"))
        // pressable only while Android fills with another app or none
        assertTrue(composable.contains("if (state == BurnerFillState.OFF) Modifier.clickable(role = Role.Button, onClick = turnOn) else Modifier"))
        assertEquals(1, Regex("""clickable\(""").findAll(composable).count())
    }

    @Test
    fun theRowSaysOnOnlyWhileAndroidSaysBurnerIsTheOne() {
        assertEquals(BurnerFillState.ON, burnerFillState(supported = true, selected = true))
        assertEquals(BurnerFillState.OFF, burnerFillState(supported = true, selected = false))
        assertEquals(BurnerFillState.UNSUPPORTED, burnerFillState(supported = false, selected = false))
        assertEquals(BurnerFillState.UNSUPPORTED, burnerFillState(supported = false, selected = true))
    }

    @Test
    fun theSettingsAreTheOneSourceOfItsNumbers() {
        // QD-702: a limit, a time or a count is a field of the settings
        for (name in listOf(
            "BurnerHomeScreenModel.kt", "BurnerAddressForm.kt", "BurnerPresentation.kt", "BurnerJson.kt",
            "BurnerHomeViewModel.kt", "BurnerSdk.kt", "BurnerMailController.kt", "BurnerMailJson.kt", "BurnerMailPresentation.kt",
            "BurnerMessagePresentation.kt", "BurnerMailListScreenModel.kt", "BurnerMessageScreenModel.kt", "BurnerChangesModel.kt",
            "BurnerMailViewModels.kt",
        )) {

            val numbers = Regex("""(?<![\w.%"])\d{2,}(?:_\d+)*L?(?![\w"])""")
                .findAll(source("ui/burner/$name").lines().filterNot { line -> listOf("//", "/*", "*").any { line.trim().startsWith(it) } }.joinToString("\n"))
                .map { it.value }.toList()
            assertEquals(name, listOf<String>(), numbers)
        }
    }
}
