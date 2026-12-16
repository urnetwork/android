package com.bringyour.network.ui.settings.connections

import com.bringyour.network.sidecar.SidecarHostState
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionServicesScreenModelTest {
    @Test
    fun readsOnlyWhileVisibleAndAdmitted() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        val source = reader.captureSource()

        model.setSource(SidecarHostState.NotSignedIn, source)
        model.show()
        runCurrent()
        assertEquals(ConnectionServicesState.Host(SidecarHostState.NotSignedIn), model.state)
        assertEquals(0, reader.requests.size)

        model.setSource(SidecarHostState.Online, null)
        assertEquals(noAdmission, model.state)
        model.hide()
        model.setSource(SidecarHostState.Online, source)
        runCurrent()
        assertEquals(ConnectionServicesState.Hidden, model.state)
        assertEquals(0, reader.requests.size)

        model.show()
        model.show()
        model.setSource(SidecarHostState.Online, source)
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, model.state)
        assertEquals(1, reader.requests.size)
        reader.complete(empty)
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, model.state)
    }

    @Test
    fun refusalIsUnavailableAndRetryReadsTheCurrentCatalogueOnce() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        model.setSource(SidecarHostState.Online, reader.captureSource())
        model.show()
        runCurrent()
        reader.requests.removeFirst().resumeWithException(Exception("Native refusal"))
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.Refused, model.state)

        model.retry()
        model.retry()
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, model.state)
        assertEquals(1, reader.requests.size)
        reader.complete(empty)
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, model.state)

        model.retry()
        runCurrent()
        assertEquals(0, reader.requests.size)
    }

    @Test
    fun cancellationEndsLoadingWithoutPublishingAReadRefusal() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        model.setSource(SidecarHostState.Online, reader.captureSource())
        model.show()
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, model.state)

        reader.requests.removeFirst().resumeWithException(CancellationException())
        runCurrent()
        assertEquals(noAdmission, model.state)
        model.retry()
        runCurrent()
        assertEquals(0, reader.requests.size)
    }

    @Test
    fun hideClearsRowsAndADismissedReadCannotCompleteAResumedRequest() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        model.setSource(SidecarHostState.Online, reader.captureSource())
        model.show()
        runCurrent()
        reader.complete(populated)
        runCurrent()
        assertEquals(loaded, model.state)

        model.hide()
        assertEquals(ConnectionServicesState.Hidden, model.state)
        model.show()
        runCurrent()
        model.hide()
        assertEquals(ConnectionServicesState.Hidden, model.state)
        model.show()
        runCurrent()
        assertEquals(2, reader.requests.size)

        reader.complete(populated)
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, model.state)
        reader.complete(empty)
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, model.state)
    }

    @Test
    fun signOutDiscardsALateSuccessAndDisablesRetry() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        val source = reader.captureSource()
        model.setSource(SidecarHostState.Online, source)
        model.show()
        runCurrent()

        reader.generation += 1
        model.setSource(SidecarHostState.NotSignedIn, source)
        reader.complete(populated)
        runCurrent()
        assertEquals(ConnectionServicesState.Host(SidecarHostState.NotSignedIn), model.state)
        model.retry()
        runCurrent()
        assertEquals(0, reader.requests.size)
    }

    @Test
    fun sameHandleWithNewEnrollmentUsesItsOwnRequest() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        model.setSource(SidecarHostState.Online, reader.captureSource())
        model.show()
        runCurrent()

        reader.generation += 1
        model.setSource(SidecarHostState.Online, reader.captureSource())
        runCurrent()
        assertEquals(2, reader.requests.size)
        reader.complete(populated)
        runCurrent()
        assertEquals(ConnectionServicesState.Loading, model.state)
        reader.complete(populated)
        runCurrent()
        assertEquals(loaded, model.state)

        reader.generation += 1
        model.setSource(SidecarHostState.Online, reader.captureSource())
        assertEquals(ConnectionServicesState.Loading, model.state)
        runCurrent()
        reader.complete(empty)
        runCurrent()
        assertEquals(ConnectionServicesState.Empty, model.state)
    }

    @Test
    fun theAdmissionIsCheckedBeforeDispatchAndAgainAtDelivery() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        model.setSource(SidecarHostState.Online, reader.captureSource())
        model.show()
        reader.generation += 1
        runCurrent()
        assertEquals(noAdmission, model.state)
        assertEquals(0, reader.requests.size)

        model.setSource(SidecarHostState.Online, reader.captureSource())
        runCurrent()
        reader.complete(populated)
        reader.generation += 1
        runCurrent()
        assertEquals(noAdmission, model.state)
        model.retry()
        runCurrent()
        assertEquals(0, reader.requests.size)
    }

    @Test
    fun resumingClearsRowsAndRequiresTheCurrentDisclosure() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        model.setSource(SidecarHostState.Online, reader.captureSource())
        model.show()
        runCurrent()
        reader.complete(populated)
        runCurrent()
        assertEquals(loaded, model.state)

        model.hide()
        model.show()
        assertEquals(ConnectionServicesState.Loading, model.state)
        runCurrent()
        reader.complete("""[{"id":"zeta","name":"Zeta","policy_version":742,"features":[{"name":"read","words":"Read items"}]}]""")
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.InvalidCatalogue, model.state)
        model.retry()
        runCurrent()
        reader.complete(populated)
        runCurrent()
        assertEquals(loaded, model.state)
    }

    @Test
    fun retryRechecksAdmissionOfTheFailedRead() = runTest {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        model.setSource(SidecarHostState.Online, reader.captureSource())
        model.show()
        runCurrent()
        reader.complete("[")
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.InvalidCatalogue, model.state)

        reader.generation += 1
        model.retry()
        runCurrent()
        assertEquals(noAdmission, model.state)
        assertEquals(0, reader.requests.size)
    }

    @Test
    fun revalidationOpensTheFreshMatchingDisclosureAndCloseReturnsItsService() = runTest {
        val (model, reader) = loadCatalogue()
        val target = (model.state as ConnectionServicesState.Loaded).rows.single()
        model.openDisclosure(target)
        runCurrent()
        assertSame(target, (model.state as ConnectionServicesState.Loaded).rows.single())
        assertEquals("zeta", model.revalidatingServiceId)
        assertNull(model.preview)
        assertEquals(1, reader.requests.size)
        model.openDisclosure(target)
        runCurrent()
        assertEquals(1, reader.requests.size)

        reader.complete(populated)
        runCurrent()
        val fresh = (model.state as ConnectionServicesState.Loaded).rows.single()
        assertSame(fresh, model.preview)
        assertNull(model.revalidatingServiceId)
        assertEquals("zeta", model.dismissDisclosure())
        assertSame(fresh, (model.state as ConnectionServicesState.Loaded).rows.single())
        assertNull(model.preview)
        assertEquals(0, reader.requests.size)
    }

    @Test
    fun aChangedPolicyRevisionOrTextRequiresAFreshTap() = runTest {
        for (replacement in listOf(
            connectionServicesCatalogueFixture(policyVersion = 743uL),
            connectionServicesCatalogueFixture(revision = 1),
            connectionServicesCatalogueFixture(summary = "New signed wording"),
        )) {
            val (model, reader) = loadCatalogue()
            model.openDisclosure(loaded.rows.single())
            runCurrent()
            reader.complete(replacement)
            runCurrent()
            assertEquals(decodeConnectionServices(replacement), model.state)
            assertNull(model.preview)

            model.openDisclosure(loaded.rows.single())
            runCurrent()
            assertEquals(0, reader.requests.size)
            val fresh = (model.state as ConnectionServicesState.Loaded).rows.single()
            model.openDisclosure(fresh)
            runCurrent()
            reader.complete(replacement)
            runCurrent()
            assertEquals(fresh, model.preview)
        }
    }

    @Test
    fun aRemovedServiceFollowsTheFreshEmptyOrPopulatedCatalogue() = runTest {
        for (replacement in listOf(empty, connectionServicesCatalogueFixture(serviceId = "alpha", serviceName = "Alpha"))) {
            val (model, reader) = loadCatalogue()
            model.openDisclosure(loaded.rows.single())
            runCurrent()
            reader.complete(replacement)
            runCurrent()
            assertEquals(decodeConnectionServices(replacement), model.state)
            assertNull(model.preview)
            assertNull(model.dismissDisclosure())
        }
    }

    @Test
    fun backRetiresThePendingSelectionAndItsLateCompletion() = runTest {
        val (model, reader) = loadCatalogue()
        model.openDisclosure(loaded.rows.single())
        runCurrent()
        assertEquals("zeta", model.dismissDisclosure())
        assertEquals(ConnectionServicesState.Loading, model.state)
        assertNull(model.preview)
        val updated = connectionServicesCatalogueFixture(revision = 1)
        reader.complete(updated)
        runCurrent()
        assertEquals(decodeConnectionServices(updated), model.state)
        assertNull(model.preview)

        val updatedRow = (model.state as ConnectionServicesState.Loaded).rows.single()
        model.openDisclosure(updatedRow)
        runCurrent()
        assertEquals("zeta", model.dismissDisclosure())
        model.openDisclosure(updatedRow)
        runCurrent()
        assertEquals(1, reader.requests.size)
        reader.requests.removeFirst().resumeWithException(Exception("Current catalogue refused"))
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.Refused, model.state)
        assertNull(model.preview)
    }

    @Test
    fun aRevalidationRefusalClearsTheCatalogueAndNeverOpensAPreview() = runTest {
        val (model, reader) = loadCatalogue()
        model.openDisclosure(loaded.rows.single())
        runCurrent()
        reader.requests.removeFirst().resumeWithException(Exception("Release policy unavailable"))
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.Refused, model.state)
        assertNull(model.preview)
        assertNull(model.dismissDisclosure())
        model.retry()
        runCurrent()
        reader.complete(populated)
        runCurrent()
        assertEquals(loaded, model.state)
        assertNull(model.preview)
    }

    private fun TestScope.loadCatalogue(): Pair<ConnectionServicesScreenModel, ControlledReader> {
        val model = ConnectionServicesScreenModel(this)
        val reader = ControlledReader()
        model.setSource(SidecarHostState.Online, reader.captureSource())
        model.show()
        runCurrent()
        reader.complete(populated)
        runCurrent()
        assertEquals(loaded, model.state)
        return model to reader
    }

    private class ControlledReader {
        var generation = 0
        val requests = ArrayDeque<Continuation<String>>()

        fun captureSource(): ConnectionServicesSource {
            val captured = generation
            return ConnectionServicesSource(
                isCurrent = { captured == generation },
                read = { decodeConnectionServices(suspendCoroutine { requests.addLast(it) }) },
            )
        }

        fun complete(read: String) {
            requests.removeFirst().resume(read)
        }
    }

    private companion object {
        const val empty = "[]"
        val populated = connectionServicesCatalogueFixture()
        val loaded = ConnectionServicesState.Loaded(
            listOf(
                ConnectionServiceRow(
                    "zeta",
                    "Zeta",
                    listOf(ConnectionServiceFeature("read", "Read items")),
                    ConnectionServiceDisclosure("connect:zeta", 2u, 0u, "en", "Zeta disclosure", emptyList(), emptyList()),
                    742uL,
                ),
            ),
        )
        val noAdmission = ConnectionServicesState.Host(
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE),
        )
    }
}
