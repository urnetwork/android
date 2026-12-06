package com.bringyour.network.ui.settings.connections

import com.bringyour.network.sidecar.SidecarHostState
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
        reader.complete(populated.copy(verifiedDisclosureSummaries = emptyMap()))
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.MissingDisclosure, model.state)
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
        reader.complete(ConnectionServicesRead("["))
        runCurrent()
        assertEquals(ConnectionServicesState.Unavailable.InvalidCatalogue, model.state)

        reader.generation += 1
        model.retry()
        runCurrent()
        assertEquals(noAdmission, model.state)
        assertEquals(0, reader.requests.size)
    }

    private class ControlledReader {
        var generation = 0
        val requests = ArrayDeque<Continuation<ConnectionServicesRead>>()

        fun captureSource(): ConnectionServicesSource {
            val captured = generation
            return ConnectionServicesSource(
                isCurrent = { captured == generation },
                read = { suspendCoroutine { requests.addLast(it) } },
            )
        }

        fun complete(read: ConnectionServicesRead) {
            requests.removeFirst().resume(read)
        }
    }

    private companion object {
        val empty = ConnectionServicesRead("[]")
        val populated = ConnectionServicesRead(
            """[{"id":"zeta","name":"Zeta","features":[{"name":"read","words":"Read items"}]}]""",
            mapOf("connect:zeta" to "Zeta disclosure"),
        )
        val loaded = ConnectionServicesState.Loaded(
            listOf(
                ConnectionServiceRow(
                    "zeta",
                    "Zeta",
                    listOf(ConnectionServiceFeature("read", "Read items")),
                    "Zeta disclosure",
                ),
            ),
        )
        val noAdmission = ConnectionServicesState.Host(
            SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE),
        )
    }
}
