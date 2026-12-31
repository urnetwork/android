package com.bringyour.network.ui.account

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Reset extenders action of the Extenders section (EXTENDER.md E7), read
 * from the sources: the row opens a confirmation, only the confirmation's
 * warning button resets, the reset goes through the view model to the sdk
 * controller, and the strings it shows are in the catalogs; and what the
 * section offers while a change of the extenders runs. The compose tree
 * itself needs a device to run, which these JVM tests do not have; the form's
 * behavior is ExtenderFormModelTest's, and the changes' ExtenderChangesTest's.
 */
class ResetExtendersWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        private const val ACCOUNT_DIR = "src/main/java/com/bringyour/network/ui/account"

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }

        private fun stringValue(locale: String, name: String): String? {
            val dir = if (locale == "en") "values" else "values-$locale"
            val xml = moduleFile("src/main/res/$dir/strings.xml").readText()
            return Regex("<string name=\"$name\">(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
                .find(xml)?.groupValues?.get(1)
        }
    }

    @Test
    fun theRowAsksBeforeTheResetRuns() {
        val screen = moduleFile("$ACCOUNT_DIR/ExtendersScreen.kt").readText()
        // the row only opens the confirmation, and only while a device is
        // there to reset through
        val rowCall = between(screen, "text = stringResource(id = R.string.reset_extenders),", "HorizontalDivider()")
        assertTrue(rowCall.contains("onClick = { showResetDialog = true },"))
        assertTrue(rowCall.contains("enabled = viewModel.editable && "))
        assertTrue(!rowCall.contains("viewModel.resetExtenders"))

        // the confirmation says what goes and resets from its warning button
        val dialog = between(screen, "private fun ResetExtendersDialog(", "\n}\n")
        assertTrue(dialog.contains("R.string.reset_extenders_confirm"))
        val confirm = between(dialog, "onClick = onConfirm,", "}")
        assertTrue(confirm.contains("style = ButtonStyle.DESTRUCTIVE,"))
        assertTrue(dialog.contains("R.string.cancel"))

        // confirmed: the view model resets, and once a reset has run the form
        // shows what is left and the user is told
        val confirmed = between(screen, "onConfirm = {", "\n        )\n")
        assertTrue(confirmed.contains("showResetDialog = false"))
        val resetCall = confirmed.indexOf("viewModel.resetExtenders { reset ->")
        assertTrue(0 <= resetCall)
        val filled = between(confirmed, "if (reset) {", "\n                    }\n")
        assertTrue(filled.contains("viewModel.settings?.let(fillSettings)"))
        val toast = confirmed.indexOf("tell(reset, R.string.extenders_reset_done)")
        assertTrue(resetCall < toast)
        assertTrue(confirmed.indexOf("viewModel.settings?.let(fillSettings)") in resetCall..toast)
        assertTrue(confirmed.indexOf("fillPrivateExtender(viewModel.privateExtender)") in resetCall..toast)
    }

    @Test
    fun whileAChangeRunsItsButtonIsBusyAndNoOtherIsOffered() {
        val screen = moduleFile("$ACCOUNT_DIR/ExtendersScreen.kt").readText()
        assertTrue(screen.contains("val changeOffered = changing == null && !controlDohViewModel.saving"))
        val row = between(screen, "private fun ExtenderActionRow(", "\n}\n")
        assertTrue(row.contains("enabled = enabled && !processing"))
        assertTrue(between(row, "if (processing) {", "} else {").contains("KitSpinner("))

        val saveSettings = between(screen, "viewModel.saveSettings(", "Text(stringResource(id = R.string.save)")
        assertTrue(saveSettings.contains("tell(saved, R.string.extender_settings_saved)"))
        assertTrue(saveSettings.contains("enabled = viewModel.editable && changeOffered,"))
        assertTrue(saveSettings.contains("isProcessing = changing == ExtenderChange.SETTINGS,"))

        val savePrivateExtender = between(screen, "viewModel.savePrivateExtender(", "Text(stringResource(id = R.string.save)")
        assertTrue(savePrivateExtender.contains("tell(saved, R.string.extender_settings_saved)"))
        assertTrue(savePrivateExtender.contains("enabled = changeOffered,"))
        assertTrue(savePrivateExtender.contains("isProcessing = changing == ExtenderChange.PRIVATE_EXTENDER,"))

        val importRow = between(screen, "text = stringResource(id = R.string.import_extenders),", "HorizontalDivider()")
        assertTrue(importRow.contains("enabled = changeOffered,"))
        assertTrue(importRow.contains("processing = changing == ExtenderChange.IMPORT,"))

        val resetRow = between(screen, "text = stringResource(id = R.string.reset_extenders),", "HorizontalDivider()")
        assertTrue(resetRow.contains("enabled = viewModel.editable && changeOffered,"))
        assertTrue(resetRow.contains("processing = changing == ExtenderChange.RESET,"))

        val doh = between(screen, "ControlDohSettingsBlock(", "\n            )\n")
        assertTrue(doh.contains("&& changing == null,"))
    }

    @Test
    fun anImportIsBusyAndTellsItsOutcomeAlsoAfterItsScreen() {
        val screen = moduleFile("$ACCOUNT_DIR/ImportExtendersScreen.kt").readText()
        assertTrue(screen.contains("val changeOffered = changing == null"))
        assertTrue(screen.contains("onDispose { gone.set(true) }"))
        val runImport = between(screen, "viewModel.importShare(payload, withSettings) { result ->", "\n    }\n")
        assertTrue(runImport.contains("result == null -> context.getString(R.string.something_went_wrong)"))
        assertTrue(between(runImport, "if (gone.get()) {", "} else {").contains("Toast.makeText(context.applicationContext, outcome,"))
        assertTrue(screen.contains("isProcessing = changing == ExtenderChange.IMPORT,"))
        // the three sources and the import itself; the switch keeps its look and takes no press
        assertEquals(4, Regex("enabled = changeOffered,").findAll(screen).count())
        assertTrue(screen.contains("busy = !changeOffered,"))
    }

    @Test
    fun theStringsAreLocalized() {
        for (name in listOf("reset_extenders", "reset_extenders_confirm", "extenders_reset_done")) {
            for (locale in listOf("en", "ar", "de", "es", "ru", "zh")) {
                assertNotNull("$name is missing in $locale", stringValue(locale, name))
            }
        }
        assertTrue(stringValue("en", "reset_extenders_confirm")!!.contains("removes the extenders you added"))
    }
}
