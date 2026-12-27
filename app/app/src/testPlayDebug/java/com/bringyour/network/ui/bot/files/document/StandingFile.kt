package com.bringyour.network.ui.bot.files.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.bot.files.BotFile
import com.bringyour.network.ui.bot.files.BotFileActions
import com.bringyour.network.ui.bot.files.BotFileChange
import com.bringyour.network.ui.bot.files.BotFileFrame
import com.bringyour.network.ui.bot.files.BotFileRefusal
import com.bringyour.network.ui.bot.files.BotFileShown
import com.bringyour.network.ui.bot.files.BotFileText
import com.bringyour.network.ui.bot.files.BotFileUi
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.theme.URNetworkTheme
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals

/** What a file holds, as the test has it. */
internal class StandingReads(private val acts: () -> Long) : DocumentReads {
    var rows = emptyList<PageRow>()
    var cells = emptyList<GridCell>()

    /** The file itself; [waits] for one that never comes. */
    var content: ByteArray? = null
    var waits = false
    val copied = mutableListOf<GridPlace>()
    val pictures = mutableListOf<String>()

    override suspend fun rows(from: Int, count: Int, held: Map<Long, PageRow>) = DocumentRead(acts(), rows.drop(from).take(count))

    override suspend fun cells(places: List<GridPlace>) = DocumentRead(
        acts(),
        places.flatMap { place ->
            (place.row until place.row + place.rowCount).map { row ->
                GridRow(row, cells = cells.filter { it.row == row && it.column in place.column until place.column + place.columnCount })
            }
        },
    )

    override suspend fun picture(key: String): ByteArray? {
        pictures += key
        return null
    }

    override suspend fun file(): ByteArray? = if (waits) awaitCancellation() else content

    override suspend fun copyCells(place: GridPlace): String {
        copied += place
        return "copied"
    }

    val copiedRows = mutableListOf<Pair<PageSpot, PageSpot>>()

    override suspend fun copyRows(from: PageSpot, to: PageSpot): String {
        copiedRows += from to to
        return "copied rows"
    }
}

/** The whole file screen over a document that stands as the test puts it: nothing but [show] changes it. */
internal class StandingFile(private val compose: ComposeContentTestRule, name: String) {
    val application: Application = ApplicationProvider.getApplicationContext()
    val asked = AskedDocument()
    val reads = StandingReads { asked.sent }
    private lateinit var view: View
    private var shown by mutableStateOf(BotFileShown())
    private val still = BotFileUi(
        closed = false, path = name, file = BotFile(name, readOnly = "", stateId = "opened", change = BotFileChange(), editByteCount = 0),
        editable = true, canSave = true, canUndo = true, canRedo = true, canExport = true, canSearch = true,
    )

    private val actions = object : BotFileActions {
        override fun history(forward: Boolean) = asked.also(if (forward) "redo" else "undo")
        override fun find(words: String, next: Boolean) = asked.also("find $words $next")
        override fun save(choice: String) = asked.also("save $choice".trim())
        override fun export(share: Boolean) = asked.also("export $share")
        override fun back(discard: Boolean) = asked.also("back $discard")
    }

    fun open() = compose.setContent {
        view = LocalView.current
        CompositionLocalProvider(LocalWindowLayout provides rememberWindowLayout()) {
            URNetworkTheme { BotFileFrame(shown, actions, documentActions = asked, reads = reads) }
        }
    }

    /** The file as it stands after all that was asked so far. */
    fun show(document: DocumentUi, refusal: BotFileRefusal? = null, text: String? = null, file: (BotFileUi) -> BotFileUi = { it }) {
        compose.runOnUiThread {
            val version = shown.ui.version + 1
            shown = BotFileShown(
                file(still.copy(version = version, document = document.copy(revision = version))),
                text?.let { BotFileText(1, it, 0) },
                asked.sent,
                refusal,
            )
        }
        compose.waitForIdle()
    }

    /** All that was asked since the last look. */
    fun assertAsked(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), asked.take()) }

    fun words(@StringRes id: Int, vararg values: Any): String = application.getString(id, *values)

    fun button(@StringRes id: Int, vararg values: Any) = compose.onNode(hasText(words(id, *values)) and hasClickAction())

    /** A tool that is a sign with a name. */
    fun tool(@StringRes id: Int) = compose.onNode(hasContentDescription(words(id)) and hasClickAction())

    /** The window as it is drawn. */
    fun drawn(): Bitmap = compose.runOnIdle { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
}

/** What a screen reader does to begin in a text: the cursor stands at its end. */
internal fun SemanticsNodeInteraction.begin() = performSemanticsAction(SemanticsActions.OnClick)

internal fun png(width: Int, height: Int, paint: (Canvas) -> Unit = {}): ByteArray {
    val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    paint(Canvas(picture))
    return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}
