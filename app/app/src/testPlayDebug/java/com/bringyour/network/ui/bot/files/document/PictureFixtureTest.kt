package com.bringyour.network.ui.bot.files.document

import android.app.Application
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A picture: what is drawn lies where the finger was, in the picture's own pixels, and what the sdk has is drawn there again. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h914dp-xhdpi")
class PictureFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val file by lazy { StandingFile(compose, "garden.png") }
    private val picture = PictureUi(200, 100, colors = listOf("#E02020", "#2060E0"), widths = listOf(4, 10, 20))

    // white, and black in its left half
    private val content by lazy {
        png(200, 100) {
            it.drawColor(Color.WHITE)
            it.drawRect(0f, 0f, 100f, 100f, Paint().apply { color = Color.BLACK })
        }
    }

    @Before
    fun open() {
        file.reads.content = content
        file.open()
    }

    private val canvas
        get() = hasContentDescription(file.words(R.string.file_doc_row_picture)) and SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo)

    // the picture is read and decoded beside the test's own clock
    @OptIn(ExperimentalTestApi::class)
    private fun show(picture: PictureUi = this.picture) {
        file.show(DocumentUi(Sdk.FileDocumentPicture, Sdk.FileDocumentShowsPicture, picture = picture))
        if (!picture.needsOpening) compose.waitUntilExactlyOneExists(canvas, timeoutMillis = 10_000)
    }

    private fun assertAsked(vararg expected: String) = file.assertAsked(*expected)
    private fun take(tool: Int) = file.tool(tool).performScrollTo().performClick()

    /** Where a pixel of the picture lies on the canvas: it is in the middle, as large as fits. */
    private fun at(x: Float, y: Float, width: Int = 200, height: Int = 100): Offset {
        val room = compose.onNode(canvas).fetchSemanticsNode().size
        val scale = minOf(room.width.toFloat() / width, room.height.toFloat() / height)
        return Offset((room.width - width * scale) / 2 + x * scale, (room.height - height * scale) / 2 + y * scale)
    }

    private fun draw(points: List<Offset>) = compose.onNode(canvas).performTouchInput {
        down(points.first())
        points.drop(1).forEach { moveTo(it) }
        up()
    }

    private fun colorAt(x: Float, y: Float, width: Int = 200, height: Int = 100): Int {
        val place = compose.onNode(canvas).fetchSemanticsNode().positionInRoot + at(x, y, width, height)
        return file.drawn().getPixel(place.x.toInt(), place.y.toInt())
    }

    @Test
    fun aBoxAndALineAreInThePicturesPixels() {
        show()
        // without a tool a finger only moves the picture
        draw(listOf(at(20f, 10f), at(120f, 60f)))
        assertAsked()
        take(R.string.file_doc_box)
        draw(listOf(at(20f, 10f), at(70f, 40f), at(120f, 60f)))
        assertAsked("mark box #E02020 4 20,10 120,60")
        // a tap is no box
        draw(listOf(at(50f, 50f)))
        assertAsked()
        take(R.string.file_doc_pen)
        file.tool(R.string.file_doc_color_blue).performClick()
        file.tool(R.string.file_doc_width_wide).performClick()
        draw(listOf(at(20f, 10f), at(70f, 40f), at(120f, 60f)))
        assertAsked("mark pen #2060E0 20 20,10 70,40 120,60")
    }

    @Test
    fun aSecondFingerMovesAndDrawsNothing() {
        show()
        take(R.string.file_doc_pen)
        compose.onNode(canvas).performTouchInput {
            down(0, at(20f, 10f))
            moveTo(0, at(40f, 20f))
            down(1, at(120f, 60f))
            moveTo(0, at(30f, 20f))
            moveTo(1, at(150f, 80f))
            up(0)
            up(1)
        }
        assertAsked()
    }

    @Test
    fun whatIsMarkedIsDrawnAtItsPixels() {
        show(picture.copy(marks = listOf(PictureMark(Sdk.FilePictureBox, "#E02020", 10, listOf(120, 20, 180, 80)))))
        assertEquals(Color.BLACK, colorAt(50f, 50f))
        assertEquals(Color.WHITE, colorAt(150f, 50f))
        val red = Color.rgb(0xE0, 0x20, 0x20)
        assertEquals(red, colorAt(120f, 50f))
        assertEquals(red, colorAt(150f, 80f))
    }

    /** Turned to the right its left side is on top; cut, its first pixel is another one. */
    @Test
    fun aTurnedAndCutPictureIsDrawnAsTheSdkSays() {
        val turned = picture.copy(width = 100, height = 200, turnCount = 1, fullWidth = 200, fullHeight = 100)
        show(turned)
        assertEquals(Color.BLACK, colorAt(50f, 50f, 100, 200))
        assertEquals(Color.WHITE, colorAt(50f, 150f, 100, 200))
        show(turned.copy(height = 120, top = 80))
        assertEquals(Color.BLACK, colorAt(50f, 10f, 100, 120))
        assertEquals(Color.WHITE, colorAt(50f, 30f, 100, 120))
    }

    @Test
    fun aCornerCutsAndCancelDoesNot() {
        show()
        take(R.string.file_doc_crop)
        draw(listOf(at(199f, 99f), at(99f, 49f)))
        file.button(R.string.cancel).performClick()
        assertAsked()
        take(R.string.file_doc_crop)
        draw(listOf(at(199f, 99f), at(99f, 49f)))
        file.button(R.string.done).performClick()
        assertAsked("crop 0 0 100 50")
        take(R.string.file_doc_turn_right)
        assertAsked("turn true")
    }

    @Test
    fun whatABlurDoesIsSaidOnce() {
        show()
        take(R.string.file_doc_blur)
        file.tool(R.string.file_doc_blur).assertIsOn()
        compose.onNodeWithText(file.words(R.string.file_doc_blur_note)).assertExists()
        draw(listOf(at(120f, 60f), at(20f, 10f)))
        assertAsked("blur 20 10 120 60")
        show(picture.copy(marks = listOf(PictureMark(Sdk.FilePictureBlur, "", 0, listOf(20, 10, 120, 60)))))
        compose.onNodeWithText(file.words(R.string.file_doc_blur_note)).assertDoesNotExist()
    }

    /** A kind that the shared code can't read comes back as a PNG file, and a damaged one as nothing. */
    @Test
    fun theSystemOpensWhatTheSharedCodeCannot() {
        show(picture.copy(needsOpening = true))
        compose.waitUntil(10_000) { file.asked.sent == 1L }
        assertAsked("picture PNG")
        file.reads.content = ByteArray(64) { 7 }
        show(picture.copy(needsOpening = true, fileRevision = 1))
        compose.waitUntil(10_000) { file.asked.sent == 2L }
        assertAsked("picture none")
    }

    @Test
    fun aPictureThatIsSavedAsAnotherKindSaysItsName() {
        show(picture.copy(savesAs = "garden.png", hasLocation = true))
        compose.onNodeWithText(file.words(R.string.file_doc_location)).assertExists()
        file.button(R.string.save).assertDoesNotExist()
        file.button(R.string.file_doc_save_as, "garden.png").performClick()
        assertAsked("save")
    }
}
