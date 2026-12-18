package com.bringyour.network.ui.settings.connections

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sessionHandles
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.components.WindowFold
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.components.WindowRegion
import com.bringyour.network.ui.shell.tabForDestination
import java.io.File
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionServicesRouteTest {
    @Test
    fun theAccountSettingsEntryUsesTheShellGateAndItsOwnRoute() {
        assertEquals(Route.ConnectedServices, Route.fromString("com.bringyour.network.ui.Route.ConnectedServices"))
        assertNull(tabForDestination(Route.ConnectedServices))
        val accountGraph = source("ui/MainNavHost.kt")
            .substringAfter("navigation<Route.AccountContainer>(")
            .substringBefore("object NavigationAnimations")
        val settings = accountGraph.substringAfter("composable<Route.Settings>(")
            .substringBefore("composable<Route.CalendarLinks>(")
        val destination = accountGraph.substringAfter("composable<Route.ConnectedServices>(")
            .substringBefore("composable<Route.RateUrnetwork>(")
        assertTrue(settings.contains("openConnectedServices = if (sidecarShell)"))
        assertTrue(settings.contains("{ navController.navigate(Route.ConnectedServices) }"))
        assertTrue(destination.contains("if (sidecarShell)"))
        assertTrue(destination.contains("ConnectedServicesScreen(onBack = { navController.popBackStack() })"))
        assertTrue(destination.contains("if (currentEntry === entry) navController.popBackStack()"))

        val rows = source("ui/settings/SettingsScreen.kt").substringAfter("if (openCalendarLinks != null)")
        val row = rows.substringAfter("if (openConnectedServices != null)").substringBefore("Spacer(")
        assertTrue(rows.indexOf("R.string.calendar_links_title") in 0 until rows.indexOf("if (openConnectedServices != null)"))
        assertTrue(row.contains("R.string.settings_connected_services"))
        assertTrue(row.contains("SidecarSettingsRow(R.string.settings_connected_services, onClick = openConnectedServices)"))
        val sharedRow = source("ui/settings/SettingsScreen.kt").substringAfter("private fun SidecarSettingsRow(")
        assertTrue(sharedRow.contains(".heightIn(min = 48.dp).focusRing()"))
        assertTrue(sharedRow.contains("role = Role.Button, onClick = onClick"))
    }

    @Test
    fun theChooserOwnsBackFocusAndVisibilityAndBindsOnlyTheCatalogueRead() {
        val screen = connectionSource("ConnectedServicesScreen.kt")
        assertTrue(screen.contains("var chooserOpen by rememberSaveable"))
        assertTrue(screen.contains("val catalogueScroll = rememberLazyListState()"))
        assertTrue(screen.contains("BackHandler(enabled = chooserOpen, onBack = dismissOrClose)"))
        assertTrue(screen.contains("LocalConfiguration.current.locales[0].toLanguageTag()"))
        assertTrue(screen.contains("route.showChooser(requestedTag)"))
        assertTrue(screen.contains("rememberUpdatedState(requestedTag)"))
        assertTrue(screen.contains("route.chooserState(chooserRequest, requestedTag)"))
        assertTrue(screen.contains("route.retryAction(chooserRequest) { currentRequestedTag }"))
        assertTrue(screen.contains("revalidatingServiceId = route.screen.revalidatingServiceId"))
        assertTrue(screen.contains("onPauseOrDispose { route.hideChooser() }"))
        assertTrue(screen.contains("route.screen.dismissDisclosure()"))
        assertTrue(screen.contains("connectFocus.requestFocus()"))
        assertTrue(screen.contains("BurnerComingRow(titleId = R.string.account)"))

        val content = connectionSource("ConnectionServicesContent.kt")
        assertTrue(content.contains("items(state.rows, key = { it.id })"))
        assertTrue(content.contains("stateDescription = pending"))
        val summaryButton = content.substringAfter(".clickable(").substringBefore(".semantics")
        assertTrue(summaryButton.contains("enabled = revalidatingServiceId == null"))
        assertTrue(summaryButton.contains("role = Role.Button"))
        assertTrue(summaryButton.contains("onClick = { onOpenDisclosure(row) }"))

        val adapter = connectionSource("ConnectionServicesViewModel.kt")
        assertTrue(adapter.contains("worker = Dispatchers.IO"))
        assertTrue(adapter.contains("access.teamSignIn(sidecar)"))
        assertTrue(adapter.contains("val api = signIn.api()"))
        assertTrue(adapter.contains("access.memberEnrollment(sidecar)"))
        assertTrue(adapter.contains("hasAccountSignInNotice = api::hasAccountSignInNotice"))
        assertTrue(adapter.contains("enrollment::verifiedForRead"))
        assertTrue(adapter.contains("enrollmentObserved = { enrollment.observationCurrent }"))
        val directBinding = "sidecar.connections().servicesWithDisclosures(requestedTag)"
        assertEquals(1, Regex(Regex.escape(directBinding)).findAll(adapter).count())
        val model = connectionSource("ConnectionServicesRouteModel.kt")
        assertEquals(1, Regex("""admission\.readCatalogue\(requestedTag\)""").findAll(model).count())
        for (operation in listOf(
            ".services()", ".list(", ".disclosures(", ".setLocale(", ".openDisclosure", ".ackDisclosure",
            ".connectedApps(", ".provider(", ".connect(",
        )) {
            assertFalse(operation, adapter.contains(operation))
        }
    }

    @Test
    fun theOverviewDoesNoNativeWorkAndTheAdmittedOfflineChooserReadsEmptyOnce() = runTest {
        val fixture = Fixture(this, initialHost = SidecarHostState.Offline(""))
        runCurrent()
        assertEquals(ConnectionServicesState.Hidden, fixture.state)
        assertEquals(0, fixture.probes)
        assertEquals(0, fixture.reads)

        fixture.showChooser()
        fixture.showChooser()
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, fixture.state)
        assertEquals(1, fixture.reads)
        assertEquals(2, fixture.verifications)
        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, fixture.state)
        assertEquals(1, fixture.reads)
        assertEquals(listOf("fr-CA"), fixture.requestedTags)
        assertEquals(3, fixture.verifications)
    }

    @Test
    fun missingEnrollmentShowsHostStateUntilTheSameHandleBecomesAdmitted() = runTest {
        val fixture = Fixture(this, initialEnrollment = false)
        fixture.showChooser()
        runCurrent()
        assertEquals(noAdmission, fixture.state)
        assertEquals(0, fixture.reads)

        fixture.enrolled = true
        fixture.enrollmentGeneration.value += 1
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, fixture.state)
        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, fixture.state)
        assertEquals(1, fixture.reads)
    }

    @Test
    fun aSameHandleReplacementDropsThePreviousEnrolmentResponse() = runTest {
        val fixture = Fixture(this)
        fixture.showChooser()
        runCurrent()
        fixture.enrollmentGeneration.value += 1
        runCurrent()
        assertEquals(2, fixture.reads)

        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, fixture.state)
        fixture.complete("[")
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.InvalidCatalogue, fixture.state)
    }

    @Test
    fun theWorkerRejectsCredentialsWithdrawnBeforeItsReadReturns() = runTest {
        val fixture = Fixture(this)
        fixture.showChooser()
        runCurrent()
        fixture.credentialCurrent = false
        fixture.complete("[]")
        runCurrent()
        assertEquals(noAdmission, fixture.state)
        assertEquals(3, fixture.verifications)
        fixture.route.screen.retry()
        runCurrent()
        assertEquals(1, fixture.reads)
    }

    @Test
    fun theNativeNoticeRetiresAnAlreadyVerifiedReplyBeforeAnyAppNotification() = runTest {
        val worker = QueuedWorker()
        val fixture = Fixture(this, worker = worker)
        val handle = fixture.sidecars.value
        fixture.showChooser()
        runCurrent()
        worker.runQueued()
        runCurrent()
        worker.runQueued()
        assertEquals(1, fixture.reads)
        assertEquals(2, fixture.verifications)

        fixture.complete("[]")
        worker.runQueued()
        assertEquals(3, fixture.verifications)
        assertEquals(0, fixture.noticeChecks)
        assertEquals(ConnectionServicesState.Loading, fixture.state)

        fixture.accountSignInNotice = true
        assertSame(handle, fixture.sidecars.value)
        assertTrue(fixture.signedIn)
        assertEquals(0, fixture.signInGeneration.value)
        assertEquals(0, fixture.enrollmentGeneration.value)
        runCurrent()
        assertEquals(noAdmission, fixture.state)
        assertEquals(1, fixture.noticeChecks)
        assertEquals(3, fixture.verifications)
        fixture.route.screen.retry()
        runCurrent()
        worker.runQueued()
        assertEquals(1, fixture.reads)
    }

    @Test
    fun aReplacedEnrollmentObservationDiscardsAReplyAlreadyVerifiedOnTheWorker() = runTest {
        val worker = QueuedWorker()
        val fixture = Fixture(this, worker = worker)
        fixture.showChooser()
        runCurrent()
        worker.runQueued()
        runCurrent()
        worker.runQueued()
        fixture.complete(connectionServicesCatalogueFixture())
        worker.runQueued()
        assertEquals(3, fixture.verifications)

        fixture.enrollmentObservation = Any()
        runCurrent()
        assertEquals(noAdmission, fixture.state)
        assertNull(fixture.route.screen.preview)
        assertEquals(1, fixture.reads)
    }

    @Test
    fun anOpenPreviewRetiresOnObservationReplacementBeforeTheNextNotification() = runTest {
        val fixture = Fixture(this)
        val catalogue = connectionServicesCatalogueFixture()
        fixture.showChooser()
        runCurrent()
        fixture.complete(catalogue)
        runCurrent()
        val row = (fixture.state as ConnectionServicesState.Loaded).rows.single()
        fixture.route.screen.openDisclosure(row)
        runCurrent()
        fixture.complete(catalogue)
        runCurrent()
        assertEquals(row, fixture.route.screen.preview)

        fixture.enrollmentObservation = Any()
        assertNull(fixture.route.screen.preview)
        assertEquals(noAdmission, fixture.state)
        fixture.route.screen.openDisclosure(row)
        runCurrent()
        assertEquals(2, fixture.reads)

        fixture.enrollmentGeneration.value += 1
        runCurrent()
        fixture.complete(catalogue)
        runCurrent()
        assertEquals(decodeConnectionServices(catalogue), fixture.state)
        assertNull(fixture.route.screen.preview)
    }

    @Test
    fun anOpenedPreviewRetiresWhenTheNativeNoticeChangesBeforeTheAppNotification() = runTest {
        for (unreadable in listOf(false, true)) {
            val fixture = Fixture(this)
            val catalogue = connectionServicesCatalogueFixture()
            fixture.showChooser()
            runCurrent()
            fixture.complete(catalogue)
            runCurrent()
            val row = (fixture.state as ConnectionServicesState.Loaded).rows.single()
            fixture.route.screen.openDisclosure(row)
            runCurrent()
            fixture.complete(catalogue)
            runCurrent()
            assertEquals(row, fixture.route.screen.preview)

            fixture.noticeReadFails = unreadable
            fixture.accountSignInNotice = !unreadable
            assertNull(fixture.route.screen.preview)
            fixture.accountSignInNotice = false
            fixture.noticeReadFails = false
            assertEquals(noAdmission, fixture.state)
            fixture.route.screen.openDisclosure(row)
            runCurrent()
            assertEquals(2, fixture.reads)
        }
    }

    @Test
    fun aNativeSignedSiblingLocaleIsKeptThroughSummaryRevalidation() = runTest {
        val fixture = Fixture(this)
        val catalogue = connectionServicesCatalogueFixture(locale = "fr-12")
        fixture.showChooser("fr-CA")
        runCurrent()
        fixture.complete(catalogue)
        runCurrent()
        val row = (fixture.state as ConnectionServicesState.Loaded).rows.single()
        assertEquals("fr-12", row.disclosure.locale)
        fixture.route.screen.openDisclosure(row)
        runCurrent()
        fixture.complete(catalogue)
        runCurrent()
        assertEquals(listOf("fr-CA", "fr-CA"), fixture.requestedTags)
        assertEquals(row, fixture.route.screen.preview)
    }

    @Test
    fun anUnreadableNativeNoticePreventsPublicationAndRetry() = runTest {
        val fixture = Fixture(this)
        fixture.showChooser()
        runCurrent()
        fixture.noticeReadFails = true
        fixture.complete("[]")
        runCurrent()
        assertEquals(noAdmission, fixture.state)
        assertEquals(1, fixture.noticeChecks)
        fixture.route.screen.retry()
        runCurrent()
        assertEquals(1, fixture.reads)
    }

    @Test
    fun signOutRetiresTheOldRequestWhileTheNativeHandleIsStillOpen() = runTest {
        val fixture = Fixture(this)
        fixture.showChooser()
        runCurrent()
        fixture.signedIn = false
        fixture.signInGeneration.value += 1
        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Host(SidecarHostState.NotSignedIn), fixture.state)
        assertEquals(1, fixture.reads)
    }

    @Test
    fun hidingBeforeAReplyClearsTheChooserAndResumingReadsAgain() = runTest {
        val fixture = Fixture(this)
        fixture.showChooser()
        runCurrent()
        fixture.route.hideChooser()
        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Hidden, fixture.state)

        fixture.showChooser()
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, fixture.state)
        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, fixture.state)
        assertEquals(2, fixture.reads)
    }

    @Test
    fun closingTheShellGateDropsAnInFlightCatalogueAndPreventsRetry() = runTest {
        val fixture = Fixture(this)
        fixture.gateOpen.value = false
        fixture.showChooser()
        runCurrent()
        assertEquals(ConnectionServicesState.Host(SidecarHostState.Off), fixture.state)
        assertEquals(0, fixture.probes)
        assertEquals(0, fixture.reads)

        fixture.gateOpen.value = true
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, fixture.state)
        fixture.gateOpen.value = false
        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Host(SidecarHostState.Off), fixture.state)
        fixture.route.screen.retry()
        runCurrent()
        assertEquals(1, fixture.reads)
    }

    @Test
    fun refusalAndMissingDisclosureAreUnavailableBeforeRetryCanReadEmpty() = runTest {
        val fixture = Fixture(this)
        fixture.showChooser()
        runCurrent()
        fixture.requests.removeFirst().resumeWithException(Exception("Verified release policy unavailable"))
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.Refused, fixture.state)

        fixture.route.screen.retry()
        runCurrent()
        fixture.complete("""[{"id":"zeta","name":"Zeta","features":[{"name":"read","words":"Read"}]}]""")
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.InvalidCatalogue, fixture.state)

        fixture.route.screen.retry()
        runCurrent()
        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, fixture.state)
        assertEquals(3, fixture.reads)
        assertEquals(listOf("fr-CA", "fr-CA", "fr-CA"), fixture.requestedTags)
    }

    @Test
    fun previewReadsTheRequestedLocaleAgainWhenThePolicyUsesEnglishFallback() = runTest {
        val fixture = Fixture(this)
        fixture.showChooser("ar")
        runCurrent()
        val response = connectionServicesCatalogueFixture()
        fixture.complete(response)
        runCurrent()
        val row = (fixture.state as ConnectionServicesState.Loaded).rows.single()
        assertEquals("en", row.disclosure.locale)
        fixture.route.screen.openDisclosure(row)
        runCurrent()
        fixture.complete(response)
        runCurrent()
        assertEquals(row, fixture.route.screen.preview)
        assertEquals(listOf("ar", "ar"), fixture.requestedTags)
    }

    @Test
    fun aLanguageRoundTripFencesLatePreviewSuccessAndCatalogueFailure() = runTest {
        val fixture = Fixture(this)
        val french = connectionServicesCatalogueFixture(summary = "Texte signé", locale = "fr")
        fixture.showChooser("fr-CA")
        runCurrent()
        fixture.complete(french)
        runCurrent()
        val row = (fixture.state as ConnectionServicesState.Loaded).rows.single()
        assertEquals("fr", row.disclosure.locale)
        fixture.route.screen.openDisclosure(row)
        runCurrent()

        fixture.showChooser("en-US")
        runCurrent()
        fixture.showChooser("fr-CA")
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, fixture.state)
        assertNull(fixture.route.screen.preview)
        assertEquals(listOf("fr-CA", "fr-CA", "en-US", "fr-CA"), fixture.requestedTags)
        val retiredPreview = fixture.requests.removeFirst()
        val retiredEnglish = fixture.requests.removeFirst()
        val fresh = connectionServicesCatalogueFixture(summary = "Nouveau texte signé", locale = "fr", revision = 1)
        fixture.complete(fresh)
        runCurrent()
        assertEquals(decodeConnectionServices(fresh), fixture.state)

        retiredPreview.resume(french)
        retiredEnglish.resumeWithException(Exception("Retired locale refused"))
        runCurrent()
        assertEquals(decodeConnectionServices(fresh), fixture.state)
        assertNull(fixture.route.screen.preview)
    }

    @Test
    fun localeCompositionSuppressesOldResultsAndFencesTheRetryCallback() = runTest {
        val fixture = Fixture(this)
        val route = fixture.route
        var requestedTag = "fr-CA"
        fixture.showChooser(requestedTag)
        runCurrent()
        fixture.requests.removeFirst().resumeWithException(Exception("Refused in French"))
        runCurrent()
        val firstFrench = route.chooserRequests.value
        val retiredRetry = route.retryAction(firstFrench) { requestedTag }
        assertEquals(ConnectionServicesState.Unavailable.Refused, route.chooserState(firstFrench, requestedTag))

        // Configuration recomposes before the resume effect delivers the new tag to the route.
        requestedTag = "en-US"
        assertEquals(ConnectionServicesState.Loading, route.chooserState(firstFrench, requestedTag))
        retiredRetry()
        runCurrent()
        assertEquals(listOf("fr-CA"), fixture.requestedTags)

        fixture.showChooser(requestedTag)
        runCurrent()
        fixture.complete("[]")
        runCurrent()
        val english = route.chooserRequests.value
        assertEquals(ConnectionServicesState.Empty, route.chooserState(english, requestedTag))
        requestedTag = "fr-CA"
        assertEquals(ConnectionServicesState.Loading, route.chooserState(english, requestedTag))

        fixture.showChooser(requestedTag)
        runCurrent()
        fixture.complete("[")
        runCurrent()
        val secondFrench = route.chooserRequests.value
        assertEquals(ConnectionServicesState.Unavailable.InvalidCatalogue, route.chooserState(secondFrench, requestedTag))
        retiredRetry()
        runCurrent()
        assertEquals(listOf("fr-CA", "en-US", "fr-CA"), fixture.requestedTags)

        route.retryAction(secondFrench) { requestedTag }.invoke()
        runCurrent()
        fixture.complete("[]")
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, route.chooserState(secondFrench, requestedTag))
        assertEquals(listOf("fr-CA", "en-US", "fr-CA", "fr-CA"), fixture.requestedTags)
    }

    @Test
    fun theDisclosureSheetUsesPaneLocalAnchorsAroundATabletopFold() {
        val sheet = connectionSource("ConnectionServiceDisclosureSheet.kt")
        assertTrue(sheet.contains("y = region.top.dp"))
        val viewport = Regex("""\.height\(region\.height\.dp\)\s*\.clipToBounds\(\)\s*\.wrapContentHeight\(Alignment\.Top\)""")
        assertTrue(viewport.containsMatchIn(sheet))

        val window = WindowLayout(widthDp = 480f, heightDp = 800f, tabletop = false, hinge = null)
        val pane = WindowRegion(left = 40f, top = 24f, right = 440f, bottom = 720f)
        val lowerFold = window.copy(tabletop = true, hinge = WindowFold(vertical = false, start = 392f, end = 400f))
        val upperFold = window.copy(tabletop = true, hinge = WindowFold(vertical = false, start = 350f, end = 500f))
        for ((layout, expectedRegion) in listOf(
            window to pane,
            lowerFold to pane.copy(top = 400f),
            upperFold to pane.copy(bottom = 350f),
        )) {
            val region = disclosureSheetRegion(layout, pane, startOnLeft = true)
            assertEquals(expectedRegion, region)
            for (contentHeight in listOf(250f, 900f)) {
                val measuredHeight = contentHeight.coerceAtMost(region.height)
                // Material's expanded anchor is viewport height minus measured sheet height.
                val expandedTop = region.top + region.height - measuredHeight
                assertEquals(expectedRegion.bottom - measuredHeight, expandedTop, 0f)
                assertEquals(expectedRegion.bottom, expandedTop + measuredHeight, 0f)
                assertTrue(expandedTop >= expectedRegion.top)
            }
        }
    }

    @Test
    fun theSameHandleReenrollmentFencesThePendingPreview() = runTest {
        val fixture = Fixture(this)
        val response = connectionServicesCatalogueFixture()
        fixture.showChooser()
        runCurrent()
        fixture.complete(response)
        runCurrent()
        fixture.route.screen.openDisclosure((fixture.state as ConnectionServicesState.Loaded).rows.single())
        runCurrent()

        fixture.enrollmentGeneration.value += 1
        runCurrent()
        val retiredPreview = fixture.requests.removeFirst()
        fixture.complete("[]")
        runCurrent()
        retiredPreview.resume(response)
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, fixture.state)
        assertNull(fixture.route.screen.preview)
        assertEquals(3, fixture.reads)
    }

    @Test
    fun backDuringRevalidationCannotRepublishRowsAfterSilentCredentialWithdrawal() = runTest {
        val fixture = Fixture(this)
        val response = connectionServicesCatalogueFixture()
        fixture.showChooser()
        runCurrent()
        fixture.complete(response)
        runCurrent()
        val screen = fixture.route.screen
        screen.openDisclosure((fixture.state as ConnectionServicesState.Loaded).rows.single())
        runCurrent()
        assertEquals(2, fixture.reads)

        fixture.credentialCurrent = false
        assertEquals("zeta", screen.dismissDisclosure())
        assertEquals(ConnectionServicesState.Loading, fixture.state)
        assertNull(screen.preview)
        fixture.complete(response)
        runCurrent()
        assertEquals(noAdmission, fixture.state)
        assertNull(screen.preview)
        assertEquals(5, fixture.verifications)
    }

    @Test
    fun signOutGateClosureAndPauseRetireEitherOutcomeOfAPendingPreview() = runTest {
        val retires: List<Pair<Fixture.() -> Unit, ConnectionServicesState>> = listOf(
            Pair({
                signedIn = false
                signInGeneration.value += 1
            }, ConnectionServicesState.Host(SidecarHostState.NotSignedIn)),
            Pair({ gateOpen.value = false }, ConnectionServicesState.Host(SidecarHostState.Off)),
            Pair({ route.hideChooser() }, ConnectionServicesState.Hidden),
        )
        val response = connectionServicesCatalogueFixture()
        for ((retire, idleState) in retires) {
            for (outcome in listOf(Result.success(response), Result.failure(Exception("Retired preview refused")))) {
                val fixture = Fixture(this)
                fixture.showChooser()
                runCurrent()
                fixture.complete(response)
                runCurrent()
                fixture.route.screen.openDisclosure((fixture.state as ConnectionServicesState.Loaded).rows.single())
                runCurrent()
                fixture.retire()
                runCurrent()
                assertEquals(idleState, fixture.state)
                fixture.requests.removeFirst().resumeWith(outcome)
                runCurrent()
                assertEquals(idleState, fixture.state)
                assertNull(fixture.route.screen.preview)
            }
        }
    }

    private class Fixture(
        test: TestScope,
        initialHost: SidecarHostState = SidecarHostState.Online,
        initialEnrollment: Boolean = true,
        worker: CoroutineDispatcher = StandardTestDispatcher(test.testScheduler),
    ) {
        val gateOpen = MutableStateFlow(true)
        val sidecars = MutableStateFlow<Any?>(Any())
        val signInGeneration = MutableStateFlow(0)
        val enrollmentGeneration = MutableStateFlow(0)
        val requests = ArrayDeque<Continuation<String>>()
        val requestedTags = mutableListOf<String>()
        var enrollmentObservation = Any()
        var enrolled = initialEnrollment
        var signedIn = true
        var credentialCurrent = true
        var accountSignInNotice = false
        var noticeReadFails = false
        var probes = 0
            private set
        var verifications = 0
            private set
        var noticeChecks = 0
            private set
        val reads: Int get() = requestedTags.size

        val route = ConnectionServicesRouteModel(
            scope = test.backgroundScope,
            worker = worker,
            host = MutableStateFlow(initialHost),
            sidecars = sidecars.sessionHandles { it },
            gateOpen = gateOpen,
            signInChanges = signInGeneration.map { Unit },
            enrollmentChanges = enrollmentGeneration.map { Unit },
            captureAdmission = { capture() },
        )
        val state: ConnectionServicesState get() = route.screen.state

        private fun capture(): ConnectionServicesAdmission {
            probes += 1
            if (!signedIn) return ConnectionServicesAdmission.SignedOut
            if (!enrolled) return ConnectionServicesAdmission.MissingEnrollment
            val signIn = signInGeneration.value
            val generation = enrollmentGeneration.value
            val observation = enrollmentObservation
            return ConnectionServicesAdmission.Admitted(
                signInCurrent = { signedIn && signInGeneration.value == signIn },
                enrollmentObserved = { enrollmentObservation === observation },
                hasAccountSignInNotice = {
                    noticeChecks += 1
                    check(!noticeReadFails)
                    accountSignInNotice
                },
                verifiedForRead = {
                    verifications += 1
                    credentialCurrent && !accountSignInNotice && enrolled && enrollmentGeneration.value == generation
                },
                readCatalogue = { requestedTag ->
                    requestedTags.add(requestedTag)
                    suspendCoroutine { requests.addLast(it) }
                },
            )
        }

        fun showChooser(tag: String = "fr-CA") = route.showChooser(tag)

        fun complete(json: String) = requests.removeFirst().resume(json)
    }

    private class QueuedWorker : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.addLast(block)
        }

        fun runQueued() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }

    private fun source(path: String): String =
        listOf("", "app/", "app/app/").map { File("${it}src/main/java/com/bringyour/network/$path") }
            .first { it.isFile }.readText()

    private fun connectionSource(file: String): String = source("ui/settings/connections/$file")

    private companion object {
        val noAdmission = ConnectionServicesState.Host(
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE),
        )
    }
}
