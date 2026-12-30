package com.bringyour.network.ui.bot.files.document

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import com.bringyour.network.R
import com.bringyour.network.ui.bot.files.BotFileChange
import com.bringyour.network.ui.bot.files.BotFileConflict
import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A file that nothing here draws, its copy in another app, and two versions of it that can't stand side by side. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h1600dp")
class FileFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val file by lazy { StandingFile(compose, "sketch.blend") }
    private val facts = DocumentUi(Sdk.FileDocumentOther, Sdk.FileDocumentShowsFacts, byteCount = 3_000_000, canOpenElsewhere = true)

    @Test
    fun aFileThatNothingHereDrawsGoesToAnotherAppAndComesBack() {
        file.open()
        file.show(facts)
        file.button(R.string.file_doc_elsewhere).performClick()
        file.assertAsked("elsewhere")
        // no copy to hand over: this folder isn't the one for them
        file.show(facts.copy(elsewhereId = Sdk.FileElsewhereOut, elsewherePath = File(file.application.filesDir, "sketch.blend").path))
        compose.onNodeWithText(file.words(R.string.file_doc_elsewhere_none)).assertExists()
        file.button(R.string.file_doc_elsewhere).assertDoesNotExist()
        file.button(R.string.file_doc_bring_back).performClick()
        file.assertAsked("bring back")
        file.show(facts.copy(elsewhereId = Sdk.FileElsewhereBack))
        compose.onNodeWithText(file.words(R.string.file_doc_elsewhere_back)).assertExists()
        file.button(R.string.save).performClick()
        file.assertAsked("save")
    }

    /** It has no way back: no line stands for it, but that no app opens it is said. */
    @Test
    fun aFileThatCanOnlyBeReadIsHandedOverWithoutAWayBack() {
        file.open()
        val signed = facts.copy(readOnlyId = "signed")
        file.show(signed)
        file.button(R.string.file_doc_elsewhere).performClick()
        file.assertAsked("elsewhere")
        file.show(signed.copy(elsewherePath = File(file.application.filesDir, "sketch.blend").path))
        compose.onNodeWithText(file.words(R.string.file_doc_elsewhere_none)).assertExists()
        file.button(R.string.file_doc_bring_back).assertDoesNotExist()
        file.button(R.string.file_doc_elsewhere).assertExists()
    }

    /** Another app gets this one copy, to read and to write, and nothing beside its folder. */
    @Test
    fun onlyThePrivateCopyIsHandedOver() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        // started with the app, as on a phone: it knows the folders of this test's app, not those of the test before
        // the manifest's entry: it grants the uri permissions that FileProvider insists on
        val provider = activity.packageManager.resolveContentProvider(activity.packageName + ".fileprovider", 0)
        Robolectric.buildContentProvider(FileProvider::class.java).create(provider)
        val folder = File(elsewhereFolder(activity), "1").apply { mkdirs() }
        val copy = File(folder, "plan.docx").apply { writeText("x") }
        assertTrue(openElsewhere(activity, copy.path, "application/vnd.example", comesBack = true))
        val open = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_EDIT, open.action)
        assertEquals("application/vnd.example", open.type)
        assertEquals("content", open.data?.scheme)
        assertEquals("plan.docx", open.data?.lastPathSegment)
        assertEquals(open.data, open.clipData?.getItemAt(0)?.uri)
        val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        assertEquals(both, open.flags and (both or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION))

        val beside = File(activity.cacheDir, "secret.txt").apply { writeText("x") }
        assertFalse(openElsewhere(activity, beside.path, "text/plain", comesBack = true))
        assertFalse(openElsewhere(activity, File(folder, "../../secret.txt").path, "text/plain", comesBack = true))
        assertNull(shadowOf(activity).nextStartedActivity)

        // one that can't come back is shown, and nobody writes in it
        assertTrue(openElsewhere(activity, copy.path, "application/vnd.example", comesBack = false))
        val shown = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, shown.action)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, shown.flags and both)
    }

    @Test
    fun twoVersionsOfABinaryFileAreChosenBetween() {
        file.open()
        file.show(facts) { it.copy(conflict = BotFileConflict(BotFileChange(writer = "Marta"), changes = emptyList(), canResolve = false)) }
        file.button(R.string.bot_file_resolve).assertDoesNotExist()
        compose.onNodeWithText(file.words(R.string.bot_file_unseen)).assertDoesNotExist()
        file.button(R.string.bot_file_take).performClick()
        file.assertAsked("save theirs")
    }
}
