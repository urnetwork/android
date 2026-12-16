package com.bringyour.network.ui.account.cloud

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSignIns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CL1's first path on this app (DESIGN-UI CL1; AN-131): CloudSetupViewModel
 * opens a visit through the member-bound admission (CloudListingAdmission,
 * as SdkCloudListingAdmission builds it), whose read is the sdk's
 * CloudSetup().Clouds; sdkCloudListingCallback copies the answer's bytes
 * (cloudListingText) and CL1's model decodes them into the page's cards.
 * The answers are the sdk's own goldens (testdata/app/cloud, from
 * TestAppCloudCloudsGolden: the wizard over the root's GCP and AWS adapters,
 * and the empty list while no adapter is registered), so the bytes are the
 * ones the sdk writes. Only the gomobile call itself is left out: a JVM test
 * cannot load the AAR's native library (ANDROID-UI.md 1.4).
 */
class CloudSetupFirstPathTest {
    private val gcpRegions = listOf("us-central1", "europe-west3", "europe-west4", "asia-southeast1")
    private val awsRegions = listOf("us-east-2", "eu-west-1")
    private val shapes = listOf("cpu-2", "cpu-4", "cpu-8")

    private fun golden(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/cloud/$name.json")) { name }.use { it.readBytes() }

    /** The host as SdkSidecarHost answers it for one running Sidecar under one sign-in and enrollment. */
    private class Host(private val answer: ByteArray) {
        val main = ArrayDeque<() -> Unit>()
        val worker = ArrayDeque<Runnable>()
        val sidecar = Any()
        val signIns = SidecarSignIns<Any>().apply { set(sidecar) }
        var reads = 0

        val admission = CloudListingAdmission<Any>(
            post = { main.addLast(it) },
            worker = { worker.addLast(it) },
            state = { SidecarHostState.Online },
            device = { sidecar },
            network = { "network" },
            signIn = { captured -> signIns.bind<Any>(captured, { captured === sidecar }, { error("no API lookup") }) },
            enrollment = {
                SidecarMemberEnrollment(
                    expectedMemberId = "member",
                    generation = 1L,
                    isCurrent = { true },
                    sameCredentialMember = { true },
                    isObservationCurrent = { true },
                )
            },
        )

        // CloudSetup().Clouds answering SidecarBytes{Ok: true, Data}, copied as sdkCloudListingCallback copies it
        private val read: (Any, (String?) -> Unit) -> Unit = { captured, copied ->
            assertSame(sidecar, captured)
            reads += 1
            copied(cloudListingText(failed = false) { CloudListingBytes(true, answer.copyOf(), "", "") })
        }

        fun show(entry: CloudEntry): CloudSetupUi {
            admission.show(entry, "network", "member", { true }, read)
            while (main.isNotEmpty() || worker.isNotEmpty()) {
                worker.removeFirstOrNull()?.run()
                main.removeFirstOrNull()?.invoke()
            }
            return admission.ui
        }
    }

    @Test
    fun theSdksOffersDrawEachCloudWithWhatItMakesForTheEntry() {
        val host = Host(golden("clouds"))
        val indexer = host.show(CloudEntry.INDEXER) as CloudSetupUi.Choices
        assertEquals(1, host.reads)
        val (google, aws) = indexer.rows
        assertEquals(CloudProvider.GOOGLE, google.provider)
        assertEquals(
            listOf(CloudKindOffer(CloudKind.INDEXER, gcpRegions), CloudKindOffer(CloudKind.INDEXER_ENCLAVE, gcpRegions)),
            google.kinds,
        )
        assertEquals(shapes, google.shapes)
        assertEquals(CloudProvider.AWS, aws.provider)
        assertEquals(
            listOf(CloudKindOffer(CloudKind.INDEXER, awsRegions), CloudKindOffer(CloudKind.INDEXER_ENCLAVE, awsRegions)),
            aws.kinds,
        )
        assertEquals(shapes, aws.shapes)
        // Google signs in on this device first (CL2); AWS goes to the machine and signs in at Create (CL4, CL3)
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, host.admission.next(google))
        assertEquals(CloudNext.MACHINE_CHOICES, host.admission.next(aws))

        // ST6's store indexer: the indexer and the indexer enclave, either of which may hold the store
        val store = host.show(CloudEntry.STORE) as CloudSetupUi.Choices
        assertEquals(indexer.rows.map { it.kinds }, store.rows.map { it.kinds })

        // T3's remote harness: an agents' enclave alone, on both clouds
        val agents = host.show(CloudEntry.AGENTS) as CloudSetupUi.Choices
        assertEquals(listOf(CloudProvider.GOOGLE, CloudProvider.AWS), agents.rows.map { it.provider })
        assertEquals(
            listOf(listOf(CloudKindOffer(CloudKind.AGENTS_ENCLAVE, gcpRegions)), listOf(CloudKindOffer(CloudKind.AGENTS_ENCLAVE, awsRegions))),
            agents.rows.map { it.kinds },
        )
        assertEquals(3, host.reads)
    }

    @Test
    fun aDeviceWithNoCloudAdapterSaysSoAndOffersNothing() {
        val host = Host(golden("clouds-none"))
        for (entry in CloudEntry.entries) {
            assertSame(CloudSetupUi.Empty, host.show(entry))
        }
        assertEquals(CloudEntry.entries.size, host.reads)
    }

    @Test
    fun anotherMembersPageReadsNothing() {
        val host = Host(golden("clouds"))
        host.admission.show(CloudEntry.INDEXER, "network", "someone-else", { true }) { _, _ -> host.reads += 1 }
        while (host.main.isNotEmpty() || host.worker.isNotEmpty()) {
            host.worker.removeFirstOrNull()?.run()
            host.main.removeFirstOrNull()?.invoke()
        }
        assertSame(CloudSetupUi.Coming, host.admission.ui)
        assertEquals(0, host.reads)
        assertTrue(host.main.isEmpty())
    }
}
