package com.bringyour.network.ui.support

import com.bringyour.network.QuickConnectActivity
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Support tab as wired into the app, read from the sources where it calls
 * the sdk or draws, which a JVM test cannot run: the notice stands above the
 * field, the acknowledgment is the person's button alone, replies are plain
 * text, what the notification says and where its tap goes. The rules of the
 * conversation are the sdk's own (sidecar_support_view_controller_test.go).
 */
class SupportWiringTest {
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

        private val supportFiles: List<File>
            get() = moduleFile("$SOURCE_DIR/ui/support").listFiles()!!.filter { it.extension == "kt" }.sortedBy { it.name }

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
    fun aWakesCallsAreTheSdksOnTheSurfacesWorker() {
        // a vendor wake's Support (android-ui-push): SupportWakeHandler, which
        // names no sdk type, asks this surface to listen and then to wake
        val surface = source("ui/support/SdkSupportWakeSurface.kt")
        for (call in listOf("override fun listen(", "override fun wake(", "override fun close(")) {
            assertTrue(call, between(surface, call, "\n    }\n").contains("worker.executeOrDrop {"))
        }
        assertTrue(between(surface, "override fun listen(", "\n    }\n").contains("sidecar.support().addNotificationListener("))
        assertTrue(between(surface, "override fun wake(", "\n    }\n").contains("sidecar.support().wake { result, error ->"))
        // a listener of the sdk's never throws back across the binding
        assertTrue(surface.contains("runCatching { json?.let { supportNotificationOf(it) }?.let(onNotification) }"))
        assertFalse(Regex("""com\.bringyour\.sdk\.\w""").containsMatchIn(source("ui/support/SupportWakeHandler.kt")))
    }

    @Test
    fun theAcknowledgmentIsThePersonsButtonAlone() {
        val buttons = supportFiles.sumOf { Regex("""actions\.acknowledge\(|actions::acknowledge""").findAll(it.readText()).count() }
        assertEquals(1, buttons)
        val sheet = between(source("ui/support/SupportSheets.kt"), "internal fun SupportNoticeSheet(", "\n}\n")
        // it names the very text the sheet shows, which is there whole
        assertTrue(sheet.contains("KitAction(stringResource(R.string.support_understand), enabled = reading?.read == true) { actions.acknowledge(text) }"))
        assertTrue(sheet.contains("SupportNoticeText(text)"))
        val whole = between(source("ui/support/SupportSheets.kt"), "internal fun ColumnScope.SupportNoticeText(", "\n}\n")
        for (part in listOf("text.summary", "text.exposed", "text.privateLines", "words.edition")) assertTrue(part, whole.contains(part))
    }

    // nothing of the phone's logs goes before the person was shown them whole and pressed Add there
    @Test
    fun thisPhonesLogsAreShownWholeBeforeTheirOneAdd() {
        assertEquals(1, supportFiles.sumOf { Regex("""actions\.addDeviceLogs\(|actions::addDeviceLogs""").findAll(it.readText()).count() })
        val sheets = source("ui/support/SupportSheets.kt")
        assertTrue(between(sheets, "internal fun ColumnScope.SupportDeviceLogsFoot(", "\n}\n").contains("enabled = logs.canAdd && read, onClick = actions::addDeviceLogs"))
        val shown = between(sheets, "internal fun ColumnScope.SupportDeviceLogsContent(", "\n}\n")
        assertTrue(shown.indexOf("R.string.support_device_logs_warning") in 0 until shown.indexOf("items(logs.partCount)"))
        // before the page can open the sheet, since the row is the host's
        val model = source("ui/support/SupportViewModel.kt")
        assertTrue(model.contains("opened.setDeviceLogsHost { \"\" }"))
    }

    @Test
    fun theNoticesLineStandsAboveTheOneFieldAndIsNeverCut() {
        val composer = source("ui/support/SupportComposer.kt")
        val drawn = between(composer, "internal fun SupportComposer(", "\n}\n")
        assertTrue(drawn.indexOf("SupportNoticeLine(ui, onNotice)") in 0 until drawn.indexOf("SupportField("))
        assertEquals(1, Regex("""\n\s+SupportField\(""").findAll(composer).count())
        val line = between(composer, "private fun SupportNoticeLine(", "\n}\n")
        assertTrue(line.contains("Text(notice.summary,"))
        assertTrue(line.contains("if (notice.changed)"))
        assertFalse(line.contains("maxLines"))
    }

    @Test
    fun theUnreadLinkLeadsWhereTheSdkSays() {
        val composer = between(source("ui/support/SupportComposer.kt"), "internal fun SupportComposer(", "\n}\n")
        // whether there is a link, and which way it points, is the sdk's to say
        assertTrue(composer.contains("if (ui.unreadWay.isNotEmpty()) {"))
        assertTrue(composer.contains("onClick = actions::unread,"))
        val screen = source("ui/support/SupportScreen.kt")
        assertTrue(screen.contains("override fun unread() = call { showUnread() }"))
        assertTrue(screen.contains("state.show(ui.scrollKey)"))
        assertTrue(screen.contains("actions.visible(seen.firstKey, seen.lastKey)"))
    }

    @Test
    fun withoutASidecarTheTabHasTheFormAndOneMessageGoesBetweenThem() {
        val screen = between(source("ui/support/SupportScreen.kt"), "internal fun SupportScreen(", "\n}\n")
        // the sdk's host decides which of the two it is
        val formShown = between(screen, "if (help.reasonId.isNotEmpty()) {", "\n    }\n")
        assertTrue(formShown.contains("SupportFormFrame(form, host, viewModel.field, viewModel::typeForm, viewModel::sendForm)"))
        val model = source("ui/support/SupportViewModel.kt")
        assertTrue(model.contains("wanted = wantsForm,"))
        // each controller leaves its message as it ends, and the next one is given it
        assertTrue(model.contains("supportController(it, ::keep)"))
        assertTrue(model.contains("supportFormController(it, ::keep)"))
        for (controller in listOf("SupportUi.kt", "SupportForm.kt")) {
            assertTrue(controller, source("ui/support/$controller").contains("closing(controller.save())\n            controller.close()"))
        }
        // a conversation that is still open keeps nothing of what the form has
        assertTrue(between(model, "private suspend fun handOver()", "\n    }\n").contains("chat.handOver()"))
        // the text of one that ends leaves the field, so that the next person finds none of it
        assertTrue(between(model, "private fun keep(", "\n    }\n").contains("field = TextFieldValue()"))
    }

    @Test
    fun theRecordIsErasedByItsOwnSheetsButtonAlone() {
        // Delete erases nothing of the person's own: the sheet after it asks apart
        val buttons = supportFiles.sumOf { Regex("""actions\.eraseRecord\(""").findAll(it.readText()).count() }
        assertEquals(1, buttons)
        val sheets = source("ui/support/SupportSheets.kt")
        assertTrue(between(sheets, "internal fun SupportErasureSheet(", "\n}\n").contains("actions.eraseRecord(erasure.entry)"))
        // what a Team keeps is said before the act, since only its answer tells whether the person is in one
        assertTrue(
            between(sheets, "internal fun ColumnScope.SupportErasureContent(", "\n}\n")
                .contains("erasure.stateId == Sdk.SidecarSupportErasureOffered -> KitNote(stringResource(R.string.support_record_team)"),
        )
    }

    // a page that has no other way on hands its words to the field, and sends nothing
    @Test
    fun anotherPagesWordsGoAfterThePersonsOwnAndWaitToBeSent() {
        val screen = between(source("ui/support/SupportScreen.kt"), "internal fun SupportScreen(", "\n}\n")
        for ((take, ask) in listOf("viewModel.take(form)" to "viewModel.ask(asked, form = true)", "viewModel.take(ui)" to "viewModel.ask(asked, form = false)")) {
            assertTrue(ask, screen.indexOf(take) in 0 until screen.indexOf(ask))
        }
        val ask = between(source("ui/support/SupportViewModel.kt"), "fun ask(", "\n    }\n")
        assertTrue(ask.contains("\"\$written\\n\\n\$text\""))
        assertFalse(ask.contains("send"))
    }

    @Test
    fun theFormShowsWhatGoesWithTheMessageAboveTheField() {
        val foot = between(source("ui/support/SupportForm.kt"), "private fun SupportFormFoot(", "\n}\n")
        val shown = listOf("R.string.support_form_goes_to", "Text(ui.attached,", "SupportInput(").map(foot::indexOf)
        assertTrue(shown.toString(), shown.all { 0 <= it } && shown == shown.sorted())
        // the version alone is the app's to give; the rest of the line is the sdk's
        assertTrue(source("ui/support/SupportViewModel.kt").contains("api.openSidecarSupportFormViewController(BuildConfig.VERSION_NAME)"))
    }

    @Test
    fun theFormSaysWhatBecameOfTheMessage() {
        val writing = SupportFormUi(canSend = true)
        assertEquals(null, supportFormLine(writing))
        assertEquals(R.string.support_form_offline, supportFormLine(writing.copy(offline = true, canSend = false)))
        assertEquals(R.string.sent_thanks_for_your_feedback, supportFormLine(writing.copy(stateId = Sdk.SidecarSupportFormSent)))
        assertEquals(R.string.feedback_send_failed, supportFormLine(writing.copy(errorId = Sdk.SidecarSupportFormErrorFailed)))
        // that it may have arrived counts more than that there is no network now
        val unknown = writing.copy(errorId = Sdk.SidecarSupportFormErrorUnknown)
        assertEquals(R.string.feedback_send_outcome_unknown, supportFormLine(unknown))
        assertEquals(R.string.feedback_send_outcome_unknown, supportFormLine(unknown.copy(offline = true)))
    }

    @Test
    fun repliesArePlainTextWithNothingInThemToPress() {
        for (file in supportFiles) {
            val text = file.readText()
            for (link in listOf("URLinkText", "LinkAnnotation", "fromHtml", "autoLink", "Linkify", "openUri", "AndroidView")) {
                assertFalse("${file.name} $link", text.contains(link))
            }
        }
        val bubble = between(source("ui/support/SupportScreen.kt"), "private fun SupportBubble(", "\n}\n")
        assertTrue(bubble.contains("SelectionContainer { Text(text, "))
    }

    @Test
    fun nothingOfAMessageIsLoggedOrLeavesTheSavedState() {
        for (file in supportFiles) {
            val text = file.readText()
            val logs = Regex("""Log\.\w+\([^)]*""").findAll(text).map { it.value }.toList()
            if (file.name == "SupportReplyNotification.kt") {
                assertEquals(listOf("Log.i(TAG, \"[support]notification not posted: \${it.message}\""), logs)
            } else {
                assertEquals(file.name, listOf<String>(), logs)
            }
            // beside an item's number, whose its notification is, and nothing else
            val kept = if (file.name == "SupportReplyNotification.kt") listOf("putString(notification.entry, owner)") else emptyList()
            assertEquals(file.name, kept, Regex("""\bput(?!Extra)\w+\([^)]*\)""").findAll(text).map { it.value }.toList())
            assertEquals(file.name, kept.size, Regex("getSharedPreferences").findAll(text).count())
            for (store in listOf("openFileOutput", "println(")) {
                assertFalse("${file.name} $store", text.contains(store))
            }
        }
    }

    @Test
    fun aNotificationIsTheAppsWordsOverTheItemsNumber() {
        val notification = source("ui/support/SupportReplyNotification.kt")
        val show = between(notification, "override fun show(", "override fun withdrawAll(")
        // the text is one of two strings of the store, given the number alone
        assertTrue(show.contains("if (notification.reply) R.string.support_notify_reply else R.string.support_notify_update,\n                notification.entry,"))
        assertEquals(1, Regex("""\.setContentText\(text\)""").findAll(show).count())
        for (more in listOf("setStyle", "setSubText", "setTicker", "addLine", "bigText", "MessagingStyle", "setLargeIcon")) {
            assertFalse(more, show.contains(more))
        }
        // a notification carries nothing a reply could be in
        assertEquals(
            listOf("entry", "reply"),
            Regex("""val (\w+):""").findAll(between(source("ui/support/SupportNotifications.kt"), "internal data class SupportNotification(", ")\n"))
                .map { it.groupValues[1] }.toList(),
        )
        // the app's other ids, which a notification of the same id would replace
        val others = moduleFile(SOURCE_DIR).walkTopDown()
            .filter { it.extension == "kt" && it.name != "SupportReplyNotification.kt" }
            .filter { it.readText().contains(Regex("""\b7_?501\b""")) }
            .map { it.name }.toList()
        assertEquals(listOf<String>(), others)
        assertEquals(7_501, SupportReplyNotification.NOTIFICATION_ID)
    }

    @Test
    fun aTapOnItOpensTheSupportTab() {
        assertEquals("support", QuickConnectActivity.ROUTE_SUPPORT)
        val notification = source("ui/support/SupportReplyNotification.kt")
        assertTrue(notification.contains(".setAction(QuickConnectActivity.ACTION_OPEN)"))
        assertTrue(notification.contains(".putExtra(QuickConnectActivity.EXTRA_ROUTE, QuickConnectActivity.ROUTE_SUPPORT),"))
        assertTrue(notification.contains("PendingIntent.FLAG_IMMUTABLE"))
        // where the word lands is the sdk's shell's to say
        assertTrue(source("ui/MainNavHost.kt").contains("mainNavViewModel.landing(route)?.let(openLanding)"))
    }

    @Test
    fun aPictureIsMadeAgainAndGoesUnderANameOfTheAppsOwn() {
        val images = source("ui/support/SupportImageFiles.kt")
        assertTrue(images.contains("File(directory, \"screenshot-"))
        // nothing of the file itself: not its name, nor its own bytes
        for (own in listOf("DISPLAY_NAME", "lastPathSegment", "readBytes", "OpenableColumns", "ExifInterface")) {
            assertFalse(own, images.contains(own))
        }
        // chosen in the system's photo picker, which needs no permission
        val sheets = source("ui/support/SupportSheets.kt")
        assertTrue(sheets.contains("ActivityResultContracts.PickMultipleVisualMedia("))
        assertTrue(sheets.contains("ActivityResultContracts.PickVisualMedia.ImageOnly"))
    }
}
