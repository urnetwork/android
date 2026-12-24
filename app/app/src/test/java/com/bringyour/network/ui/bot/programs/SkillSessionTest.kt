package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosure
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosureReceipt
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosures
import java.util.Base64
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same personal replies for the session tests and the complete Compose flow. */
internal class SkillFixtureSource : SkillGateway {
    private val pin = "a".repeat(40)
    private val next = "b".repeat(40)
    private val digest = "d".repeat(64)
    private val tree = Base64.getEncoder().encodeToString(ByteArray(32) { 1 })
    private val offer = """{"provider":"hippius","label":"AP","price_per_hour":120000000,"model_price":{"model":"test","input_nano_usd_per_million":800100,"output_nano_usd_per_million":2023143,"cached_input_nano_usd_per_million":100000}}"""
    private val catalogue = """
        [{"skill":{"name":"sample","repo":"test/sample","commit":"$pin","tree_sha256":"${"01".repeat(32)}",
         "category":"Engineering","date":"2026-12-01","summary":"Check changes","detail":"A test fixture.",
         "commands":{"/test":"Check a sample"},"folders":[{"path":"skill","licence":"MIT","attribution":"Fixture"}],
         "harness":"claude","sites":[]},"price_per_hour":120000000}]
    """.trimIndent()

    private fun reference(owned: Boolean, featured: Boolean, updating: Boolean = false): String {
        val local = if (owned) ""","enclave":"one","snapshot":"snapshot"""" else ""
        val official = if (featured) ""","featured":{"name":"sample","release":"r1","sha256":"$tree"}""" else ""
        val previous = if (updating) ""","update_of":"$pin"""" else ""
        val setup = setupMinutes?.let { ""","setup_minutes":$it""" }.orEmpty()
        return """
            {"name":"sample","task":"build"$local,"values":{"source":"https://github.com/test/sample",
             "commit":"${if (updating) next else pin}","tree_sha256":"$tree","formats":["skill"],
             "harness":"claude","model":"test","size":"cpu-2","repo":"ask","egress":"default",
             "opaque_new":9007199254740993,"idle_stop":30,"budget_month":20000000000$official$previous$setup}}
        """.trimIndent()
    }

    var active = true
    var setupMinutes: Int? = null
    var live = ""
    var phase = "ready"
    var spent = 2
    var failedWarning = false
    var previewOverride: String? = null
    var lastRequest: String? = null
    var agent = "e8938d69-a625-4151-b6bd-935ead92745f"
    var sessionId = "f68facee-23bb-4120-84a7-354b13bcfd15"
    var controlAnswer = ""
    var onControl: (() -> Unit)? = null

    fun budgetView(
        limit: Long = 20,
        period: String = "2026-12",
        digest: String? = reviewed,
        outcome: String? = null,
    ): String {
        val action = digest?.let { ""","actions":[{"action":"raise","review":"$it"}]""" }.orEmpty()
        val answer = outcome?.let { ""","raise_outcome":"$it"""" }.orEmpty()
        return ""","live":{"talk":false,"budget":{"limit_nano_usd":$limit,"spent_nano_usd":$spent,"period":"$period"}$action$answer}"""
    }

    fun answerRaise(outcome: String, limit: Long) {
        val receipt = budgetView(limit, digest = null, outcome = outcome)
        controlAnswer = """{"phase":"$phase","month_spent_nano_usd":$spent,"reference":$known$receipt}"""
        onControl = { live = budgetView(limit, digest = null) }
    }

    val opens = mutableListOf<String>()

    fun liveSession() {
        installed = true
        phase = "running"
        live = ""","live":{"talk":true,"talk_session":"$sessionId","talk_review":"$reviewed","price_per_hour":12345,"commands":{"/check":"Check work"},"actions":[{"action":"stop","review":"$reviewed"}]}"""
    }

    override fun talk(request: String): String {
        opens += request
        return agent
    }

    override fun control(request: String): String {
        writes += request
        onControl?.invoke()
        return controlAnswer
    }
    var old = false
    var official = true
    var actualOffer = offer
    var installed = false
    var shownReason = "Moved"
    var reviewed = digest
    var receiptVersion = 1L
    val acknowledgments = mutableSetOf<String>()
    val writes = mutableListOf<String>()
    val scope = listOf("import:enclave", "enclave:hippius")
    val session = SkillSession(this) { active }
    val known get() = reference(true, official)

    override fun featured() = if (official) catalogue else "[]"
    override fun installed(name: String): String {
        if (!installed) return "null"
        val ref = if (old) known.replace("snapshot\":\"snapshot", "snapshot\":\"changed") else known
        return """[{"phase":"$phase","month_spent_nano_usd":$spent,"reference":$ref$live}]"""
    }

    override fun detect(request: String): String {
        lastRequest = request
        return previewOverride ?: """{"reference":${reference(false, official)},"offer":$actualOffer,"items":[],"notices":[]}"""
    }

    override fun disclosures(): PersonalDisclosureReceipt {
        val notices = scope.map { id ->
            PersonalDisclosure(
                id = id, version = receiptVersion, revision = 1, locale = "en", scope = "person", asks = true,
                asksText = "Before use", summary = "Read before use", exposed = listOf("Public"),
                privateLines = listOf("Private"), acknowledged = if (id in acknowledgments) receiptVersion else 0,
                covered = id in acknowledgments, changed = false,
            )
        }
        return PersonalDisclosureReceipt(
            PersonalDisclosures(notices, false, 1UL),
            open = { row, live -> check(live() && row.version == receiptVersion) },
            acknowledge = { row, live ->
                check(live() && row.version == receiptVersion)
                acknowledgments += row.id
            },
        )
    }

    override fun get(request: String): String {
        writes += request
        return """{"phase":"approval","month_spent_nano_usd":0}"""
    }

    override fun reviewUpdate(request: String): String {
        val path = SidecarJson.parseToJsonElement(request).jsonObject["path"]?.jsonPrimitive?.content
        val detail = if (path == null) "" else ""","file":{"path":"$path","binary":false,"before":"old","after":"new"}"""
        return """
            {"before":$known,"after":{"reference":${reference(false, false, true)},"offer":$offer},
             "files":[{"path":"LICENSE","area":"file","before":"a","after":"b"}],
             "licences":[{"folder":"skills","before":"MIT","after":"Apache-2.0"}],
             "needs_licence_review":true,"digest":"$reviewed"$detail}
        """.trimIndent()
    }

    override fun update(request: String): String {
        writes += request
        val ref = reference(true, false, updating = true).replace("\"one\"", "\"two\"")
        return """{"phase":"ready","month_spent_nano_usd":1,"reference":$ref}"""
    }

    override fun reviewRemoval(name: String) =
        """{"name":"sample","commit":"$pin","enclave":"one","digest":"$reviewed"}"""
    override fun remove(request: String) { writes += request }
    override fun warning(name: String) = if (failedWarning) error("pending") else """
        {"withdrawal":{"name":"sample","code":"ownership","reason":"$shownReason","advice":"Review it",
         "date":"2026-12-01","commits":["$pin"]},"commit":"$pin","digest":"$reviewed"}
    """.trimIndent()
    override fun keep(request: String) { writes += request }

    fun card(): SkillPage {
        val gallery = session.gallery()
        return session.detect(gallery, "sample", gallery.cards.single())
    }

    fun detail(): SkillPage.Detail {
        installed = true
        val gallery = session.gallery()
        return session.detail(gallery, gallery.installed.single())
    }
}

class SkillSessionTest {
    @Test fun firstUseShowsBothNoticesAndKeepsConfirmationSeparate() {
        val source = SkillFixtureSource()
        val first = source.card() as SkillPage.Notices
        assertEquals(source.scope, first.shown.map { it.id })
        val review = source.session.acknowledge(first) as SkillPage.Review
        assertTrue(source.writes.isEmpty())
        assertEquals(source.scope.toSet(), source.acknowledgments)
        assertEquals("approval", source.session.get(review).receipt.phase)
        assertTrue(runCatching { source.session.get(review) }.isFailure)
        val request = SidecarJson.parseToJsonElement(source.writes.single()).jsonObject
        assertEquals(setOf("reference", "offer"), request.keys)
        assertEquals("120000000", request.getValue("offer").jsonObject.getValue("price_per_hour").jsonPrimitive.content)
    }

    @Test fun changedOfferPolicyOrMemberRefusesTheOldGesture() {
        val source = SkillFixtureSource()
        val offer = source.actualOffer
        source.actualOffer = offer.replace("120000000", "900000000")
        assertTrue(runCatching { source.card() }.isFailure)
        source.actualOffer = offer
        val first = source.card() as SkillPage.Notices
        source.receiptVersion++
        assertTrue(runCatching { source.session.acknowledge(first) }.isFailure)
        assertTrue(source.acknowledgments.isEmpty())
        val review = source.session.acknowledge(source.card() as SkillPage.Notices) as SkillPage.Review
        source.active = false
        assertTrue(runCatching { source.session.get(review) }.isFailure)
        assertTrue(source.writes.isEmpty())
    }

    @Test fun linkDoesNotInheritFeaturedAuthority() {
        val source = SkillFixtureSource()
        val page = source.session.link(source.session.gallery())
        assertTrue(runCatching { source.session.detect(page, "test/sample", null) }.isFailure)
        source.official = false
        source.acknowledgments += source.scope
        val link = source.session.link(source.session.gallery())
        val preview = source.session.detect(link, "test/sample", null) as SkillPage.Review
        assertEquals("https://github.com/test/sample", preview.preview.data.reference.values.source)
        source.session.close()
        assertTrue(runCatching { source.session.get(preview) }.isFailure)
        assertTrue(source.writes.isEmpty())
    }

    // An import signed before its values named the setup's minutes has none in them, and its device gives it 20.
    @Test fun reviewHasTheSetupMinutesOfItsValues() {
        for ((signed, shown) in listOf(null to 20, 45 to 45)) {
            val source = SkillFixtureSource()
            source.official = false
            source.acknowledgments += source.scope
            source.setupMinutes = signed
            val preview = source.session.detect(source.session.link(source.session.gallery()), "test/sample", null) as SkillPage.Review
            assertEquals(shown, preview.preview.data.reference.values.setupMinutes)
        }
    }

    @Test fun removalAndKeepAreBoundToThisInstallationAndReason() {
        val source = SkillFixtureSource()
        val keep = source.session.reviewKeep(source.detail())
        source.shownReason = "Another reason"
        assertTrue(runCatching { source.session.keep(keep) }.isFailure)
        val removal = source.session.removal(source.detail())
        source.old = true
        assertTrue(runCatching { source.session.remove(removal) }.isFailure)
        assertTrue(source.writes.isEmpty())
        source.old = false
        source.session.keep(source.session.reviewKeep(source.detail()))
        assertTrue(source.writes.single().contains("Another reason"))
        source.session.remove(source.session.removal(source.detail()))
        assertEquals(2, source.writes.size)
        assertFalse(source.writes.last().contains("reason"))
    }

    @Test fun onlyTheShownFileAndLicenceDecisionCanReachTheReplacement() {
        val source = SkillFixtureSource()
        source.official = false
        source.acknowledgments += source.scope
        fun review() = source.session.changes(source.detail()) as SkillPage.Changes
        val stale = review()
        source.reviewed = "e".repeat(64)
        assertTrue(runCatching { source.session.file(stale, stale.update.files!!.single()) }.isFailure)
        val current = review()
        val compare = source.session.file(current, current.update.files!!.single())
        assertEquals("old", compare.file.before)
        assertEquals("new", compare.file.after)
        val shown = source.session.backToChanges(compare)
        assertTrue(runCatching { source.session.update(shown, false) }.isFailure)
        assertTrue(source.writes.isEmpty())
        source.session.update(review(), true)
        assertTrue(source.writes.single().contains("\"licence_reviewed\":true"))
        assertTrue(source.writes.single().contains(source.reviewed))
    }

    @Test fun leavingDiscardsPendingPagesAndWithdrawsQueuedConfirmation() {
        val source = SkillFixtureSource()
        source.acknowledgments += source.scope
        val jobs = ArrayDeque<() -> Unit>()
        val posts = ArrayDeque<() -> Unit>()
        val owner = object : SkillController {
            override fun openSkillSession() = SkillSession(source) { source.active }
            override fun onSkillWorker(block: () -> Unit) { jobs.addLast(block) }
        }
        val page = SkillPageModel { posts.addLast(it) }
        page.bind(owner)
        page.open()
        jobs.removeFirst().invoke()
        page.close()
        posts.removeFirst().invoke()
        assertTrue(page.page == null)
        page.open()
        jobs.removeFirst().invoke()
        posts.removeFirst().invoke()
        val list = page.page as SkillPage.Gallery
        page.act(list) { detect(list, "sample", list.cards.single()) }
        jobs.removeFirst().invoke()
        posts.removeFirst().invoke()
        val shown = page.page as SkillPage.Review
        page.act(shown) { get(shown) }
        page.act(shown) { get(shown) }
        assertEquals(1, jobs.size)
        page.bind(null)
        jobs.removeFirst().invoke()
        posts.removeFirst().invoke()
        assertTrue(source.writes.isEmpty())
        assertTrue(page.page == null)
    }
}
