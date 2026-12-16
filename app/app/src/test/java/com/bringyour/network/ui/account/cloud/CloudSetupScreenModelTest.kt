package com.bringyour.network.ui.account.cloud

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSignIns
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// One Google Cloud offer in the shape of the sdk's CloudSetup().Clouds (sdk testdata/app/cloud/clouds.json, whose whole
// bytes CloudSetupFirstPathTest reads).
private const val SDK_CLOUDS = """[{"cloud":"gcp","kinds":["indexer","indexer_enclave"],"kind_regions":{"indexer":["us-central1"],"indexer_enclave":["us-central1"]},"shapes":["cpu-2"],"sign_in":true}]"""

private class Listing : CloudSetupController {
    var active = true
    val reads = mutableListOf<(String?) -> Unit>()

    override fun current() = active

    override fun clouds(answer: (String?) -> Unit) {
        reads.add(answer)
    }
}

private fun regions(vararg kinds: Pair<String, List<String>>): String =
    kinds.joinToString(prefix = "{", postfix = "}") { (kind, list) -> "\"$kind\":${list.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }}" }

private fun offer(
    cloud: String = "gcp",
    kinds: List<String> = listOf("indexer"),
    kindRegions: String = regions(*kinds.map { it to listOf(if (cloud == "aws") "us-east-2" else "us-central1") }.toTypedArray()),
    shapes: List<String> = listOf("cpu-2"),
    signIn: String = "true",
): String = """{"cloud":"$cloud","kinds":${kinds.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }},"kind_regions":$kindRegions,"shapes":${shapes.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }},"sign_in":$signIn}"""

private fun offers(vararg offers: String) = offers.joinToString(prefix = "[", postfix = "]")

class CloudSetupScreenModelTest {
    private val main = ArrayDeque<() -> Unit>()
    private val model = CloudSetupScreenModel { main.addLast(it) }
    private val source = Listing()

    private fun read(json: String?, entry: CloudEntry = CloudEntry.INDEXER): CloudSetupUi {
        model.show(entry, source)
        assertSame(CloudSetupUi.Loading, model.ui)
        source.reads.last()(json)
        assertSame(CloudSetupUi.Loading, model.ui)
        main.removeFirst().invoke()
        return model.ui
    }

    private fun rows() = (model.ui as CloudSetupUi.Choices).rows

    private fun row() = rows().single()

    @Test
    fun `the sdk's offer shape reads as one row per cloud`() {
        read(SDK_CLOUDS)
        val google = row()
        assertEquals(CloudProvider.GOOGLE, google.provider)
        assertEquals(
            listOf(CloudKindOffer(CloudKind.INDEXER, listOf("us-central1")), CloudKindOffer(CloudKind.INDEXER_ENCLAVE, listOf("us-central1"))),
            google.kinds,
        )
        assertEquals(listOf("cpu-2"), google.shapes)
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, model.next(google))
    }

    @Test
    fun `missing or retired mobile capability stays Coming without a read`() {
        model.show(CloudEntry.INDEXER, null)
        assertSame(CloudSetupUi.Coming, model.ui)
        source.active = false
        model.show(CloudEntry.INDEXER, source)
        assertSame(CloudSetupUi.Coming, model.ui)
        assertTrue(source.reads.isEmpty())
    }

    @Test
    fun `Google always signs in first and AWS goes to the machine`() {
        read(offers(offer("aws"), offer()))
        val (google, aws) = rows()
        assertEquals(CloudProvider.GOOGLE, google.provider)
        assertEquals(CloudProvider.AWS, aws.provider)
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, model.next(google))
        assertEquals(CloudNext.MACHINE_CHOICES, model.next(aws))
        // AWS never signs in in the app, whatever its adapter offers
        read(offers(offer("aws", signIn = "false")))
        assertEquals(CloudNext.MACHINE_CHOICES, model.next(row()))
    }

    @Test
    fun `a Google offer this device cannot sign in to is not offered`() {
        assertSame(CloudSetupUi.Empty, read(offers(offer(signIn = "false"))))
        read(offers(offer(signIn = "false"), offer("aws")))
        assertEquals(CloudProvider.AWS, row().provider)
    }

    @Test
    fun `each entry shows only its kinds and drops a cloud with none`() {
        val json = offers(
            offer("aws", kinds = listOf("indexer", "indexer_enclave")),
            offer(kinds = listOf("agents_enclave", "indexer_enclave", "indexer")),
        )
        read(json, CloudEntry.INDEXER)
        assertEquals(listOf(CloudProvider.GOOGLE, CloudProvider.AWS), rows().map { it.provider })
        // in CL4's order, whatever the sdk's
        assertEquals(listOf(CloudKind.INDEXER, CloudKind.INDEXER_ENCLAVE), rows().first().kinds.map { it.kind })
        read(json, CloudEntry.STORE)
        assertEquals(listOf(CloudKind.INDEXER, CloudKind.INDEXER_ENCLAVE), rows().last().kinds.map { it.kind })
        read(json, CloudEntry.AGENTS)
        assertEquals(CloudProvider.GOOGLE, row().provider)
        assertEquals(listOf(CloudKind.AGENTS_ENCLAVE), row().kinds.map { it.kind })
        assertSame(CloudSetupUi.Empty, read(SDK_CLOUDS, CloudEntry.AGENTS))
    }

    @Test
    fun `a kind with no region runs nowhere and a cloud with no shape makes nothing`() {
        read(offers(offer(kinds = listOf("indexer", "indexer_enclave"), kindRegions = regions("indexer" to listOf("us-central1")))))
        assertEquals(listOf(CloudKind.INDEXER), row().kinds.map { it.kind })
        read(offers(offer(kinds = listOf("indexer", "indexer_enclave"), kindRegions = regions("indexer" to listOf("us-central1"), "indexer_enclave" to emptyList()))))
        assertEquals(listOf(CloudKind.INDEXER), row().kinds.map { it.kind })
        assertSame(CloudSetupUi.Empty, read(offers(offer(kindRegions = "{}"))))
        assertSame(CloudSetupUi.Empty, read(offers(offer(shapes = emptyList()))))
        // a region row for a kind not offered is no offer of it
        read(offers(offer(kindRegions = regions("indexer" to listOf("us-central1"), "agents_enclave" to listOf("us-central1")))))
        assertEquals(listOf(CloudKind.INDEXER), row().kinds.map { it.kind })
        assertSame(CloudSetupUi.Empty, read(offers(offer(kindRegions = regions("agents_enclave" to listOf("us-central1")))), CloudEntry.AGENTS))
    }

    @Test
    fun `AWS's enclaves run only in Ohio and Ireland`() {
        read(offers(offer("aws", kinds = listOf("agents_enclave"), kindRegions = regions("agents_enclave" to listOf("us-east-2", "eu-west-1")))), CloudEntry.AGENTS)
        assertEquals(listOf("us-east-2", "eu-west-1"), row().kinds.single().regions)
        // an indexer is a plain VM, which AWS may run anywhere it offers one
        read(offers(offer("aws", kinds = listOf("indexer"), kindRegions = regions("indexer" to listOf("ca-central-1")))))
        assertEquals(listOf("ca-central-1"), row().kinds.single().regions)
        for (bad in listOf(
            offer("aws", kinds = listOf("indexer", "indexer_enclave"), kindRegions = regions("indexer" to listOf("us-east-2"), "indexer_enclave" to listOf("eu-west-2"))),
            offer("aws", kinds = listOf("agents_enclave"), kindRegions = regions("agents_enclave" to listOf("us-east-2", "us-east-1"))),
            // the whole offer is checked, not only what the entry shows
            offer("aws", kinds = listOf("indexer", "agents_enclave"), kindRegions = regions("indexer" to listOf("us-east-2"), "agents_enclave" to listOf("us-west-2"))),
        )) {
            assertSame(CloudSetupUi.Unavailable, read(offers(bad)))
        }
    }

    @Test
    fun `only the sdk's empty list shows no offers`() {
        assertSame(CloudSetupUi.Empty, read("[]"))
        assertSame(CloudSetupUi.Empty, read(" [ ] "))
        for (json in listOf(null, "", "{}", "null", "[null]", "\"[]\"", """{"clouds":[]}""", """{"ok":true}""", "[", "[]]")) {
            assertSame(json, CloudSetupUi.Unavailable, read(json))
        }
    }

    @Test
    fun `a refusal keeps the sdk's code and words`() {
        val refused = read("""{"ok":false,"code":"CLOUD_NO_CORE","message":"CLOUD_NO_CORE: no core"}""") as CloudSetupUi.Refused
        assertEquals("CLOUD_NO_CORE", refused.answer.code)
        assertEquals("CLOUD_NO_CORE: no core", refused.answer.message)
        val nested = read("""{"refusal":{"code":"locked","retry_after_ms":80,"message":"Locked"}}""") as CloudSetupUi.Refused
        assertEquals("locked", nested.answer.code)
        assertEquals(80L, nested.answer.retryAfterMillis)
        // a read waits on no approval: an approval id is no listing
        assertSame(CloudSetupUi.Unavailable, read("""{"approval_id":"pending"}"""))
        assertSame(CloudSetupUi.Unavailable, read("""{"ok":"false","code":"x"}"""))
    }

    @Test
    fun `a new field is skipped and a missing or mistyped one refuses the listing`() {
        read(SDK_CLOUDS.replaceFirst("{", """{"future":{"extra":true},"""))
        assertEquals(CloudProvider.GOOGLE, row().provider)
        for (broken in listOf(
            SDK_CLOUDS.replace("\"sign_in\":true", "\"sign_in\":\"true\""),
            SDK_CLOUDS.replace("\"sign_in\":true", "\"sign_in\":null"),
            SDK_CLOUDS.replace("\"sign_in\":true", "\"sign_in\":1"),
            SDK_CLOUDS.replace(",\"sign_in\":true", ""),
            SDK_CLOUDS.replace("kind_regions", "regions"),
            SDK_CLOUDS.replace("\"shapes\":[\"cpu-2\"]", "\"shapes\":null"),
            SDK_CLOUDS.replace("\"kinds\":[\"indexer\",\"indexer_enclave\"]", "\"kinds\":null"),
            SDK_CLOUDS.replace("\"indexer\":[\"us-central1\"]", "\"indexer\":null"),
            SDK_CLOUDS.replace("\"cloud\":\"gcp\"", "\"cloud\":7"),
        )) {
            assertSame(broken, CloudSetupUi.Unavailable, read(broken))
        }
    }

    @Test
    fun `unknown duplicate and ill formed names refuse the entire snapshot before filtering`() {
        for (bad in listOf(
            offers(offer(cloud = "azure")),
            offers(offer(), offer()),
            offers(offer(kinds = listOf("indexer", "indexer"))),
            offers(offer(kinds = listOf("indexer", "other"))),
            offers(offer(kindRegions = regions("indexer" to listOf("us-central1"), "other" to listOf("us-central1")))),
            offers(offer(kindRegions = regions("indexer" to listOf("us-central1", "us-central1")))),
            offers(offer(kindRegions = regions("indexer" to listOf(" us-central1")))),
            offers(offer(kindRegions = regions("indexer" to listOf("")))),
            offers(offer(shapes = listOf("cpu-2", "cpu-2"))),
            offers(offer(shapes = listOf("cpu-2\n"))),
            // a malformed Google offer this device could not sign in to still refuses the listing
            offers(offer(signIn = "false", kinds = listOf("other")), offer("aws")),
        )) {
            assertSame(bad, CloudSetupUi.Unavailable, read(bad, CloudEntry.AGENTS))
        }
    }

    @Test
    fun `a duplicate callback cannot replace an already posted result`() {
        model.show(CloudEntry.INDEXER, source)
        val complete = source.reads.single()
        complete(null)
        complete(SDK_CLOUDS)
        assertEquals(1, main.size)
        main.removeFirst().invoke()
        assertSame(CloudSetupUi.Unavailable, model.ui)
        assertEquals(1, source.reads.size)
    }

    @Test
    fun `leaving or replacing the page discards answers even on the same controller`() {
        model.show(CloudEntry.INDEXER, source)
        val old = source.reads.single()
        model.show(CloudEntry.AGENTS, source)
        old(SDK_CLOUDS)
        main.removeFirst().invoke()
        assertSame(CloudSetupUi.Loading, model.ui)
        source.reads.last()(SDK_CLOUDS)
        model.hide()
        main.removeFirst().invoke()
        assertSame(CloudSetupUi.Coming, model.ui)
    }

    @Test
    fun `a device change between callback and publication discards the old listing`() {
        model.show(CloudEntry.INDEXER, source)
        source.reads.single()(SDK_CLOUDS)
        source.active = false
        main.removeFirst().invoke()
        assertSame(CloudSetupUi.Coming, model.ui)
        val replacement = Listing()
        model.show(CloudEntry.INDEXER, replacement)
        replacement.reads.single()(offers(offer("aws")))
        main.removeFirst().invoke()
        assertEquals(CloudProvider.AWS, row().provider)
    }

    @Test
    fun `an old row cannot select any next page after refresh device loss or disposal`() {
        read(SDK_CLOUDS)
        val old = row()
        read(SDK_CLOUDS)
        assertNull(model.next(old))
        val refreshed = row()
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, model.next(refreshed))
        source.active = false
        assertSame(CloudSetupUi.Coming, model.ui)
        assertNull(model.next(refreshed))
        model.hide()
        assertNull(model.next(refreshed))
    }

    @Test
    fun `copied bytes reach the store entry without retaining the buffer`() {
        val bytes = SDK_CLOUDS.encodeToByteArray()
        model.show(CloudEntry.STORE, source)
        val text = cloudListingText(failed = false) { CloudListingBytes(true, bytes, "", "") }
        bytes.fill(0)
        assertEquals(SDK_CLOUDS, text)
        source.reads.single()(text)
        assertSame(CloudSetupUi.Loading, model.ui)
        main.removeFirst().invoke()
        assertEquals(listOf(CloudKind.INDEXER, CloudKind.INDEXER_ENCLAVE), row().kinds.map { it.kind })
    }

    @Test
    fun `transport error null result and closing access never publish usable bytes`() {
        val failed = cloudListingText(failed = true) {
            throw AssertionError("A transport error must skip the native result")
        }
        assertSame(CloudSetupUi.Unavailable, read(failed))
        assertSame(CloudSetupUi.Unavailable, read(cloudListingText(false) { null }))
        assertSame(CloudSetupUi.Unavailable, read(cloudListingText(false) { throw IllegalStateException() }))
    }

    @Test
    fun `a negative byte callback preserves exact public text without accepting attached offers`() {
        val reason = "Offline \"work\"\nRetry later"
        val refusal = cloudListingText(false) {
            CloudListingBytes(false, SDK_CLOUDS.encodeToByteArray(), "offline", reason)
        }
        assertFalse(requireNotNull(refusal).contains("us-central1"))
        val state = read(refusal) as CloudSetupUi.Refused
        assertEquals("offline", state.answer.code)
        assertEquals(reason, state.answer.message)
    }

    @Test
    fun `strict UTF8 and unambiguous success are required before rendering choices`() {
        val valid = SDK_CLOUDS.encodeToByteArray()
        val broken = valid.copyOf()
        broken[SDK_CLOUDS.indexOf("us-central1")] = 0xff.toByte()
        for (bad in listOf(
            CloudListingBytes(true, null, null, null),
            CloudListingBytes(true, byteArrayOf(), "", ""),
            CloudListingBytes(true, broken, "", ""),
            CloudListingBytes(true, valid, "closed", ""),
            CloudListingBytes(true, valid, "", "Unavailable"),
        )) {
            assertSame(CloudSetupUi.Unavailable, read(cloudListingText(false) { bad }))
        }
    }

    private data class Observation(val member: String)

    private class VisitHarness {
        val main = ArrayDeque<() -> Unit>()
        val worker = ArrayDeque<Runnable>()
        val replies = mutableListOf<(String?) -> Unit>()
        var observed = Observation("A")
        var capable = true
        var reject = false
        var proofs = 0
        var proof: () -> Boolean = { true }
        var dispatch: ((String?) -> Unit) -> Unit = { replies.add(it) }
        val owner = CloudListingVisitOwner({ main.addLast(it) }) { task ->
            if (reject) throw java.util.concurrent.RejectedExecutionException()
            worker.addLast(task)
        }

        fun bind(): CloudListingBinding {
            val opening = observed
            return CloudListingBinding(
                sameObservation = { capable && observed === opening },
                verifiedForRead = {
                    proofs++
                    proof()
                },
                read = dispatch,
            )
        }

        fun show(binding: CloudListingBinding? = bind()) = owner.show(CloudEntry.STORE, binding)
        fun work() = worker.removeFirst().run()
        fun publish() = main.removeFirst().invoke()
        fun row() = (owner.ui as CloudSetupUi.Choices).rows.single()

        fun load() {
            show()
            work()
            replies.last()(SDK_CLOUDS)
            work()
            publish()
        }
    }

    @Test
    fun `a missing or already lost binding queues no worker read`() {
        val h = VisitHarness()
        h.show(null)
        assertSame(CloudSetupUi.Coming, h.owner.ui)
        h.capable = false
        h.show()
        h.capable = true
        assertSame(CloudSetupUi.Coming, h.owner.ui)
        h.publish()
        assertTrue(h.worker.isEmpty())
        assertEquals(0, h.proofs)
        assertTrue(h.replies.isEmpty())
    }

    @Test
    fun `only the worker verifies before dispatch and after the first copied answer`() {
        val h = VisitHarness()
        h.show()
        assertEquals(0, h.proofs)
        assertTrue(h.replies.isEmpty())
        h.work()
        assertEquals(1, h.proofs)
        val bytes = SDK_CLOUDS.encodeToByteArray()
        val answer = h.replies.single()
        answer(cloudListingText(false) { CloudListingBytes(true, bytes, "", "") })
        bytes.fill(0)
        answer(null)
        assertEquals(1, h.proofs)
        assertTrue(h.main.isEmpty())
        assertEquals(1, h.worker.size)
        h.work()
        assertEquals(2, h.proofs)
        assertSame(CloudSetupUi.Loading, h.owner.ui)
        h.publish()
        assertEquals(CloudProvider.GOOGLE, h.row().provider)
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, h.owner.next(h.row()))
        assertEquals(2, h.proofs)
        assertTrue(h.main.isEmpty())
    }

    @Test
    fun `an unobserved switch from A to B and back to A discards the queued publication`() {
        val h = VisitHarness()
        val opening = h.observed
        h.show()
        h.work()
        h.replies.single()(SDK_CLOUDS)
        h.work()
        h.observed = Observation("B")
        h.observed = Observation("A")
        assertEquals(opening, h.observed)
        assertFalse(opening === h.observed)
        h.publish()
        assertSame(CloudSetupUi.Coming, h.owner.ui)
        h.publish()
        assertSame(CloudSetupUi.Coming, h.owner.ui)
        assertTrue(h.worker.isEmpty())
    }

    @Test
    fun `a published listing and selection stay retired even if the original scope returns`() {
        val h = VisitHarness()
        h.load()
        val old = h.row()
        val opening = h.observed
        h.observed = Observation("B")
        assertNull(h.owner.next(old))
        h.observed = opening
        assertSame(CloudSetupUi.Coming, h.owner.ui)
        assertNull(h.owner.next(old))
        h.publish()
        assertSame(CloudSetupUi.Coming, h.owner.ui)
        h.load()
        assertNull(h.owner.next(old))
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, h.owner.next(h.row()))
    }

    @Test
    fun `queued cleanup after capability loss cannot retire a replacement visit`() {
        val h = VisitHarness()
        h.load()
        val first = h.row()
        h.capable = false
        assertSame(CloudSetupUi.Coming, h.owner.ui)
        h.capable = true
        h.show()
        h.publish()
        assertSame(CloudSetupUi.Loading, h.owner.ui)
        h.work()
        h.replies.last()(SDK_CLOUDS)
        h.work()
        h.publish()
        assertNull(h.owner.next(first))
        assertEquals(CloudProvider.GOOGLE, h.row().provider)
    }

    @Test
    fun `hiding before dispatch during a read or after copying stops further verification`() {
        val h = VisitHarness()
        h.show()
        h.owner.hide()
        h.work()
        assertEquals(0, h.proofs)
        assertTrue(h.replies.isEmpty())
        h.show()
        h.work()
        h.owner.hide()
        h.replies.single()(SDK_CLOUDS)
        assertTrue(h.worker.isEmpty())
        h.show()
        h.work()
        h.replies.last()(SDK_CLOUDS)
        h.owner.hide()
        h.work()
        assertEquals(2, h.proofs)
        assertTrue(h.main.isEmpty())
        assertSame(CloudSetupUi.Coming, h.owner.ui)
    }

    @Test
    fun `replacement with the very same binding still retires its pending reply`() {
        val h = VisitHarness()
        val binding = h.bind()
        h.show(binding)
        h.work()
        h.show(binding)
        h.work()
        h.replies.first()(SDK_CLOUDS)
        assertTrue(h.worker.isEmpty())
        assertSame(CloudSetupUi.Loading, h.owner.ui)
        h.replies.last()(null)
        h.work()
        h.publish()
        assertSame(CloudSetupUi.Unavailable, h.owner.ui)
    }

    @Test
    fun `failed or throwing credential checks retire before dispatch and after copying`() {
        for (afterCopy in listOf(false, true)) {
            for (throws in listOf(false, true)) {
                val h = VisitHarness()
                h.show()
                if (afterCopy) {
                    h.work()
                    h.replies.single()(SDK_CLOUDS)
                }
                h.proof = { if (throws) error("closed") else false }
                h.work()
                h.proof = { true }
                assertEquals(if (afterCopy) 1 else 0, h.replies.size)
                assertSame(CloudSetupUi.Coming, h.owner.ui)
                h.publish()
                assertTrue(h.main.isEmpty())
                assertTrue(h.worker.isEmpty())
                assertSame(CloudSetupUi.Coming, h.owner.ui)
            }
        }
    }

    @Test
    fun `a replaced observation retires queued work before it can recheck credentials`() {
        for (afterCopy in listOf(false, true)) {
            val h = VisitHarness()
            h.show()
            if (afterCopy) {
                h.work()
                h.replies.single()(SDK_CLOUDS)
            }
            h.observed = Observation("B")
            h.observed = Observation("A")
            h.work()
            assertEquals(if (afterCopy) 1 else 0, h.proofs)
            assertEquals(if (afterCopy) 1 else 0, h.replies.size)
            h.publish()
            assertSame(CloudSetupUi.Coming, h.owner.ui)
            assertTrue(h.main.isEmpty())
            assertTrue(h.worker.isEmpty())
        }
    }

    @Test
    fun `the same observation is checked on both sides of each credential read`() {
        for (afterCopy in listOf(false, true)) {
            val h = VisitHarness()
            h.show()
            if (afterCopy) {
                h.work()
                h.replies.single()(SDK_CLOUDS)
            }
            h.proof = {
                h.observed = Observation("A")
                true
            }
            h.work()
            assertEquals(if (afterCopy) 1 else 0, h.replies.size)
            assertSame(CloudSetupUi.Coming, h.owner.ui)
            h.publish()
            assertTrue(h.main.isEmpty())
        }
    }

    @Test
    fun `a rejected worker cannot release the copied listing or trigger another attempt`() {
        for (afterCopy in listOf(false, true)) {
            val h = VisitHarness()
            h.reject = !afterCopy
            h.show()
            if (afterCopy) {
                h.work()
                h.reject = true
                h.replies.single()(SDK_CLOUDS)
            }
            h.reject = false
            h.publish()
            assertSame(CloudSetupUi.Unavailable, h.owner.ui)
            assertEquals(if (afterCopy) 1 else 0, h.proofs)
            assertTrue(h.worker.isEmpty())
            assertTrue(h.main.isEmpty())
        }
    }

    @Test
    fun `a synchronous read failure and a racing callback settle once in arrival order`() {
        for (answered in listOf(false, true)) {
            val h = VisitHarness()
            h.dispatch = { callback ->
                h.replies.add(callback)
                if (answered) callback(SDK_CLOUDS)
                error("closed")
            }
            h.show()
            h.work()
            h.replies.single()(SDK_CLOUDS)
            assertEquals(1, h.worker.size)
            h.work()
            h.publish()
            if (answered) assertEquals(CloudProvider.GOOGLE, h.row().provider)
            else assertSame(CloudSetupUi.Unavailable, h.owner.ui)
            assertEquals(2, h.proofs)
            assertTrue(h.main.isEmpty())
            assertTrue(h.worker.isEmpty())
        }
    }

    private class AdmissionHarness {
        val main = ArrayDeque<() -> Unit>()
        val worker = ArrayDeque<Runnable>()
        val calls = mutableListOf<String>()
        val replies = mutableListOf<(String?) -> Unit>()
        val first = Any()
        val signIns = SidecarSignIns<Any>().apply { set(first) }
        var state: SidecarHostState = SidecarHostState.Online
        var device: Any? = first
        var network = "network"
        var member = "member"
        var generation = Any()
        var capable = true
        var rejected = false
        var hostQueries = 0
        var retrieve: () -> Boolean = { true }
        var credential: () -> Boolean = { true }
        var current: () -> Boolean = { true }
        private var working = false

        private fun record(call: String) {
            assertTrue(working)
            calls.add(call)
        }

        val admission = CloudListingAdmission<Any>(
            post = { main.addLast(it) },
            worker = { task ->
                if (rejected) throw java.util.concurrent.RejectedExecutionException()
                worker.addLast(task)
            },
            state = {
                hostQueries++
                state
            },
            device = {
                hostQueries++
                device
            },
            network = {
                hostQueries++
                network
            },
            signIn = { captured ->
                hostQueries++
                signIns.bind<Any>(captured, { device === captured }, { error("no API lookup") })
            },
            enrollment = { captured ->
                record("enroll")
                assertSame(device, captured)
                val observed = generation
                if (!retrieve()) null else SidecarMemberEnrollment(
                    expectedMemberId = member,
                    generation = 1L,
                    isCurrent = {
                        record("current")
                        current()
                    },
                    sameCredentialMember = {
                        record("credential")
                        credential()
                    },
                    isObservationCurrent = { observed === generation },
                )
            },
        )

        private val read: (Any, (String?) -> Unit) -> Unit = { captured, copied ->
            record("read")
            assertSame(first, captured)
            replies.add(copied)
        }

        fun show(enabled: Boolean = true, requestNetwork: String = "network", requestMember: String = "member") {
            admission.show(CloudEntry.STORE, requestNetwork, requestMember, { capable }, if (enabled) read else null)
        }

        fun work() {
            working = true
            try {
                worker.removeFirst().run()
            } finally {
                working = false
            }
        }

        fun publish() = main.removeFirst().invoke()

        fun open() {
            show()
            work()
            publish()
        }

        fun load(): CloudRow {
            open()
            work()
            replies.last()(SDK_CLOUDS)
            work()
            publish()
            return (admission.ui as CloudSetupUi.Choices).rows.single()
        }
    }

    @Test
    fun `missing capability or route identity skips host access and admission`() {
        val h = AdmissionHarness()
        h.show(enabled = false)
        h.show(requestNetwork = "")
        h.show(requestMember = " ")
        h.capable = false
        h.show()
        assertEquals(0, h.hostQueries)
        assertTrue(h.worker.isEmpty())
        assertTrue(h.calls.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `the host must run with the exact signed in network before queuing enrollment`() {
        val h = AdmissionHarness()
        for (state in listOf(
            SidecarHostState.Off, SidecarHostState.NotSignedIn, SidecarHostState.Paused,
            SidecarHostState.Starting, SidecarHostState.Locked, SidecarHostState.Revoked,
            SidecarHostState.Unenrolled("expired"), SidecarHostState.Unavailable("closed"),
        )) {
            h.state = state
            h.show()
        }
        h.state = SidecarHostState.Online
        h.show(requestNetwork = "another")
        h.device = null
        h.show()
        h.device = h.first
        h.signIns.end(h.first)
        h.show()
        assertTrue(h.worker.isEmpty())
        assertTrue(h.calls.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `real enrollment verifies the captured member on the read worker around the copied answer`() {
        val h = AdmissionHarness()
        h.state = SidecarHostState.Offline("offline")
        h.show()
        assertTrue(h.calls.isEmpty())
        h.work()
        assertEquals(listOf("enroll"), h.calls)
        h.publish()
        assertSame(CloudSetupUi.Loading, h.admission.ui)
        h.work()
        val before = listOf("enroll", "current", "credential", "current", "read")
        assertEquals(before, h.calls)
        val copied = cloudListingText(false) { CloudListingBytes(true, SDK_CLOUDS.encodeToByteArray(), "", "") }
        h.replies.single()(copied)
        assertEquals(before, h.calls)
        h.work()
        assertSame(CloudSetupUi.Loading, h.admission.ui)
        h.publish()
        val row = (h.admission.ui as CloudSetupUi.Choices).rows.single()
        assertEquals(CloudProvider.GOOGLE, row.provider)
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, h.admission.next(row))
        assertEquals(before + listOf("current", "credential", "current"), h.calls)
    }

    @Test
    fun `an absent mismatched or closing enrollment never reaches the read`() {
        for (mode in listOf("absent", "mismatch", "error", "replaced")) {
            val h = AdmissionHarness()
            when (mode) {
                "absent" -> h.retrieve = { false }
                "mismatch" -> h.member = "another"
                "error" -> h.retrieve = { error("closed") }
                "replaced" -> h.retrieve = {
                    h.generation = Any()
                    true
                }
            }
            h.open()
            assertEquals(listOf("enroll"), h.calls)
            assertTrue(h.worker.isEmpty())
            assertSame(CloudSetupUi.Coming, h.admission.ui)
        }
    }

    @Test
    fun `a fresh sign in on the same device supersedes enrollment still in the queue`() {
        val h = AdmissionHarness()
        h.show()
        h.signIns.end(h.first)
        h.signIns.set(h.first)
        h.work()
        h.publish()
        assertTrue(h.calls.isEmpty())
        assertTrue(h.worker.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `a delivered loss while pending stays retired after the same network returns`() {
        val h = AdmissionHarness()
        h.show()
        h.network = "another"
        h.admission.observationChanged()
        h.network = "network"
        h.work()
        assertTrue(h.calls.isEmpty())
        assertTrue(h.main.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `a replacement can publish before a previous enrollment without being cleared`() {
        val h = AdmissionHarness()
        h.show()
        h.work()
        h.show()
        h.work()
        h.main.removeLast().invoke()
        h.publish()
        assertSame(CloudSetupUi.Loading, h.admission.ui)
        h.work()
        assertEquals(1, h.replies.size)
        assertTrue(h.worker.isEmpty())
    }

    @Test
    fun `a new running enrollment between worker capture and main admission blocks dispatch`() {
        val h = AdmissionHarness()
        h.show()
        h.work()
        h.generation = Any()
        h.publish()
        h.publish()
        assertSame(CloudSetupUi.Coming, h.admission.ui)
        assertEquals(listOf("enroll"), h.calls)
        assertTrue(h.worker.isEmpty())
    }

    @Test
    fun `member credential changes before or after dispatch cannot admit a cloud listing`() {
        for (afterCopy in listOf(false, true)) {
            val h = AdmissionHarness()
            h.open()
            if (afterCopy) {
                h.work()
                h.replies.single()(SDK_CLOUDS)
            }
            h.credential = { false }
            h.work()
            h.publish()
            assertSame(CloudSetupUi.Coming, h.admission.ui)
            assertEquals(if (afterCopy) 1 else 0, h.replies.size)
            assertEquals("credential", h.calls.last())
            assertTrue(h.worker.isEmpty())
        }
    }

    @Test
    fun `a sign out while rechecking the copied reply retires the verified enrollment`() {
        val h = AdmissionHarness()
        h.open()
        h.work()
        h.replies.single()(SDK_CLOUDS)
        h.credential = {
            h.signIns.end(h.first)
            h.signIns.set(h.first)
            true
        }
        h.work()
        h.publish()
        assertSame(CloudSetupUi.Coming, h.admission.ui)
        assertEquals(listOf("current", "credential", "current"), h.calls.takeLast(3))
        assertTrue(h.worker.isEmpty())
        assertTrue(h.main.isEmpty())
    }

    @Test
    fun `a canceled opening cannot admit a captured member on the same host after reopening`() {
        val h = AdmissionHarness()
        h.show()
        h.work()
        h.admission.hide()
        h.publish()
        assertSame(CloudSetupUi.Coming, h.admission.ui)
        assertTrue(h.worker.isEmpty())
        assertEquals(listOf("enroll"), h.calls)
        val row = h.load()
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, h.admission.next(row))
        assertEquals(1, h.replies.size)
    }

    @Test
    fun `host and enrollment replacements between copy and main publication discard the answer`() {
        for (change in listOf("host", "signIn", "network", "device", "generation", "capability")) {
            val h = AdmissionHarness()
            h.open()
            h.work()
            h.replies.single()(SDK_CLOUDS)
            h.work()
            when (change) {
                "host" -> h.state = SidecarHostState.Revoked
                "signIn" -> h.signIns.set(h.first)
                "network" -> h.network = "other"
                "device" -> h.device = Any()
                "generation" -> h.generation = Any()
                "capability" -> h.capable = false
            }
            h.publish()
            assertSame(CloudSetupUi.Coming, h.admission.ui)
            h.publish()
            assertTrue(h.worker.isEmpty())
            assertTrue(h.main.isEmpty())
        }
    }

    @Test
    fun `a host observation retracts the displayed listing without another answer or tap`() {
        val h = AdmissionHarness()
        val row = h.load()
        h.admission.observationChanged()
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, h.admission.next(row))
        h.state = SidecarHostState.Paused
        h.admission.observationChanged()
        h.state = SidecarHostState.Online
        assertSame(CloudSetupUi.Coming, h.admission.ui)
        assertNull(h.admission.next(row))
        h.publish()
        assertTrue(h.worker.isEmpty())
        assertEquals(1, h.replies.size)
    }

    @Test
    fun `rejected admission and lost capability clear previous rows without another lookup`() {
        val h = AdmissionHarness()
        val row = h.load()
        val queries = h.hostQueries
        h.show(enabled = false)
        assertEquals(queries, h.hostQueries)
        assertNull(h.admission.next(row))
        h.rejected = true
        h.show()
        assertSame(CloudSetupUi.Coming, h.admission.ui)
        assertTrue(h.main.isEmpty())
        assertTrue(h.worker.isEmpty())
        assertEquals(1, h.replies.size)
    }

    private class ListingMain : CoroutineDispatcher() {
        val queue = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue.addLast(block)
        }

        fun drain() {
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }
    }

    private class ObservedListing {
        val main = ListingMain()
        val lifetime = Job()
        private var failure: Throwable? = null
        private val scope = CoroutineScope(lifetime + main + CoroutineExceptionHandler { _, error -> failure = error })
        val worker = ArrayDeque<Runnable>()
        val first = Any()
        val state = MutableStateFlow<SidecarHostState>(SidecarHostState.Online)
        val device = MutableStateFlow<Any?>(first)
        val signIns = SidecarSignIns<Any>().apply { set(first) }
        val generation = MutableStateFlow(Any())
        private var observingSignIn = 0
        var resolvedFlows = 0
        var posted = 0
        var enrolled = true
        var credentialMatches = true
        var lookups = 0
        var proofs = 0
        val responses = mutableListOf<(String?) -> Unit>()

        val admission = CloudListingAdmission<Any>(
            post = { task ->
                posted++
                main.queue.addLast(Runnable { task() })
            },
            worker = { worker.addLast(it) },
            state = { state.value },
            device = { device.value },
            network = { "network" },
            signIn = { captured -> signIns.bind<Any>(captured, { device.value === captured }, { null }) },
            enrollment = {
                lookups++
                val observed = generation.value
                if (!enrolled) null else SidecarMemberEnrollment(
                    expectedMemberId = "member",
                    generation = 1L,
                    isCurrent = { true },
                    sameCredentialMember = {
                        proofs++
                        credentialMatches
                    },
                    isObservationCurrent = { observed === generation.value },
                )
            },
            changes = CloudListingChanges(
                scope = scope,
                main = main,
                state = {
                    resolvedFlows++
                    state
                },
                device = {
                    resolvedFlows++
                    device
                },
                signIns = {
                    resolvedFlows++
                    signIns.changes.onStart { observingSignIn++ }.onCompletion { observingSignIn-- }
                },
                enrollments = {
                    resolvedFlows++
                    generation.map { Unit }
                },
            ),
        )

        private val read: (Any, (String?) -> Unit) -> Unit = { captured, copied ->
            assertSame(first, captured)
            responses.add(copied)
        }

        fun show(enabled: Boolean = true) {
            admission.show(CloudEntry.INDEXER, "network", "member", { true }, if (enabled) read else null)
        }

        fun drain() {
            main.drain()
            assertNull(failure)
        }

        fun subscriptions(expected: Int) {
            assertEquals(expected, lifetime.children.count())
            assertEquals(expected, state.subscriptionCount.value)
            assertEquals(expected, device.subscriptionCount.value)
            assertEquals(expected, observingSignIn)
            assertEquals(expected, generation.subscriptionCount.value)
        }

        fun work() = worker.removeFirst().run()

        fun open() {
            show()
            drain()
            subscriptions(1)
            work()
            drain()
            work()
        }

        fun finish(): CloudRow {
            responses.last()(SDK_CLOUDS)
            work()
            drain()
            return (admission.ui as CloudSetupUi.Choices).rows.single()
        }

        fun load(): CloudRow {
            open()
            return finish()
        }
    }

    @Test
    fun `missing operation and canceled parent resolve no flows and admit no worker`() {
        val h = ObservedListing()
        h.show(enabled = false)
        h.drain()
        h.subscriptions(0)
        h.lifetime.cancel()
        h.show()
        h.drain()
        h.subscriptions(0)
        assertEquals(0, h.resolvedFlows)
        assertEquals(0, h.lookups)
        assertTrue(h.worker.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `cancellation before first dispatcher turn cleans the opening before enrollment runs`() {
        val h = ObservedListing()
        h.show()
        h.lifetime.cancel()
        h.drain()
        h.subscriptions(0)
        assertEquals(0, h.resolvedFlows)
        assertEquals(1, h.posted)
        h.work()
        assertEquals(0, h.lookups)
        assertTrue(h.main.queue.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `initial flow deliveries and runnable state changes do not duplicate a listing`() {
        val h = ObservedListing()
        val row = h.load()
        h.state.value = SidecarHostState.Offline("offline")
        h.drain()
        h.state.value = SidecarHostState.Online
        h.drain()
        h.subscriptions(1)
        assertEquals(4, h.resolvedFlows)
        assertEquals(1, h.lookups)
        assertEquals(1, h.responses.size)
        assertEquals(2, h.proofs)
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, h.admission.next(row))
        h.admission.hide()
        h.drain()
        h.subscriptions(0)
    }

    @Test
    fun `each real observer input retires a published row without a callback or tap`() {
        for (input in listOf("state", "device", "signIn", "enrollment")) {
            val h = ObservedListing()
            val row = h.load()
            when (input) {
                "state" -> h.state.value = SidecarHostState.Revoked
                "device" -> h.device.value = Any()
                "signIn" -> {
                    h.signIns.end(h.first)
                    h.signIns.set(h.first)
                }
                "enrollment" -> h.generation.value = Any()
            }
            h.drain()
            h.subscriptions(0)
            assertEquals(1, h.responses.size)
            assertTrue(h.worker.isEmpty())
            assertSame(CloudSetupUi.Coming, h.admission.ui)
            assertNull(h.admission.next(row))
        }
    }

    @Test
    fun `old observer completion on main cannot clear a replacement on the same device`() {
        val h = ObservedListing()
        val first = h.load()
        h.open()
        assertEquals(8, h.resolvedFlows)
        assertSame(CloudSetupUi.Loading, h.admission.ui)
        val replacement = h.finish()
        assertNull(h.admission.next(first))
        assertEquals(CloudNext.GOOGLE_DISCLOSURE, h.admission.next(replacement))
        assertEquals(2, h.responses.size)
        h.subscriptions(1)
        h.lifetime.cancel()
        h.drain()
        h.subscriptions(0)
        assertNull(h.admission.next(replacement))
    }

    @Test
    fun `a delivered sign in replacement stops queued enrollment even after the device returns`() {
        val h = ObservedListing()
        h.show()
        h.drain()
        h.subscriptions(1)
        h.signIns.end(h.first)
        h.signIns.set(h.first)
        h.drain()
        h.subscriptions(0)
        h.work()
        assertEquals(0, h.lookups)
        assertTrue(h.main.queue.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `parent cancellation refuses a queued copied result before observer cleanup runs`() {
        val h = ObservedListing()
        h.open()
        h.responses.single()(SDK_CLOUDS)
        h.work()
        h.lifetime.cancel()
        // The model's publication was queued before coroutine cancellation.
        h.main.queue.removeFirst().run()
        assertSame(CloudSetupUi.Coming, h.admission.ui)
        h.drain()
        h.subscriptions(0)
        assertEquals(2, h.proofs)
        assertTrue(h.worker.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `a missing enrollment releases every subscription and a fresh showing can retry`() {
        val h = ObservedListing()
        h.enrolled = false
        h.show()
        h.drain()
        h.subscriptions(1)
        h.work()
        h.drain()
        h.subscriptions(0)
        assertTrue(h.worker.isEmpty())
        assertTrue(h.responses.isEmpty())
        h.enrolled = true
        assertEquals(CloudProvider.GOOGLE, h.load().provider)
        assertEquals(2, h.lookups)
        h.admission.hide()
        h.drain()
        h.subscriptions(0)
    }

    @Test
    fun `a failed post copy credential proof releases observers without another host emission`() {
        val h = ObservedListing()
        h.open()
        h.responses.single()(SDK_CLOUDS)
        h.credentialMatches = false
        h.work()
        h.drain()
        h.subscriptions(0)
        assertEquals(2, h.proofs)
        assertTrue(h.worker.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }

    @Test
    fun `withdrawing the operation hides the visit and detaches before a late answer`() {
        val h = ObservedListing()
        h.open()
        h.show(enabled = false)
        h.responses.single()(SDK_CLOUDS)
        h.drain()
        h.subscriptions(0)
        assertEquals(4, h.resolvedFlows)
        assertEquals(1, h.proofs)
        assertTrue(h.worker.isEmpty())
        assertSame(CloudSetupUi.Coming, h.admission.ui)
    }
}
