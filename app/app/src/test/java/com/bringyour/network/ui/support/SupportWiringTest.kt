package com.bringyour.network.ui.support

import com.bringyour.network.QuickConnectActivity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Support tab as wired into the app, read from the sources where it calls
 * the sdk or draws, which a JVM test cannot run: what each call is and where
 * it runs, that a conversation is read only while it shows, that replies are
 * plain text, what the notification says, and where the badge and the tap go.
 * The rules are SupportScreenModelTest's and SupportNoticesModelTest's.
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
    fun onlyTheTwoViewModelsAndTheWakeSurfaceReachTheSdk() {
        val reaching = supportFiles
            .filter { Regex("""com\.bringyour\.sdk\.\w""").containsMatchIn(it.readText()) }
            .map { it.name }
        assertEquals(listOf("SdkSupportWakeSurface.kt", "SupportNoticesViewModel.kt", "SupportViewModel.kt"), reaching)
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
        assertTrue(surface.contains("runCatching { json?.let { SupportJson.notification(it) }?.let(onNotification) }"))
        assertFalse(Regex("""com\.bringyour\.sdk\.\w""").containsMatchIn(source("ui/support/SupportWakeHandler.kt")))
    }

    @Test
    fun theConversationIsReadOnlyWhileTheScreenShows() {
        val screen = source("ui/support/SupportConversationScreen.kt")
        val effect = between(screen, "LifecycleStartEffect(viewModel) {", "\n    }\n")
        assertTrue(effect.contains("viewModel.setVisible(true)"))
        assertTrue(effect.contains("onStopOrDispose { viewModel.setVisible(false) }"))
        // the badge reads a count, never the conversation, which a read marks read
        assertFalse(source("ui/support/SupportNoticesViewModel.kt").contains(".conversation("))
        assertTrue(source("ui/support/SupportNoticesViewModel.kt").contains("sidecar.support().unread()"))
    }

    @Test
    fun eachCallIsTheSdksOnAWorkerThread() {
        val viewModel = source("ui/support/SupportViewModel.kt")
        val adapter = viewModel.substring(viewModel.indexOf("private class SdkSupportController("))
        for (call in listOf(
            "read(answer) { SupportJson.conversation(sidecar.support().conversation(\"\")) }",
            "act(answer) { sidecar.openDisclosure(SUPPORT_DISCLOSURE_ID) }",
            "act(answer) { sidecar.ackDisclosure(SUPPORT_DISCLOSURE_ID) }",
            "SupportJson.send(sidecar.support().send(SupportJson.sendRequest(message)))",
            "act(answer) { sidecar.support().delete(entry) }",
            "read(answer) { SupportJson.erasure(sidecar.support().eraseRecord(entry)) }",
            "read(answer) { SupportJson.erasure(sidecar.support().eraseRecordProgress(erasureId)) }",
            "read(answer) { SupportJson.bundle(sidecar.support().logs(\"\")) }",
            "read(answer) { SupportJson.agents(sidecar.support().settings()) }",
            "act(answer) { sidecar.support().setSettings(SupportJson.agentsRequest(moved, on)) }",
            "read(answer) { SupportJson.automatic(sidecar.support().automaticReports()) }",
            "act(answer) { sidecar.support().setAutomaticReports(SupportJson.automaticRequest(on)) }",
        )) {
            assertTrue(call, adapter.contains(call))
        }
        // the notice is read in the app's language
        val notice = between(adapter, "override fun disclosure(", "override fun openDisclosure(")
        assertTrue(notice.indexOf("sidecar.setDisclosureLocale(languageTag())") < notice.indexOf("sidecar.disclosures()"))
        for (helper in listOf("override fun send(", "private fun <T> read(", "private fun act(")) {
            assertTrue(helper, between(adapter, helper, "\n    }\n").contains("worker.executeOrDrop {"))
        }
        // a listener of the sdk's never throws back across the binding
        assertTrue(adapter.contains("SidecarSupportListener { runCatching { listener.onUpdate() } },"))
        assertTrue(adapter.contains("SidecarDisclosuresListener { runCatching { listener.onDisclosuresChanged() } },"))
    }

    @Test
    fun theAcknowledgmentIsThePersonsButtonAlone() {
        // the one act that acknowledges is the model's, which the sheet's
        // button calls (SupportScreenModelTest holds when)
        val callers = supportFiles.filter { it.readText().contains(".ackDisclosure") }.map { it.name }
        assertEquals(listOf("SupportScreenModel.kt", "SupportViewModel.kt"), callers)
        val buttons = supportFiles.sumOf { Regex("""actions::acknowledge""").findAll(it.readText()).count() }
        assertEquals(1, buttons)
        val sheet = between(source("ui/support/SupportSheets.kt"), "private fun SupportNoticeSheet(", "\n}\n")
        // the text is there whole, above the button
        for (text in listOf("disclosure.summary", "lines = disclosure.exposedLines", "lines = disclosure.privateLines")) {
            assertTrue(text, sheet.indexOf(text) in 0 until sheet.indexOf("actions::acknowledge"))
        }
    }

    @Test
    fun theRecordIsErasedByItsOwnDialogsButtonAlone() {
        // Delete erases nothing of the person's own, and the card's button only asks
        val buttons = supportFiles.sumOf { Regex("""actions::confirmRecordErase""").findAll(it.readText()).count() }
        assertEquals(1, buttons)
        val dialog = between(source("ui/support/SupportSheets.kt"), "is SupportConfirm.EraseRecord ->", "\n        )\n")
        assertTrue(dialog.contains("TextButton(onClick = actions::confirmRecordErase)"))
        // what a Team keeps is said before the act
        assertTrue(dialog.indexOf("R.string.support_record_team") in 0 until dialog.indexOf("actions::confirmRecordErase"))
        assertTrue(source("ui/support/SupportRecordCards.kt").contains("onClick = { actions.requestRecordErase(card.entry) }"))
        assertTrue(source("ui/support/SupportConversationScreen.kt").contains("SupportRecordCards(cards = ui.records,"))
    }

    @Test
    fun theNoticesLineStandsAboveEveryFieldThePersonWritesIn() {
        val bar = source("ui/support/SupportComposerBar.kt")
        for (case in listOf("is SupportComposer.AsksFirst -> {", "is SupportComposer.Open -> {")) {
            val drawn = between(bar, case, "SupportField(")
            assertTrue(case, drawn.contains("SupportDisclosureLine(disclosure = composer.disclosure"))
        }
        val line = between(bar, "private fun SupportDisclosureLine(", "\n}\n")
        assertTrue(line.contains("disclosure.summary,"))
        // marked at a new version until the text is opened (§2.8)
        assertTrue(line.contains("if (disclosure.changed) {"))
        // the field is made in those two cases alone
        assertEquals(2, Regex("""\n\s+SupportField\(""").findAll(bar).count())
    }

    @Test
    fun theKeyboardTheModelAsksForIsKeptWhileTheFieldIsNotThereYet() {
        // the field is made as the composer opens, after the model asked: a
        // count kept in it would start at the new one and take no keyboard
        val bar = source("ui/support/SupportComposerBar.kt")
        val opening = between(bar, "internal fun SupportComposerBar(", "if (composer is SupportComposer.Hidden) {")
        assertTrue(opening.contains("var focusTaken by rememberSaveable { mutableIntStateOf(composerFocus) }"))
        assertTrue(bar.contains("takesFocus = composerFocus != focusTaken,"))
        assertFalse(between(bar, "private fun SupportTextField(", "\n}\n").contains("rememberSaveable"))
    }

    @Test
    fun repliesArePlainTextWithNothingInThemToPress() {
        for (file in supportFiles) {
            val text = file.readText()
            for (link in listOf("URLinkText", "LinkAnnotation", "fromHtml", "autoLink", "Linkify", "openUri", "AndroidView")) {
                assertFalse("${file.name} $link", text.contains(link))
            }
        }
        val bubble = between(source("ui/support/SupportConversationScreen.kt"), "private fun SupportBubble(", "\n}\n")
        assertTrue(bubble.contains("Text(\n            text,"))
    }

    @Test
    fun nothingOfAMessageIsLoggedOrSaved() {
        for (file in supportFiles) {
            val text = file.readText()
            val logs = Regex("""Log\.\w+\([^)]*""").findAll(text).map { it.value }.toList()
            if (file.name == "SupportReplyNotification.kt") {
                assertEquals(listOf("Log.i(TAG, \"[support]notification not posted: \${it.message}\""), logs)
            } else {
                assertEquals(file.name, listOf<String>(), logs)
            }
            for (store in listOf("SavedStateHandle", "getSharedPreferences", "openFileOutput", "println(")) {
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
            listOf("entry", "reply", "unread"),
            Regex("""val (\w+):""").findAll(between(source("ui/support/SupportJson.kt"), "internal data class SupportNotification(", "\n)\n"))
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
        assertTrue(source("ui/MainNavHost.kt")
            .contains("LinkLanding.SupportTab -> selectTopLevelRoute(TopLevelScaffoldRoutes.SUPPORT_CONVERSATION)"))
    }

    @Test
    fun theBadgeIsTheShellsSupportTabsAlone() {
        val host = source("ui/MainNavHost.kt")
        val badge = between(host, "badge = if (", "\n                                    },\n")
        assertTrue(badge.contains("screen == TopLevelScaffoldRoutes.SUPPORT_CONVERSATION && 0 < supportUnread"))
        assertTrue(badge.contains("SupportTabBadge(unread = supportUnread)"))
        assertTrue(host.contains("val supportUnread by supportNoticesViewModel.unread.collectAsState()"))
        // the count is read out in words
        assertTrue(source("ui/support/SupportTabBadge.kt").contains("R.plurals.support_unread"))
        // the form reaches support while its conversation is not open
        assertTrue(host.contains("SupportConversationScreen(openFeedback = openFeedbackSurvey)"))
    }

    @Test
    fun aScreenshotIsMadeAgainAndGoesUnderANameOfTheAppsOwn() {
        val images = source("ui/support/SupportImageFiles.kt")
        assertTrue(between(images, "private fun readOne(", "\n    }\n").contains("return encode(bitmap)"))
        assertTrue(images.contains("name = \"screenshot-\$number.\$extension\""))
        // nothing of the file itself: not its name, nor its own bytes
        for (own in listOf("DISPLAY_NAME", "lastPathSegment", "readBytes", "OpenableColumns", "ExifInterface")) {
            assertFalse(own, images.contains(own))
        }
        // chosen in the system's photo picker, which needs no permission
        val sheets = source("ui/support/SupportSheets.kt")
        assertTrue(sheets.contains("ActivityResultContracts.PickMultipleVisualMedia(settings.imageMaxCount)"))
        assertTrue(sheets.contains("ActivityResultContracts.PickVisualMedia.ImageOnly"))
    }

    @Test
    fun whatTheSdkCannotAttachYetIsARowWithNoControl() {
        val sheets = source("ui/support/SupportSheets.kt")
        val row = between(sheets, "// coming: no checkbox", "HorizontalDivider()")
        assertTrue(row.contains("R.string.support_attach_device_logs"))
        assertTrue(row.contains("R.string.coming_soon"))
        for (control in listOf("Checkbox", "toggleable", "onClick", "clickable", "enabled = false")) {
            assertFalse(control, row.substringAfter("so nothing looks like it should work").contains(control))
        }
    }
}
