package com.bringyour.network.ui.settings.connections

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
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
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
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
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.theme.URNetworkTheme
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
    @get:Rule val compose = createComposeRule()

    private val requests = LinkedBlockingQueue<Pair<String, CompletableDeferred<String>>>()
    private val readCount = AtomicInteger()
    private val sheetPane = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, zetaName)
    private val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
    private val focusedSummary = hasText(zetaSummary) and SemanticsMatcher.expectValue(SemanticsProperties.Focused, true)

    @Test
    fun keyboardOpensTheDisclosureAndCloseAndBackReturnFocusToItsSummary() {
        val keyboard = showChooserAndFocusFirstSummary()
        assertCatalogueSemantics()
        val summary = compose.onNodeWithText(zetaSummary)
        val summaryNodeId = summary.fetchSemanticsNode().id

        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_ENTER))
        val revalidation = awaitRead()
        summary.assertIsNotEnabled()
        compose.onNodeWithText(alphaSummary).assertIsNotEnabled()
        assertEquals(summaryNodeId, summary.fetchSemanticsNode().id)
        summary.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, appString(R.string.loading)))
        compose.onNode(sheetPane).assertDoesNotExist()

        reply(revalidation)
        awaitNode(sheetPane)
        assertSheetSemantics()
        sheetText(appString(R.string.close)).assertIsFocused()
        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_ENTER))
        awaitNode(focusedSummary)
        compose.onNode(sheetPane).assertDoesNotExist()
        assertEquals(summaryNodeId, summary.assertIsFocused().fetchSemanticsNode().id)

        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_ENTER))
        reply(awaitRead())
        awaitNode(sheetPane)
        assertTrue(keyboard.pressBack())
        awaitNode(focusedSummary)
        compose.onNode(sheetPane).assertDoesNotExist()
        assertEquals(summaryNodeId, summary.assertIsFocused().fetchSemanticsNode().id)
        assertEquals(3, readCount.get())
    }

    @Test
    fun earlyBackWaitsForTheCatalogueAndReturnsFocusWithoutOpeningASheet() {
        val keyboard = showChooserAndFocusFirstSummary()
        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_ENTER))
        val revalidation = awaitRead()
        compose.onNodeWithText(zetaSummary).assertIsNotEnabled()
        compose.onNode(sheetPane).assertDoesNotExist()

        assertTrue(keyboard.pressBack())
        compose.onNodeWithText(zetaSummary).assertDoesNotExist()
        val loading = SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo.Indeterminate,
        )
        compose.onAllNodes(loading).assertCountEquals(1)

        reply(revalidation)
        awaitNode(focusedSummary)
        compose.onNodeWithText(zetaSummary).assertIsFocused()
        compose.onNode(sheetPane).assertDoesNotExist()
        assertEquals(2, readCount.get())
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
        val texts = listOf(
            zetaName, zetaSummary, exposedHeading, firstExposed, secondExposed,
            privateHeading, firstPrivate, secondPrivate, appString(R.string.close),
        )
        val tops = texts.map { label -> sheetText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top }
        assertTrue(tops.zipWithNext().all { (first, second) -> first < second })

        val summary = sheetText(zetaSummary)
        val words = summary.fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("en", words.spanStyles.single().item.localeList?.single()?.toLanguageTag())
        val layouts = mutableListOf<TextLayoutResult>()
        summary.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(ResolvedTextDirection.Ltr, layouts.single().getParagraphDirection(0))
    }

    private fun sheetText(label: String) = compose.onNode(hasAnyAncestor(sheetPane) and hasText(label))

    private fun showChooserAndFocusFirstSummary(): UiDevice {
        compose.setContent {
            val window = rememberWindowLayout()
            CompositionLocalProvider(
                LocalWindowLayout provides window,
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                URNetworkTheme { ChooserFixture() }
            }
        }
        reply(awaitRead())
        awaitNode(hasText(zetaSummary))

        val keyboard = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_TAB))
        val back = compose.onNodeWithText(appString(R.string.back))
        back.performSemanticsAction(SemanticsActions.RequestFocus)
        back.assertIsFocused()
        assertTrue(keyboard.pressKeyCode(KeyEvent.KEYCODE_TAB))
        compose.onNodeWithText(zetaSummary).assertIsFocused()
        return keyboard
    }

    private fun awaitNode(matcher: SemanticsMatcher) {
        compose.waitUntil(timeoutMillis = timeoutMillis) {
            compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1
        }
    }

    private fun awaitRead(): CompletableDeferred<String> {
        compose.waitUntil(timeoutMillis = timeoutMillis) { requests.isNotEmpty() }
        val (tag, read) = checkNotNull(requests.poll())
        assertEquals(requestedTag, tag)
        return read
    }

    private fun reply(read: CompletableDeferred<String>) {
        assertTrue(read.complete(catalogue))
    }

    private fun appString(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    /** The fixture supplies catalogue replies while the production route, content and sheet handle them. */
    @Composable
    private fun ChooserFixture() {
        val scope = rememberCoroutineScope()
        val route = remember {
            ConnectionServicesRouteModel(
                scope = scope,
                worker = Dispatchers.Default,
                host = MutableStateFlow<SidecarHostState>(SidecarHostState.Online),
                sidecars = MutableStateFlow<Any?>(Any()),
                gateOpen = MutableStateFlow(true),
                signInChanges = emptyFlow(),
                enrollmentChanges = emptyFlow(),
                captureAdmission = {
                    ConnectionServicesAdmission.Admitted(
                        signInCurrent = { true },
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
        LaunchedEffect(route) { route.showChooser(requestedTag) }
        val request = route.chooserRequests.collectAsState().value
        var paneBounds by remember { mutableStateOf(Rect.Zero) }
        var returnFocusTo by remember { mutableStateOf<String?>(null) }
        val dismiss: () -> Unit = {
            route.screen.dismissDisclosure()?.let { returnFocusTo = it }
        }
        BackHandler(onBack = dismiss)

        Column(Modifier.fillMaxSize().onGloballyPositioned { paneBounds = it.boundsInWindow() }) {
            TextButton(onClick = dismiss) { Text(stringResource(R.string.back)) }
            Box(Modifier.weight(1f)) {
                ConnectionServicesContent(
                    state = route.chooserState(request, requestedTag),
                    paneTitle = stringResource(R.string.connect),
                    catalogueScroll = rememberLazyListState(),
                    onRetry = route.retryAction(request) { requestedTag },
                    onOpenDisclosure = route.screen::openDisclosure,
                    revalidatingServiceId = route.screen.revalidatingServiceId,
                    returnFocusTo = returnFocusTo,
                    onSummaryFocusReturned = { returnFocusTo = null },
                )
            }
        }
        route.screen.preview?.let { row ->
            ConnectionServiceDisclosureSheet(row = row, paneBounds = paneBounds, onDismiss = dismiss)
        }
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
        val catalogue = """
            [
              {"id":"zeta","name":"$zetaName","features":[{"name":"read","words":"$readWords"},{"name":"add","words":"$addWords"}],
               "disclosure":{"id":"connect:zeta","version":2,"revision":0,"locale":"en","summary":"$zetaSummary",
                             "exposed":["$firstExposed","$secondExposed"],"private":["$firstPrivate","$secondPrivate"]}},
              {"id":"alpha","name":"Alpha","features":[{"name":"read","words":"Read selected notes"}],
               "disclosure":{"id":"connect:alpha","version":2,"revision":0,"locale":"en","summary":"$alphaSummary",
                             "exposed":[],"private":[]}}
            ]
        """.trimIndent()
    }
}
