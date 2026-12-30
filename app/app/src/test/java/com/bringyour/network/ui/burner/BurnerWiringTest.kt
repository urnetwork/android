package com.bringyour.network.ui.burner

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Burner tab as wired into the app, read from its sources where a JVM test
 * cannot draw them: that no screen decodes an answer or decides what is
 * allowed, that nothing of a person's mail is logged, saved or copied in the
 * open, that a link opens only once it was shown whole, and that every screen
 * is in the graph. The rules themselves are the sdk's controllers' and are
 * tested there (sdk, sidecar_mail_*_view_controller_test.go).
 */
class BurnerWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/").map { File(it + path) }.firstOrNull { it.exists() }
            assertNotNull("$path not found", file)
            return file!!
        }

        private val burner: File get() = moduleFile("src/main/java/com/bringyour/network/ui/burner")

        private fun source(path: String) = File(burner, path).readText()

        private fun pathOf(file: File) = file.relativeTo(burner).invariantSeparatorsPath

        // every source of the tab; tools holds the calendar links and the indexer's setup, which have tests of their own
        private val screens: List<File> by lazy {
            burner.walkTopDown().filter { it.extension == "kt" && it.parentFile!!.name != "tools" }.sortedBy(::pathOf).toList()
        }

        private fun using(words: Regex) = screens.filter { words.containsMatchIn(it.readText()) }.map(::pathOf)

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
    fun theSdksControllersDecideAndTheScreensDrawThem() {
        // one JSON reader is left, for the autofill service and the passkey sheet
        assertEquals(listOf("BurnerRead.kt"), using(Regex("""kotlinx\.serialization\.json|JSONObject|JSONArray|checkedSidecarReply""")))
        // no screen polls or has a thread of its own beside the controllers': the notice of a change only goes by itself
        assertEquals(listOf("BurnerRead.kt", "mail/MailNoticeBar.kt"), using(Regex("""import kotlinx\.coroutines\.delay|Thread\(|Timer\(""")))
        // what leaves the main thread draws nothing and decides nothing: it decodes a picture, copies a file between the
        // system's dialog and the cache, and hands the core the contacts' addresses that the person let it read
        assertEquals(
            listOf("compose/ComposeFiles.kt", "mail/MailFileSheet.kt", "mail/MessageBody.kt", "senders/CleanupContacts.kt"),
            using(Regex("""\bDispatchers\.""")),
        )
        assertFalse(source("senders/CleanupContacts.kt").contains("@Composable"))
    }

    @Test
    fun nothingOfTheMailIsLoggedOrSaved() {
        assertEquals(listOf<String>(), using(Regex("""Log\.\w+\(|println\(|Timber""")))
        assertEquals(listOf<String>(), using(Regex("""SavedStateHandle|getSharedPreferences|openFileOutput|DataStore""")))
        // a file is on its way to or from the system's own dialog, in the cache alone
        assertEquals(listOf("compose/ComposeFiles.kt", "mail/MailFileSheet.kt"), using(Regex("""\bFile\(""")))
        assertEquals(
            listOf<String>(),
            listOf("compose/ComposeFiles.kt", "mail/MailFileSheet.kt").filter { source(it).contains(Regex("""filesDir|getExternal|Environment\.""")) },
        )
        // a password's field is Android's own, which saves nothing and which
        // no keyboard learns from and no autofill reads
        val field = source("SecretField.kt")
        for (rule in listOf(
            "isSaveEnabled = false", "IME_FLAG_NO_PERSONALIZED_LEARNING", "IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS",
            "IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS",
        )) {
            assertTrue(rule, field.contains(rule))
        }
        assertEquals(listOf<String>(), using(Regex("""TextFieldValue.*[Pp]assword|PasswordVisualTransformation""")))
        for (page in listOf("category/CategoryScreen.kt", "category/NewCategoryScreen.kt", "senders/CleanupScreen.kt", "senders/BlockedScreen.kt", "rules/RulesScreen.kt")) {
            assertTrue(page, source(page).contains("    SecureWindow()\n"))
        }
    }

    @Test
    fun aCodeAPasswordAndARecordAreCopiedMarkedSensitive() {
        // the kit's copy is the one way to the clipboard
        assertEquals(listOf<String>(), using(Regex("""setClipEntry|setPrimaryClip|ClipData|LocalClipboard""")))
        for ((path, copied) in listOf(
            "BurnerHomeScreen.kt" to "copy(label, code.code, true)",
            "mail/MailRowItem.kt" to "copy(label, code, true)",
            "SecretField.kt" to "copy(label, text, true)",
            "records/RecordsScreen.kt" to "copy(label, step.record, true)",
        )) {
            assertTrue(path, source(path).contains(copied))
        }
        // a login's password, notes and code show in one place, which copies them marked
        assertEquals(
            listOf("SecretField.kt", "category/CategoryScreen.kt", "category/CategorySheets.kt", "category/NewCategoryScreen.kt"),
            using(Regex("""SecretText\(""")),
        )
        // what is copied unmarked is an address or a link, and nothing else
        val unmarked = Regex("""copy\(.*, false\)""")
        assertEquals(
            listOf(
                "LinkSheet.kt" to listOf("""copy("", url, false)"""),
                "category/CategoryScreen.kt" to listOf("copy(label, address.address, false)"),
                "category/NewCategoryScreen.kt" to listOf("copy(address, created.address, false)"),
                "group/GroupScreen.kt" to listOf("copy(label, ui.address, false)"),
            ),
            using(unmarked).map { path -> path to unmarked.findAll(source(path)).map { it.value }.toList() },
        )
    }

    @Test
    fun aMessageIsDrawnHereAndNothingInItIsFetched() {
        // Q-UI-21: nothing that loads a page or an address is anywhere here
        assertEquals(
            listOf<String>(),
            using(Regex("WebView|AsyncImage|coil|Glide|Picasso|URLConnection|OkHttp|fromHtml|toBitmap|setDataSource|ImageDecoder")),
        )
        // the one decoder reads what the sdk wrote for the picture's number, never the message
        assertEquals(listOf("mail/MessageBody.kt"), using(Regex("""BitmapFactory\.""")))
        assertEquals(listOf("mail/MessageScreen.kt"), using(Regex("""\bdecodedPicture\((?!data)""")))
        val read = between(source("mail/MessageScreen.kt"), "override suspend fun picture(", "override fun undo(")
        assertTrue(read.contains("controller.readPicture(id, number.toLong())"))
        assertTrue(read.contains("decodedPicture(copy.data)"))
    }

    @Test
    fun imagesFromTheWebAreAskedForByATapAlone() {
        // Q-UI-21: off until the person asks, for this message
        assertEquals(listOf("mail/MessageScreen.kt"), using(Regex("""\bloadPictures\(""")))
        val screen = source("mail/MessageScreen.kt")
        assertEquals(1, Regex("""actions::loadPictures""").findAll(screen).count())
        assertEquals(1, Regex("""controller\?\.loadPictures\(\)""").findAll(screen).count())
        val offer = between(screen, "private fun KitColumnScope.webPictures(", "private fun missingWords(")
        assertTrue(offer.contains("onClick = load"))
        // the button never stands without what its sender learns
        assertTrue(offer.contains("SidecarMailWebPicturesLoading -> R.string.burner_load_images_note to R.string.burner_load_images"))
        // a place reads none before
        val picture = between(source("mail/MessageBody.kt"), "private fun SentPicture(", "LaunchedEffect(")
        assertTrue(picture.contains("if (load == 0) {"))
        assertTrue(source("mail/MessageBody.kt").contains("if (it.inside) 1 else webLoad"))
    }

    @Test
    fun aLinkOpensOnlyOnceThePersonSawItWholeAndSaidSo() {
        // the question about a sender's link, and a domain's own provider, which the sdk names
        // and a file the person asked to open, by the app they choose
        assertEquals(listOf("LinkSheet.kt", "mail/MailFileSheet.kt", "records/RecordsScreen.kt"), using(Regex("""openUri\(|ACTION_VIEW""")))
        val sheet = source("LinkSheet.kt")
        assertTrue(between(sheet, "KitAction(stringResource(R.string.burner_link_open)) {", "KitWeight.Primary").contains("uris.openUri(url)"))
        assertTrue(sheet.contains("KitCode(url)"))
        // a tap on the text only asks
        assertEquals(listOf<String>(), using(Regex("""LinkAnnotation\.Url\(""")))
        assertEquals(listOf("mail/MessageBody.kt"), using(Regex("""LinkAnnotation\.""")).filter { it.startsWith("mail/") })
        // one whose words name another place says so before it opens
        assertTrue(source("mail/MessageScreen.kt").contains("LinkSheet(link.url, link.host, link.otherHost)"))
        assertTrue(sheet.contains("R.string.burner_link_other"))
        // one to write to opens the message, which the person sends
        assertTrue(source("mail/MessageScreen.kt").contains("if (link.url.isEmpty()) open(BurnerRoute.ComposeLink(id, link.number)) else asked = link"))
        assertTrue(source("compose/ComposeScreen.kt").contains("if (ui.fromLink) KitNote(stringResource(R.string.burner_from_link), "))
        assertTrue(source("senders/BlockedScreen.kt").contains("LinkSheet(asked, \"\")"))
        // a login's own site, whose account only the person can end
        assertTrue(source("category/LoginEnd.kt").contains("LinkSheet(end.siteUrl, \"\")"))
    }

    @Test
    fun aFileThatCameIsReadOnlyForTheSaveOrOpenThePersonTapped() {
        val sheet = source("mail/MailFileSheet.kt")
        // Open stands only where the sdk says that the file can be opened
        assertTrue(between(sheet, "foot = {", "    ) {").contains("if (file.canOpen) {"))
        assertEquals(1, Regex("""(?<!fun )openMailFile\(""").findAll(sheet).count())
        assertTrue(between(sheet, "onOpen = {", "onClose = {").contains("openMailFile(context, File(copy.path))"))
        // what was saved doesn't stay in the app
        assertTrue(between(sheet, "saveMailFile(context, uri, read)", "MailFileSheetFrame(").contains("drop()"))
        val screen = source("mail/MessageScreen.kt")
        assertTrue(screen.contains("onClick = if (file.canSave) ({ onFile(file) }) else null"))
        assertEquals(listOf("mail/MessageScreen.kt"), using(Regex("""\.readFile\(""")))
        val app = File(burner, "../../MainApplication.kt").readText()
        assertTrue(app.contains("startMailFiles(this)"))
    }

    @Test
    fun onlyAFileThePersonPickedIsAttachedAndSendWaitsForIt() {
        val screen = source("compose/ComposeScreen.kt")
        assertEquals(listOf("compose/ComposeScreen.kt"), using(Regex("""\.attachCopy\(|\.attachFile\(|\.expectCopy\(""")))
        assertTrue(screen.contains("rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments())"))
        assertTrue(screen.contains("enabled = ui.canSend && !picks.busy"))
        // the sdk has every name before the first copy, which can take minutes
        val attach = between(screen, "fun attach(context: Context", "fun pickFailed()")
        assertTrue(attach.indexOf("controller.expectCopy(it)") in 0..<attach.indexOf("copyPicked("))
        // and Remove ends a copy
        assertTrue(attach.contains("{ id !in removed }") && screen.contains("override fun removeFile(id: String) = viewModel.removeFile(id)"))
        // a file that isn't in the message is a row of its own, and Send says what it waits for
        val files = source("compose/ComposeFiles.kt")
        assertTrue(files.contains("file.missing -> stringResource(R.string.burner_attach_missing)"))
        assertTrue(files.contains("ui.files.any { it.missing } -> stringResource(R.string.burner_attach_missing_help)"))
        // how much a message takes is on the button, before a file is chosen
        assertTrue(files.contains("R.string.burner_attach_files, Formatter.formatShortFileSize(LocalContext.current, ui.filesMaxByteCount)"))
    }

    @Test
    fun setUpBurnerIsDoneOnlyOnceThePersonHasAnAddress() {
        assertTrue(source("BurnerHomeScreen.kt").contains("if (ui.create != null || ui.canAddInbox) FirstSuggestion(burner = true, used = ui.canAddInbox, toCreate)"))
    }

    @Test
    fun aDraftIsSaidToStayOnlyWhereTheSdkKeepsIt() {
        val screen = source("compose/ComposeScreen.kt")
        assertTrue(screen.contains("if (kept) R.string.burner_keeps_draft_saved else R.string.burner_keeps_draft"))
        assertEquals(1, Regex("""R\.string\.burner_keeps_draft\b""").findAll(screen).count())
        assertTrue(source("compose/BurnerOutboxScreen.kt").contains("if (ui?.kept == true) R.string.burner_outbox_kept else R.string.burner_outbox_line"))
    }

    @Test
    fun onlyThePersonsSwitchLetsAnApprovalSendOrMakeAnything() {
        // B2, B9, B12 and QD-2011: the sdk keeps the choice and its rule, and
        // the app passes on what the person sets, at the two places that ask
        val sets = Regex("""\.setSendWhenApproved\(""")
        assertEquals(listOf("BurnerHomeScreen.kt", "compose/ComposeScreen.kt"), using(sets))
        val passed = Regex("""\.setSendWhenApproved\([^)]*\)""")
        assertEquals(listOf(".setSendWhenApproved(on)"), passed.findAll(source("BurnerHomeScreen.kt")).map { it.value }.toList())
        // the menu's item turns round what shows
        assertEquals(
            listOf(".setSendWhenApproved(on)", ".setSendWhenApproved(!on)"),
            passed.findAll(source("compose/ComposeScreen.kt")).map { it.value }.toList(),
        )
        assertEquals(listOf<String>(), using(Regex("""\b(?:send|createAddress|createInbox)\((?:true|false)""")))
    }

    @Test
    fun noPageShowsWhatTheSdkSaysOfAFailure() {
        // a refusal's message is written for a log: "http request attempts exhausted"
        assertEquals(listOf<String>(), using(Regex("""words\.message|\bstate\.message|error\.message|\.localizedMessage""")))
    }

    @Test
    fun everyScreenIsInTheGraph() {
        val graph = source("BurnerNavGraph.kt")
        val routes = Regex("""data (?:object|class) (\w+)""").findAll(source("BurnerRoutes.kt")).map { it.groupValues[1] }.toList()
        assertTrue(20 <= routes.size)
        for (route in routes) {
            assertEquals(route, 1, Regex("""burnerScreen<BurnerRoute\.$route>""").findAll(graph).count())
            // and its Back leaves that screen alone; a list's closes the message beside it too (BurnerPanes.kt)
            if (route !in listOf("AllInboxes", "Inbox", "CategoryInbox")) assertTrue(route, graph.contains("backFrom<BurnerRoute.$route>()"))
        }
    }

    @Test
    fun whetherBurnerFillsPasswordsIsAndroidsSelectionReadAgainAtEachReturn() {
        assertTrue(source("BurnerHomeScreen.kt").contains("rememberFillRow()"))
        val row = source("BurnerFillRow.kt")
        val state = between(row, "internal fun burnerFillStateOf(", "\n}\n")
        assertTrue(state.contains("manager.isAutofillSupported, manager.hasEnabledAutofillServices()"))
        val composable = between(row, "internal fun rememberFillRow(", "\n}\n")
        // read on each resume and on the selection's result
        assertTrue(composable.contains("LifecycleResumeEffect(context) {\n        state = burnerFillStateOf(context)"))
        assertTrue(composable.contains("rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {\n        state = burnerFillStateOf(context)"))
        // Android's own selection, for this package, started for a result
        assertTrue(composable.contains("Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse(\"package:${'$'}{context.packageName}\"))"))
        assertTrue(composable.contains("request.launch(intent)"))
    }

    @Test
    fun theRowSaysOnOnlyWhileAndroidSaysBurnerIsTheOne() {
        assertEquals(BurnerFillState.ON, burnerFillState(supported = true, selected = true))
        assertEquals(BurnerFillState.OFF, burnerFillState(supported = true, selected = false))
        assertEquals(BurnerFillState.UNSUPPORTED, burnerFillState(supported = false, selected = false))
        assertEquals(BurnerFillState.UNSUPPORTED, burnerFillState(supported = false, selected = true))
    }

    @Test
    fun noSourceHoldsAMarkThatTurnsTextAround() {
        // an invisible mark in a source can make code read as other code
        val marks = ('\u202a'..'\u202e') + ('\u2066'..'\u2069') + listOf('\u200b', '\u200e', '\u200f', '\ufeff')
        for (file in screens) {
            assertFalse(pathOf(file), file.readText().any { it in marks })
        }
    }
}
