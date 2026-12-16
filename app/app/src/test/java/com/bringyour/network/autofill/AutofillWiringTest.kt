package com.bringyour.network.autofill

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fill as wired into the app, read from the sources a JVM test cannot
 * run: the manifest's service and activity, that the service is off unless
 * the gate opens it, that a request is checked before anything is offered
 * and again in the activity, that only the activity's view model reaches the
 * sdk, that a native app's site is fetched on a thread of its own, that the
 * sheet's loading slot stands still under reduced motion, and that nothing
 * of a form or a login is logged.
 */
class AutofillWiringTest {
    companion object {
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.exists() }
            assertNotNull("$path not found", file)
            return file!!
        }

        private const val SOURCE_DIR = "src/main/java/com/bringyour/network"

        private fun source(path: String) = moduleFile("$SOURCE_DIR/$path").readText()

        private val autofillFiles: List<File>
            get() = moduleFile("$SOURCE_DIR/autofill").listFiles()!!.filter { it.extension == "kt" }.sortedBy { it.name }

        private fun between(text: String, start: String, end: String): String {
            val from = text.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = text.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return text.substring(from, to)
        }
    }

    @Test
    fun theServiceIsDeclaredOffBoundOnlyByTheSystemAndTheActivityIsPrivate() {
        val manifest = moduleFile("src/main/AndroidManifest.xml").readText()
        val service = between(manifest, "android:name=\".autofill.BurnerAutofillService\"", "</service>")
        assertTrue(service.contains("android:enabled=\"false\""))
        assertTrue(service.contains("android:permission=\"android.permission.BIND_AUTOFILL_SERVICE\""))
        assertTrue(service.contains("<action android:name=\"android.service.autofill.AutofillService\" />"))
        assertTrue(service.contains("android:resource=\"@xml/autofill_service\""))
        val activity = between(manifest, "android:name=\".autofill.BurnerAutofillActivity\"", "/>")
        assertTrue(activity.contains("android:exported=\"false\""))
        assertTrue(moduleFile("src/main/res/xml/autofill_service.xml").readText().contains("<autofill-service"))
    }

    @Test
    fun theGateSwitchesTheServiceAndTheApplicationStartsTheSwitch() {
        val switch = source("autofill/AutofillServiceSwitch.kt")
        assertTrue(switch.contains("gate.open.collect { open -> setEnabled(open) }"))
        assertTrue(switch.contains("COMPONENT_ENABLED_STATE_DEFAULT"))
        val application = source("MainApplication.kt")
        assertTrue(application.indexOf("sidecarSearchHost.start()") < application.indexOf("autofillServiceSwitch.start()"))
    }

    @Test
    fun aRequestIsCheckedBeforeAnythingIsOfferedAndAgainInTheActivity() {
        val service = source("autofill/BurnerAutofillService.kt")
        val respond = between(service, "private fun respond(", "\n    }\n")
        val gate = respond.indexOf("if (!gate.open.value)")
        val check = respond.indexOf("checkAutofillSite(")
        val offer = respond.indexOf("Dataset.Builder(")
        assertTrue(0 <= gate && gate < check && check < offer)
        // a verified site and a native app the platform describes are offered the entry; nothing else is
        assertTrue(respond.contains("if (check is AutofillSiteCheck.Refused)"))
        // the offer carries no value: only its authentication fills
        assertTrue(respond.contains("setValue(field.id, null)"))
        assertTrue(respond.contains("setAuthentication(pending.intentSender)"))
        assertFalse(service.contains("SaveInfo.Builder"))

        val activity = source("autofill/BurnerAutofillActivity.kt")
        val create = between(activity, "override fun onCreate(", "\n    }\n")
        assertTrue(create.indexOf("checkAutofillSite(") < create.indexOf("viewModel.start("))
        assertTrue(create.contains("setResult(RESULT_CANCELED)"))
        val refused = between(create, "is AutofillSiteCheck.Refused -> {", "}")
        assertTrue(refused.contains("finish()") && refused.contains("return"))
    }

    @Test
    fun aNativeAppsSiteIsFetchedOnAThreadOfItsOwnAndOnlyByTheFetcher() {
        val viewModel = source("autofill/AutofillFillViewModel.kt")
        assertTrue(viewModel.contains("Executors.newSingleThreadExecutor { Thread(it, \"burner-autofill-links\") }"))
        assertTrue(viewModel.contains("AutofillAppLinksFetcher(settings, runFetch = { block -> fetcher.executeOrDrop(block) })"))
        assertTrue(viewModel.contains("fetcher.shutdown()"))
        // the one place the fill opens a connection
        val opening = autofillFiles.filter { Regex("""openConnection\(|HttpURLConnection|java\.net\.Socket""").containsMatchIn(it.readText()) }
        assertEquals(listOf("AutofillAppLinks.kt"), opening.map { it.name })
    }

    @Test
    fun theSheetsLoadingSlotStandsStillUnderReducedMotion() {
        val screen = source("autofill/AutofillFillScreen.kt")
        val progress = between(screen, "private fun AutofillProgress(", "\n}\n")
        val reduced = progress.indexOf("if (rememberReducedMotion())")
        val spinner = progress.indexOf("CircularProgressIndicator(")
        assertTrue(0 <= reduced && reduced < spinner)
        assertTrue(progress.contains("progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate"))
        // the sheet has no other spinner
        assertEquals(1, Regex("""CircularProgressIndicator\(""").findAll(screen).count())
    }

    @Test
    fun onlyTheViewModelReachesTheSdkAndNothingIsLogged() {
        val reaching = autofillFiles
            .filter { Regex("""com\.bringyour\.sdk\.\w""").containsMatchIn(it.readText()) }
            .map { it.name }
        assertEquals(listOf("AutofillFillViewModel.kt"), reaching)
        val logs = autofillFiles.flatMap { file ->
            Regex("""Log\.\w\([^\n]*""").findAll(file.readText()).map { file.name to it.value }.toList()
        }
        assertEquals(2, logs.size)
        assertTrue(logs.all { (_, line) -> line.contains("javaClass.simpleName") })
    }
}
