package com.bringyour.network.ui.settings.connections

import android.content.res.Configuration
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sessionHandles
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.theme.URNetworkTheme
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectionServicesDisclosureDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val requests = LinkedBlockingQueue<Pair<String, CompletableDeferred<String>>>()
    private val readCount = AtomicInteger()
    private val sheetPane = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, zetaName)
    private val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
    private val focused = SemanticsMatcher.expectValue(SemanticsProperties.Focused, true)
    private val focusedSummary = hasText(zetaSummary) and focused

    @Test
    fun keyboardOpensTheDisclosureAndCloseAndBackReturnFocusToItsSummary() {
        val keyboard = showChooserAndFocusFirstSummary()
        assertCatalogueSemantics()
        val summary = compose.onNodeWithText(zetaSummary)
        val summaryNodeId = summary.fetchSemanticsNode().id

        keyboard.pressActivityKey(KeyEvent.KEYCODE_ENTER)
        val revalidation = awaitRead()
        summary.assertIsNotEnabled()
        compose.onNodeWithText(alphaSummary).assertIsNotEnabled()
        assertEquals(summaryNodeId, summary.fetchSemanticsNode().id)
        summary.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, appString(R.string.loading)))
        compose.onNode(sheetPane).assertDoesNotExist()

        reply(revalidation)
        awaitNode(sheetPane)
        assertSheetSemantics()
        awaitSheetKeyboardTarget()
        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_ENTER))
        awaitNode(focusedSummary)
        compose.onNode(sheetPane).assertDoesNotExist()
        assertEquals(summaryNodeId, summary.assertIsFocused().fetchSemanticsNode().id)

        keyboard.pressActivityKey(KeyEvent.KEYCODE_ENTER)
        reply(awaitRead())
        awaitSheetKeyboardTarget()
        // pressBack() waits for an accessibility event. Check the resulting UI and focus below.
        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_BACK))
        awaitNode(focusedSummary)
        compose.onNode(sheetPane).assertDoesNotExist()
        assertEquals(summaryNodeId, summary.assertIsFocused().fetchSemanticsNode().id)

        keyboard.pressActivityKey(KeyEvent.KEYCODE_BACK)
        awaitNode(connectAction() and focused)
        compose.onNode(connectAction()).assertIsFocused()
        assertEquals(3, readCount.get())
    }

    @Test
    fun earlyBackWaitsForTheCatalogueAndReturnsFocusWithoutOpeningASheet() {
        val keyboard = showChooserAndFocusFirstSummary()
        val revalidation = pressBackDuringRevalidation(keyboard)

        reply(revalidation)
        awaitNode(focusedSummary)
        compose.onNodeWithText(zetaSummary).assertIsFocused()
        compose.onNode(sheetPane).assertDoesNotExist()
        assertEquals(2, readCount.get())
    }

    @Test
    fun earlyBackFocusesChooserBackWhenTheSelectedServiceVanishes() {
        val keyboard = showChooserAndFocusFirstSummary()
        val revalidation = pressBackDuringRevalidation(keyboard)

        reply(revalidation, alphaOnlyCatalogue)
        awaitNode(hasText(alphaSummary))
        val back = hasContentDescription(appString(R.string.back)) and hasClickAction()
        awaitNode(back and focused)
        compose.onNode(back).assertIsFocused()
        compose.onNodeWithText(alphaSummary).assert(hasClickAction()).assertIsDisplayed()
        compose.onNodeWithText(zetaName).assertDoesNotExist()
        compose.onNodeWithText(zetaSummary).assertDoesNotExist()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).assertDoesNotExist()

        keyboard.pressActivityKey(KeyEvent.KEYCODE_BACK)
        awaitNode(connectAction() and focused)
        compose.onNode(connectAction()).assertIsFocused()
        compose.onNodeWithText(alphaSummary).assertDoesNotExist()
        assertEquals(2, readCount.get())
    }

    private fun pressBackDuringRevalidation(keyboard: UiDevice): CompletableDeferred<String> {
        keyboard.pressActivityKey(KeyEvent.KEYCODE_ENTER)
        val revalidation = awaitRead()
        compose.onNodeWithText(zetaSummary).assertIsNotEnabled()
        compose.onNode(sheetPane).assertDoesNotExist()

        keyboard.pressActivityKey(KeyEvent.KEYCODE_BACK)
        val loading = SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo.Indeterminate,
        )
        awaitNode(loading)
        compose.onNodeWithText(zetaSummary).assertDoesNotExist()
        compose.onAllNodes(loading).assertCountEquals(1)
        return revalidation
    }

    private fun assertCatalogueSemantics() {
        val zetaHeading = compose.onNodeWithText(zetaName).assert(heading and !hasClickAction())
        val firstFeature = compose.onNodeWithText(readWords).assert(!hasClickAction())
        val secondFeature = compose.onNodeWithText(addWords).assert(!hasClickAction())
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and hasClickAction()
        val summary = compose.onNodeWithText(zetaSummary).assert(button)
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText(alphaSummary).assert(button).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        compose.onAllNodes(hasClickAction()).assertCountEquals(3) // Back and the two summaries
        val tops = listOf(zetaHeading, firstFeature, secondFeature, summary).map {
            it.fetchSemanticsNode().boundsInRoot.top
        }
        assertTrue(tops.zipWithNext().all { (first, second) -> first < second })
    }

    private fun assertSheetSemantics() {
        val exposedHeading = appString(R.string.support_exposed)
        val privateHeading = appString(R.string.support_private)
        for (label in listOf(zetaName, exposedHeading, privateHeading)) {
            sheetText(label).assert(heading and !hasClickAction())
        }
        val orderedText = listOf(
            zetaName, zetaSummary, exposedHeading, firstExposed, secondExposed,
            privateHeading, firstPrivate, secondPrivate,
        )
        val tops = orderedText.map { label -> sheetText(label).getUnclippedBoundsInRoot().top }
        assertTrue(tops.zipWithNext().all { (first, second) -> first < second })
        for (label in orderedText) {
            sheetText(label).performScrollTo().assertIsDisplayed()
        }
        sheetText(appString(R.string.close)).assertIsDisplayed()

        val summary = sheetText(zetaSummary).performScrollTo()
        val words = summary.fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("en", words.spanStyles.single().item.localeList?.single()?.toLanguageTag())
        val layouts = mutableListOf<TextLayoutResult>()
        summary.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(ResolvedTextDirection.Ltr, layouts.single().getParagraphDirection(0))
    }

    private fun sheetText(label: String) = compose.onNode(hasAnyAncestor(sheetPane) and hasText(label))

    private fun connectAction() = hasText(appString(R.string.connect)) and hasClickAction()

    private fun showChooserAndFocusFirstSummary(): UiDevice {
        compose.setContent {
            val window = rememberWindowLayout()
            val configuration = LocalConfiguration.current
            // The chooser gets an Arabic configuration within this composition.
            val arabicConfiguration = remember(configuration) {
                Configuration(configuration).apply { setLocale(Locale.forLanguageTag(requestedTag)) }
            }
            CompositionLocalProvider(
                LocalWindowLayout provides window,
                LocalConfiguration provides arabicConfiguration,
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                URNetworkTheme { ConnectedServicesFixture() }
            }
        }

        val keyboard = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        keyboard.pressActivityKey(KeyEvent.KEYCODE_TAB)
        val connect = compose.onNode(connectAction())
        connect.performSemanticsAction(SemanticsActions.RequestFocus)
        connect.assertIsFocused()
        assertEquals(0, readCount.get())
        keyboard.pressActivityKey(KeyEvent.KEYCODE_ENTER)
        awaitNode(hasText(appString(R.string.connect)) and !hasClickAction())
        reply(awaitRead())
        awaitNode(hasText(zetaSummary))

        compose.onNodeWithContentDescription(appString(R.string.back)).assertIsFocused()
        keyboard.pressActivityKey(KeyEvent.KEYCODE_TAB)
        compose.onNodeWithText(zetaSummary).assertIsFocused()
        return keyboard
    }

    private fun awaitNode(matcher: SemanticsMatcher) {
        compose.waitUntil(timeoutMillis = timeoutMillis) {
            compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1
        }
    }

    private fun UiDevice.pressActivityKey(keyCode: Int) {
        awaitActivityWindowFocus()
        assertTrue("Android key $keyCode was injected", pressKeyCode(keyCode))
    }

    private fun awaitSheetKeyboardTarget() {
        val close = hasAnyAncestor(sheetPane) and hasText(appString(R.string.close))
        awaitNode(close and focused)
        val closeButton = compose.onNode(close)
        val root = checkNotNull(closeButton.fetchSemanticsNode().root as? ViewRootForTest) {
            "Disclosure Close button has no Android Compose root"
        }
        compose.waitUntil("Disclosure modal window focused", timeoutMillis) {
            compose.runOnUiThread { root.view.hasWindowFocus() }
        }
        closeButton.assertIsFocused()
    }

    private fun awaitActivityWindowFocus() {
        val activity = compose.activity
        compose.waitUntil("Connected services window focused", timeoutMillis) {
            compose.runOnUiThread { activity.hasWindowFocus() }
        }
    }

    private fun awaitRead(): CompletableDeferred<String> {
        compose.waitUntil(timeoutMillis = timeoutMillis) { requests.isNotEmpty() }
        val (tag, read) = checkNotNull(requests.poll())
        assertEquals(requestedTag, tag)
        return read
    }

    private fun reply(read: CompletableDeferred<String>, response: String = catalogue) {
        assertTrue(read.complete(response))
    }

    private fun appString(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    /** Supplies catalogue replies to the production screen. */
    @Composable
    private fun ConnectedServicesFixture() {
        val scope = rememberCoroutineScope()
        val route = remember {
            ConnectionServicesRouteModel(
                scope = scope,
                worker = Dispatchers.Default,
                host = MutableStateFlow<SidecarHostState>(SidecarHostState.Online),
                sidecars = MutableStateFlow<Any?>(Any()).sessionHandles { it },
                gateOpen = MutableStateFlow(true),
                signInChanges = emptyFlow(),
                enrollmentChanges = emptyFlow(),
                captureAdmission = {
                    ConnectionServicesAdmission.Admitted(
                        signInCurrent = { true },
                        enrollmentObserved = { true },
                        hasAccountSignInNotice = { false },
                        verifiedForRead = { true },
                        readCatalogue = { tag ->
                            val read = CompletableDeferred<String>()
                            readCount.incrementAndGet()
                            requests.add(tag to read)
                            read.await()
                        },
                    )
                },
            )
        }
        ConnectedServicesScreen(onBack = { error("Connected services overview should remain open") }, route = route)
    }

    private companion object {
        const val timeoutMillis = 10_000L
        const val requestedTag = "ar"
        const val zetaName = "Zeta"
        const val zetaSummary = "Zeta reads the items you select."
        const val alphaSummary = "Alpha reads the notes you select."
        const val readWords = "Read selected items"
        const val addWords = "Add selected items"
        const val firstExposed = "Selected item titles"
        const val secondExposed = "Selected item dates"
        const val firstPrivate = "Other items"
        const val secondPrivate = "Account credentials"
        val zetaService = """
            {"id":"zeta","name":"$zetaName","policy_version":742,"features":[{"name":"read","words":"$readWords"},{"name":"add","words":"$addWords"}],
             "disclosure":{"id":"connect:zeta","version":2,"revision":0,"locale":"en","summary":"$zetaSummary",
                           "exposed":["$firstExposed","$secondExposed"],"private":["$firstPrivate","$secondPrivate"]}}
        """.trimIndent()
        val alphaService = """
            {"id":"alpha","name":"Alpha","policy_version":742,"features":[{"name":"read","words":"Read selected notes"}],
             "disclosure":{"id":"connect:alpha","version":2,"revision":0,"locale":"en","summary":"$alphaSummary",
                           "exposed":[],"private":[]}}
        """.trimIndent()
        val catalogue = "[$zetaService,$alphaService]"
        val alphaOnlyCatalogue = "[$alphaService]"
    }
}
