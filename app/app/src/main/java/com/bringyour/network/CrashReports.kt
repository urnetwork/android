package com.bringyour.network

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import com.bringyour.sdk.CrashReportFacts
import com.bringyour.sdk.CrashReportStore
import com.bringyour.sdk.NetworkSpace
import com.bringyour.sdk.Sdk
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/*
 * After a crash, the next start asks whether to send its report (owner,
 * 2026-12-25: "Yes, add it to all three"), with the Apple apps' question and
 * rules. The sdk decides all of it (crash_files.go, crash_reports.go,
 * crash_report_view_controller.go):
 *
 *   - its CrashReportStore reads the crashes the app and the system left on
 *     the device, keeps of each only what is compiled into the app (the kind of
 *     error, function names, files and lines), and remembers which it asked
 *     about. A crash from before the app had the question is not asked about,
 *     and neither is an end that is no crash: the user or the system stopping
 *     the app, an update, low memory, a shutdown.
 *   - its CrashReportViewController says when the dialog shows: a crash waits,
 *     and the api has a session to send it with. Send sends what the dialog
 *     asked about, and Don't send deletes it; either way it is never asked
 *     about again.
 *
 * The app hands the store the files (openCrashReportStore) and the system's
 * native crashes (addNativeCrashes) at each start, and draws the dialog on the
 * main screen (ui/CrashReportDialog.kt) from CrashReportPrompt. Nothing leaves
 * the device before the user taps Send.
 */

private const val TAG = "CrashReports"
private const val CRASH_REPORTS_DIR = "crash-reports"

/**
 * Opens the store of the app's crash reports and hands it the crash files of
 * [logDir], the app's log directory: before the sdk's logs are pointed there,
 * which empties a large crash file. Null when it could not be opened: the app
 * then asks about nothing. The reports stay on this device until the user
 * answers Send, so they are kept out of its backups. Any thread; it reads
 * files.
 */
fun openCrashReportStore(context: Context, logDir: File): CrashReportStore? = runCatching {
    val dir = File(context.noBackupFilesDir, CRASH_REPORTS_DIR)
    val store = Sdk.newCrashReportStore(dir.absolutePath, Sdk.EventPlatformAndroid)
    val facts = CrashReportFacts()
    facts.appVersion = BuildConfig.VERSION_NAME
    facts.appBuild = BuildConfig.VERSION_CODE.toString()
    facts.osVersion = "Android ${Build.VERSION.RELEASE}"
    facts.deviceType = Build.MODEL
    store.takeCrashFiles(logDir.absolutePath, facts)
    store
}.onFailure {
    // the kind only: a message can quote what it read
    Log.e(TAG, "the crash reports did not open: ${it.javaClass.simpleName}")
}.getOrNull()

/**
 * Hands the store the native crashes the system recorded (Android 11+), after
 * [openCrashReportStore] took the files. The store leaves out those it had.
 */
fun CrashReportStore.addNativeCrashes(context: Context, activityManager: ActivityManager?) {
    runCatching {
        for (crash in nativeCrashes(processExitRecords(context, activityManager), context.packageName)) {
            addNativeCrash(crash.timestampMillis, crash.status.toLong())
        }
    }
}

// ApplicationExitInfo.REASON_CRASH_NATIVE, whose status is the signal
private const val PROCESS_EXIT_REASON_CRASH_NATIVE = 5

/**
 * The records of the app's own process that ended in a native crash, the
 * oldest first, as the store takes them.
 */
internal fun nativeCrashes(records: List<ProcessExitRecord>, processName: String): List<ProcessExitRecord> =
    records
        .filter { it.reason == PROCESS_EXIT_REASON_CRASH_NATIVE && it.processName == processName }
        .sortedBy { it.timestampMillis }

/** The sdk's crash report controller, as [CrashReportPrompt] uses it. */
interface CrashReportControls {
    /** Reads the store and starts the reports; each change of [showPrompt] is told. */
    fun start()
    fun showPrompt(): Boolean
    fun send()
    fun dontSend()
    fun close()
}

/**
 * The crash report dialog of the app's run. Once the main screen showed, the
 * api of the app's network space has a controller open ([openControls], which
 * calls `changed` on any thread at each change); another space closes it and
 * opens its own. [post] runs a change on the main thread, where everything
 * here runs. A change reads the controller's newest state, so one that comes
 * late never brings back an old one, and one of a closed controller does
 * nothing.
 */
class CrashReportPrompt<Space : Any>(
    private val post: (() -> Unit) -> Unit,
    private val openControls: (space: Space, changed: () -> Unit) -> CrashReportControls?,
) {
    private val _showPrompt = MutableStateFlow(false)

    /** Whether the main screen shows the dialog. */
    val showPrompt: StateFlow<Boolean> = _showPrompt

    private var screenShown = false
    private var space: Space? = null
    private var controls: CrashReportControls? = null

    /** The main screen shows. */
    fun screenShown() {
        if (!screenShown) {
            screenShown = true
            openOnSpace()
        }
    }

    /** The app's network space is [space] now. */
    fun networkSpaceChanged(space: Space?) {
        controls?.close()
        controls = null
        _showPrompt.value = false
        this.space = space
        openOnSpace()
    }

    /** The dialog's Send. */
    fun send() {
        controls?.send()
        update()
    }

    /** The dialog's Don't send, and closing it any other way. */
    fun dontSend() {
        controls?.dontSend()
        update()
    }

    private fun openOnSpace() {
        val space = space
        if (!screenShown || space == null || controls != null) {
            return
        }
        var opened: CrashReportControls? = null
        opened = openControls(space) {
            post {
                if (opened != null && controls === opened) {
                    update()
                }
            }
        }
        controls = opened
        opened?.start()
        update()
    }

    private fun update() {
        _showPrompt.value = controls?.showPrompt() ?: false
    }
}

/** The sdk's controller on [networkSpace]'s api for [store]'s reports, or null without one. */
fun openCrashReportControls(
    store: CrashReportStore?,
    networkSpace: NetworkSpace,
    changed: () -> Unit,
): CrashReportControls? {
    val controller = networkSpace.api?.openCrashReportViewController(store ?: return null) ?: return null
    val sub = controller.addCrashReportListener { changed() }
    return object : CrashReportControls {
        override fun start() = controller.start()
        override fun showPrompt(): Boolean = controller.snapshot?.showPrompt ?: false
        override fun send() = controller.send()
        override fun dontSend() = controller.dontSend()
        override fun close() {
            sub?.close()
            controller.close()
        }
    }
}
