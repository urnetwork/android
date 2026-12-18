package com.bringyour.network

import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The network country followed off the main thread (Play Android vitals,
 * factury crash/android A18): the default network callback's reads
 * (TelephonyManager.networkCountryIso, ISub.getDefaultSubId over binder;
 * anr-836ce065) and its report to the sdk (Sdk.setNetworkCountryCode;
 * anr-db6f8e58) ran on the main thread, the callback's for every capability
 * change of a cellular default network. NetworkCountryFollower runs them on
 * the network country's thread, in order, after the startup's report, and the
 * whitelist probe's reads after a failed connect there too. That the callback
 * is registered with that thread's handler is NetworkCountryOffMainWiringTest's.
 *
 * The main thread here is one thread ("test-main"), the network country's
 * another ("network-country"), the startup's a third ("app-startup"); every
 * ordering is forced with latches, never with sleeps.
 */
class NetworkCountryOffMainTest {
    companion object {
        private const val MAIN_THREAD = "test-main"
        private const val COUNTRY_THREAD = NETWORK_COUNTRY_THREAD_NAME
        private const val STARTUP_THREAD = "app-startup"

        private fun awaitLatch(latch: CountDownLatch) {
            assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
        }
    }

    private lateinit var main: ExecutorService
    private lateinit var countryExecutor: ExecutorService

    // what ran, with its thread, in order
    private val events = Collections.synchronizedList(mutableListOf<String>())

    // the device as the platform answers it
    @Volatile
    private var cellular = false

    @Volatile
    private var networkCountryIso: String? = "ru"

    // while set, the country's read waits on it, as on a busy system server,
    // after counting down countryReadStarted
    @Volatile
    private var countryReadGate: CountDownLatch? = null
    private val countryReadStarted = CountDownLatch(1)

    // while set, the sdk's report waits on it, after counting down reportStarted
    @Volatile
    private var reportGate: CountDownLatch? = null
    private val reportStarted = CountDownLatch(1)

    @Before
    fun startThreads() {
        main = Executors.newSingleThreadExecutor { Thread(it, MAIN_THREAD) }
        countryExecutor = Executors.newSingleThreadExecutor { Thread(it, COUNTRY_THREAD) }
    }

    @After
    fun stopThreads() {
        countryReadGate?.countDown()
        reportGate?.countDown()
        countryExecutor.shutdownNow()
        main.shutdownNow()
    }

    private fun <T> onMain(work: () -> T): T = main.submit(Callable(work)).get(10, TimeUnit.SECONDS)

    private fun drain() {
        countryExecutor.submit {}.get(10, TimeUnit.SECONDS)
        onMain {}
        countryExecutor.submit {}.get(10, TimeUnit.SECONDS)
    }

    private fun thread() = Thread.currentThread().name

    /** TelephonyManager.networkCountryIso, as the platform answers it. */
    private fun readCountry(): String? {
        events += "country read on ${thread()}"
        countryReadGate?.let {
            countryReadStarted.countDown()
            awaitLatch(it)
        }
        return networkCountryIso
    }

    // the application's reporter: the startup's report and the follower's
    private val reporter = NetworkCountryReporter(
        readNetworkCountryIso = { readCountry() },
        report = { countryCode ->
            reportGate?.let {
                reportStarted.countDown()
                awaitLatch(it)
            }
            events += "report \"$countryCode\" on ${thread()}"
        },
    )

    private fun newFollower() = NetworkCountryFollower(
        reporter = reporter,
        isActiveNetworkCellular = {
            events += "active network on ${thread()}"
            cellular
        },
        readNetworkCountryIso = { readCountry() },
        countryThread = countryExecutor,
    )

    /** The startup's report, on a startup thread, before anything follows (prepareSdkStartup). */
    private fun reportAtStartup() {
        thread(name = STARTUP_THREAD) { reporter.defaultNetworkChanged(cellular) }.join()
    }

    // the startup's report first, then the current network's and the
    // callback's, each read and reported on the network country's thread, in
    // the order asked, with the same values. Before: all on the main thread
    // (the callback was delivered on the main looper)
    @Test
    fun theCallbacksReadsAndReportsRunOnTheCountryThreadInOrder() {
        val follower = newFollower()
        reportAtStartup()
        // the country thread waits until the main thread has asked everything
        val held = CountDownLatch(1)
        countryExecutor.execute { awaitLatch(held) }
        onMain {
            follower.follow { events += "register on ${thread()}" }
            // the callback's deliveries: a cellular default network, then it is lost
            follower.defaultNetworkChanged(isCellular = true)
            follower.defaultNetworkChanged(isCellular = false)
        }
        held.countDown()
        drain()
        assertEquals(
            listOf(
                "report \"\" on $STARTUP_THREAD",
                "register on $MAIN_THREAD",
                // Wi-Fi as at the startup: nothing new to report
                "active network on $COUNTRY_THREAD",
                "country read on $COUNTRY_THREAD",
                "report \"ru\" on $COUNTRY_THREAD",
                "report \"\" on $COUNTRY_THREAD",
            ),
            events.toList(),
        )
    }

    // the country's read waits (anr-836ce065: ISub.getDefaultSubId on a busy
    // system server): the main thread runs meanwhile, and the report follows
    // the read on the country thread. Before: the main thread waited in it
    @Test
    fun theMainThreadRunsWhileTheCountryIsRead() {
        val follower = newFollower()
        reportAtStartup()
        val gate = CountDownLatch(1)
        countryReadGate = gate
        onMain { follower.defaultNetworkChanged(isCellular = true) }
        awaitLatch(countryReadStarted)
        onMain { events += "main ran" }
        gate.countDown()
        drain()
        assertEquals(
            listOf(
                "report \"\" on $STARTUP_THREAD",
                "country read on $COUNTRY_THREAD",
                "main ran",
                "report \"ru\" on $COUNTRY_THREAD",
            ),
            events.toList(),
        )
    }

    // the sdk takes its time with the report (anr-db6f8e58: the main thread
    // in Sdk.setNetworkCountryCode): the main thread runs meanwhile. Before:
    // the main thread waited in it
    @Test
    fun theMainThreadRunsWhileTheSdkTakesTheReport() {
        val follower = newFollower()
        reportAtStartup()
        val gate = CountDownLatch(1)
        reportGate = gate
        onMain { follower.defaultNetworkChanged(isCellular = true) }
        awaitLatch(reportStarted)
        onMain { events += "main ran" }
        gate.countDown()
        drain()
        assertEquals(
            listOf(
                "report \"\" on $STARTUP_THREAD",
                "country read on $COUNTRY_THREAD",
                "main ran",
                "report \"ru\" on $COUNTRY_THREAD",
            ),
            events.toList(),
        )
    }

    // a failed connect: the whitelist probe gets the data path and the
    // network country as read on the country thread, and claims its run
    // there (maybeRunWhitelistProbe). Before: read on the main thread
    @Test
    fun aFailedConnectReadsTheDataPathAndTheCountryOnTheCountryThread() {
        val follower = newFollower()
        cellular = true
        onMain {
            follower.connectFailed { isCellular, countryIso ->
                events += "probe ($isCellular, $countryIso) on ${thread()}"
            }
        }
        drain()
        assertEquals(
            listOf(
                "active network on $COUNTRY_THREAD",
                "country read on $COUNTRY_THREAD",
                "probe (true, ru) on $COUNTRY_THREAD",
            ),
            events.toList(),
        )
    }
}
