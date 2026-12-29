package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * After a crash the next start asks whether to send its report
 * (CrashReports.kt): the app had no such question, and its crashes reached us
 * only when a person sent feedback with logs. What is asked about, and once
 * only, is the sdk's (crash_files_test.go); these hold the app to its part:
 * which of the system's records it hands over, when it opens and closes the
 * sdk's controller, and that nothing but Send sends.
 */
class CrashReportsTest {

    private fun record(timestampMillis: Long, reason: Int, status: Int = 11, processName: String = "com.bringyour.network") =
        ProcessExitRecord(
            timestampMillis = timestampMillis,
            processName = processName,
            reason = reason,
            status = status,
            importance = 100,
            pssKb = 1,
            rssKb = 1,
            description = null,
        )

    // the system keeps the newest first; no other end is a native crash: not
    // the user or the system stopping the app, low memory, an ANR or an
    // update, nor a Java crash, which the app's own recorder has
    @Test
    fun onlyTheAppsNativeCrashesAreHandedOverOldestFirst() {
        val others = (0..16).filter { it != 5 }.map { record(5_000L + it, it) }
        val records = listOf(record(3_000, 5), record(2_000, 5, processName = "com.example.renderer"), record(1_000, 5, status = 6)) + others

        val crashes = nativeCrashes(records, "com.bringyour.network")

        assertEquals(listOf(1_000L to 6, 3_000L to 11), crashes.map { it.timestampMillis to it.status })
    }

    private class FakeControls(val space: String, val changed: () -> Unit) : CrashReportControls {
        val calls = mutableListOf<String>()
        var waits = false
        override fun start() { calls += "start" }
        override fun showPrompt(): Boolean = waits
        override fun send() { calls += "send"; waits = false }
        override fun dontSend() { calls += "dontSend"; waits = false }
        override fun close() { calls += "close" }
    }

    private class Fixture {
        val opened = mutableListOf<FakeControls>()
        val posted = mutableListOf<() -> Unit>()
        val prompt = CrashReportPrompt<String>(
            post = { posted += it },
            openControls = { space, changed -> FakeControls(space, changed).also { opened += it } },
        )

        fun report(controls: FakeControls) {
            controls.waits = true
            controls.changed()
        }

        fun runPosted() {
            val work = posted.toList()
            posted.clear()
            work.forEach { it() }
        }
    }

    @Test
    fun theQuestionWaitsForTheMainScreenAndTheSdk() {
        val fixture = Fixture()
        fixture.prompt.networkSpaceChanged("main")
        assertTrue(fixture.opened.isEmpty())

        fixture.prompt.screenShown()
        fixture.prompt.screenShown()
        val controls = fixture.opened.single()
        assertEquals("main", controls.space)
        assertEquals(listOf("start"), controls.calls)
        assertFalse(fixture.prompt.showPrompt.value)

        // the sdk reports on a thread of its own
        fixture.report(controls)
        assertFalse(fixture.prompt.showPrompt.value)
        fixture.runPosted()
        assertTrue(fixture.prompt.showPrompt.value)
        assertEquals(listOf("start"), controls.calls)
    }

    @Test
    fun eachAnswerIsTheSdksAndTakesTheQuestionAway() {
        for (answer in listOf("send", "dontSend")) {
            val fixture = Fixture()
            fixture.prompt.networkSpaceChanged("main")
            fixture.prompt.screenShown()
            val controls = fixture.opened.single()
            fixture.report(controls)
            fixture.runPosted()

            if (answer == "send") fixture.prompt.send() else fixture.prompt.dontSend()

            assertEquals(listOf("start", answer), controls.calls)
            assertFalse(fixture.prompt.showPrompt.value)
        }
    }

    @Test
    fun anotherNetworkSpaceClosesTheControllerAndItsQuestion() {
        val fixture = Fixture()
        fixture.prompt.networkSpaceChanged("main")
        fixture.prompt.screenShown()
        val first = fixture.opened.single()
        fixture.report(first)

        fixture.prompt.networkSpaceChanged("other")
        // the first one's report, posted before it closed
        fixture.runPosted()

        assertEquals(listOf("start", "close"), first.calls)
        assertEquals("other", fixture.opened[1].space)
        assertFalse(fixture.prompt.showPrompt.value)

        fixture.prompt.networkSpaceChanged(null)
        assertEquals(2, fixture.opened.size)
        assertEquals(listOf("start", "close"), fixture.opened[1].calls)
        fixture.prompt.send()
        assertFalse(fixture.prompt.showPrompt.value)
    }

    // gradle runs unit tests with the module directory as the working
    // directory; the other candidates cover runners that start a level up
    private fun source(path: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/" + path) }
            .firstOrNull { it.isFile }
        assertNotNull("$path not found", file)
        return file!!.readText()
    }

    // pointing the logs at the directory empties a large crash file, and the
    // store tells the abort of a Go crash from another native crash only after
    // it took the files
    @Test
    fun theCrashFilesAreTakenBeforeTheLogsAndTheNativeCrashesAfter() {
        val application = source("MainApplication.kt")
        val steps = listOf(
            "migrateLegacyLogFiles(applicationContext.filesDir, processLogDir)",
            "val crashReports = openCrashReportStore(applicationContext, processLogDir)",
            "Sdk.setLogDirForProcess(logRoot.absolutePath, APP_LOG_PROCESS_NAME)",
            "crashReports?.addNativeCrashes(applicationContext, activityManager)",
        ).map { application.indexOf(it) }
        assertTrue("$steps", steps.all { 0 <= it })
        assertEquals(steps.sorted(), steps)
        assertTrue(application.contains("crashReportPrompt.networkSpaceChanged(networkSpace)"))
    }

    @Test
    fun closingTheDialogWithoutAButtonSendsNothing() {
        val dialog = source("ui/CrashReportDialog.kt")
        assertTrue(dialog.contains("onDismissRequest = { prompt.dontSend() },"))
        assertEquals(1, Regex(Regex.escape("prompt.send()")).findAll(dialog).count())
        assertTrue(source("ui/MainNavHost.kt").contains("    CrashReportDialog()\n"))
        // the reports stay out of the device's backups
        assertTrue(source("CrashReports.kt").contains("File(context.noBackupFilesDir, CRASH_REPORTS_DIR)"))
    }
}
